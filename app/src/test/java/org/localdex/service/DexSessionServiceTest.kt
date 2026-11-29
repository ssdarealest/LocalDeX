package org.localdex.service

import android.content.Intent
import android.os.Looper
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Test
import org.junit.runner.RunWith
import org.localdex.core.adb.protocol.AdbMessage
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class DexSessionServiceTest {
    @Test(timeout = 15000)
    fun stopDuringConnection_closesThePendingSocket() {
        val controller = Robolectric.buildService(DexSessionService::class.java).create()
        val service = controller.get()
        val connected = CountDownLatch(1)
        val disconnected = CompletableFuture<Boolean>()
        try {
            ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { server ->
                thread(isDaemon = true) {
                    try {
                        server.accept().use { socket ->
                            socket.soTimeout = 3000
                            assertThat(AdbMessage.readFrom(socket.getInputStream()).command).isEqualTo(AdbMessage.A_CNXN)
                            connected.countDown()
                            disconnected.complete(socket.getInputStream().read() == -1)
                        }
                    } catch (failure: Throwable) {
                        disconnected.completeExceptionally(failure)
                    }
                }
                service.onStartCommand(Intent(service, DexSessionService::class.java).apply {
                    action = DexSessionService.ACTION_START_SESSION
                    putExtra(DexSessionService.EXTRA_CONNECT_PORT, server.localPort)
                }, 0, 1)
                val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
                while (!connected.await(10, TimeUnit.MILLISECONDS)) {
                    shadowOf(Looper.getMainLooper()).idle()
                    check(System.nanoTime() < deadline) { "Service never connected to the test peer" }
                }
                service.stopDexSession()
                assertThat(disconnected.get(5, TimeUnit.SECONDS)).isTrue()
                shadowOf(Looper.getMainLooper()).idle()
                assertThat(DexSessionService.sessionState.value).isEqualTo(SessionState.Idle)
            }
        } finally {
            controller.destroy()
            service.stopDexSession()
        }
    }

    @Test(timeout = 15000)
    fun destroyAfterStartupFailure_preservesTheErrorForTheHomeScreen() = runBlocking {
        val controller = Robolectric.buildService(DexSessionService::class.java).create()
        val service = controller.get()
        try {
            service.onStartCommand(Intent(service, DexSessionService::class.java).apply {
                action = DexSessionService.ACTION_START_SESSION
                putExtra(DexSessionService.EXTRA_CONNECT_PORT, -1)
            }, 0, 1)
            val error = withTimeout(5000) {
                DexSessionService.sessionState.first { it is SessionState.Error }
            }
            controller.destroy()
            assertThat(DexSessionService.sessionState.value).isEqualTo(error)
        } finally {
            service.stopDexSession()
        }
    }
}
