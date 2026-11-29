package org.localdex.ui.viewer

import android.content.Context
import android.content.ContextWrapper
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import com.google.common.truth.Truth.assertThat
import io.mockk.mockk
import io.mockk.verify
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class DexInputConnectionTest {
    private val texts = mutableListOf<String>()
    private val keys = mutableListOf<KeyEvent>()
    private var acceptText = true
    private val view = DexSurfaceView(RuntimeEnvironment.getApplication()).apply {
        onText = { text -> if (acceptText) texts.add(text); acceptText }
        onKey = { event -> keys.add(event); true }
    }
    private fun connection() = view.onCreateInputConnection(EditorInfo())

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun commitCursorPosition_doesNotMovePastACombiningCharacterIntoEarlierText() {
        val editor = EditText(RuntimeEnvironment.getApplication()).apply {
            layoutParams = android.view.ViewGroup.LayoutParams(500, 100)
            setText("x")
            setSelection(1)
            measure(
                android.view.View.MeasureSpec.makeMeasureSpec(500, android.view.View.MeasureSpec.EXACTLY),
                android.view.View.MeasureSpec.makeMeasureSpec(100, android.view.View.MeasureSpec.EXACTLY)
            )
            layout(0, 0, 500, 100)
        }
        val targetInput = checkNotNull(editor.onCreateInputConnection(EditorInfo()))
        view.onText = { targetInput.commitText(it, 1) }
        view.onKey = { keys.add(it); editor.dispatchKeyEvent(it) }
        assertThat(connection().commitText("e\u0301", 0)).isTrue()
        assertThat(editor.text.toString()).isEqualTo("xe\u0301")
        assertThat(keys.map { it.keyCode }).containsExactly(KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_LEFT)
        assertThat(editor.selectionStart).isEqualTo(1)
    }

    @Test
    fun rawForwardDelete_deletesTheSelectedDraftRange() {
        val input = connection()
        input.setComposingText("abcd", 1)
        input.setSelection(1, 3)
        input.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_FORWARD_DEL))
        input.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_FORWARD_DEL))
        assertThat(texts).isEmpty()
        assertThat(keys).isEmpty()
        input.finishComposingText()
        assertThat(texts).containsExactly("ad")
        assertThat(keys.map { it.keyCode }).containsExactly(KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_LEFT)
    }

    @Test
    fun rawForwardDelete_removesOneSupplementaryCharacterLocally() {
        val input = connection()
        input.setComposingText("a🙂b", 1)
        input.setSelection(1, 1)
        input.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_FORWARD_DEL))
        input.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_FORWARD_DEL))
        assertThat(texts).isEmpty()
        assertThat(keys).isEmpty()
        input.finishComposingText()
        assertThat(texts).containsExactly("ab")
    }

    @Test
    fun rawForwardDelete_atTheDraftEnd_deletesAfterTheRemoteDraft() {
        val input = connection()
        input.setComposingText("ab", 1)
        input.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_FORWARD_DEL))
        input.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_FORWARD_DEL))
        assertThat(texts).isEmpty()
        assertThat(keys.map { it.keyCode }).containsExactly(KeyEvent.KEYCODE_FORWARD_DEL, KeyEvent.KEYCODE_FORWARD_DEL)
        input.finishComposingText()
        assertThat(texts).containsExactly("ab")
    }

    @Test
    fun rawBackspace_deletesTheSelectedDraftRange() {
        val input = connection()
        input.setComposingText("abcd", 1)
        input.setSelection(1, 3)
        input.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DEL))
        input.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DEL))
        input.finishComposingText()
        assertThat(texts).containsExactly("ad")
        // The remaining draft's caret is between a and d after deleting the selection.
        assertThat(keys.map { it.keyCode }).containsExactly(KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_LEFT)
        assertThat(keys.map { it.action }).containsExactly(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP).inOrder()
    }

    @Test
    fun rawBackspace_atTheDraftStart_deletesBeforeTheRemoteDraft() {
        val input = connection()
        input.setComposingText("ab", 1)
        input.setSelection(0, 0)
        input.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DEL))
        input.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DEL))
        assertThat(texts).isEmpty()
        assertThat(keys.map { it.keyCode }).containsExactly(KeyEvent.KEYCODE_DEL, KeyEvent.KEYCODE_DEL)
        input.finishComposingText()
        assertThat(texts).containsExactly("ab")
    }

    private fun inputManagerFixture(): Pair<DexSurfaceView, InputMethodManager> {
        val manager = mockk<InputMethodManager>(relaxed = true)
        val context = object : ContextWrapper(RuntimeEnvironment.getApplication()) {
            override fun getSystemService(name: String): Any? =
                if (name == Context.INPUT_METHOD_SERVICE) manager else super.getSystemService(name)
        }
        return DexSurfaceView(context).apply { onText = { true } } to manager
    }

    @Test
    fun composingAndCommit_reportCurrentCoordinatesToTheIme() {
        val (surface, manager) = inputManagerFixture()
        val input = surface.onCreateInputConnection(EditorInfo())
        input.setComposingText("abc", 1)
        verify { manager.updateSelection(surface, 3, 3, 0, 3) }
        input.commitText("abc", 1)
        verify { manager.updateSelection(surface, 0, 0, -1, -1) }
    }

    @Test
    fun nestedBatchEdits_reportOnlyTheFinalCoordinates() {
        val (surface, manager) = inputManagerFixture()
        val input = surface.onCreateInputConnection(EditorInfo())
        input.beginBatchEdit()
        input.beginBatchEdit()
        input.setComposingText("a", 1)
        input.setComposingText("abc", 1)
        input.endBatchEdit()
        verify(exactly = 0) { manager.updateSelection(any(), any(), any(), any(), any()) }
        input.endBatchEdit()
        verify(exactly = 1) { manager.updateSelection(surface, 3, 3, 0, 3) }
    }

    @Test
    fun composingUpdates_areSentOnceAtCommit() {
        val input = connection()
        input.setComposingText("h", 1)
        input.setComposingText("he", 1)
        input.setComposingText("hello", 1)
        assertThat(texts).isEmpty()
        assertThat(input.commitText("hello", 1)).isTrue()
        input.finishComposingText()
        assertThat(texts).containsExactly("hello")
    }

    @Test
    fun finishAndClose_flushPendingCompositionOnlyOnce() {
        val input = connection()
        input.setComposingText("你好", 1)
        input.finishComposingText()
        input.closeConnection()
        assertThat(texts).containsExactly("你好")
    }

    @Test
    fun deletionAndEditorAction_forwardBalancedDesktopKeys() {
        val input = connection()
        input.deleteSurroundingText(1, 1)
        input.performEditorAction(EditorInfo.IME_ACTION_DONE)
        assertThat(keys.map { it.keyCode }).containsExactly(
            KeyEvent.KEYCODE_DEL, KeyEvent.KEYCODE_DEL,
            KeyEvent.KEYCODE_FORWARD_DEL, KeyEvent.KEYCODE_FORWARD_DEL,
            KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_ENTER
        ).inOrder()
        assertThat(keys.map { it.action }).containsExactly(0, 1, 0, 1, 0, 1).inOrder()
    }

    @Test
    fun rawBackspace_editsAnUncommittedSupplementaryCharacterLocally() {
        val input = connection()
        input.setComposingText("hi🙂", 1)
        input.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DEL))
        input.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DEL))
        input.finishComposingText()
        assertThat(texts).containsExactly("hi")
        assertThat(keys).isEmpty()
    }

    @Test
    fun rejectedCommit_preservesCompositionForRetry() {
        val input = connection()
        input.setComposingText("draft", 1)
        acceptText = false
        assertThat(input.commitText("final", 1)).isFalse()
        assertThat(input.getTextBeforeCursor(20, 0).toString()).isEqualTo("draft")
        acceptText = true
        assertThat(input.commitText("final", 1)).isTrue()
        assertThat(texts).containsExactly("final")
    }

    @Test
    fun replacingTheConnection_rejectsLateInputFromTheClosedConnection() {
        val old = connection()
        old.setComposingText("first", 1)
        val next = connection()
        assertThat(old.commitText("late", 1)).isFalse()
        assertThat(next.commitText("next", 1)).isTrue()
        assertThat(texts).containsExactly("first", "next").inOrder()
    }

    @Test
    fun commitCursorPosition_movesWithinTheInsertedText() {
        connection().commitText("ab", 0)
        assertThat(texts).containsExactly("ab")
        assertThat(keys.map { it.keyCode }).containsExactly(21, 21, 21, 21)
        assertThat(keys.map { it.action }).containsExactly(0, 1, 0, 1).inOrder()
    }

    @Test
    fun codePointDeletion_andNegativeLengthsRespectTheContract() {
        val input = connection()
        assertThat(input.deleteSurroundingTextInCodePoints(1, 0)).isTrue()
        assertThat(input.deleteSurroundingText(-1, 0)).isFalse()
        assertThat(keys.map { it.keyCode }).containsExactly(KeyEvent.KEYCODE_DEL, KeyEvent.KEYCODE_DEL)
    }

    @Test
    fun multipleCharacterEvents_forwardTheirText() {
        connection().sendKeyEvent(KeyEvent(0L, "é", KeyCharacterMap.VIRTUAL_KEYBOARD, 0))
        assertThat(texts).containsExactly("é")
    }
}
