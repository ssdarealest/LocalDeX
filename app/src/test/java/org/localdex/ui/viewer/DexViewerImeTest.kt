package org.localdex.ui.viewer

import android.view.SurfaceView
import android.view.inputmethod.EditorInfo
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import io.mockk.every
import io.mockk.mockk
import org.localdex.core.scrcpy.input.InputEngine
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class DexViewerImeTest {
    @Test
    fun forwardedBack_commitsTheDraftBeforeDesktopFocusCanChange() {
        val controller = Robolectric.buildActivity(DexViewerActivity::class.java).create().start().resume()
        try {
            val activity = controller.get()
            val events = mutableListOf<String>()
            val engine = mockk<InputEngine>(relaxed = true)
            every { engine.sendText(any()) } answers { events.add("text:${firstArg<String>()}"); true }
            every { engine.sendBackGesture() } answers { events.add("back") }
            DexViewerActivity::class.java.getDeclaredField("inputEngine").apply { isAccessible = true }.set(activity, engine)
            val surface = DexViewerActivity::class.java.getDeclaredField("surfaceView").apply { isAccessible = true }.get(activity) as SurfaceView
            val input = checkNotNull(surface.onCreateInputConnection(EditorInfo()))
            input.setComposingText("pending", 1)
            activity.onBackPressedDispatcher.onBackPressed()
            assertThat(events).containsExactly("text:pending", "back").inOrder()
            assertThat(input.commitText("late", 1)).isFalse()
        } finally {
            controller.pause().stop().destroy()
        }
    }
    @Test
    fun viewerSurface_exposesAnInputConnectionToSoftwareKeyboards() {
        val controller = Robolectric.buildActivity(DexViewerActivity::class.java).create()
        try {
            val field = DexViewerActivity::class.java.getDeclaredField("surfaceView").apply { isAccessible = true }
            val surface = field.get(controller.get()) as SurfaceView
            assertThat(surface.onCheckIsTextEditor()).isTrue()
            assertThat(surface.onCreateInputConnection(EditorInfo())).isNotNull()
        } finally {
            controller.destroy()
        }
    }
}
