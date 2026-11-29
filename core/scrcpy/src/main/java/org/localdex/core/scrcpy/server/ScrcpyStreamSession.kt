package org.localdex.core.scrcpy.server

import android.view.Surface
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import org.localdex.core.scrcpy.control.ControlSocketWriter
import org.localdex.core.scrcpy.decoder.AudioStreamDecoder
import org.localdex.core.scrcpy.decoder.VideoStreamDecoder
import org.localdex.core.scrcpy.input.InputEngine
import org.localdex.core.scrcpy.model.DisplayProfile
import java.io.Closeable
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.coroutineContext

/** Owns the one socket set accepted by scrcpy, independently of a viewer's surface. */
class ScrcpyStreamSession internal constructor(
    profile: DisplayProfile,
    private val video: VideoStreamDecoder,
    private val audio: AudioStreamDecoder?,
    private val control: ControlSocketWriter
) : Closeable {
    constructor(profile: DisplayProfile, port: Int, onFailure: (String) -> Unit) : this(
        profile,
        VideoStreamDecoder(port = port, onFailure = onFailure),
        if (profile.audioEnabled) AudioStreamDecoder(port = port) else null,
        ControlSocketWriter(port = port, onFailure = onFailure)
    )

    val inputEngine = InputEngine(control, profile.width, profile.height)
    private val closed = AtomicBoolean(false)
    private val started = AtomicBoolean(false)
    private val surfaceLock = Any()
    private var currentSurface: Surface? = null

    suspend fun start() {
        check(started.compareAndSet(false, true)) { "Stream session already started" }
        try {
            check(!closed.get() && video.connect()) { "Failed to connect video stream" }
            coroutineContext.ensureActive()
            if (audio != null) check(audio.connect()) { "Failed to connect audio stream" }
            coroutineContext.ensureActive()
            check(!closed.get() && control.connect()) { "Failed to connect control stream" }
            // All sockets must be accepted before scrcpy sends either stream header.
            coroutineScope {
                val videoStart = async { video.startStreaming() }
                val audioStart = audio?.let { async { it.startStreaming() } }
                check(videoStart.await()) { "Failed to start video decoder" }
                // Audio capture may be unavailable on the device; video can continue.
                audioStart?.await()
            }
            coroutineContext.ensureActive()
            check(!closed.get()) { "Stream session was stopped during startup" }
        } catch (failure: Exception) {
            close()
            throw failure
        }
    }

    fun attachSurface(surface: Surface) = synchronized(surfaceLock) {
        if (!closed.get() && currentSurface !== surface) {
            video.setSurface(surface)
            currentSurface = surface
        }
    }

    fun detachSurface(surface: Surface) = synchronized(surfaceLock) {
        if (!closed.get() && currentSurface === surface) {
            video.setSurface(null)
            currentSurface = null
        }
    }

    override fun close() {
        if (!closed.compareAndSet(false, true)) return
        synchronized(surfaceLock) {
            currentSurface = null
            video.close()
            audio?.close()
            control.close()
        }
    }
}
