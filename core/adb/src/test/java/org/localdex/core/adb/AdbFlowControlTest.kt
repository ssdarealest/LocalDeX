package org.localdex.core.adb

import android.content.Context
import com.google.common.truth.Truth.assertThat
import io.mockk.mockk
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.localdex.core.adb.connection.AdbConnection
import org.localdex.core.adb.crypto.AdbCrypto
import org.localdex.core.adb.protocol.AdbMessage
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

class AdbFlowControlTest {
    @Test(timeout = 10000)
    fun write_waitsForAcknowledgementBeforeSendingAnotherPacket() = runBlocking {
        ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { server ->
            val result = peer(server) { socket ->
                val localId = acceptStream(socket)
                val input = socket.getInputStream()
                val output = socket.getOutputStream()
                assertThat(AdbMessage.readFrom(input).data).isEqualTo(byteArrayOf(1))
                socket.soTimeout = 250
                try {
                    AdbMessage.readFrom(input)
                    throw AssertionError("A second WRITE arrived before the first was acknowledged")
                } catch (_: SocketTimeoutException) {
                    // The peer deliberately withholds ACK while the second write is pending.
                }
                socket.soTimeout = 3000
                AdbMessage(AdbMessage.A_OKAY, 7, localId).writeTo(output)
                assertThat(AdbMessage.readFrom(input).data).isEqualTo(byteArrayOf(2))
                AdbMessage(AdbMessage.A_OKAY, 7, localId).writeTo(output)
            }
            connection(server.localPort).use { connection ->
                assertThat(connection.connect()).isTrue()
                val stream = connection.openStream("sync:")
                val first = async(start = CoroutineStart.UNDISPATCHED) { stream.write(byteArrayOf(1)) }
                val second = async(start = CoroutineStart.UNDISPATCHED) { stream.write(byteArrayOf(2)) }
                first.await()
                second.await()
                result.get(5, TimeUnit.SECONDS)
                Unit
            }
        }
    }

    @Test(timeout = 10000)
    fun write_splitsPayloadAtThePeersAdvertisedLimit() = runBlocking {
        ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { server ->
            val result = peer(server) { socket ->
                val localId = acceptStream(socket, maxPayload = 4)
                val chunks = listOf(byteArrayOf(0, 1, 2, 3), byteArrayOf(4, 5, 6, 7), byteArrayOf(8, 9))
                for (expected in chunks) {
                    val packet = AdbMessage.readFrom(socket.getInputStream())
                    assertThat(packet.command).isEqualTo(AdbMessage.A_WRTE)
                    assertThat(packet.data).isEqualTo(expected)
                    AdbMessage(AdbMessage.A_OKAY, 7, localId).writeTo(socket.getOutputStream())
                }
            }
            connection(server.localPort).use { connection ->
                assertThat(connection.connect()).isTrue()
                connection.openStream("sync:").write(ByteArray(10) { it.toByte() })
                result.get(5, TimeUnit.SECONDS)
                Unit
            }
        }
    }

    @Test(timeout = 10000)
    fun remoteClose_failsAWriterWaitingForAcknowledgement() = runBlocking {
        ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { server ->
            val result = peer(server) { socket ->
                val localId = acceptStream(socket)
                AdbMessage.readFrom(socket.getInputStream())
                AdbMessage(AdbMessage.A_CLSE, 7, localId).writeTo(socket.getOutputStream())
            }
            connection(server.localPort).use { connection ->
                assertThat(connection.connect()).isTrue()
                val stream = connection.openStream("sync:")
                stream.write(byteArrayOf(1))
                val failure = try {
                    stream.write(byteArrayOf(2))
                    null
                } catch (error: IOException) {
                    error
                }
                assertThat(failure).isNotNull()
                result.get(5, TimeUnit.SECONDS)
                Unit
            }
        }
    }

    private fun connection(port: Int) = AdbConnection(
        context = mockk<Context>(relaxed = true),
        port = port,
        useTls = false,
        adbCrypto = mockk<AdbCrypto>(relaxed = true)
    )

    private fun peer(server: ServerSocket, action: (Socket) -> Unit): CompletableFuture<Unit> {
        val result = CompletableFuture<Unit>()
        thread(isDaemon = true) {
            try {
                server.accept().use { socket ->
                    socket.soTimeout = 3000
                    action(socket)
                }
                result.complete(Unit)
            } catch (failure: Throwable) {
                result.completeExceptionally(failure)
            }
        }
        return result
    }

    private fun acceptStream(socket: Socket, maxPayload: Int = 4096): Int {
        val input = socket.getInputStream()
        val output = socket.getOutputStream()
        assertThat(AdbMessage.readFrom(input).command).isEqualTo(AdbMessage.A_CNXN)
        AdbMessage(AdbMessage.A_CNXN, 0x01000000, maxPayload, "device::test\u0000".toByteArray()).writeTo(output)
        val open = AdbMessage.readFrom(input)
        assertThat(open.command).isEqualTo(AdbMessage.A_OPEN)
        AdbMessage(AdbMessage.A_OKAY, 7, open.arg0).writeTo(output)
        return open.arg0
    }
}
