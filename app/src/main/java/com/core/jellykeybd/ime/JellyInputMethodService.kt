package com.core.jellykeybd.ime

import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Rect
import android.graphics.drawable.ColorDrawable
import android.inputmethodservice.InputMethodService
import android.text.InputType
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import com.core.jellykeybd.data.KeyboardPreferences
import com.core.jellykeybd.data.PreferencesRepository
import com.core.jellykeybd.keyboard.Board
import com.core.jellykeybd.keyboard.Key
import com.core.jellykeybd.keyboard.KeyAction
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
    private var keyboard: KeyboardView? = null
    private var preferredLanguage = Board.KOREAN
    private var board = Board.KOREAN
    private var shifted = false
    private var info: EditorInfo? = null
    private val touchBounds = Rect()
    private val location = IntArray(2)

    override fun onCreate() {
        super.onCreate()
        repository = PreferencesRepository(this)
        scope.launch {
            repository.values.collect {
                preferences = it
                keyboard?.setPreferences(it)
            }
        }
    }

    override fun onCreateInputView(): View {
        window?.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        return KeyboardView(
            this,
            ::handleKey,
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
        if (!restarting) {
            board = boardFor(attribute)
            shifted = false
        }
        updateKeyboard()
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        keyboard?.stopInput()
        session.finish(currentInputConnection)
        super.onFinishInputView(finishingInput)
    }

    override fun onFinishInput() {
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

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        keyboard?.configurationChanged()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun handleKey(key: Key) {
        if (key.action == KeyAction.PICKER) {
            getSystemService(InputMethodManager::class.java).showInputMethodPicker()
            return
        }
        val connection = currentInputConnection ?: return
        when (key.action) {
            KeyAction.TEXT -> {
                session.text(connection, key.value)
                if (shifted) {
                    shifted = false
                    updateKeyboard()
                }
            }
            KeyAction.VOWEL -> session.vowel(connection, key.value.single())
            KeyAction.CONSONANT -> session.consonant(connection, key.value, preferences.tapInterval.toLong())
            KeyAction.DELETE -> session.delete(connection)
            KeyAction.ENTER -> session.enter(connection, info)
            KeyAction.SPACE -> session.text(connection, " ")
            KeyAction.SHIFT -> {
                shifted = !shifted
                updateKeyboard()
            }
            KeyAction.LANGUAGE, KeyAction.NUMBER, KeyAction.SYMBOL -> {
                session.finish(connection)
                board = when (key.action) {
                    KeyAction.LANGUAGE -> when (board) {
                        Board.KOREAN -> Board.ENGLISH
                        Board.ENGLISH -> Board.KOREAN
                        else -> preferredLanguage
                    }.also { preferredLanguage = it }
                    KeyAction.NUMBER -> Board.NUMBERS
                    else -> Board.SYMBOLS
                }
                shifted = false
                updateKeyboard()
            }
            KeyAction.PICKER -> Unit
        }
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
        keyboard?.setBoard(board, shifted, label)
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
