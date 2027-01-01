package org.sysreplace.keyboard

import android.app.KeyguardManager
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import androidx.compose.ui.graphics.toArgb
import androidx.core.view.WindowCompat
import android.inputmethodservice.InputMethodService
import android.media.AudioManager
import android.os.SystemClock
import android.text.InputType
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import org.sysreplace.common.SRSettings
import java.io.File

enum class Shift { Off, On, Locked }
enum class Panel { Keys, Emoji, Clipboard }

/**
 * The keyboard. It types through the input connection Android gives it; everything it remembers
 * (learned words, pinned clipboard items, recent emoji) stays in the app's private storage.
 */
class KeyboardService : InputMethodService(), LifecycleOwner, SavedStateRegistryOwner {
    private val registry = LifecycleRegistry(this)
    private val saved = SavedStateRegistryController.create(this)
    override val lifecycle: Lifecycle get() = registry
    override val savedStateRegistry get() = saved.savedStateRegistry

    // What the keyboard shows; the Compose UI reads these.
    val page = mutableStateOf(Page.Letters)
    val shift = mutableStateOf(Shift.Off)
    val panel = mutableStateOf(Panel.Keys)
    val toolbar = mutableStateOf(false)
    val suggestions = mutableStateOf(emptyList<String>())
    /** The key next to space: "," normally, "@" in email fields, "/" in web addresses. */
    val commaKey = mutableStateOf(",")
    /** IME action of the Enter key, or null for a plain new line. */
    val enterAction = mutableStateOf<Int?>(null)
    val clips = mutableStateListOf<String>()
    /** Clipboard history is hidden in password fields and on the lock screen (anyone holding the phone could read it). */
    val clipboardAllowed = mutableStateOf(true)
    val pinned = mutableStateListOf<String>()

    lateinit var words: Words
    private var view: View? = null
    private var incognito = false
    private var noSuggest = false
    private var multiLine = false
    private var selStart = 0
    private var selEnd = 0
    private var lastShiftTap = 0L
    private var lastSpace = 0L
    /** A space added after a picked suggestion, removed again if punctuation follows. */
    private var autoSpace = false
    private var forgetSeen = ""
    /** The last autocorrection: what was typed, what it became and the separator after it; backspace undoes it. */
    private var corrected: Triple<String, String, String>? = null
    private val pinsFile by lazy { File(filesDir, "pinned.txt") }
    private val clipListener = ClipboardManager.OnPrimaryClipChangedListener { onClip() }

    /**
     * Never the full-screen typing mode. In landscape (tablets, or phones turned sideways) Android would otherwise
     * cover the app with a big white text box and its own button, like in streaming apps' search.
     */
    override fun onEvaluateFullscreenMode(): Boolean = false

    override fun onCreate() {
        super.onCreate()
        SRSettings.init(this)
        saved.performRestore(null)
        registry.currentState = Lifecycle.State.RESUMED
        words = Words(this)
        words.useLanguages(SRSettings.string("kb_dict", "both"))
        prewarmEmoji() // the emoji panel's font checks, in the background so it opens at once
        forgetSeen = SRSettings.string("kb_forget", "")
        runCatching { pinned.addAll(pinsFile.readText().split('\u0000').filter { it.isNotEmpty() }) }
        (getSystemService(CLIPBOARD_SERVICE) as ClipboardManager).addPrimaryClipChangedListener(clipListener)
    }

    override fun onDestroy() {
        (getSystemService(CLIPBOARD_SERVICE) as ClipboardManager).removePrimaryClipChangedListener(clipListener)
        words.save()
        registry.currentState = Lifecycle.State.DESTROYED
        super.onDestroy()
    }

    override fun onCreateInputView(): View {
        window.window?.decorView?.let {
            it.setViewTreeLifecycleOwner(this)
            it.setViewTreeSavedStateRegistryOwner(this)
        }
        return ComposeView(this).apply { setContent { KeyboardUI(this@KeyboardService) } }.also { view = it }
    }

    override fun onStartInputView(info: EditorInfo, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        SRSettings.string("kb_forget", "").let { if (it != forgetSeen) { forgetSeen = it; words.clear() } }
        words.useLanguages(SRSettings.string("kb_dict", "both"))
        val cls = info.inputType and InputType.TYPE_MASK_CLASS
        val variation = info.inputType and InputType.TYPE_MASK_VARIATION
        val password = (cls == InputType.TYPE_CLASS_TEXT && variation in listOf(InputType.TYPE_TEXT_VARIATION_PASSWORD,
            InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD, InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD)) ||
            (cls == InputType.TYPE_CLASS_NUMBER && variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD)
        val email = variation == InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS || variation == InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS
        val uri = variation == InputType.TYPE_TEXT_VARIATION_URI
        panel.value = Panel.Keys
        toolbar.value = false
        if (!restarting) page.value = when (cls) {
            InputType.TYPE_CLASS_NUMBER, InputType.TYPE_CLASS_DATETIME -> Page.Numbers
            InputType.TYPE_CLASS_PHONE -> Page.Phone
            else -> Page.Letters
        }
        // Nothing learned from passwords, email and web addresses, or fields that ask for no suggestions.
        incognito = password || email || uri || info.inputType and InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS != 0 ||
            info.imeOptions and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING != 0 || !SRSettings.bool("kb_learn", true)
        clipboardAllowed.value = !password && !getSystemService(KeyguardManager::class.java).isKeyguardLocked
        noSuggest = password || email || uri || cls != InputType.TYPE_CLASS_TEXT ||
            info.inputType and InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS != 0 && !SRSettings.bool("kb_always_suggest", false)
        commaKey.value = if (email) "@" else if (uri) "/" else ","
        multiLine = info.inputType and InputType.TYPE_TEXT_FLAG_MULTI_LINE != 0
        val action = info.imeOptions and EditorInfo.IME_MASK_ACTION
        enterAction.value = if (info.imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION != 0 ||
            action == EditorInfo.IME_ACTION_NONE || action == EditorInfo.IME_ACTION_UNSPECIFIED) null else action
        selStart = info.initialSelStart; selEnd = info.initialSelEnd
        autoSpace = false
        if (shift.value == Shift.Locked) shift.value = Shift.Off
        colorNavigationBar()
        refresh()
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        super.onFinishInputView(finishingInput)
        words.save()
    }

    override fun onUpdateSelection(oldSelStart: Int, oldSelEnd: Int, newSelStart: Int, newSelEnd: Int, candStart: Int, candEnd: Int) {
        super.onUpdateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd, candStart, candEnd)
        if (newSelStart != selStart || newSelEnd != selEnd) {
            selStart = newSelStart; selEnd = newSelEnd
            refresh()
        }
    }

    // ------------------------------------------------------------------------------------- typing

    /** Letters are capitalised while Shift is on. */
    fun shown(text: String) = if (page.value == Page.Letters && shift.value != Shift.Off) text.uppercase() else text

    fun onKey(key: Key) {
        when (key.type) {
            KeyType.Char -> type(shown(if (key.text == ",") commaKey.value else key.text))
            KeyType.Space -> space()
            KeyType.Delete -> delete()
            KeyType.Enter -> enter()
            KeyType.Shift -> {
                val now = SystemClock.uptimeMillis()
                shift.value = when {
                    shift.value == Shift.Locked -> Shift.Off
                    now - lastShiftTap < 350 -> Shift.Locked
                    shift.value == Shift.On -> Shift.Off
                    else -> Shift.On
                }
                lastShiftTap = now
            }
            KeyType.Symbols -> page.value = Page.Symbols
            KeyType.Symbols2 -> page.value = Page.Symbols2
            KeyType.Letters -> { page.value = Page.Letters; refresh() }
            KeyType.Gap -> {}
        }
    }

    /** A long-press choice; the smiley on the comma key opens the emoji panel. */
    fun onPopup(text: String) {
        if (text == "☺") { panel.value = Panel.Emoji; return }
        type(shown(text))
    }

    fun type(text: String) {
        val ic = currentInputConnection ?: return
        val separator = text.isNotEmpty() && !text.first().isLetterOrDigit() && text != "'"
        corrected = null
        val fixed = if (separator && text.length == 1 && text[0] in ".,!?;:)") autoCorrect(text) else false
        if (separator) learnCurrent()
        ic.beginBatchEdit()
        if (autoSpace && text.length == 1 && text[0] in ".,!?;:)") {
            ic.deleteSurroundingText(1, 0)
            ic.commitText("$text ", 1)
        } else ic.commitText(text, 1)
        ic.endBatchEdit()
        if (!fixed) corrected = null
        autoSpace = false
        if (shift.value == Shift.On) shift.value = Shift.Off
        refresh()
    }

    fun typeEmoji(e: String) {
        corrected = null
        currentInputConnection?.commitText(e, 1)
        autoSpace = false
        val recent = (listOf(e) + recentEmoji().filter { it != e }).take(32)
        if (!incognito) SRSettings.set("kb_recent_emoji", recent.joinToString(" "))
    }

    fun recentEmoji() = SRSettings.string("kb_recent_emoji", "").split(' ').filter { it.isNotEmpty() }

    private fun space() {
        val ic = currentInputConnection ?: return
        corrected = null
        autoCorrect(" ")
        learnCurrent()
        val now = SystemClock.uptimeMillis()
        val before = ic.getTextBeforeCursor(2, 0)?.toString().orEmpty()
        if (SRSettings.bool("kb_double_space", true) && now - lastSpace < 450 && before.length == 2 &&
            before[1] == ' ' && before[0].isLetterOrDigit()) {
            ic.beginBatchEdit(); ic.deleteSurroundingText(1, 0); ic.commitText(". ", 1); ic.endBatchEdit()
            lastSpace = 0
        } else {
            ic.commitText(" ", 1)
            lastSpace = now
        }
        autoSpace = false
        if (page.value == Page.Symbols || page.value == Page.Symbols2) page.value = Page.Letters
        refresh()
    }

    fun delete() {
        val ic = currentInputConnection ?: return
        // Right after an autocorrection: put back what was typed, and don't correct that word again.
        corrected?.let { (typed, fix, sep) ->
            corrected = null
            val before = ic.getTextBeforeCursor(fix.length + sep.length, 0)?.toString()
            if (selStart == selEnd && before == fix + sep) {
                ic.beginBatchEdit(); ic.deleteSurroundingText(before.length, 0); ic.commitText(typed + sep, 1); ic.endBatchEdit()
                if (!incognito) words.keep(typed)
                autoSpace = false
                return
            }
        }
        if (selEnd > selStart) ic.commitText("", 1) else sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)
        autoSpace = false
    }

    /** Deletes the word before the cursor (and the spaces after it). */
    fun deleteWord() {
        val ic = currentInputConnection ?: return
        if (selEnd > selStart) { ic.commitText("", 1); return }
        val before = ic.getTextBeforeCursor(64, 0)?.toString().orEmpty()
        if (before.isEmpty()) return
        val spaces = before.takeLastWhile { it.isWhitespace() }.length
        val rest = before.dropLast(spaces)
        val word = rest.takeLastWhile { it.isLetterOrDigit() || it == '\'' }.length
        ic.deleteSurroundingText((spaces + word).coerceAtLeast(1), 0)
    }

    private fun enter() {
        val ic = currentInputConnection ?: return
        corrected = null
        learnCurrent()
        val action = enterAction.value
        when {
            action != null -> ic.performEditorAction(action)
            multiLine -> ic.commitText("\n", 1)
            else -> sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER)
        }
        autoSpace = false
    }

    /** Moves the cursor [steps] characters (space bar slide). */
    fun moveCursor(steps: Int) {
        val ic = currentInputConnection ?: return
        corrected = null
        val n = if (steps > 0) minOf(steps, ic.getTextAfterCursor(steps, 0)?.length ?: 0)
        else -minOf(-steps, ic.getTextBeforeCursor(-steps, 0)?.length ?: 0)
        if (n == 0) return
        val p = (if (n > 0) selEnd else selStart) + n
        ic.setSelection(p, p)
        selStart = p; selEnd = p
    }

    fun pick(word: String) {
        val ic = currentInputConnection ?: return
        corrected = null
        val (prev, cur) = context()
        ic.beginBatchEdit()
        ic.deleteSurroundingText(cur.length, 0)
        ic.commitText("$word ", 1)
        ic.endBatchEdit()
        if (!incognito) words.learn(prev, word)
        autoSpace = true
        if (shift.value == Shift.On) shift.value = Shift.Off
        refresh()
    }

    fun forget(word: String) { words.forget(word); refresh() }

    /** The word before the current one, and the part of the current word before the cursor. */
    private fun context(): Pair<String?, String> {
        val before = currentInputConnection?.getTextBeforeCursor(60, 0)?.toString().orEmpty()
        val cur = before.takeLastWhile { it.isLetterOrDigit() || it == '\'' }
        // Only a word separated by spaces leads into this one; punctuation in between breaks the chain.
        val rest = before.dropLast(cur.length).trimEnd()
        val prev = rest.takeLastWhile { it.isLetterOrDigit() || it == '\'' }.ifEmpty { null }
        return prev to cur
    }

    /** 0 off, 1 mild, 2 normal, 3 strong. */
    private fun strength() = when (SRSettings.string("kb_autocorrect", "normal")) { "mild" -> 1; "normal" -> 2; "strong" -> 3; else -> 0 }

    /**
     * Before [sep] (a space or punctuation) goes in: replaces the word just typed when it isn't a word and one close
     * to it is. Not in fields without suggestions (passwords, addresses), nor in the middle of a word.
     */
    private fun autoCorrect(sep: String): Boolean {
        val ic = currentInputConnection ?: return false
        if (noSuggest || selStart != selEnd || page.value != Page.Letters) return false
        val level = strength()
        if (level == 0) return false
        if (ic.getTextAfterCursor(1, 0)?.firstOrNull()?.isLetterOrDigit() == true) return false
        val (prev, cur) = context()
        if (cur.isEmpty()) return false
        val fix = words.correct(prev, cur, level) ?: return false
        ic.beginBatchEdit(); ic.deleteSurroundingText(cur.length, 0); ic.commitText(fix, 1); ic.endBatchEdit()
        corrected = Triple(cur, fix, sep)
        return true
    }

    /**
     * A tap near the edge of [key], towards [other] (the key next to it): types [other] instead when it fits the word
     * being typed far better, so likely keys are in effect bigger. Only while a word is being typed.
     */
    fun nudge(key: Key, other: Key?): Key {
        if (other == null || other.type != KeyType.Char || noSuggest || page.value != Page.Letters || strength() == 0) return key
        val cur = context().second
        if (cur.isEmpty() || cur.any { it.isDigit() }) return key
        val base = Dict.key(cur)
        if (base.isEmpty()) return key
        val here = Dict.key(key.text).ifEmpty { return key }
        val there = Dict.key(other.text).ifEmpty { return key }
        val a = words.likely(base + here)
        val b = words.likely(base + there)
        return if ((a < 0 && b >= 10) || b - a >= 45) other else key
    }

    private fun learnCurrent() {
        if (incognito) return
        val (prev, cur) = context()
        if (cur.isNotEmpty() && cur.any { it.isLetter() }) words.learn(prev, cur)
    }

    /** Suggestions and auto-capitalisation follow the text around the cursor. */
    private fun refresh() {
        val ic = currentInputConnection
        if (ic != null && page.value == Page.Letters && shift.value != Shift.Locked && SRSettings.bool("kb_auto_caps", true)) {
            val info = currentInputEditorInfo
            val caps = info != null && selStart == selEnd && ic.getCursorCapsMode(info.inputType) != 0
            shift.value = if (caps) Shift.On else Shift.Off
        }
        suggestions.value = if (ic == null || noSuggest || !SRSettings.bool("kb_suggest", true) || selEnd > selStart) emptyList()
        else context().let { (prev, cur) -> if (cur.isEmpty() && prev == null) emptyList() else words.suggest(prev, cur) }
    }

    // --------------------------------------------------------------------------- toolbar actions

    fun menu(id: Int) { currentInputConnection?.performContextMenuAction(id) }

    fun undo() {
        val ic = currentInputConnection ?: return
        val t = SystemClock.uptimeMillis()
        ic.sendKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_Z, 0, KeyEvent.META_CTRL_ON))
        ic.sendKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_Z, 0, KeyEvent.META_CTRL_ON))
    }

    fun openSettings() {
        startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    fun pickKeyboard() {
        (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager).showInputMethodPicker()
    }

    fun hide() = requestHideSelf(0)

    // ------------------------------------------------------------------------------------ clipboard

    private fun onClip() {
        if (!SRSettings.bool("kb_clipboard", true)) return
        val cm = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
        // Password managers mark copied passwords as sensitive: never keep those.
        val extras = runCatching { cm.primaryClipDescription?.extras }.getOrNull()
        if (extras?.getBoolean("android.content.extra.IS_SENSITIVE") == true) return
        val text = runCatching { cm.primaryClip?.getItemAt(0)?.coerceToText(this)?.toString() }.getOrNull()
        if (text.isNullOrBlank() || text.length > 5000) return
        clips.remove(text); clips.add(0, text)
        while (clips.size > 30) clips.removeAt(clips.size - 1)
    }

    fun paste(text: String) { currentInputConnection?.commitText(text, 1) }

    fun togglePin(text: String) {
        if (text in pinned) pinned.remove(text) else pinned.add(0, text)
        runCatching { pinsFile.writeText(pinned.joinToString("\u0000")) }
    }

    fun clearClips() { clips.clear() }

    /** The navigation bar under the keyboard gets the keyboard's color. */
    @Suppress("DEPRECATION")
    private fun colorNavigationBar() {
        val w = window.window ?: return
        val dark = when (SRSettings.theme) {
            "light" -> false
            "dark" -> true
            else -> resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        }
        val (scheme, darkKeys) = keyboardScheme(this, keyboardStyle(), dark)
        w.navigationBarColor = scheme.surfaceContainer.toArgb()
        WindowCompat.getInsetsController(w, w.decorView).isAppearanceLightNavigationBars = !darkKeys
    }

    // ------------------------------------------------------------------------------------- feedback

    fun feedback(type: KeyType) {
        val v = view ?: return
        if (SRSettings.bool("kb_vibrate", true)) v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
        if (SRSettings.bool("kb_sound", false)) {
            val fx = when (type) {
                KeyType.Delete -> AudioManager.FX_KEYPRESS_DELETE
                KeyType.Space -> AudioManager.FX_KEYPRESS_SPACEBAR
                KeyType.Enter -> AudioManager.FX_KEYPRESS_RETURN
                else -> AudioManager.FX_KEYPRESS_STANDARD
            }
            (getSystemService(Context.AUDIO_SERVICE) as AudioManager).playSoundEffect(fx, -1f)
        }
    }
}
