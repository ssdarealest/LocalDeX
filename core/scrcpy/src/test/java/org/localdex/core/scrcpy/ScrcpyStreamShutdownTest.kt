package org.localdex.core.scrcpy

import android.view.Surface
import android.media.AudioTrack
import com.google.common.truth.Truth.assertThat
import io.mockk.coEvery
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.localdex.core.scrcpy.control.ControlSocketWriter
import org.localdex.core.scrcpy.decoder.AudioStreamDecoder
import org.localdex.core.scrcpy.decoder.VideoStreamDecoder
import org.localdex.core.scrcpy.model.DisplayProfile
import org.localdex.core.scrcpy.server.ScrcpyStreamSession
import java.io.DataOutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

class ScrcpyStreamShutdownTest {
    @Test(timeout = 10000)
    fun closeDuringAudioAllocation_releasesTheLateTrackWithoutPlayingIt() = runBlocking<Unit> {
        val factoryEntered = CountDownLatch(1)
        val finishAllocation = CountDownLatch(1)
        val track = mockk<AudioTrack>(relaxed = true)
        ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { server ->
            thread(isDaemon = true) {
                server.accept().use { socket ->
                    DataOutputStream(socket.getOutputStream()).apply {
                        writeInt(0x00726177) // raw PCM codec header
                        flush()
                    }
                    socket.getInputStream().read()
                }
            }
            val audio = AudioStreamDecoder(port = server.localPort, audioTrackFactory = { _, _ ->
                factoryEntered.countDown()
                check(finishAllocation.await(5, TimeUnit.SECONDS))
                track
            })
            val video = mockk<VideoStreamDecoder>(relaxed = true)
            val control = mockk<ControlSocketWriter>(relaxed = true)
            coEvery { video.connect() } returns true
            coEvery { video.startStreaming() } returns true
            coEvery { control.connect() } returns true
            val session = ScrcpyStreamSession(DisplayProfile.PRESET_1080P, video, audio, control)
            try {
                val startup = async(Dispatchers.IO) { runCatching { session.start() }.exceptionOrNull() }
                assertThat(factoryEntered.await(5, TimeUnit.SECONDS)).isTrue()
                session.close()
                finishAllocation.countDown()
                assertThat(startup.await()).isNotNull()
                verify(exactly = 1) { track.release() }
                verify(exactly = 0) { track.play() }
            } finally {
                finishAllocation.countDown()
                session.close()
            }
        }
    }

    @Test(timeout = 10000)
    fun closedTransports_cannotPublishNewConnections() = runBlocking<Unit> {
        ServerSocket(0, 3, InetAddress.getByName("127.0.0.1")).use { server ->
            val peer = thread(isDaemon = true) {
                try {
                    while (!server.isClosed) {
                        server.accept().use { it.getOutputStream().write(0) }
                    }
                } catch (_: java.net.SocketException) {
                    // Closing the listener ends the fixture.
                }
            }
            val video = VideoStreamDecoder(port = server.localPort, surface = mockk<Surface>())
            val audio = AudioStreamDecoder(port = server.localPort)
            val control = ControlSocketWriter(port = server.localPort)
            val transports: List<Pair<suspend () -> Boolean, () -> Unit>> = listOf(
                video::connect to video::close,
                audio::connect to audio::close,
                control::connect to control::close
            )
            try {
                val results = transports.map { (connect, close) ->
                    close()
                    try { connect() } finally { close() }
                }
                assertThat(results).containsExactly(false, false, false)
            } finally {
                server.close()
                peer.join(1000)
            }
        }
    }
}
