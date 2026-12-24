package dev.ddgrcf.sidekick.ui

import dev.ddgrcf.sidekick.R
import dev.ddgrcf.sidekick.i18n.tr
import android.content.ClipboardManager
import android.content.Context
import android.text.InputType
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView

// Only complete chords go over the wire. No modifier key is held between messages.
internal class RemoteKeys(private val send: (String) -> Unit) {
    var mask by mutableIntStateOf(0)
        private set
    var locked by mutableIntStateOf(0)
        private set
    var composing by mutableStateOf("")
        private set
    var enabled = true
    fun modifier(bit: Int, lock: Boolean = false) {
        locked = if (lock) locked xor bit else locked and bit.inv()
        mask = if (lock) (mask and bit.inv()) or (locked and bit) else mask xor bit
    }

    fun tap(symbol: Int, extra: Int = 0) {
        if (!enabled) return
        send("k ${mask or extra} $symbol")
        mask = locked
    }

    fun compose(value: String) { composing = value }
    fun finish() { if (composing.isNotEmpty()) commit(composing) }

    fun commit(value: String) {
        composing = ""
        if (!enabled || value.isEmpty()) return
        val text = value.replace("\r\n", "\n").filter { !it.isISOControl() || it in "\n\r\t" }
        if (text.isEmpty()) return
        var start = 0
        if (mask != 0 && text.first().code in 32..126) {
            tap(text.first().lowercaseChar().code)
            start++
        }
        // 64 Unicode scalars fit the receiver's 256 byte UTF-8 bound.
        while (start < text.length) {
            var end = start
            repeat(64) { if (end < text.length) end += Character.charCount(text.codePointAt(end)) }
            send("t " + text.substring(start, end))
            start = end
        }
    }

    fun hardware(event: KeyEvent): Boolean {
        if (event.keyCode == KeyEvent.KEYCODE_BACK) return false
        if (event.action != KeyEvent.ACTION_DOWN || KeyEvent.isModifierKey(event.keyCode)) return true
        var mods = (if (event.isCtrlPressed) 1 else 0) or (if (event.isAltPressed) 2 else 0) or
            (if (event.isShiftPressed) 4 else 0) or (if (event.isMetaPressed) 8 else 0)
        val symbol = when (val key = event.keyCode) {
            KeyEvent.KEYCODE_DEL -> 0xff08
            KeyEvent.KEYCODE_TAB -> 0xff09
            KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> 0xff0d
            KeyEvent.KEYCODE_ESCAPE -> 0xff1b
            KeyEvent.KEYCODE_MOVE_HOME -> 0xff50
            KeyEvent.KEYCODE_DPAD_LEFT -> 0xff51
            KeyEvent.KEYCODE_DPAD_UP -> 0xff52
            KeyEvent.KEYCODE_DPAD_RIGHT -> 0xff53
            KeyEvent.KEYCODE_DPAD_DOWN -> 0xff54
            KeyEvent.KEYCODE_PAGE_UP -> 0xff55
            KeyEvent.KEYCODE_PAGE_DOWN -> 0xff56
            KeyEvent.KEYCODE_MOVE_END -> 0xff57
            KeyEvent.KEYCODE_INSERT -> 0xff63
            KeyEvent.KEYCODE_FORWARD_DEL -> 0xffff
            in KeyEvent.KEYCODE_F1..KeyEvent.KEYCODE_F12 -> 0xffbe + key - KeyEvent.KEYCODE_F1
            else -> {
                val ch = event.getUnicodeChar(0)
                if (ch !in 32..126) return false
                if (event.isCapsLockOn && ch in 97..122) mods = mods xor 4
                ch
            }
        }
        tap(symbol, mods)
        return true
    }
}

internal class DesktopEditor(context: Context, val keys: RemoteKeys) : View(context) {
    init {
        isFocusableInTouchMode = true
        importantForAutofill = IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
    }
    override fun onCheckIsTextEditor() = true
    override fun dispatchKeyEvent(event: KeyEvent) = keys.hardware(event) || super.dispatchKeyEvent(event)

    override fun onCreateInputConnection(outAttrs: EditorInfo): BaseInputConnection {
        outAttrs.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        outAttrs.imeOptions = EditorInfo.IME_FLAG_NO_EXTRACT_UI or EditorInfo.IME_FLAG_NO_FULLSCREEN or
            EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING or EditorInfo.IME_ACTION_NONE
        outAttrs.initialSelStart = 0
        outAttrs.initialSelEnd = 0
        return object : BaseInputConnection(this, true) {
            override fun setComposingText(text: CharSequence?, newCursorPosition: Int): Boolean {
                keys.compose(text?.toString().orEmpty())
                return true
            }
            override fun finishComposingText(): Boolean { keys.finish(); return true }
            override fun commitText(text: CharSequence?, newCursorPosition: Int): Boolean {
                keys.commit(text?.toString().orEmpty())
                return true
            }
            override fun sendKeyEvent(event: KeyEvent) = keys.hardware(event)
            override fun performEditorAction(actionCode: Int): Boolean { keys.finish(); keys.tap(0xff0d); return true }
            override fun deleteSurroundingText(beforeLength: Int, afterLength: Int): Boolean {
                if (keys.composing.isNotEmpty()) {
                    keys.compose(keys.composing.dropLast(beforeLength.coerceIn(0, keys.composing.length)))
                } else {
                    repeat(beforeLength.coerceIn(0, 32)) { keys.tap(0xff08) }
                    repeat(afterLength.coerceIn(0, 32)) { keys.tap(0xffff) }
                }
                return true
            }
            override fun deleteSurroundingTextInCodePoints(beforeLength: Int, afterLength: Int) =
                deleteSurroundingText(beforeLength, afterLength)
        }
    }
}

@Composable
internal fun DesktopKeyboard(receiver: DesktopReceiver, clipboard: Boolean, close: () -> Unit) {
    val context = LocalContext.current
    val keys = remember(receiver) { RemoteKeys(receiver::sendPointer) }
    val ime = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    var previouslyShown by remember { mutableStateOf(false) }
    LaunchedEffect(ime) {
        if (ime) previouslyShown = true else if (previouslyShown) close()
    }
    Box(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface)) {
        AndroidView(
            modifier = Modifier.size(1.dp),
            factory = { ctx ->
                DesktopEditor(ctx, keys).apply {
                    post {
                        if (isAttachedToWindow && requestFocus()) {
                            context.getSystemService(InputMethodManager::class.java)?.showSoftInput(this, 0)
                        }
                    }
                }
            },
            onRelease = { view ->
                keys.enabled = false
                if (view.hasFocus()) {
                    context.getSystemService(InputMethodManager::class.java)?.hideSoftInputFromWindow(view.windowToken, 0)
                    view.clearFocus()
                }
            },
        )
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).height(44.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            @Composable fun key(label: String, symbol: Int, bit: Int = 0) {
                val active = keys.mask and bit != 0
                val modifier = if (bit == 0) Modifier.clickable { keys.tap(symbol) } else Modifier.combinedClickable(
                    onClick = { keys.modifier(bit) },
                    onDoubleClick = { keys.modifier(bit, true) },
                    onLongClick = { keys.modifier(bit, true) },
                )
                Box(
                    modifier.fillMaxHeight().widthIn(min = 42.dp)
                        .background(if (active) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                        .padding(horizontal = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(if (keys.locked and bit != 0) "$label •" else label,
                        color = if (active) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                        style = MaterialTheme.typography.labelLarge)
                }
            }
            key("Esc", 0xff1b)
            key("Ctrl", 0, 1)
            key("Alt", 0, 2)
            key("Shift", 0, 4)
            key("Tab", 0xff09)
            key("←", 0xff51)
            key("↓", 0xff54)
            key("↑", 0xff52)
            key("→", 0xff53)
            if (clipboard) {
                Text(tr(R.string.docklet_paste_to_computer), Modifier.clickable {
                    val text = context.getSystemService(ClipboardManager::class.java)?.primaryClip
                        ?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text?.toString().orEmpty()
                    if (text.isNotEmpty() && text.toByteArray().size <= 4096 && '\u0000' !in text) {
                        receiver.sendPointer("p $text")
                    } else Toast.makeText(context, tr(R.string.docklet_copy_text_up_to_4_kb), Toast.LENGTH_SHORT).show()
                }.padding(10.dp), style = MaterialTheme.typography.labelLarge)
            }
            key("Home", 0xff50)
            key("End", 0xff57)
            key("PgUp", 0xff55)
            key("PgDn", 0xff56)
            key("Del", 0xffff)
            key("Ins", 0xff63)
            key("Super", 0, 8)
            repeat(12) { key("F${it + 1}", 0xffbe + it) }
        }
    }
}
