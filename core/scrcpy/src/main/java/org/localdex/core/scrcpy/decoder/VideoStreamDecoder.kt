package org.localdex.core.scrcpy.decoder

import android.graphics.SurfaceTexture
import android.media.MediaCodec
import android.media.MediaFormat
import android.util.Log
import android.view.Surface
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.Closeable
import java.io.DataInputStream
import java.net.InetSocketAddress
import java.net.Socket

/**
 * Connects to scrcpy video socket and decodes H.264/H.265 frames onto a Surface with low latency.
 */
class VideoStreamDecoder(
    private val host: String = "127.0.0.1",
    private val port: Int,
    surface: Surface? = null,
    private val readDummyByte: Boolean = true,
    private val onFailure: (String) -> Unit = {}
) : Closeable {

    companion object {
        private const val TAG = "VideoStreamDecoder"
        private const val CODEC_H264 = 0x68323634 // "h264"
        private const val CODEC_H265 = 0x68323635 // "h265"
    }

    private var socket: Socket? = null
    private var inputStream: DataInputStream? = null
    private var mediaCodec: MediaCodec? = null
    private val outputLock = Any()
    private var viewerSurface: Surface? = surface
    private var fallbackTexture: SurfaceTexture? = null
    private var fallbackSurface: Surface? = null
    private val scope = CoroutineScope(Dispatchers.IO + Job())
    private var decodeJob: Job? = null
    @Volatile
    private var isRunning = false

    /** Switch output without disconnecting the scrcpy stream or restarting its decoder. */
    fun setSurface(surface: Surface?) {
        try {
            synchronized(outputLock) {
                if (!scope.isActive) return
                val target = surface ?: fallbackSurface
                if (target != null) mediaCodec?.setOutputSurface(target)
                viewerSurface = surface
            }
        } catch (failure: Exception) {
            onFailure("Unable to change video surface: ${failure.message}")
        }
    }

    var videoWidth = 0
        private set
    var videoHeight = 0
        private set

    /**
     * Connects to the scrcpy video socket and consumes the forward-tunnel dummy byte
     * before audio/control sockets are connected.
     */
    suspend fun connect(): Boolean = withContext(Dispatchers.IO) {
        try {
            Log.i(TAG, "Connecting to video stream socket at $host:$port...")
            val s = synchronized(outputLock) {
                check(scope.isActive) { "Video decoder is closed" }
                Socket().also { socket = it }
            }
            s.connect(InetSocketAddress(host, port), 5000)
            s.soTimeout = 10000
            s.tcpNoDelay = true

            val dis = DataInputStream(s.getInputStream())
            inputStream = dis

            // Consume scrcpy forward-tunnel dummy byte if enabled on first socket
            if (readDummyByte) {
                dis.readByte()
            }
            check(scope.isActive) { "Video decoder was closed while connecting" }
            return@withContext true
        } catch (e: Exception) {
            Log.e(TAG, "Failed to connect video stream socket", e)
            close()
            return@withContext false
        }
    }

    /**
     * Reads device/video headers and starts the MediaCodec decode loop after [connect].
     */
    suspend fun startStreaming(): Boolean = withContext(Dispatchers.IO) {
        try {
            val dis = inputStream ?: return@withContext false

            // 1. Read 64-byte device name header
            val deviceNameBytes = ByteArray(64)
            dis.readFully(deviceNameBytes)
            val deviceName = String(deviceNameBytes, Charsets.UTF_8).trim { it <= ' ' }
            Log.i(TAG, "Scrcpy stream connected: device '$deviceName'")

            // 2. Read codec ID (4 bytes)
            val codecId = dis.readInt()
            val mimeType = when (codecId) {
                CODEC_H265 -> MediaFormat.MIMETYPE_VIDEO_HEVC
                else -> MediaFormat.MIMETYPE_VIDEO_AVC
            }

            // 3. Read initial dimensions (4 bytes width, 4 bytes height)
            videoWidth = dis.readInt()
            videoHeight = dis.readInt()
            socket?.soTimeout = 0
            Log.i(TAG, "Stream format: $mimeType, dimensions: ${videoWidth}x${videoHeight}")

            // 4. Configure low-latency MediaCodec
            val format = MediaFormat.createVideoFormat(mimeType, videoWidth, videoHeight).apply {
                // Low latency decoding flags
                setInteger(MediaFormat.KEY_LOW_LATENCY, 1)
                setInteger(MediaFormat.KEY_OPERATING_RATE, Short.MAX_VALUE.toInt())
                // Qualcomm / Exynos low-latency extensions
                try {
                    setInteger("vendor.qcom-ext-dec-low-latency.enable", 1)
                } catch (ignored: Exception) {}
            }

            synchronized(outputLock) {
                check(scope.isActive) { "Video decoder was stopped during startup" }
                // Never render to this surface: detached viewers discard decoded
                // output. The valid GPU surface keeps MediaCodec configured.
                val texture = SurfaceTexture(false)
                fallbackTexture = texture
                fallbackSurface = Surface(texture)
                val codec = MediaCodec.createDecoderByType(mimeType)
                mediaCodec = codec
                codec.configure(format, viewerSurface ?: fallbackSurface, null, 0)
                codec.start()
                isRunning = true
                startDemuxAndDecodeLoop(dis, codec)
            }
            return@withContext true
        } catch (e: CancellationException) {
            close()
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start video stream decoder", e)
            close()
            return@withContext false
        }
    }

    suspend fun start(): Boolean = connect() && startStreaming()

    private fun startDemuxAndDecodeLoop(dis: DataInputStream, codec: MediaCodec) {
        decodeJob = scope.launch {
            val bufferInfo = MediaCodec.BufferInfo()

            try {
                while (isActive && isRunning) {
                    // 1. Read packet header (8 bytes PTS, 4 bytes packet size)
                    val ptsAndFlags = dis.readLong()
                    val packetSize = dis.readInt()

                    if (packetSize <= 0 || packetSize > 10 * 1024 * 1024) {
                        Log.w(TAG, "Invalid packet size: $packetSize")
                        continue
                    }

                    val isConfig = (ptsAndFlags and (1L shl 63)) != 0L
                    val isKeyFrame = (ptsAndFlags and (1L shl 62)) != 0L
                    val pts = ptsAndFlags and 0x3FFFFFFFFFFFFFFFL

                    // 2. Read packet payload
                    val packetData = ByteArray(packetSize)
                    dis.readFully(packetData)

                    synchronized(outputLock) {
                        if (!isRunning) return@launch
                        // 3. Queue to MediaCodec
                        val inIndex = codec.dequeueInputBuffer(10000)
                        if (inIndex >= 0) {
                            val inputBuffer = codec.getInputBuffer(inIndex)
                            if (inputBuffer != null) {
                                inputBuffer.clear()
                                inputBuffer.put(packetData)
                                val flags = when {
                                    isConfig -> MediaCodec.BUFFER_FLAG_CODEC_CONFIG
                                    isKeyFrame -> MediaCodec.BUFFER_FLAG_KEY_FRAME
                                    else -> 0
                                }
                                codec.queueInputBuffer(inIndex, 0, packetSize, pts, flags)
                            }
                        }

                        // 4. Release output buffers to Surface with low latency
                        var outIndex = codec.dequeueOutputBuffer(bufferInfo, 0)
                        while (outIndex >= 0) {
                            codec.releaseOutputBuffer(outIndex, viewerSurface != null)
                            outIndex = codec.dequeueOutputBuffer(bufferInfo, 0)
                        }
                    }
                }
            } catch (e: Exception) {
                if (isRunning) {
                    Log.w(TAG, "Decode loop terminated: ${e.message}")
                    onFailure("Video stream ended: ${e.message}")
                }
            } finally {
                close()
            }
        }
    }

    override fun close() {
        scope.cancel()
        isRunning = false
        decodeJob?.cancel()
        decodeJob = null
        val pendingSocket = synchronized(outputLock) {
            socket.also { socket = null }
        }
        try {
            pendingSocket?.close()
        } catch (_: Exception) {}
        inputStream = null
        synchronized(outputLock) {
            try {
                mediaCodec?.stop()
            } catch (_: Exception) {}
            try {
                mediaCodec?.release()
            } catch (_: Exception) {}
            mediaCodec = null
            fallbackSurface?.release()
            fallbackSurface = null
            fallbackTexture?.release()
            fallbackTexture = null
            viewerSurface = null
        }
    }
}
