package org.localdex.ui.viewer

import android.graphics.SurfaceTexture
import android.media.MediaCodec
import android.view.Surface
import com.google.common.truth.Truth.assertThat
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import io.mockk.verify
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import org.localdex.core.scrcpy.decoder.VideoStreamDecoder
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.DataOutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class VideoSurfaceLifecycleTest {
    @Test(timeout = 15000)
    fun changingAndRemovingTheSurface_keepsTheVideoSocketAndCodecAlive() = runBlocking {
        val texture = SurfaceTexture(0)
        val firstSurface = Surface(texture)
        val nextTexture = SurfaceTexture(0)
        val nextSurface = Surface(nextTexture)
        val codec = mockk<MediaCodec>(relaxed = true)
        val replacements = mutableListOf<Surface>()
        every { codec.setOutputSurface(capture(replacements)) } returns Unit
        mockkStatic(MediaCodec::class)
        every { MediaCodec.createDecoderByType("video/avc") } returns codec
        val socketClosed = CompletableFuture<Unit>()

        try {
            ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { server ->
                thread(isDaemon = true) {
                    try {
                        server.accept().use { socket ->
                            socket.soTimeout = 10000
                            DataOutputStream(socket.getOutputStream()).apply {
                                writeByte(0)
                                write(ByteArray(64))
                                writeInt(0x68323634)
                                writeInt(1920)
                                writeInt(1080)
                                flush()
                            }
                            socket.getInputStream().read()
                        }
                        socketClosed.complete(Unit)
                    } catch (failure: Throwable) {
                        socketClosed.completeExceptionally(failure)
                    }
                }
                val decoder = VideoStreamDecoder(port = server.localPort, surface = firstSurface)
                try {
                    assertThat(decoder.start()).isTrue()
                    decoder.setSurface(null)
                    decoder.setSurface(nextSurface)
                    assertThat(replacements).hasSize(2)
                    assertThat(replacements[0]).isNotSameInstanceAs(firstSurface)
                    assertThat(replacements[1]).isSameInstanceAs(nextSurface)
                    assertThat(socketClosed.isDone).isFalse()
                    verify(exactly = 0) { codec.stop() }
                    verify(exactly = 0) { codec.release() }
                } finally {
                    decoder.close()
                }
                socketClosed.get(5, TimeUnit.SECONDS)
                Unit
            }
        } finally {
            unmockkStatic(MediaCodec::class)
            firstSurface.release()
            texture.release()
            nextSurface.release()
            nextTexture.release()
        }
    }
}
