package org.localdex.ui.viewer

import android.content.Context
import android.icu.text.BreakIterator
import android.text.Editable
import android.text.InputType
import android.text.Selection
import android.text.SpannableStringBuilder
import android.view.KeyEvent
import android.view.SurfaceView
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager
import java.util.Locale

/** A video surface that also acts as the local editor endpoint for an Android IME. */
class DexSurfaceView(context: Context) : SurfaceView(context) {
    var onText: (String) -> Boolean = { false }
    var onKey: (KeyEvent) -> Boolean = { false }
    private var inputConnection: DexInputConnection? = null

    override fun onCheckIsTextEditor() = true

    override fun onCreateInputConnection(outAttrs: EditorInfo): InputConnection {
        inputConnection?.closeConnection()
        outAttrs.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
        outAttrs.imeOptions = EditorInfo.IME_ACTION_NONE or EditorInfo.IME_FLAG_NO_FULLSCREEN or
            EditorInfo.IME_FLAG_NO_EXTRACT_UI or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
        outAttrs.initialSelStart = 0
        outAttrs.initialSelEnd = 0
        return DexInputConnection(this, { onText(it) }, { onKey(it) }).also { inputConnection = it }
    }

    /** Commit a pending word before a mouse/touch action changes the remote caret. */
    fun finishAndRestartInput() {
        val connection = inputConnection ?: return
        connection.closeConnection()
        inputConnection = null
        (context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager)?.restartInput(this)
    }
}

private class DexInputConnection(
    private val view: DexSurfaceView,
    private val sendText: (String) -> Boolean,
    private val sendKey: (KeyEvent) -> Boolean
) : BaseInputConnection(view, true) {
    private val buffer = SpannableStringBuilder().apply { Selection.setSelection(this, 0) }
    private val consumedKeyUps = mutableSetOf<Int>()
    private var active = true
    private var batchDepth = 0
    private var selectionChanged = false

    override fun beginBatchEdit(): Boolean {
        if (!active) return false
        batchDepth++
        return true
    }

    override fun endBatchEdit(): Boolean {
        if (batchDepth == 0) return false
        batchDepth--
        if (batchDepth == 0 && selectionChanged) {
            selectionChanged = false
            (view.context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager)?.updateSelection(
                view, Selection.getSelectionStart(buffer), Selection.getSelectionEnd(buffer),
                getComposingSpanStart(buffer), getComposingSpanEnd(buffer)
            )
        }
        return batchDepth > 0
    }

    private inline fun edit(operation: () -> Boolean): Boolean {
        if (!active) return false
        beginBatchEdit()
        return try {
            operation()
        } finally {
            selectionChanged = true
            endBatchEdit()
        }
    }

    override fun getEditable(): Editable = buffer

    override fun setComposingText(text: CharSequence, newCursorPosition: Int): Boolean =
        edit { super.setComposingText(text, newCursorPosition) }

    override fun setComposingRegion(start: Int, end: Int): Boolean =
        edit { super.setComposingRegion(start, end) }

    override fun setSelection(start: Int, end: Int): Boolean = edit { super.setSelection(start, end) }

    override fun commitText(text: CharSequence, newCursorPosition: Int): Boolean = edit {
        val previous = buffer.toString()
        val start = Selection.getSelectionStart(buffer)
        val end = Selection.getSelectionEnd(buffer)
        val composingStart = getComposingSpanStart(buffer)
        val composingEnd = getComposingSpanEnd(buffer)
        if (!super.commitText(text, newCursorPosition)) return@edit false
        if (flushText()) return@edit true
        buffer.replace(0, buffer.length, previous)
        buffer.clearSpans()
        if (composingStart >= 0 && composingEnd >= composingStart) super.setComposingRegion(composingStart, composingEnd)
        Selection.setSelection(buffer, start.coerceAtLeast(0), end.coerceAtLeast(0))
        false
    }

    override fun finishComposingText(): Boolean {
        if (!active) return true
        return edit { flushText() && super.finishComposingText() }
    }

    private fun flushText(): Boolean {
        val text = buffer.toString()
        val cursor = Selection.getSelectionEnd(buffer).coerceIn(0, text.length)
        if (text.isNotEmpty() && !sendText(text)) return false
        // Android editors move across grapheme clusters, including combining marks and emoji.
        val boundaries = BreakIterator.getCharacterInstance(Locale.ROOT).apply { setText(text) }
        var moves = 0
        var boundary = boundaries.following(cursor)
        while (boundary != BreakIterator.DONE) {
            moves++
            boundary = boundaries.next()
        }
        buffer.clear()
        buffer.clearSpans()
        Selection.setSelection(buffer, 0)
        repeat(moves) { press(KeyEvent.KEYCODE_DPAD_LEFT) }
        return true
    }

    override fun deleteSurroundingText(beforeLength: Int, afterLength: Int): Boolean =
        delete(beforeLength, afterLength, codePoints = false)

    override fun deleteSurroundingTextInCodePoints(beforeLength: Int, afterLength: Int): Boolean =
        delete(beforeLength, afterLength, codePoints = true)

    private fun delete(before: Int, after: Int, codePoints: Boolean): Boolean {
        if (!active || before < 0 || after < 0 || before > 4096 || after > 4096) return false
        var start = minOf(Selection.getSelectionStart(buffer), Selection.getSelectionEnd(buffer)).coerceAtLeast(0)
        var end = maxOf(Selection.getSelectionStart(buffer), Selection.getSelectionEnd(buffer)).coerceAtLeast(0)
        val composingStart = getComposingSpanStart(buffer)
        val composingEnd = getComposingSpanEnd(buffer)
        if (composingStart >= 0) start = minOf(start, composingStart)
        if (composingEnd >= 0) end = maxOf(end, composingEnd)
        val localBefore = if (codePoints) Character.codePointCount(buffer, 0, start) else start
        val localAfter = if (codePoints) Character.codePointCount(buffer, end, buffer.length) else buffer.length - end
        val deleted = edit {
            if (codePoints) super.deleteSurroundingTextInCodePoints(before, after)
            else super.deleteSurroundingText(before, after)
        }
        if (!deleted) return false
        repeat((before - localBefore).coerceAtLeast(0)) { press(KeyEvent.KEYCODE_DEL) }
        repeat((after - localAfter).coerceAtLeast(0)) { press(KeyEvent.KEYCODE_FORWARD_DEL) }
        return true
    }

    @Suppress("DEPRECATION") // Older IMEs can still emit ACTION_MULTIPLE text events.
    override fun sendKeyEvent(event: KeyEvent): Boolean {
        if (!active) return false
        if (event.action == KeyEvent.ACTION_MULTIPLE && event.characters != null) return commitText(event.characters, 1)
        if (event.action == KeyEvent.ACTION_UP && consumedKeyUps.remove(event.keyCode)) return true
        if (event.action == KeyEvent.ACTION_DOWN && buffer.isNotEmpty() &&
            (event.keyCode == KeyEvent.KEYCODE_DEL || event.keyCode == KeyEvent.KEYCODE_FORWARD_DEL)) {
            val start = minOf(Selection.getSelectionStart(buffer), Selection.getSelectionEnd(buffer)).coerceAtLeast(0)
            val end = maxOf(Selection.getSelectionStart(buffer), Selection.getSelectionEnd(buffer)).coerceAtLeast(0)
            val backwards = event.keyCode == KeyEvent.KEYCODE_DEL
            if (start == end && (if (backwards) start == 0 else end == buffer.length)) return sendKey(event)
            edit {
                val deleteStart = if (start == end && backwards) Character.offsetByCodePoints(buffer, start, -1) else start
                val deleteEnd = if (start == end && !backwards) Character.offsetByCodePoints(buffer, end, 1) else end
                buffer.delete(deleteStart, deleteEnd)
                Selection.setSelection(buffer, deleteStart)
                true
            }
            consumedKeyUps.add(event.keyCode)
            return true
        }
        if (event.action == KeyEvent.ACTION_DOWN) {
            consumedKeyUps.remove(event.keyCode)
            if (!finishComposingText()) return false
        }
        return sendKey(event)
    }

    override fun performEditorAction(actionCode: Int): Boolean {
        if (!active || !finishComposingText()) return false
        val key = if (actionCode == EditorInfo.IME_ACTION_NEXT || actionCode == EditorInfo.IME_ACTION_PREVIOUS)
            KeyEvent.KEYCODE_TAB else KeyEvent.KEYCODE_ENTER
        return press(key, if (actionCode == EditorInfo.IME_ACTION_PREVIOUS) KeyEvent.META_SHIFT_ON else 0)
    }

    private fun press(keyCode: Int, meta: Int = 0): Boolean {
        val down = sendKey(KeyEvent(0L, 0L, KeyEvent.ACTION_DOWN, keyCode, 0, meta))
        val up = sendKey(KeyEvent(0L, 0L, KeyEvent.ACTION_UP, keyCode, 0, meta))
        return down && up
    }

    override fun closeConnection() {
        if (!active) return
        finishComposingText()
        active = false
        super.closeConnection()
    }
}
