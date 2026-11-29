package org.localdex.core.scrcpy

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.localdex.core.scrcpy.control.ControlMessage
import org.localdex.core.scrcpy.control.ControlSocketWriter
import org.localdex.core.scrcpy.input.InputEngine
import java.io.DataInputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

class TextInputProtocolTest {
    @Test
    fun clipboardPacket_matchesScrcpy31AndCountsUtf8Bytes() {
        val bytes = ControlMessage.SetClipboard("你🙂").toByteArray()
        assertThat(bytes.take(14)).containsExactly(
            9.toByte(), 0.toByte(), 0.toByte(), 0.toByte(), 0.toByte(), 0.toByte(), 0.toByte(), 0.toByte(), 0.toByte(),
            1.toByte(), 0.toByte(), 0.toByte(), 0.toByte(), 7.toByte()
        ).inOrder()
        assertThat(bytes.drop(14)).containsExactly(
            0xe4.toByte(), 0xbd.toByte(), 0xa0.toByte(), 0xf0.toByte(), 0x9f.toByte(), 0x99.toByte(), 0x82.toByte()
        ).inOrder()
    }

    @Test(timeout = 10000)
    fun asciiTyping_isChunkedAndUnicodeUsesClipboardPaste() = runBlocking<Unit> {
        ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { server ->
            val result = CompletableFuture<Unit>()
            thread(isDaemon = true) {
                try {
                    server.accept().use { socket ->
                        socket.soTimeout = 3000
                        val input = DataInputStream(socket.getInputStream())
                        assertThat(input.readUnsignedByte()).isEqualTo(1)
                        assertThat(input.readInt()).isEqualTo(300)
                        val first = ByteArray(300).also { input.readFully(it) }
                        assertThat(String(first)).isEqualTo("a".repeat(300))
                        assertThat(input.readUnsignedByte()).isEqualTo(1)
                        assertThat(input.readInt()).isEqualTo(1)
                        assertThat(input.readByte()).isEqualTo('a'.code.toByte())
                        assertThat(input.readUnsignedByte()).isEqualTo(9)
                        assertThat(input.readLong()).isEqualTo(0L)
                        assertThat(input.readBoolean()).isTrue()
                        assertThat(input.readInt()).isEqualTo(3)
                        val unicode = ByteArray(3).also { input.readFully(it) }
                        assertThat(String(unicode, Charsets.UTF_8)).isEqualTo("你")
                    }
                    result.complete(Unit)
                } catch (failure: Throwable) { result.completeExceptionally(failure) }
            }
            val writer = ControlSocketWriter(port = server.localPort)
            try {
                assertThat(writer.connect()).isTrue()
                val engine = InputEngine(writer, 1920, 1080)
                assertThat(engine.sendText("a".repeat(301))).isTrue()
                assertThat(engine.sendText("你")).isTrue()
                assertThat(engine.sendText("你".repeat(90000))).isFalse()
                result.get(5, TimeUnit.SECONDS)
            } finally { writer.close() }
        }
    }
}
