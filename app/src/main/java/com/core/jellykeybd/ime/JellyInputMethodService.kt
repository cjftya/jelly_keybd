package com.core.jellykeybd.ime

import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Rect
import android.graphics.drawable.ColorDrawable
import android.inputmethodservice.InputMethodService
import android.os.SystemClock
import android.text.InputType
import android.view.KeyEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.Toast
import androidx.core.view.inputmethod.EditorInfoCompat
import androidx.core.view.inputmethod.InputConnectionCompat
import androidx.core.view.inputmethod.InputContentInfoCompat
import com.core.jellykeybd.data.KeyboardPreferences
import com.core.jellykeybd.data.KoreanLayout
import com.core.jellykeybd.data.PreferencesRepository
import com.core.jellykeybd.keyboard.Board
import com.core.jellykeybd.keyboard.Key
import com.core.jellykeybd.keyboard.KeyAction
import com.core.jellykeybd.keyboard.KeyboardMode
import com.core.jellykeybd.keyboard.KeyboardShift
import com.core.jellykeybd.keyboard.KeyboardView
import com.core.jellykeybd.settings.SettingsActivity
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class JellyInputMethodService : InputMethodService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var repository: PreferencesRepository
    private var preferences = KeyboardPreferences()
    private val session = InputSession()
    private lateinit var clipboard: ClipboardManager
    private lateinit var clipboardHistory: ClipboardHistory
    private val clipboardListener = ClipboardManager.OnPrimaryClipChangedListener {
        if (info == null || clipboardAllowed(info)) clipboardHistory.capture()
    }
    private var keyboard: KeyboardView? = null
    private var preferredLanguage = Board.KOREAN
    private val mode = KeyboardMode()
    private val shift = KeyboardShift()
    private var info: EditorInfo? = null
    private val touchBounds = Rect()
    private val location = IntArray(2)

    override fun onCreate() {
        super.onCreate()
        clipboard = getSystemService(ClipboardManager::class.java)
        clipboardHistory = ClipboardHistory(this, clipboard, scope) { keyboard?.updateClipboard(it) }
        clipboard.addPrimaryClipChangedListener(clipboardListener)
        repository = PreferencesRepository(this)
        scope.launch {
            repository.values.collect {
                val layoutChanged = preferences.koreanLayout != it.koreanLayout
                preferences = it
                keyboard?.setPreferences(it)
                if (layoutChanged) {
                    if (mode.board.isKorean) {
                        keyboard?.stopInput()
                        session.finish(currentInputConnection)
                        shift.reset()
                    }
                    mode.setKoreanBoard(when (it.koreanLayout) {
                        KoreanLayout.CHEONJIIN -> Board.KOREAN
                        KoreanLayout.QWERTY -> Board.KOREAN_QWERTY
                    })
                    updateKeyboard()
                }
            }
        }
    }

    override fun onCreateInputView(): View {
        window?.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        return KeyboardView(
            this,
            ::handleKey,
            { steps ->
                currentInputConnection?.let { connection ->
                    session.finish(connection)
                    val code = if (steps < 0) KeyEvent.KEYCODE_DPAD_LEFT else KeyEvent.KEYCODE_DPAD_RIGHT
                    repeat(kotlin.math.abs(steps)) { sendDownUpKeyEvents(code) }
                }
            },
            { clipboardHistory.capture(retryImages = true) },
            ::pasteClip,
            clipboardHistory::isPinned,
            clipboardHistory::togglePin,
            clipboardHistory::remove,
            ::systemPaste,
            { startActivity(Intent(this, SettingsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) },
            { profile, placement, generation ->
                scope.launch {
                    try {
                        repository.savePlacement(profile, placement, generation)
                    } catch (_: IOException) {
                        // Keep the live placement if durable storage is temporarily unavailable.
                    }
                }
            }
        ).also {
            keyboard = it
            it.setPreferences(preferences)
            updateKeyboard()
        }
    }

    override fun onEvaluateFullscreenMode() = false

    override fun onStartInput(attribute: EditorInfo?, restarting: Boolean) {
        super.onStartInput(attribute, restarting)
        session.start(attribute)
        info = attribute
        keyboard?.closePanel()
        shift.cancelDoubleTap()
        if (!restarting) {
            mode.reset(boardFor(attribute), preferredLanguage)
            shift.reset()
        }
        updateKeyboard()
    }

    override fun onStartInputView(attribute: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(attribute, restarting)
        if (clipboardAllowed(attribute)) clipboardHistory.capture()
    }

    override fun onWindowShown() {
        super.onWindowShown()
        if (clipboardAllowed(info)) clipboardHistory.capture()
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        keyboard?.closePanel()
        keyboard?.stopInput()
        session.finish(currentInputConnection)
        shift.cancelDoubleTap()
        super.onFinishInputView(finishingInput)
    }

    override fun onFinishInput() {
        keyboard?.closePanel()
        keyboard?.stopInput()
        session.finish(currentInputConnection)
        info = null
        super.onFinishInput()
    }

    override fun onUpdateSelection(
        oldSelStart: Int, oldSelEnd: Int, newSelStart: Int, newSelEnd: Int,
        candidatesStart: Int, candidatesEnd: Int
    ) {
        super.onUpdateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd, candidatesStart, candidatesEnd)
        session.selection(currentInputConnection, newSelStart, newSelEnd, candidatesEnd)
    }

    override fun onComputeInsets(outInsets: Insets) {
        super.onComputeInsets(outInsets)
        val view = keyboard ?: return
        if (!view.touchBounds(touchBounds)) return
        view.getLocationInWindow(location)
        touchBounds.offset(location[0], location[1])
        outInsets.touchableInsets = Insets.TOUCHABLE_INSETS_REGION
        outInsets.touchableRegion.set(touchBounds)
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (keyCode == KeyEvent.KEYCODE_BACK && keyboard?.hasOpenPanel == true) {
            event.startTracking()
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        if (keyCode == KeyEvent.KEYCODE_BACK && event.isTracking && keyboard?.hasOpenPanel == true) {
            if (!event.isCanceled && keyboard?.clearClipSelection() != true) keyboard?.closePanel()
            return true
        }
        return super.onKeyUp(keyCode, event)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        keyboard?.configurationChanged()
    }

    override fun onDestroy() {
        clipboard.removePrimaryClipChangedListener(clipboardListener)
        clipboardHistory.close()
        scope.cancel()
        super.onDestroy()
    }

    private fun handleKey(key: Key) {
        if (key.action != KeyAction.SHIFT) shift.cancelDoubleTap()
        if (key.action == KeyAction.PICKER) {
            getSystemService(InputMethodManager::class.java).showInputMethodPicker()
            return
        }
        val connection = currentInputConnection ?: return
        when (key.action) {
            KeyAction.TEXT, KeyAction.HANGUL_JAMO -> {
                if (key.action == KeyAction.HANGUL_JAMO) session.jamo(connection, key.value.single())
                else session.text(connection, key.value)
                if (shift.consumeKey(mode.board, key)) updateKeyboard()
            }
            KeyAction.VOWEL -> session.vowel(connection, key.value.single())
            KeyAction.CONSONANT -> session.consonant(connection, key.value, preferences.tapInterval.toLong())
            KeyAction.DELETE -> session.delete(connection)
            KeyAction.ENTER -> session.enter(connection, info)
            KeyAction.SPACE -> session.space(connection, finishCompositionFirst = mode.board == Board.KOREAN)
            KeyAction.SHIFT -> {
                shift.tap(
                    SystemClock.uptimeMillis(),
                    ViewConfiguration.getDoubleTapTimeout().toLong().takeIf { mode.board == Board.ENGLISH }
                )
                updateKeyboard()
            }
            KeyAction.LANGUAGE, KeyAction.NUMBER, KeyAction.SYMBOL, KeyAction.RETURN_TO_LETTERS,
            KeyAction.NEXT_SYMBOL_PAGE -> {
                session.finish(connection)
                mode.select(key.action)
                if (key.action == KeyAction.LANGUAGE) {
                    preferredLanguage = if (mode.alphabet.isKorean) Board.KOREAN else Board.ENGLISH
                }
                shift.reset()
                updateKeyboard()
            }
            KeyAction.PUNCTUATION -> session.punctuation(connection, key.value)
            KeyAction.PICKER, KeyAction.PANEL_PAGE,
            KeyAction.PANEL_STATUS, KeyAction.CLOSE_PANEL, KeyAction.PASTE_CLIP,
            KeyAction.CLIPBOARD_SYSTEM_PASTE, KeyAction.CLIPBOARD_CANCEL_SELECTION,
            KeyAction.CLIPBOARD_SELECT_ALL, KeyAction.CLIPBOARD_DELETE_SELECTION, KeyAction.CLIPBOARD_CANCEL_DELETE,
            KeyAction.CLIPBOARD_CONFIRM_DELETE, KeyAction.CLIPBOARD_PIN_SELECTION -> Unit
        }
    }

    private fun systemPaste() {
        if (!clipboardAllowed(info)) return
        val connection = currentInputConnection ?: return
        session.finish(connection)
        if (connection.performContextMenuAction(android.R.id.paste)) {
            keyboard?.closePanel()
        } else {
            Toast.makeText(this, "이 입력칸에서 붙여넣기를 실행할 수 없어요", Toast.LENGTH_SHORT).show()
        }
    }

    private fun pasteClip(item: ClipboardContent) {
        val editor = info ?: return
        if (!clipboardAllowed(editor)) return
        val connection = currentInputConnection ?: return
        when (item) {
            is ClipboardContent.Text -> session.text(connection, item.value)
            is ClipboardContent.Image -> {
                val supported = EditorInfoCompat.getContentMimeTypes(editor).any {
                    ClipDescription.compareMimeTypes(item.mimeType, it)
                }
                if (!supported) {
                    Toast.makeText(this, "이 입력칸은 이미지 붙여넣기를 지원하지 않아요", Toast.LENGTH_SHORT).show()
                    return
                }
                session.finish(connection)
                val content = InputContentInfoCompat(
                    clipboardHistory.shareUri(item), ClipDescription("이미지", arrayOf(item.mimeType)), null
                )
                if (!InputConnectionCompat.commitContent(
                        connection, editor, content, InputConnectionCompat.INPUT_CONTENT_GRANT_READ_URI_PERMISSION, null
                    )
                ) {
                    Toast.makeText(this, "이미지를 붙여넣을 수 없어요", Toast.LENGTH_SHORT).show()
                    return
                }
            }
        }
        keyboard?.closePanel()
    }

    private fun updateKeyboard() {
        val current = info
        val label = when {
            current == null || current.imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION != 0 -> "↵"
            current.actionLabel != null -> current.actionLabel.toString()
            else -> when (current.imeOptions and EditorInfo.IME_MASK_ACTION) {
                EditorInfo.IME_ACTION_GO -> "이동"
                EditorInfo.IME_ACTION_SEARCH -> "검색"
                EditorInfo.IME_ACTION_SEND -> "전송"
                EditorInfo.IME_ACTION_NEXT -> "다음"
                EditorInfo.IME_ACTION_PREVIOUS -> "이전"
                EditorInfo.IME_ACTION_DONE -> "완료"
                else -> "↵"
            }
        }
        keyboard?.setBoard(mode, shift.state, label, clipboardAllowed(current))
    }

    private fun clipboardAllowed(editor: EditorInfo?): Boolean {
        val input = editor?.inputType ?: return false
        if (editor.imeOptions and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING != 0) return false
        val variation = input and InputType.TYPE_MASK_VARIATION
        return when (input and InputType.TYPE_MASK_CLASS) {
            InputType.TYPE_CLASS_TEXT -> variation != InputType.TYPE_TEXT_VARIATION_PASSWORD &&
                variation != InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD &&
                variation != InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD
            InputType.TYPE_CLASS_NUMBER -> variation != InputType.TYPE_NUMBER_VARIATION_PASSWORD
            else -> input != InputType.TYPE_NULL
        }
    }

    private fun boardFor(editor: EditorInfo?): Board {
        val input = editor?.inputType ?: 0
        val variation = input and InputType.TYPE_MASK_VARIATION
        return when (input and InputType.TYPE_MASK_CLASS) {
            InputType.TYPE_CLASS_NUMBER, InputType.TYPE_CLASS_DATETIME -> Board.NUMBERS
            InputType.TYPE_CLASS_PHONE -> Board.PHONE
            InputType.TYPE_CLASS_TEXT -> when (variation) {
                InputType.TYPE_TEXT_VARIATION_PASSWORD, InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
                InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD, InputType.TYPE_TEXT_VARIATION_URI,
                InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS, InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS -> Board.ENGLISH
                else -> preferredLanguage
            }
            else -> preferredLanguage
        }
    }
}
