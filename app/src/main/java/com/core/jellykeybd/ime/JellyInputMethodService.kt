package com.core.jellykeybd.ime

import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Intent
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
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
import com.core.jellykeybd.geometry.PlacementOverrides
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
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CancellationException

class JellyInputMethodService : InputMethodService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var repository: PreferencesRepository
    private var preferences = KeyboardPreferences()
    // Placement changes are owned by this live IME session. DataStore emissions may lag
    // behind successive gestures; never let them overwrite the latest local placement.
    private val placementOverrides = PlacementOverrides()
    private var preferencesLoaded = false
    private val session = InputSession()
    private lateinit var clipboard: ClipboardManager
    private lateinit var clipboardHistory: ClipboardHistory
    private val clipboardListener = ClipboardManager.OnPrimaryClipChangedListener {
        if (shouldCaptureClipboardChange(inputViewActive, clipboardAllowed(info), clipboardPrivacyRestricted(info))) {
            clipboardHistory.capture()
        }
    }
    private var keyboard: KeyboardView? = null
    private var pendingQuickClip: ClipboardContent? = null
    private var preferredLanguage = Board.KOREAN
    private val mode = KeyboardMode()
    private val shift = KeyboardShift()
    private var info: EditorInfo? = null
    private val touchBounds = Rect()
    private val location = IntArray(2)
    private var inputViewActive = false
    private var screenshotJob: Job? = null
    private var screenshotObserverRegistered = false
    private val screenshotObserver = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) { scheduleScreenshotScan() }
    }
    private var suggestionJob: Job? = null
    private var suggestionContext: SuggestionContext? = null
    private var suggestedWords = emptyList<String>()
    private val suggestionRepository by lazy { SuggestionRepository.get(this) }

    override fun onCreate() {
        super.onCreate()
        clipboard = getSystemService(ClipboardManager::class.java)
        clipboardHistory = ClipboardHistory(this, clipboard, scope, { snapshot ->
            if (pendingQuickClip?.let { it !in snapshot.items } == true) pendingQuickClip = null
            keyboard?.updateClipboard(snapshot)
        }) { item ->
            if (item == null) {
                pendingQuickClip = null
                keyboard?.showQuickClip(null)
            } else if (inputViewActive && keyboard != null) {
                keyboard?.showQuickClip(item)
            } else {
                pendingQuickClip = item
            }
        }
        clipboard.addPrimaryClipChangedListener(clipboardListener)
        clipboardHistory.capture()
        repository = PreferencesRepository(this)
        scope.launch {
            suggestionRepository.personalRevision.collect {
                clearSuggestions()
                refreshSuggestions()
            }
        }
        scope.launch {
            repository.values.collect { persisted ->
                val it = persisted.withPlacementOverrides()
                val layoutChanged = preferences.koreanLayout != it.koreanLayout
                val suggestionsChanged = preferences.showSuggestions != it.showSuggestions || preferences.learnSuggestions != it.learnSuggestions
                val screenshotsChanged = preferences.screenshotClipsSince != it.screenshotClipsSince
                preferences = it
                keyboard?.setPreferences(it)
                if (!preferencesLoaded) {
                    preferencesLoaded = true
                    keyboard?.visibility = View.VISIBLE
                }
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
                if (layoutChanged || suggestionsChanged) {
                    session.resetLearningToken()
                    refreshSuggestions()
                }
                if (screenshotsChanged) updateScreenshotObserver()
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
                    session.resetLearningToken()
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
                if (placementOverrides.record(profile, placement, generation)) {
                    preferences = preferences.withPlacementOverrides()
                    val requestedHeight = preferences.heightDp
                    keyboard?.setPreferences(preferences)
                    scope.launch {
                        for (attempt in 0..1) {
                            try {
                                repository.savePlacement(profile, placement, generation)
                                break
                            } catch (_: IOException) {
                                if (attempt == 0) delay(300)
                                if (preferences.resetGeneration != generation ||
                                    preferences.heightDp != requestedHeight ||
                                    preferences.placements[profile] != placement) break
                                if (attempt == 1) Toast.makeText(this@JellyInputMethodService,
                                    "키보드 크기와 위치를 저장하지 못했어요.", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                }
            }
        ).also {
            keyboard = it
            it.setPreferences(preferences)
            // Do not draw a default-sized keyboard before the first persisted size arrives.
            if (!preferencesLoaded) it.visibility = View.INVISIBLE
            updateKeyboard()
        }
    }

    override fun onEvaluateFullscreenMode() = false

    override fun onStartInput(attribute: EditorInfo?, restarting: Boolean) {
        super.onStartInput(attribute, restarting)
        clearSuggestions()
        session.learningEnabled = false
        session.start(attribute)
        info = attribute
        updateScreenshotObserver()
        keyboard?.closePanel()
        shift.cancelDoubleTap()
        if (!restarting) {
            mode.reset(boardFor(attribute), preferredLanguage)
            shift.reset()
        }
        updateKeyboard()
        refreshSuggestions()
    }

    override fun onStartInputView(attribute: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(attribute, restarting)
        inputViewActive = true
        if (clipboardAllowed(attribute)) pendingQuickClip?.let { keyboard?.showQuickClip(it) }
        pendingQuickClip = null
        refreshSuggestions()
        if (clipboardAllowed(attribute)) clipboardHistory.capture(retryImages = true)
        updateScreenshotObserver()
    }

    override fun onWindowShown() {
        super.onWindowShown()
        if (clipboardAllowed(info)) clipboardHistory.capture(retryImages = true)
        updateScreenshotObserver()
    }

    private fun finishInputSession() {
        inputViewActive = false
        session.learningEnabled = false
        updateScreenshotObserver()
        clearSuggestions()
        keyboard?.closePanel()
        keyboard?.stopInput()
        session.finish(currentInputConnection)
        shift.cancelDoubleTap()
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        finishInputSession()
        super.onFinishInputView(finishingInput)
    }

    override fun onFinishInput() {
        finishInputSession()
        info = null
        super.onFinishInput()
    }

    override fun onUpdateSelection(
        oldSelStart: Int, oldSelEnd: Int, newSelStart: Int, newSelEnd: Int,
        candidatesStart: Int, candidatesEnd: Int
    ) {
        super.onUpdateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd, candidatesStart, candidatesEnd)
        session.selection(currentInputConnection, newSelStart, newSelEnd, candidatesEnd, oldSelEnd)
        refreshSuggestions()
    }

    private fun KeyboardPreferences.withPlacementOverrides(): KeyboardPreferences {
        val merged = placementOverrides.reconcile(placements, resetGeneration)
        return copy(placements = merged, heightDp = placementOverrides.heightDp ?: heightDp)
    }

    override fun onComputeInsets(outInsets: Insets) {
        super.onComputeInsets(outInsets)
        val view = keyboard ?: return
        // The transparent space above the preview is not part of the host's IME inset.
        val offset = view.previewInsetOffset
        outInsets.contentTopInsets += offset
        outInsets.visibleTopInsets += offset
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
        stopScreenshotObserver()
        clipboard.removePrimaryClipChangedListener(clipboardListener)
        clipboardHistory.close()
        scope.cancel()
        super.onDestroy()
    }

    private fun canImportScreenshots() = inputViewActive && clipboardAllowed(info) &&
        preferences.screenshotClipsSince > 0L && ScreenshotClips.hasFullAccess(this)

    private fun updateScreenshotObserver() {
        if (!canImportScreenshots()) {
            stopScreenshotObserver()
            return
        }
        if (!screenshotObserverRegistered) {
            try {
                contentResolver.registerContentObserver(ScreenshotClips.collection, true, screenshotObserver)
                screenshotObserverRegistered = true
            } catch (_: SecurityException) { return }
        }
        scheduleScreenshotScan()
    }

    private fun stopScreenshotObserver() {
        screenshotJob?.cancel()
        screenshotJob = null
        if (screenshotObserverRegistered) {
            contentResolver.unregisterContentObserver(screenshotObserver)
            screenshotObserverRegistered = false
        }
    }

    private fun scheduleScreenshotScan() {
        if (!canImportScreenshots()) return
        screenshotJob?.cancel()
        screenshotJob = scope.launch {
            delay(450)
            ScreenshotClips.recent(this@JellyInputMethodService, preferences.screenshotClipsSince)
                .forEach { candidate ->
                    clipboardHistory.importScreenshot(candidate, ::canImportScreenshots)
                }
        }
    }

    private fun handleKey(key: Key) {
        if (key.action != KeyAction.SHIFT) shift.cancelDoubleTap()
        if (key.action == KeyAction.PICKER) {
            getSystemService(InputMethodManager::class.java).showInputMethodPicker()
            return
        }
        val connection = currentInputConnection ?: return
        val korean = mode.board.isKorean
        session.learningEnabled = suggestionsAllowed() && preferences.learnSuggestions
        val boundary = key.action == KeyAction.ENTER || key.action == KeyAction.PUNCTUATION ||
            key.action == KeyAction.SPACE ||
            (key.action == KeyAction.TEXT && key.value.none { it.isLetterOrDigit() || (!korean && it == '\'') })
        // Verify the actual editor token at the boundary, not text already present in an app.
        val typed = session.typedWord
        val learned = if (boundary && session.learningEnabled && !session.hasSelection &&
            isLearnable(typed, korean) && readSuggestionContext(connection, korean)?.prefix == typed) typed else null
        when (key.action) {
            KeyAction.TEXT, KeyAction.HANGUL_JAMO -> {
                if (key.action == KeyAction.HANGUL_JAMO) session.jamo(connection, key.value.single())
                else {
                    val success = session.text(connection, key.value)
                    if (boundary) {
                        if (success) learned?.let { learnWord(it, korean, false) }
                        session.resetLearningToken()
                    }
                }
                if (shift.consumeKey(mode.board, key)) updateKeyboard()
            }
            KeyAction.VOWEL -> session.vowel(connection, key.value.single())
            KeyAction.CONSONANT -> session.consonant(connection, key.value, preferences.tapInterval.toLong())
            KeyAction.DELETE -> session.delete(connection)
            KeyAction.ENTER -> {
                if (session.enter(connection, info)) learned?.let { learnWord(it, korean, false) }
            }
            KeyAction.SPACE -> {
                if (session.space(connection, finishCompositionFirst = mode.board == Board.KOREAN)) {
                    learned?.let { learnWord(it, korean, false) }
                    session.resetLearningToken()
                }
            }
            KeyAction.SHIFT -> {
                shift.tap(
                    SystemClock.uptimeMillis(),
                    ViewConfiguration.getDoubleTapTimeout().toLong().takeIf { mode.board == Board.ENGLISH }
                )
                updateKeyboard()
            }
            KeyAction.LANGUAGE, KeyAction.NUMBER, KeyAction.SYMBOL, KeyAction.RETURN_TO_LETTERS,
            KeyAction.NEXT_SYMBOL_PAGE -> {
                session.resetLearningToken()
                session.finish(connection)
                clearSuggestions()
                mode.select(key.action)
                if (key.action == KeyAction.LANGUAGE) {
                    preferredLanguage = if (mode.alphabet.isKorean) Board.KOREAN else Board.ENGLISH
                }
                shift.reset()
                updateKeyboard()
            }
            KeyAction.PUNCTUATION -> {
                if (session.punctuation(connection, key.value)) learned?.let { learnWord(it, korean, false) }
            }
            KeyAction.SUGGESTION -> {
                val context = suggestionContext
                if (context != null && key.value in suggestedWords && suggestionsAllowed()) {
                    if (session.acceptSuggestion(connection, context, key.value, korean) && session.learningEnabled) {
                        learnWord(key.value, korean, true)
                    }
                }
            }
            KeyAction.PICKER, KeyAction.PANEL_PAGE, KeyAction.SUGGESTION_TOOLS,
            KeyAction.PANEL_STATUS, KeyAction.CLOSE_PANEL, KeyAction.PASTE_CLIP,
            KeyAction.CLIPBOARD_SYSTEM_PASTE, KeyAction.CLIPBOARD_CANCEL_SELECTION,
            KeyAction.CLIPBOARD_SELECT_ALL, KeyAction.CLIPBOARD_DELETE_SELECTION, KeyAction.CLIPBOARD_CANCEL_DELETE,
            KeyAction.CLIPBOARD_CONFIRM_DELETE, KeyAction.CLIPBOARD_PIN_SELECTION -> Unit
        }
        refreshSuggestions()
    }

    private fun learnWord(word: String, korean: Boolean, selected: Boolean) {
        scope.launch(Dispatchers.IO) {
            try {
                suggestionRepository.learn(word, korean, selected)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                // SQLite messages can contain private input. Log the type only.
                android.util.Log.w("JellySuggestions", "Learning failed: ${failure.javaClass.simpleName}")
            }
        }
    }

    private fun refreshSuggestions() {
        suggestionJob?.cancel()
        if (!suggestionsAllowed() || session.hasSelection) {
            session.learningEnabled = false
            clearSuggestions()
            return
        }
        suggestionJob = scope.launch {
            delay(45)
            val korean = mode.board.isKorean
            val personalized = preferences.learnSuggestions
            val connection = currentInputConnection
            val context = connection?.let { readSuggestionContext(it, korean) }
            val words = if (context == null) emptyList() else withContext(Dispatchers.IO) {
                try {
                    suggestionRepository.suggest(context, korean, personalized)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    emptyList()
                }
            }
            if (!suggestionsAllowed() || currentInputConnection !== connection || mode.board.isKorean != korean) return@launch
            suggestionContext = context
            suggestedWords = words
            keyboard?.setSuggestions(words)
        }
    }

    private fun clearSuggestions() {
        suggestionJob?.cancel()
        suggestionJob = null
        suggestionContext = null
        suggestedWords = emptyList()
        keyboard?.setSuggestions(emptyList())
    }

    private fun suggestionsAllowed(): Boolean {
        if (!preferences.showSuggestions || !inputViewActive ||
            (!mode.board.isKorean && mode.board != Board.ENGLISH) || !clipboardAllowed(info)
        ) return false
        val input = info?.inputType ?: return false
        if (input and InputType.TYPE_MASK_CLASS != InputType.TYPE_CLASS_TEXT ||
            input and InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS != 0
        ) return false
        return when (input and InputType.TYPE_MASK_VARIATION) {
            InputType.TYPE_TEXT_VARIATION_URI, InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
            InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS, InputType.TYPE_TEXT_VARIATION_FILTER -> false
            else -> true
        }
    }

    private fun systemPaste() {
        session.resetLearningToken()
        if (!clipboardAllowed(info)) return
        val connection = currentInputConnection ?: return
        session.finish(connection)
        if (connection.performContextMenuAction(android.R.id.paste)) {
            keyboard?.closePanel()
            refreshSuggestions()
        } else {
            Toast.makeText(this, "이 입력칸에서 붙여넣기를 실행할 수 없어요", Toast.LENGTH_SHORT).show()
        }
    }

    private fun pasteClip(item: ClipboardContent): Boolean {
        val editor = info ?: return false
        if (!clipboardAllowed(editor)) return false
        val connection = currentInputConnection ?: return false
        session.learningEnabled = false
        when (item) {
            is ClipboardContent.Text -> {
                session.finish(connection)
                if (!connection.commitText(item.value, 1)) return false
            }
            is ClipboardContent.Image -> {
                val supported = EditorInfoCompat.getContentMimeTypes(editor).any {
                    ClipDescription.compareMimeTypes(item.mimeType, it)
                }
                if (!supported) {
                    Toast.makeText(this, "이 입력칸은 이미지 붙여넣기를 지원하지 않아요", Toast.LENGTH_SHORT).show()
                    return false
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
                    return false
                }
            }
        }
        keyboard?.closePanel()
        refreshSuggestions()
        return true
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

    private fun clipboardAllowed(editor: EditorInfo?): Boolean =
        editor != null && editor.inputType != InputType.TYPE_NULL && !clipboardPrivacyRestricted(editor)

    private fun clipboardPrivacyRestricted(editor: EditorInfo?): Boolean {
        val input = editor?.inputType ?: return false
        if (editor.imeOptions and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING != 0) return true
        val variation = input and InputType.TYPE_MASK_VARIATION
        return when (input and InputType.TYPE_MASK_CLASS) {
            InputType.TYPE_CLASS_TEXT -> variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
                variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
                variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD
            InputType.TYPE_CLASS_NUMBER -> variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD
            else -> false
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
