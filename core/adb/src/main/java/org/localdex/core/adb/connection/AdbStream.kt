package org.localdex.core.adb.connection

import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.localdex.core.adb.protocol.AdbMessage
import java.io.Closeable
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Represents a single logical multiplexed ADB stream (e.g. `shell:...` or `sync:`).
 */
class AdbStream(
    val localId: Int,
    val connection: AdbConnection,
    val destination: String
) : Closeable {

    var remoteId: Int = 0
        internal set

    private val isClosed = AtomicBoolean(false)
    private val writeMutex = Mutex()
    private val writeReady = Channel<Unit>(capacity = 1)
    val readChannel = Channel<ByteArray>(Channel.UNLIMITED)

    /**
     * Sends data payload across this stream to adbd.
     */
    suspend fun write(data: ByteArray) = writeMutex.withLock {
        var offset = 0
        do {
            // OPEN's OKAY grants the first write; each following OKAY grants
            // exactly one more. A closed channel wakes blocked writers.
            writeReady.receive()
            if (isClosed.get()) throw IOException("ADB stream $localId is closed")
            val size = minOf(data.size - offset, connection.maximumPayload)
            connection.sendMessage(
                AdbMessage(
                    command = AdbMessage.A_WRTE,
                    arg0 = localId,
                    arg1 = remoteId,
                    data = data.copyOfRange(offset, offset + size)
                )
            )
            offset += size
        } while (offset < data.size)
    }

    internal fun onReady(peerId: Int) {
        if (isClosed.get()) return
        if (remoteId == 0) remoteId = peerId
        if (remoteId == peerId) writeReady.trySend(Unit)
    }

    /**
     * Reads all incoming output until the stream is closed by adbd.
     */
    suspend fun readFullyToString(): String {
        val stringBuilder = StringBuilder()
        for (chunk in readChannel) {
            stringBuilder.append(String(chunk, Charsets.UTF_8))
        }
        return stringBuilder.toString()
    }

    override fun close() {
        if (isClosed.compareAndSet(false, true)) {
            writeReady.close(IOException("ADB stream $localId is closed"))
            readChannel.close()
            connection.closeStream(this)
        }
    }

    internal fun onClosedByRemote() {
        if (isClosed.compareAndSet(false, true)) {
            writeReady.close(IOException("ADB stream $localId was closed by the peer"))
            readChannel.close()
            connection.removeStream(localId)
        }
    }
}
