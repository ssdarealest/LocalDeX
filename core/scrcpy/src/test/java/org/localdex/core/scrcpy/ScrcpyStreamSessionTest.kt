package org.localdex.core.scrcpy

import android.view.Surface
import com.google.common.truth.Truth.assertThat
import io.mockk.coEvery
import io.mockk.coVerifyOrder
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.localdex.core.scrcpy.control.ControlSocketWriter
import org.localdex.core.scrcpy.decoder.AudioStreamDecoder
import org.localdex.core.scrcpy.decoder.VideoStreamDecoder
import org.localdex.core.scrcpy.model.DisplayProfile
import org.localdex.core.scrcpy.server.ScrcpyStreamSession

class ScrcpyStreamSessionTest {
    private val video = mockk<VideoStreamDecoder>(relaxed = true)
    private val audio = mockk<AudioStreamDecoder>(relaxed = true)
    private val control = mockk<ControlSocketWriter>(relaxed = true)

    @Test
    fun surfaceRecreation_doesNotReconnectOrCloseTheSession() = runBlocking {
        coEvery { video.connect() } returns true
        coEvery { audio.connect() } returns true
        coEvery { control.connect() } returns true
        coEvery { video.startStreaming() } returns true
        coEvery { audio.startStreaming() } returns true
        val session = ScrcpyStreamSession(DisplayProfile.PRESET_1080P, video, audio, control)
        val firstSurface = mockk<Surface>()
        val nextSurface = mockk<Surface>()
        try {
            session.start()
            session.attachSurface(firstSurface)
            session.detachSurface(firstSurface)
            session.attachSurface(nextSurface)
            session.detachSurface(firstSurface) // A late callback must not detach the new viewer.

            coVerifyOrder {
                video.connect()
                audio.connect()
                control.connect()
                video.startStreaming()
            }
            verify(exactly = 1) { video.setSurface(firstSurface) }
            verify(exactly = 1) { video.setSurface(null) }
            verify(exactly = 1) { video.setSurface(nextSurface) }
            verify(exactly = 0) { video.close() }
            verify(exactly = 0) { audio.close() }
            verify(exactly = 0) { control.close() }
        } finally {
            session.close()
        }
        verify(exactly = 1) { video.close() }
        verify(exactly = 1) { audio.close() }
        verify(exactly = 1) { control.close() }
    }

    @Test
    fun failedVideoConnection_closesResourcesWithoutOpeningMoreSockets() = runBlocking {
        coEvery { video.connect() } returns false
        val session = ScrcpyStreamSession(DisplayProfile.PRESET_1080P, video, audio, control)
        val failure = runCatching { session.start() }.exceptionOrNull()
        assertThat(failure).isInstanceOf(IllegalStateException::class.java)
        verify(exactly = 1) { video.close() }
        verify(exactly = 1) { audio.close() }
        verify(exactly = 1) { control.close() }
        io.mockk.coVerify(exactly = 0) { audio.connect() }
        io.mockk.coVerify(exactly = 0) { control.connect() }
        session.close()
        verify(exactly = 1) { video.close() }
    }
}
