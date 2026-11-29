package org.localdex.core.adb

import android.content.Context
import com.google.common.truth.Truth.assertThat
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.localdex.core.adb.connection.AdbConnection
import org.localdex.core.adb.crypto.AdbCrypto
import org.localdex.core.adb.protocol.AdbMessage
import java.net.InetAddress
import java.net.ServerSocket
import java.security.KeyStore
import java.security.cert.X509Certificate
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager
import kotlin.concurrent.thread

class AdbTlsConnectionTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    @Test(timeout = 10000)
    fun connect_rejectsAnUnencryptedCnxnWhenTlsWasRequested() = runBlocking {
        val result = CompletableFuture<Unit>()
        ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { server ->
            thread(isDaemon = true) {
                try {
                    server.accept().use { socket ->
                        socket.soTimeout = 3000
                        assertThat(AdbMessage.readFrom(socket.getInputStream()).command).isEqualTo(AdbMessage.A_CNXN)
                        AdbMessage(AdbMessage.A_CNXN, 0x01000000, 4096).writeTo(socket.getOutputStream())
                    }
                    result.complete(Unit)
                } catch (failure: Throwable) {
                    result.completeExceptionally(failure)
                }
            }
            AdbConnection(
                mockk<Context>(relaxed = true),
                port = server.localPort,
                useTls = true,
                adbCrypto = mockk(relaxed = true)
            ).use { connection ->
                assertThat(connection.connect()).isFalse()
                result.get(5, TimeUnit.SECONDS)
                Unit
            }
        }
    }

    @Test(timeout = 15000)
    fun connect_negotiatesStlsBeforeMutualTlsAndReadsEncryptedCnxn() = runBlocking {
        val context = mockk<Context>(relaxed = true)
        every { context.filesDir } returns temporaryFolder.root
        val crypto = AdbCrypto.getOrCreate(context)
        val keyStore = KeyStore.getInstance(KeyStore.getDefaultType()).apply {
            load(null, null)
            setKeyEntry("server", crypto.privateKey, charArrayOf(), arrayOf(crypto.certificate))
        }
        val keys = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm()).apply {
            init(keyStore, charArrayOf())
        }
        val trust = object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
            override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
        }
        val tlsContext = SSLContext.getInstance("TLSv1.3").apply {
            init(keys.keyManagers, arrayOf<TrustManager>(trust), null)
        }
        val peerResult = CompletableFuture<Unit>()

        ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { server ->
            val peer = thread(isDaemon = true) {
                try {
                    server.accept().use { raw ->
                        raw.soTimeout = 5000
                        val cnxn = AdbMessage.readFrom(raw.getInputStream())
                        assertThat(cnxn.command).isEqualTo(AdbMessage.A_CNXN)
                        // Literal wire values are independent of the implementation under test.
                        AdbMessage(0x534c5453, 0x01000000, 0).writeTo(raw.getOutputStream())
                        val stls = AdbMessage.readFrom(raw.getInputStream())
                        assertThat(stls.command).isEqualTo(0x534c5453)
                        assertThat(stls.arg0).isEqualTo(0x01000000)

                        (tlsContext.socketFactory.createSocket(raw, "127.0.0.1", raw.port, true) as SSLSocket).use { tls ->
                            tls.useClientMode = false
                            tls.needClientAuth = true
                            tls.enabledProtocols = arrayOf("TLSv1.3")
                            tls.startHandshake()
                            assertThat(tls.session.peerCertificates[0].publicKey).isEqualTo(crypto.publicKey)
                            val input = tls.inputStream
                            val output = tls.outputStream
                            AdbMessage(AdbMessage.A_CNXN, 0x01000000, 4096, "device::test\u0000".toByteArray()).writeTo(output)
                            val open = AdbMessage.readFrom(input)
                            assertThat(String(open.data)).isEqualTo("shell:echo secure\u0000")
                            AdbMessage(AdbMessage.A_OKAY, 7, open.arg0).writeTo(output)
                            AdbMessage(AdbMessage.A_WRTE, 7, open.arg0, "secure\n".toByteArray()).writeTo(output)
                            assertThat(AdbMessage.readFrom(input).command).isEqualTo(AdbMessage.A_OKAY)
                            AdbMessage(AdbMessage.A_CLSE, 7, open.arg0).writeTo(output)
                        }
                    }
                    peerResult.complete(Unit)
                } catch (failure: Throwable) {
                    peerResult.completeExceptionally(failure)
                }
            }
            val connection = AdbConnection(context, port = server.localPort, useTls = true, adbCrypto = crypto)
            try {
                assertThat(connection.connect()).isTrue()
                assertThat(connection.executeShell("echo secure")).isEqualTo("secure\n")
                peerResult.get(5, TimeUnit.SECONDS)
                Unit
            } finally {
                connection.close()
                peer.join(1000)
            }
        }
    }
}
