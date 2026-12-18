package com.core.jellykeybd.keyboard

import android.animation.ValueAnimator
import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Build
import android.os.SystemClock
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.VelocityTracker
import android.widget.OverScroller
import android.view.WindowInsets
import androidx.core.graphics.ColorUtils
import androidx.core.view.ViewCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import androidx.customview.widget.ExploreByTouchHelper
import com.core.jellykeybd.data.KeyboardPreferences
import com.core.jellykeybd.data.KeyboardTheme
import com.core.jellykeybd.geometry.Grip
import com.core.jellykeybd.geometry.HeightPreview
import com.core.jellykeybd.geometry.KeyboardGeometry
import com.core.jellykeybd.geometry.Placement
import com.core.jellykeybd.geometry.SavedPlacement
import com.core.jellykeybd.geometry.displayProfile
import com.core.jellykeybd.ime.ClipboardContent
import com.core.jellykeybd.ime.ClipboardReadState
import com.core.jellykeybd.ime.ClipboardSnapshot
import kotlin.math.roundToInt

internal class KeyboardView(
    context: Context,
    private val onKey: (Key) -> Unit,
    private val moveCursor: (Int) -> Unit,
    private val readClipboard: () -> ClipboardSnapshot,
    private val onPasteClip: (ClipboardContent) -> Boolean,
    private val isPinned: (ClipboardContent) -> Boolean,
    private val onPinClip: (Set<ClipboardContent>) -> Unit,
    private val onDeleteClips: (Set<ClipboardContent>) -> Unit,
    private val onSystemPaste: () -> Unit,
    private val onSettings: () -> Unit,
    private val onPlacement: (String, SavedPlacement?, Int) -> Unit
) : View(context) {
    private data class Target(
        val bounds: RectF,
        val key: Key,
        val clip: ClipboardContent? = null,
        val preview: StaticLayout? = null,
        val emojiDrawBounds: RectF? = null,
        val clipDrawBounds: RectF? = null
    )

    private data class Colors(
        val panel: Int,
        val key: Int,
        val utility: Int,
        val text: Int,
        val secondaryText: Int,
        val grip: Int,
        val accent: Int,
        val active: Int,
        val dialog: Int,
        val destructive: Int
    )

    private enum class ToolbarIcon { EMOJI, CLIPBOARD, RESET, SETTINGS }

    private var preferences = KeyboardPreferences()
    private var geometry: KeyboardGeometry? = null
    private var placement: Placement? = null
    private var localPlacement: SavedPlacement? = null
    private var profile = ""
    private var navigationBottom = 0
    private var safeLeft = 0
    private var safeRight = 0
    private var systemBottom = 0
    private var systemLeft = 0
    private var systemRight = 0
    private var viewportWidth = 0
    private var viewportHeight = 0
    private var viewportDensity = 0f
    private val panel = Rect()
    private val toolbar = RectF()
    private var suggestions = emptyList<String>()
    private var showSuggestionTools = false
    private var quickClip: ClipboardContent? = null
    private val quickPaste = RectF()
    private val quickBubble = RectF()
    private val quickInk = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        strokeCap = Paint.Cap.ROUND
    }
    private var quickPreview = ""
    private val quickClose = RectF()
    private var pressedQuickClip: ClipboardContent? = null
    private val showingQuickClip get() = activePanel == null && clipboardAvailable && quickClip != null
    private var pressedSuggestion: Key? = null
    private val showingSuggestions: Boolean
        get() = activePanel == null && suggestions.isNotEmpty() && !showSuggestionTools && !showingQuickClip
    private val reset = RectF()
    private val settings = RectF()
    private val emoji = RectF()
    private val clipboard = RectF()
    private val scratch = RectF()
    private val paint = TextPaint(Paint.ANTI_ALIAS_FLAG)
    private val imagePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val glyph = Path()
    private val glyphPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        strokeWidth = 1.8f
    }
    private val imageMask = Path()
    private val imageSource = Rect()
    private var backdrop = emptyList<Target>()
    private val targets = mutableListOf<Target>()
    private val releasedKeys = mutableMapOf<RectF, Long>()
    private var board = Board.KOREAN
    private var symbolPage = 0
    private var shift = ShiftState.OFF
    private var rows = keyboardRows(KeyboardMode(), ShiftState.OFF, "↵")
    private var activePanel: KeyboardPanel? = null
    private val emojiGrid = RectF()
    private val emojiScroller = OverScroller(context)
    private var emojiScroll = 0f
    private var emojiMaxScroll = 0f
    private var emojiRowHeight = 1f
    private val recentStore by lazy { context.getSharedPreferences("emoji_recent", Context.MODE_PRIVATE) }
    private var recentSnapshot = emptyList<String>()
    private var cachedColumns = 0
    private var emojiCells = emptyList<List<Target>>()
    private var tabCount = 0
    private var panelFadeStart = 0L
    private var gridRows = emptyList<EmojiGridRow>()
    private var emojiColumns = 8
    private var emojiVelocity: VelocityTracker? = null
    private var emojiPointer = MotionEvent.INVALID_POINTER_ID
    private var emojiDownY = 0f
    private var emojiDownX = 0f
    private var emojiLastY = 0f
    private var emojiDragging = false
    private var emojiTap: Key? = null
    private var clipboardSnapshot = ClipboardSnapshot()
    private val clips get() = clipboardSnapshot.items
    private val selectedClips = mutableSetOf<ClipboardContent>()
    private var selectingClips = false
    private var confirmingClipDeletion = false
    private val allClipsSelected get() = clips.isNotEmpty() && selectedClips.size == clips.size
    private val clipGrid = RectF()
    private val clipScroller = OverScroller(context)
    private var clipScroll = 0f
    private var clipMaxScroll = 0f
    private var clipColumns = 3
    private var clipRowHeight = 1f
    private var clipFixedTargets = 0
    private var clipCells = emptyList<Target>()
    private var clipVelocity: VelocityTracker? = null
    private var clipPointer = MotionEvent.INVALID_POINTER_ID
    private var clipDownX = 0f
    private var clipDownY = 0f
    private var clipLastY = 0f
    private var clipDragging = false
    private var clipTap: ClipboardContent? = null
    private var clipboardAvailable = false
    private var pressed = -1
    private val gestures = android.util.SparseArray<TypingGesture>()
    private var repeats = 0
    private val typingTouches = TypingTouches<Target>()
    private var typingLongPressPointer = MotionEvent.INVALID_POINTER_ID
    private var typingLongPressConsumed = false
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop.toFloat()
    private var toolPressed = 0
    private var grip: Grip? = null
    private var dragStart: Placement? = null
    private var heightPreview: HeightPreview? = null
    private var previewDirty = false
    val previewInsetOffset: Int get() = heightPreview?.insetOffset(height) ?: 0
    private var downX = 0f
    private var downY = 0f
    private var pointer = MotionEvent.INVALID_POINTER_ID
    private var consumedPress = false

    private val clipboardPress = ClipboardPress<ClipboardContent>(
        select = { item ->
            pressed = -1
            toggleClipSelection(item)
            haptic()
        },
        tap = ::tapClip
    )

    private val longPress = object : Runnable {
        override fun run() {
            val typingTarget = typingTouches.heldTarget(typingLongPressPointer)
            val target = typingTarget ?: targets.getOrNull(pressed) ?: return
            val key = target.key
            val alternate = key.alternate
            if (target.clip != null) {
                clipboardPress.hold()
            } else if (alternate != null) {
                if (typingTarget != null) typingLongPressConsumed = true else consumedPress = true
                onKey(Key(alternate))
            } else if (key.action == KeyAction.DELETE) {
                if (typingTarget != null) typingLongPressConsumed = true else consumedPress = true
                onKey(key)
                if (typingTouches.heldTarget(typingLongPressPointer) != null || pressed >= 0) {
                    postDelayed(this, deleteInterval(repeats++))
                }
            }
        }
    }

    private val accessibility = object : ExploreByTouchHelper(this) {
        override fun getVirtualViewAt(x: Float, y: Float): Int = when {
            quickClose.contains(x, y) -> QUICK_CLOSE_ID
            quickPaste.contains(x, y) -> QUICK_PASTE_ID
            reset.contains(x, y) -> RESET_ID
            settings.contains(x, y) -> SETTINGS_ID
            emoji.contains(x, y) -> EMOJI_ID
            clipboardAvailable && clipboard.contains(x, y) -> CLIPBOARD_ID
            else -> targets.indexOfFirst { it.bounds.contains(x, y) }.takeIf { it >= 0 } ?: INVALID_ID
        }

        override fun getVisibleVirtualViews(ids: MutableList<Int>) {
            ids.addAll(targets.indices)
            if (!quickPaste.isEmpty) {
                ids.add(QUICK_PASTE_ID)
                ids.add(QUICK_CLOSE_ID)
            }
            if (!panel.isEmpty && activePanel != KeyboardPanel.CLIPBOARD && !showingSuggestions) {
                ids.add(RESET_ID)
                ids.add(SETTINGS_ID)
                ids.add(EMOJI_ID)
                if (clipboardAvailable) ids.add(CLIPBOARD_ID)
            }
        }

        @Suppress("DEPRECATION") // ExploreByTouchHelper 1.1.0 requires parent-relative bounds.
        override fun onPopulateNodeForVirtualView(id: Int, node: AccessibilityNodeInfoCompat) {
            val target = targets.getOrNull(id)
            val bounds = when (id) {
                RESET_ID -> reset
                SETTINGS_ID -> settings
                EMOJI_ID -> emoji
                CLIPBOARD_ID -> clipboard
                QUICK_PASTE_ID -> quickPaste
                QUICK_CLOSE_ID -> quickClose
                else -> target?.bounds ?: RectF()
            }
            val rectangle = Rect()
            bounds.roundOut(rectangle)
            node.setBoundsInParent(rectangle)
            node.contentDescription = when (id) {
                RESET_ID -> "키보드 크기와 위치 초기화"
                SETTINGS_ID -> "키보드 설정"
                EMOJI_ID -> "이모지 목록"
                CLIPBOARD_ID -> "클립보드 목록"
                QUICK_PASTE_ID -> "붙여넣기: " + quickLabel()
                QUICK_CLOSE_ID -> "빠른 붙여넣기 닫기"
                else -> when (target?.key?.action) {
                    KeyAction.PASTE_CLIP -> target.key.label + if (target.clip?.let(isPinned) == true) ", 고정됨" else ""
                    KeyAction.DELETE -> "삭제"
                    KeyAction.ENTER -> if (target.key.label == "↵") "줄바꿈" else target.key.label
                    KeyAction.SHIFT -> when (shift) {
                        ShiftState.OFF -> "Shift"
                        ShiftState.ONCE -> "Shift, 한 번 적용"
                        ShiftState.LOCKED -> "Shift, 대문자 고정"
                    }
                    KeyAction.SPACE -> "공백"
                    KeyAction.SUGGESTION_TOOLS -> if (showingSuggestions) "도구 모음 표시" else "추천어 표시"
                    KeyAction.NEXT_SYMBOL_PAGE -> "기호 페이지 ${target.key.label}, 다음 페이지"
                    KeyAction.PUNCTUATION -> "빠른 구두점"
                    KeyAction.PANEL_PAGE -> target.key.label
                    KeyAction.CLOSE_PANEL -> "키보드로 돌아가기"
                    KeyAction.CLIPBOARD_SELECT_ALL -> if (allClipsSelected) "전체 선택 해제" else "전체 선택"
                    KeyAction.CLIPBOARD_CANCEL_SELECTION -> "선택 모드 닫기"
                    KeyAction.CLIPBOARD_DELETE_SELECTION -> "클립보드 삭제 ${selectedClips.size}개 선택됨"
                    KeyAction.RETURN_TO_LETTERS -> "문자 키보드로 돌아가기"
                    else -> target?.key?.label ?: ""
                }
            }
            if (target?.key?.action == KeyAction.PANEL_STATUS) {
                node.className = "android.widget.TextView"
                return
            }
            node.className = "android.widget.Button"
            if (target != null && clipActionDisabled(target.key.action)) {
                node.isEnabled = false
                return
            }
            node.isClickable = true
            node.isSelected = (id == EMOJI_ID && activePanel == KeyboardPanel.EMOJI) ||
                (id == CLIPBOARD_ID && activePanel == KeyboardPanel.CLIPBOARD) ||
                (target?.key?.action == KeyAction.CLIPBOARD_SELECT_ALL && allClipsSelected) ||
                selectedClips.contains(target?.clip) ||
                (activePanel == KeyboardPanel.EMOJI && target?.key?.action == KeyAction.PANEL_PAGE &&
                    target.key.value.toIntOrNull() == currentEmojiCategory())
            node.addAction(AccessibilityNodeInfoCompat.ACTION_CLICK)
            if (target?.emojiDrawBounds != null) {
                if (emojiScroll < emojiMaxScroll) node.addAction(AccessibilityNodeInfoCompat.ACTION_SCROLL_FORWARD)
                if (emojiScroll > 0f) node.addAction(AccessibilityNodeInfoCompat.ACTION_SCROLL_BACKWARD)
            }
            if (target?.clip != null) {
                if (clipScroll < clipMaxScroll) node.addAction(AccessibilityNodeInfoCompat.ACTION_SCROLL_FORWARD)
                if (clipScroll > 0f) node.addAction(AccessibilityNodeInfoCompat.ACTION_SCROLL_BACKWARD)
                node.isLongClickable = true
                node.addAction(AccessibilityNodeInfoCompat.AccessibilityActionCompat(
                    AccessibilityNodeInfoCompat.ACTION_LONG_CLICK, "클립보드 항목 선택"
                ))
            }
            target?.key?.alternate?.let { alternate ->
                node.isLongClickable = true
                node.addAction(AccessibilityNodeInfoCompat.AccessibilityActionCompat(
                    AccessibilityNodeInfoCompat.ACTION_LONG_CLICK, "$alternate 입력"
                ))
            }
        }

        override fun onPerformActionForVirtualView(id: Int, action: Int, arguments: android.os.Bundle?): Boolean {
            if (action == AccessibilityNodeInfoCompat.ACTION_LONG_CLICK) {
                val target = targets.getOrNull(id) ?: return false
                if (target.clip != null) {
                    toggleClipSelection(target.clip)
                } else {
                    val alternate = target.key.alternate ?: return false
                    onKey(Key(alternate))
                }
                return true
            }
            if (activePanel == KeyboardPanel.EMOJI && (
                    action == AccessibilityNodeInfoCompat.ACTION_SCROLL_FORWARD ||
                        action == AccessibilityNodeInfoCompat.ACTION_SCROLL_BACKWARD)) {
                emojiScroller.forceFinished(true)
                val delta = if (action == AccessibilityNodeInfoCompat.ACTION_SCROLL_FORWARD) emojiGrid.height() else -emojiGrid.height()
                scrollEmojiTo(emojiScroll + delta)
                return true
            }
            if (activePanel == KeyboardPanel.CLIPBOARD && !confirmingClipDeletion && (
                    action == AccessibilityNodeInfoCompat.ACTION_SCROLL_FORWARD ||
                        action == AccessibilityNodeInfoCompat.ACTION_SCROLL_BACKWARD)) {
                clipScroller.forceFinished(true)
                finishClipTouch()
                val delta = if (action == AccessibilityNodeInfoCompat.ACTION_SCROLL_FORWARD) clipGrid.height() else -clipGrid.height()
                scrollClipsTo(clipScroll + delta)
                return true
            }
            if (action != AccessibilityNodeInfoCompat.ACTION_CLICK) return false
            when (id) {
                RESET_ID -> resetPlacement()
                SETTINGS_ID -> onSettings()
                EMOJI_ID -> togglePanel(KeyboardPanel.EMOJI)
                CLIPBOARD_ID -> togglePanel(KeyboardPanel.CLIPBOARD)
                QUICK_PASTE_ID -> pasteQuickClip()
                QUICK_CLOSE_ID -> dismissQuickClip()
                else -> activate(targets.getOrNull(id) ?: return false)
            }
            return true
        }
    }

    init {
        ViewCompat.setAccessibilityDelegate(this, accessibility)
    }

    fun setBoard(mode: KeyboardMode, shift: ShiftState, enterLabel: String, canUseClipboard: Boolean) {
        if (!canUseClipboard) {
            quickClip = null
            recentSnapshot = emptyList()
            cachedColumns = 0
        }
        clipboardAvailable = canUseClipboard
        if (!canUseClipboard && activePanel == KeyboardPanel.CLIPBOARD) closePanel()
        if (board != mode.board || symbolPage != mode.symbolPage) {
            releasedKeys.clear()
            board = mode.board
            symbolPage = mode.symbolPage
        }
        this.shift = shift
        rows = keyboardRows(mode, shift, enterLabel)
        buildTargets()
        invalidate()
    }

    fun setSuggestions(value: List<String>) {
        if (suggestions == value) return
        suggestions = value
        showSuggestionTools = false
        buildTargets()
        invalidate()
    }

    val hasOpenPanel: Boolean get() = activePanel != null

    fun closePanel() {
        if (activePanel == null) return
        activePanel = null
        panelFadeStart = SystemClock.uptimeMillis()
        resetClipSelection()
        clipboardSnapshot = ClipboardSnapshot()
        stopInput()
        buildTargets()
    }

    fun showQuickClip(item: ClipboardContent?) {
        if (!clipboardAvailable || activePanel == KeyboardPanel.CLIPBOARD) return
        if (item == null) { dismissQuickClip(); return }
        quickClip = item
        buildTargets()
        invalidate()
    }

    private fun dismissQuickClip() {
        if (quickClip == null) return
        quickClip = null
        buildTargets()
        invalidate()
    }

    private fun pasteQuickClip() {
        val item = quickClip ?: return
        if (onPasteClip(item) && quickClip == item) dismissQuickClip()
    }

    private fun quickLabel() = when (val item = quickClip) {
        is ClipboardContent.Text -> item.value.replace(Regex("\\s+"), " ").trim().take(512)
        is ClipboardContent.Image -> "붙여넣기"
        null -> ""
    }

    fun updateClipboard(snapshot: ClipboardSnapshot) {
        if (quickClip?.let { it !in snapshot.items } == true) dismissQuickClip()
        if (activePanel != KeyboardPanel.CLIPBOARD) return
        if (clipboardSnapshot != snapshot) {
            clipboardSnapshot = snapshot
            selectedClips.retainAll(snapshot.items.toSet())
            if (clips.isEmpty()) resetClipSelection()
            if (selectedClips.isEmpty()) confirmingClipDeletion = false
            stopInput()
            buildTargets()
        }
        accessibility.invalidateRoot()
        invalidate()
    }

    private fun togglePanel(panel: KeyboardPanel) {
        if (activePanel == panel) {
            closePanel()
            return
        }
        if (panel == KeyboardPanel.CLIPBOARD && !clipboardAvailable) return
        if (panel == KeyboardPanel.CLIPBOARD) dismissQuickClip()
        resetClipSelection()
        activePanel = panel
        clipboardSnapshot = if (panel == KeyboardPanel.CLIPBOARD) readClipboard() else ClipboardSnapshot()
        clipScroll = 0f
        emojiScroll = 0f
        if (panel == KeyboardPanel.EMOJI) {
            recentSnapshot = if (clipboardAvailable) readRecents() else emptyList()
            cachedColumns = 0
        }
        panelFadeStart = SystemClock.uptimeMillis()
        activePanel = panel
        stopInput()
        buildTargets()
    }

    fun setPreferences(value: KeyboardPreferences) {
        val saved = value.placements[profile]
        val changed = saved != preferences.placements[profile] || value.resetGeneration != preferences.resetGeneration
        if (value.resetGeneration != preferences.resetGeneration) {
            stopInput()
            localPlacement = saved
        }
        val fontChanged = preferences.fontScale != value.fontScale
        preferences = value
        if (fontChanged && activePanel == KeyboardPanel.CLIPBOARD) buildTargets()
        if (changed && grip == null) {
            localPlacement = saved
            placement = geometry?.restore(saved)
            requestLayout()
        }
        invalidate()
    }

    fun configurationChanged() {
        stopInput()
        requestLayout()
        invalidate()
    }

    override fun onApplyWindowInsets(insets: WindowInsets): WindowInsets {
        val (left, right, bottom) = if (Build.VERSION.SDK_INT >= 30) {
            val system = insets.getInsets(WindowInsets.Type.navigationBars() or WindowInsets.Type.displayCutout())
            Triple(system.left, system.right, system.bottom)
        } else {
            @Suppress("DEPRECATION")
            Triple(insets.stableInsetLeft, insets.stableInsetRight, insets.stableInsetBottom)
        }
        if (systemLeft != left || systemRight != right || systemBottom != bottom) {
            systemLeft = left
            systemRight = right
            systemBottom = bottom
            requestLayout()
        }
        return super.onApplyWindowInsets(insets)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val configuration = resources.configuration
        val density = resources.displayMetrics.density
        val availableWidth = MeasureSpec.getSize(widthMeasureSpec)
        val availableHeight = (configuration.screenHeightDp * density).roundToInt()
            .takeIf { it > 0 } ?: resources.displayMetrics.heightPixels.coerceAtLeast(1)
        // The IME decor may already pad its input frame for the system bars.
        val parentView = parent as? View
        val left = (systemLeft - (parentView?.paddingLeft ?: 0)).coerceAtLeast(0)
        val right = (systemRight - (parentView?.paddingRight ?: 0)).coerceAtLeast(0)
        val bottom = (systemBottom - (parentView?.paddingBottom ?: 0)).coerceAtLeast(0)
        val effectiveWidth = (availableWidth - left - right).coerceAtLeast(1)
        val currentProfile = displayProfile(configuration, (effectiveWidth / density).roundToInt())
        if (profile != currentProfile || viewportWidth != effectiveWidth ||
            viewportHeight != availableHeight || viewportDensity != density ||
            navigationBottom != bottom ||
            safeLeft != left || safeRight != right
        ) {
            if (grip != null) stopInput()
            if (profile != currentProfile) localPlacement = preferences.placements[currentProfile]
            profile = currentProfile
            viewportWidth = effectiveWidth
            viewportHeight = availableHeight
            viewportDensity = density
            navigationBottom = bottom
            safeLeft = left
            safeRight = right
            geometry = KeyboardGeometry(effectiveWidth, availableHeight, density, bottom)
            placement = geometry?.restore(localPlacement)
        }
        val current = checkNotNull(placement)
        val desired = (heightPreview?.extent ?: (current.height + current.bottom)) + navigationBottom
        setMeasuredDimension(availableWidth, resolveSize(desired, heightMeasureSpec))
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        buildTargets()
    }

    fun touchBounds(rectangle: Rect): Boolean {
        if (panel.isEmpty || !isShown) return false
        rectangle.set(panel)
        return true
    }

    private fun buildTargets() {
        quickPaste.setEmpty()
        quickClose.setEmpty()
        val availableHeight = (height - navigationBottom).coerceAtLeast(0)
        previewDirty = false
        // Keep the requested size independent of any parent height constraint.
        val current = placement?.fitHeight(availableHeight) ?: return
        val bottom = availableHeight - current.bottom
        if (bottom == 0 || width == 0) {
            panel.setEmpty()
            targets.clear()
            return
        }
        panel.set(current.left + safeLeft, (bottom - current.height).coerceAtLeast(0),
            current.left + safeLeft + current.width, bottom)
        val edge = dp(10f)
        val toolHeight = if (activePanel == KeyboardPanel.CLIPBOARD) dp(44f) else dp(36f)
        // Keep the size handles above the toolbar content, including suggestions and panels.
        val toolbarTop = minOf(panel.bottom.toFloat(), panel.top + dp(12f))
        toolbar.set(panel.left + edge, toolbarTop, panel.right - edge,
            minOf(panel.bottom.toFloat(), panel.top + toolHeight + dp(6f)))
        val actionWidth = minOf(dp(44f), toolbar.width() / 6f)
        val buttonTop = toolbar.top
        emoji.set(toolbar.left, buttonTop, toolbar.left + actionWidth, toolbar.bottom)
        clipboard.set(emoji.right, buttonTop, emoji.right + actionWidth, toolbar.bottom)
        settings.set(toolbar.right - actionWidth, buttonTop, toolbar.right, toolbar.bottom)
        val clipboardOpen = activePanel == KeyboardPanel.CLIPBOARD
        reset.set(settings.left - actionWidth, buttonTop, settings.left, toolbar.bottom)
        targets.clear()
        emojiGrid.setEmpty()
        clipGrid.setEmpty()
        clipCells = emptyList()
        backdrop = emptyList()
        if (clipboardOpen) {
            listOf(emoji, clipboard, settings, reset).forEach { it.setEmpty() }
            buildClipboardTargets()
            if (confirmingClipDeletion) {
                backdrop = targets.toList()
                targets.clear()
                val bottom = panel.bottom - dp(8f)
                val height = minOf(dp(106f), bottom - toolbar.top)
                val actionsTop = bottom - height * .45f
                val message = Key("항목 ${selectedClips.size}개를 삭제할까요?", KeyAction.PANEL_STATUS)
                targets.add(Target(RectF(toolbar.left, bottom - height, toolbar.right, actionsTop), message))
                addRows(listOf(KeyRow(listOf(
                    Key("취소", KeyAction.CLIPBOARD_CANCEL_DELETE),
                    Key("삭제", KeyAction.CLIPBOARD_CONFIRM_DELETE)
                ))), actionsTop, bottom - actionsTop)
            }
        } else if (activePanel == KeyboardPanel.EMOJI) {
            buildEmojiTargets()
        } else {
            val visibleRows = rows
            val heightWeight = visibleRows.sumOf { it.heightWeight.toDouble() }.toFloat()
            val heightUnit = (panel.bottom - toolbar.bottom - dp(4f)).coerceAtLeast(1f) / heightWeight
            addRows(visibleRows, toolbar.bottom, heightUnit)
            if (showingQuickClip) {
                layoutQuickClip()
            } else if (showingSuggestions) {
                listOf(emoji, clipboard, settings, reset).forEach { it.setEmpty() }
                targets.add(Target(
                    RectF(toolbar.left, buttonTop, toolbar.left + actionWidth, toolbar.bottom),
                    Key("‹", KeyAction.SUGGESTION_TOOLS)
                ))
                val start = toolbar.left + actionWidth
                val width = (toolbar.right - start) / 3f
                suggestions.forEachIndexed { index, word ->
                    targets.add(Target(
                        RectF(start + width * index, buttonTop, start + width * (index + 1), toolbar.bottom),
                        Key(word, KeyAction.SUGGESTION)
                    ))
                }
            }
        }
        accessibility.invalidateRoot()
    }

    private fun readRecents() = recentStore.getString("items", "").orEmpty().split(' ')
        .filter { value -> emojiCategories.any { value in it } }.distinct().take(24)

    private fun commitEmoji(key: Key) {
        onKey(key)
        if (clipboardAvailable) {
            val items = updatedRecents(readRecents(), key.value)
            recentStore.edit().putString("items", items.joinToString(" ")).apply()
        }
    }

    private fun currentEmojiCategory(): Int {
        if (emojiMaxScroll > 0f && emojiScroll >= emojiMaxScroll - dp(1f)) return gridRows.lastOrNull()?.category ?: 0
        return gridRows.getOrNull((emojiScroll / emojiRowHeight).toInt())?.category ?: 0
    }

    private fun buildEmojiTargets() {
        val bottom = (panel.bottom - dp(4f)).coerceAtLeast(toolbar.bottom)
        val categoryBottom = minOf(bottom, toolbar.bottom + dp(34f))
        val first = if (recentSnapshot.isEmpty()) 0 else -1
        tabCount = emojiCategoryLabels.size - first
        val categoryWidth = toolbar.width() / tabCount
        for (index in first until emojiCategoryLabels.size) {
            val name = if (index == -1) "최근 사용" else emojiCategoryLabels[index]
            val left = toolbar.left + categoryWidth * (index - first)
            targets.add(Target(RectF(left, toolbar.bottom, left + categoryWidth, categoryBottom),
                Key(name, KeyAction.PANEL_PAGE, index.toString())))
        }
        emojiGrid.set(toolbar.left, categoryBottom, toolbar.right, bottom)
        emojiColumns = (emojiGrid.width() / dp(43f)).toInt().coerceIn(4, 12)
        if (cachedColumns != emojiColumns) {
            cachedColumns = emojiColumns
            val recentRows = recentSnapshot.chunked(emojiColumns).map { items ->
                EmojiGridRow(-1, items.map { Key(it) })
            }
            gridRows = recentRows + emojiGridRows(emojiColumns)
            emojiCells = gridRows.map { row ->
                row.keys.map { Target(RectF(), it, emojiDrawBounds = RectF()) }
            }
        }
        val cellWidth = emojiGrid.width() / emojiColumns
        emojiRowHeight = minOf(dp(48f), cellWidth).coerceAtLeast(dp(32f))
        emojiMaxScroll = (gridRows.size * emojiRowHeight - emojiGrid.height()).coerceAtLeast(0f)
        emojiScroll = emojiScroll.coerceIn(0f, emojiMaxScroll)
        updateVisibleEmojiCells()
    }

    private fun updateVisibleEmojiCells() {
        while (targets.size > tabCount) targets.removeAt(targets.lastIndex)
        if (emojiGrid.isEmpty) return
        val cellWidth = emojiGrid.width() / emojiColumns
        val firstRow = (emojiScroll / emojiRowHeight).toInt()
        val lastRow = kotlin.math.ceil((emojiScroll + emojiGrid.height()) / emojiRowHeight).toInt()
            .coerceAtMost(gridRows.size)
        for (rowIndex in firstRow until lastRow) {
            val y = emojiGrid.top + rowIndex * emojiRowHeight - emojiScroll
            emojiCells[rowIndex].forEachIndexed { column, cell ->
                val x = emojiGrid.left + column * cellWidth
                val draw = checkNotNull(cell.emojiDrawBounds)
                draw.set(x, y, x + cellWidth, y + emojiRowHeight)
                cell.bounds.set(draw)
                if (cell.bounds.intersect(emojiGrid)) targets.add(cell)
            }
        }
    }

    private fun scrollEmojiTo(value: Float) {
        val next = value.coerceIn(0f, emojiMaxScroll)
        if (next == emojiScroll) return
        emojiScroll = next
        updateVisibleEmojiCells()
        accessibility.invalidateRoot()
        invalidate()
    }

    override fun computeScroll() {
        super.computeScroll()
        if (activePanel == KeyboardPanel.EMOJI && emojiScroller.computeScrollOffset()) {
            scrollEmojiTo(emojiScroller.currY.toFloat())
            postInvalidateOnAnimation()
        }
        if (activePanel == KeyboardPanel.CLIPBOARD && !confirmingClipDeletion && clipScroller.computeScrollOffset()) {
            scrollClipsTo(clipScroller.currY.toFloat())
            postInvalidateOnAnimation()
        }
    }

    private fun drawCategoryIcon(canvas: Canvas, bounds: RectF, category: Int, color: Int) {
        val save = canvas.save()
        canvas.translate(bounds.centerX(), bounds.centerY())
        val scale = minOf(dp(1f), bounds.width() / 24f, bounds.height() / 24f)
        canvas.scale(scale, scale)
        glyphPaint.color = color
        glyphPaint.style = Paint.Style.STROKE
        glyphPaint.strokeWidth = 1.6f
        glyph.reset()
        when (category) {
            -1 -> {
                canvas.drawCircle(0f, 0f, 8f, glyphPaint)
                glyph.moveTo(0f, -4.5f)
                glyph.lineTo(0f, 0f)
                glyph.lineTo(3f, 2f)
            }
            0 -> {
                canvas.drawCircle(0f, 0f, 8f, glyphPaint)
                canvas.drawPoint(-3f, -2f, glyphPaint)
                canvas.drawPoint(3f, -2f, glyphPaint)
                canvas.drawArc(-4f, -3f, 4f, 4f, 25f, 130f, false, glyphPaint)
            }
            1 -> {
                glyph.moveTo(0f, 7f)
                glyph.cubicTo(-16f, -3f, -5f, -12f, 0f, -5f)
                glyph.cubicTo(5f, -12f, 16f, -3f, 0f, 7f)
                glyph.close()
            }
            2 -> {
                glyph.moveTo(-5f, 5f)
                glyph.quadTo(-10f, -6f, 7f, -8f)
                glyph.quadTo(9f, 8f, -5f, 5f)
                glyph.moveTo(-8f, 8f)
                glyph.lineTo(3f, -3f)
            }
            3 -> {
                canvas.drawLine(-4f, -8f, -4f, 8f, glyphPaint)
                glyph.moveTo(-7f, -8f)
                glyph.lineTo(-7f, -3f)
                glyph.quadTo(-4f, 2f, -1f, -3f)
                glyph.lineTo(-1f, -8f)
                canvas.drawOval(2f, -8f, 8f, 1f, glyphPaint)
                canvas.drawLine(5f, 1f, 5f, 8f, glyphPaint)
            }
            else -> {
                glyph.moveTo(-8f, -1f)
                glyph.lineTo(0f, -8f)
                glyph.lineTo(8f, -1f)
                glyph.lineTo(7f, 7f)
                glyph.lineTo(2f, 7f)
                glyph.lineTo(2f, 2f)
                glyph.lineTo(-2f, 2f)
                glyph.lineTo(-2f, 7f)
                glyph.lineTo(-7f, 7f)
                glyph.close()
            }
        }
        canvas.drawPath(glyph, glyphPaint)
        canvas.restoreToCount(save)
    }

    private fun drawEmojiPanel(canvas: Canvas, colors: Colors) {
        val category = currentEmojiCategory()
        for (index in 0 until tabCount) {
            val target = targets[index]
            val selected = target.key.value.toIntOrNull() == category
            if (selected) {
                scratch.set(target.bounds)
                scratch.inset(dp(3f), dp(4f))
                paint.color = colors.active
                canvas.drawRoundRect(scratch, dp(10f), dp(10f), paint)
            }
            drawCategoryIcon(canvas, target.bounds, target.key.value.toInt(),
                if (selected) colors.accent else colors.secondaryText)
        }
        paint.color = colors.utility
        canvas.drawRect(emojiGrid.left, emojiGrid.top - dp(1f), emojiGrid.right, emojiGrid.top, paint)
        val saved = canvas.save()
        canvas.clipRect(emojiGrid)
        targets.forEach { target ->
            val bounds = target.emojiDrawBounds ?: return@forEach
            if (emojiTap == target.key && !emojiDragging) {
                scratch.set(bounds)
                scratch.inset(dp(4f), dp(4f))
                paint.color = colors.active
                canvas.drawRoundRect(scratch, dp(10f), dp(10f), paint)
            }
            label(canvas, target.key.label, bounds, colors.text, minOf(dp(27f), bounds.height() * .67f))
        }
        if (emojiMaxScroll > 0f) {
            val track = emojiGrid.height()
            val thumb = (track * track / (track + emojiMaxScroll)).coerceAtLeast(minOf(dp(18f), track))
            val y = emojiGrid.top + (track - thumb) * emojiScroll / emojiMaxScroll
            paint.color = colors.grip
            canvas.drawRoundRect(emojiGrid.right - dp(2f), y, emojiGrid.right, y + thumb, dp(1f), dp(1f), paint)
        }
        canvas.restoreToCount(saved)
    }

    private fun finishEmojiTouch() {
        emojiVelocity?.recycle()
        emojiVelocity = null
        emojiPointer = MotionEvent.INVALID_POINTER_ID
        emojiTap = null
        emojiDragging = false
        invalidate()
    }

    private fun handleEmojiTouch(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            if (activePanel != KeyboardPanel.EMOJI) return false
            val wasFlinging = !emojiScroller.isFinished
            emojiScroller.forceFinished(true)
            if (!emojiGrid.contains(event.x, event.y)) return false
            finishEmojiTouch()
            emojiPointer = event.getPointerId(0)
            emojiDownX = event.x
            emojiDownY = event.y
            emojiLastY = event.y
            emojiDragging = wasFlinging
            emojiTap = if (wasFlinging) null else targets.firstOrNull {
                it.emojiDrawBounds != null && it.bounds.contains(event.x, event.y)
            }?.key
            emojiVelocity = VelocityTracker.obtain().also { it.addMovement(event) }
            invalidate()
            return true
        }
        if (emojiPointer == MotionEvent.INVALID_POINTER_ID) return false
        emojiVelocity?.addMovement(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_MOVE -> {
                val index = event.findPointerIndex(emojiPointer)
                if (index < 0) { finishEmojiTouch(); return true }
                val y = event.getY(index)
                val x = event.getX(index)
                if (!emojiDragging && (kotlin.math.abs(y - emojiDownY) > touchSlop ||
                        kotlin.math.abs(x - emojiDownX) > touchSlop)) {
                    emojiDragging = true
                    emojiTap = null
                }
                if (emojiDragging) scrollEmojiTo(emojiScroll + emojiLastY - y)
                emojiLastY = y
                invalidate()
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                emojiTap = null
                emojiDragging = true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                val index = event.actionIndex
                if (event.getPointerId(index) != emojiPointer) return true
                val key = emojiTap
                val matches = targets.any { it.emojiDrawBounds != null && it.key == key &&
                    it.bounds.contains(event.getX(index), event.getY(index)) }
                if (!event.isCanceledPointerUp()) {
                    if (!emojiDragging && key != null && matches) {
                        haptic()
                        commitEmoji(key)
                    } else if (emojiDragging && emojiMaxScroll > 0f) {
                        val config = ViewConfiguration.get(context)
                        emojiVelocity?.computeCurrentVelocity(1000, config.scaledMaximumFlingVelocity.toFloat())
                        val velocity = -(emojiVelocity?.getYVelocity(emojiPointer) ?: 0f)
                        if (kotlin.math.abs(velocity) >= config.scaledMinimumFlingVelocity) {
                            emojiScroller.fling(0, emojiScroll.roundToInt(), 0, velocity.roundToInt(),
                                0, 0, 0, emojiMaxScroll.roundToInt())
                            postInvalidateOnAnimation()
                        }
                    }
                }
                finishEmojiTouch()
            }
            MotionEvent.ACTION_CANCEL -> finishEmojiTouch()
        }
        return true
    }

    private fun addRows(visibleRows: List<KeyRow>, top: Float, heightUnit: Float) {
        var y = top
        for (row in visibleRows) {
            val widthWeight = row.keys.sumOf { it.weight.toDouble() }.toFloat() + 2 * row.sideInset
            val unitWidth = toolbar.width() / widthWeight
            val rowHeight = heightUnit * row.heightWeight
            var x = toolbar.left + unitWidth * row.sideInset
            for (key in row.keys) {
                val next = x + unitWidth * key.weight
                targets.add(Target(RectF(x, y, next, y + rowHeight), key))
                x = next
            }
            y += rowHeight
        }
    }

    private fun buildClipboardTargets() {
        val top = toolbar.bottom
        val bottom = panel.bottom - dp(4f)
        val footerHeight = minOf(dp(36f), (bottom - top) / 4f)
        if (footerHeight <= 0f) return
        val button = minOf(dp(44f), toolbar.width() / 5.5f)
        val left = toolbar.left
        val right = toolbar.right
        fun tool(start: Float, end: Float, title: String, action: KeyAction) {
            targets.add(Target(RectF(start, toolbar.top, end, top), Key(title, action)))
        }
        if (selectingClips) {
            tool(left, left + button, "뒤로", KeyAction.CLIPBOARD_CANCEL_SELECTION)
            tool(left + button, right - 3 * button, "전체", KeyAction.CLIPBOARD_SELECT_ALL)
            tool(right - 3 * button, right - 2 * button, selectedClips.size.toString(), KeyAction.PANEL_STATUS)
        } else {
            tool(left, left + button, "키보드", KeyAction.CLOSE_PANEL)
            tool(left + button, right - 2 * button, "클립보드", KeyAction.PANEL_STATUS)
        }
        val pinTitle = if (selectedClips.isNotEmpty() && selectedClips.all(isPinned)) "고정 해제" else "고정"
        tool(right - 2 * button, right - button, pinTitle, KeyAction.CLIPBOARD_PIN_SELECTION)
        tool(right - button, right, "삭제", KeyAction.CLIPBOARD_DELETE_SELECTION)

        if (clips.isEmpty()) {
            clipScroll = 0f
            clipMaxScroll = 0f
            val message = when (clipboardSnapshot.state) {
                ClipboardReadState.READY -> "표시할 클립보드 기록이 없어요"
                ClipboardReadState.RESTORING -> "저장된 클립보드 기록을 불러오는 중이에요"
                ClipboardReadState.LOADING_IMAGES -> "복사한 이미지를 불러오는 중이에요"
                ClipboardReadState.UNREADABLE_IMAGES -> "복사한 항목을 읽을 수 없어요. 다시 복사해 보세요"
            }
            targets.add(Target(RectF(toolbar.left, top, toolbar.right, bottom - footerHeight),
                Key(message, KeyAction.PANEL_STATUS)))
            addRows(listOf(KeyRow(listOf(Key("시스템 붙여넣기", KeyAction.CLIPBOARD_SYSTEM_PASTE)))),
                bottom - footerHeight, footerHeight)
            return
        }

        clipColumns = (toolbar.width() / dp(106f)).toInt().coerceIn(3, 5)
        val showPaste = !selectingClips && clipboardSnapshot.state == ClipboardReadState.UNREADABLE_IMAGES
        val footer = if (showPaste) footerHeight else 0f
        clipGrid.set(left, top + dp(6f), right, bottom - footer)
        if (clipGrid.isEmpty) return
        val cardWidth = clipGrid.width() / clipColumns
        val cardHeight = minOf(cardWidth * 1.18f, clipGrid.height() / 2f)
        if (cardHeight <= 0f) return
        clipRowHeight = cardHeight
        clipMaxScroll = clipboardMaxScroll(clips.size, clipColumns, cardHeight, clipGrid.height())
        clipScroll = clipScroll.coerceIn(0f, clipMaxScroll)
        val side = minOf(cardHeight, cardWidth)

        clipCells = clips.map { item ->
            val description = when (item) {
                is ClipboardContent.Text -> item.value.trimStart().take(320).ifBlank { "텍스트" }
                is ClipboardContent.Image -> "복사한 이미지"
            }
            val preview = if (item is ClipboardContent.Text) {
                val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                    textSize = minOf(dp(14f) * preferences.fontScale, side / 4f)
                }
                val padding = minOf(dp(10f), side / 6f)
                val lineHeight = textPaint.fontSpacing.coerceAtLeast(1f)
                val maxLines = ((cardHeight - 2 * padding) / lineHeight).toInt().coerceAtLeast(1)
                StaticLayout.Builder.obtain(description, 0, description.length, textPaint,
                    (cardWidth - 2 * padding).toInt().coerceAtLeast(1))
                    .apply {
                        if (selectingClips) {
                            val inset = dp(21f).roundToInt()
                            setIndents(intArrayOf(inset, inset, 0), null)
                        }
                    }
                    .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                    .setIncludePad(false)
                    .setMaxLines(maxLines)
                    .setEllipsize(TextUtils.TruncateAt.END)
                    .build()
            } else null
            Target(RectF(), Key(description, KeyAction.PASTE_CLIP), item, preview,
                clipDrawBounds = RectF())
        }
        if (showPaste) {
            addRows(listOf(KeyRow(listOf(Key("시스템 붙여넣기", KeyAction.CLIPBOARD_SYSTEM_PASTE)))),
                bottom - footerHeight, footerHeight)
        }
        clipFixedTargets = targets.size
        updateVisibleClipCells()
    }

    private fun updateVisibleClipCells() {
        if (clipGrid.isEmpty) return
        while (targets.size > clipFixedTargets) targets.removeAt(targets.lastIndex)
        val cardWidth = clipGrid.width() / clipColumns
        for (index in visibleClipboardIndices(clipCells.size, clipColumns, clipRowHeight, clipGrid.height(), clipScroll)) {
            val cell = clipCells[index]
            val x = clipGrid.left + index % clipColumns * cardWidth
            val y = clipGrid.top + index / clipColumns * clipRowHeight - clipScroll
            val draw = checkNotNull(cell.clipDrawBounds)
            draw.set(x, y, x + cardWidth, y + clipRowHeight)
            cell.bounds.set(draw)
            if (cell.bounds.intersect(clipGrid)) targets.add(cell)
        }
    }

    private fun scrollClipsTo(value: Float) {
        if (confirmingClipDeletion || clipGrid.isEmpty) return
        val next = value.coerceIn(0f, clipMaxScroll)
        if (next == clipScroll) return
        clipScroll = next
        updateVisibleClipCells()
        accessibility.invalidateRoot()
        invalidate()
    }

    private fun finishClipTouch() {
        clipVelocity?.recycle()
        clipVelocity = null
        clipPointer = MotionEvent.INVALID_POINTER_ID
        clipTap = null
        clipDragging = false
        clipboardPress.cancel()
        removeCallbacks(longPress)
        pressed = -1
        invalidate()
    }

    private fun handleClipTouch(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            if (activePanel != KeyboardPanel.CLIPBOARD || confirmingClipDeletion) return false
            val wasFlinging = !clipScroller.isFinished
            clipScroller.forceFinished(true)
            if (!clipGrid.contains(event.x, event.y)) return false
            finishClipTouch()
            clipPointer = event.getPointerId(0)
            clipDownX = event.x
            clipDownY = event.y
            clipLastY = event.y
            clipDragging = wasFlinging
            pressed = if (wasFlinging) -1 else targets.indexOfFirst {
                it.clip != null && it.bounds.contains(event.x, event.y)
            }
            clipTap = targets.getOrNull(pressed)?.clip
            clipTap?.let {
                haptic()
                clipboardPress.start(it)
                postDelayed(longPress, ClipboardPress.HOLD_MS)
            }
            clipVelocity = VelocityTracker.obtain().also { it.addMovement(event) }
            invalidate()
            return true
        }
        if (clipPointer == MotionEvent.INVALID_POINTER_ID) return false
        clipVelocity?.addMovement(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_MOVE -> {
                val index = event.findPointerIndex(clipPointer)
                if (index < 0) { finishClipTouch(); return true }
                val y = event.getY(index)
                val x = event.getX(index)
                if (!clipDragging && (kotlin.math.abs(y - clipDownY) > touchSlop ||
                        kotlin.math.abs(x - clipDownX) > touchSlop)) {
                    clipDragging = true
                    clipTap = null
                    clipboardPress.cancel()
                    removeCallbacks(longPress)
                    pressed = -1
                }
                if (clipDragging) scrollClipsTo(clipScroll + clipLastY - y)
                clipLastY = y
                invalidate()
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                clipDragging = true
                clipTap = null
                clipboardPress.cancel()
                removeCallbacks(longPress)
                pressed = -1
                invalidate()
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                val index = event.actionIndex
                if (event.getPointerId(index) != clipPointer) return true
                val item = clipTap
                val matches = targets.any { it.clip == item && item != null &&
                    it.bounds.contains(event.getX(index), event.getY(index)) }
                if (!event.isCanceledPointerUp()) {
                    if (!clipDragging && matches) {
                        clipboardPress.release(event.eventTime - event.downTime)
                    } else if (clipDragging && clipMaxScroll > 0f) {
                        val config = ViewConfiguration.get(context)
                        clipVelocity?.computeCurrentVelocity(1000, config.scaledMaximumFlingVelocity.toFloat())
                        val velocity = -(clipVelocity?.getYVelocity(clipPointer) ?: 0f)
                        if (kotlin.math.abs(velocity) >= config.scaledMinimumFlingVelocity) {
                            clipScroller.fling(0, clipScroll.roundToInt(), 0, velocity.roundToInt(),
                                0, 0, 0, clipMaxScroll.roundToInt())
                            postInvalidateOnAnimation()
                        }
                    }
                }
                finishClipTouch()
            }
            MotionEvent.ACTION_CANCEL -> finishClipTouch()
        }
        return true
    }

    override fun onDraw(canvas: Canvas) {
        // Several MOVE samples can arrive before a frame. Lay out only the last sample.
        if (previewDirty) buildTargets()
        if (panel.isEmpty) return
        val elapsed = SystemClock.uptimeMillis() - panelFadeStart
        if (panelFadeStart > 0L && elapsed in 0L..119L &&
            (Build.VERSION.SDK_INT < 26 || ValueAnimator.areAnimatorsEnabled())) {
            val alpha = 155 + (elapsed * 100 / 120).toInt()
            val save = canvas.saveLayerAlpha(panel.left.toFloat(), panel.top.toFloat(),
                panel.right.toFloat(), panel.bottom.toFloat(), alpha)
            drawBoard(canvas)
            canvas.restoreToCount(save)
            postInvalidateOnAnimation()
        } else drawBoard(canvas)
    }

    private fun drawBoard(canvas: Canvas) {
        val dark = when (preferences.theme) {
            KeyboardTheme.DARK -> true
            KeyboardTheme.LIGHT -> false
            KeyboardTheme.SYSTEM -> resources.configuration.uiMode and
                Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        }
        val colors = if (dark) darkColors else dayColors
        val text = colors.text
        val keyColor = colors.key
        val utility = colors.utility
        val accent = colors.accent
        paint.color = colors.panel
        scratch.set(panel)
        canvas.drawRoundRect(scratch, dp(14f), dp(14f), paint)
        // The centered grip belongs to the top edge, not the toolbar.
        paint.color = when (grip) {
            Grip.TOP, Grip.TOP_LEFT, Grip.TOP_RIGHT -> accent
            else -> colors.grip
        }
        val center = panel.exactCenterX()
        val handleY = (panel.top + toolbar.top) / 2f
        val handleRadius = minOf(dp(14f), panel.width() / 2f)
        canvas.drawRoundRect(center - handleRadius, handleY - dp(1f),
            center + handleRadius, handleY + dp(1f), dp(1f), dp(1f), paint)
        paint.color = if (grip != null && grip != Grip.TOP && grip != Grip.MOVE_HORIZONTAL) accent else colors.grip
        drawEdgeGrip(canvas, panel.left + dp(6f))
        drawEdgeGrip(canvas, panel.right - dp(6f))
        if (activePanel != KeyboardPanel.CLIPBOARD && !showingSuggestions) {
            drawToolbarButton(canvas, reset, ToolbarIcon.RESET, colors, pressed = toolPressed == RESET_ID)
            drawToolbarButton(canvas, settings, ToolbarIcon.SETTINGS, colors, pressed = toolPressed == SETTINGS_ID)
            drawToolbarButton(canvas, emoji, ToolbarIcon.EMOJI, colors,
                active = activePanel == KeyboardPanel.EMOJI, pressed = toolPressed == EMOJI_ID)
            if (clipboardAvailable) {
                drawToolbarButton(canvas, clipboard, ToolbarIcon.CLIPBOARD, colors, pressed = toolPressed == CLIPBOARD_ID)
            }
        }
        if (!quickPaste.isEmpty) drawQuickClip(canvas, colors)
        if (activePanel == KeyboardPanel.CLIPBOARD) {
            val visible = if (confirmingClipDeletion) backdrop else targets
            paint.color = utility
            canvas.drawRect(toolbar.left, toolbar.bottom - dp(1f), toolbar.right, toolbar.bottom, paint)
            visible.forEachIndexed { index, target ->
                val down = !confirmingClipDeletion && index == pressed
                if (target.bounds.top == toolbar.top) {
                    drawClipTool(canvas, target, text, accent, utility, down)
                } else if (target.clip != null) {
                    val save = canvas.save()
                    canvas.clipRect(clipGrid)
                    scratch.set(target.clipDrawBounds ?: target.bounds)
                    scratch.inset(dp(3f), dp(3f))
                    paint.color = if (down) utility else keyColor
                    canvas.drawRoundRect(scratch, dp(11f), dp(11f), paint)
                    drawClip(canvas, target, text, accent)
                    canvas.restoreToCount(save)
                } else {
                    label(canvas, target.key.label, target.bounds, text, dp(14f))
                }
            }
            if (!clipGrid.isEmpty && clipMaxScroll > 0f) {
                val track = clipGrid.height()
                val thumb = (track * track / (track + clipMaxScroll)).coerceAtLeast(minOf(dp(18f), track))
                val y = clipGrid.top + (track - thumb) * clipScroll / clipMaxScroll
                paint.color = colors.grip
                canvas.drawRoundRect(clipGrid.right - dp(2f), y, clipGrid.right, y + thumb, dp(1f), dp(1f), paint)
            }
            if (confirmingClipDeletion) {
                paint.color = 0x80000000.toInt()
                canvas.drawRect(panel, paint)
                scratch.set(targets.first().bounds)
                scratch.bottom = targets.last().bounds.bottom
                paint.color = colors.dialog
                canvas.drawRoundRect(scratch, dp(20f), dp(20f), paint)
                targets.forEachIndexed { index, target ->
                    val color = when {
                        index == pressed -> accent
                        target.key.action == KeyAction.CLIPBOARD_CONFIRM_DELETE -> colors.destructive
                        else -> text
                    }
                    label(canvas, target.key.label, target.bounds, color, dp(16f))
                }
            }
            return
        }
        if (activePanel == KeyboardPanel.EMOJI) {
            drawEmojiPanel(canvas, colors)
            return
        }
        val now = SystemClock.uptimeMillis()
        val animatePress = Build.VERSION.SDK_INT < 26 || ValueAnimator.areAnimatorsEnabled()
        releasedKeys.values.removeAll { !animatePress || now - it >= KEY_RELEASE_MS }
        targets.forEachIndexed { index, target ->
            val action = target.key.action
            if (action == KeyAction.SUGGESTION || action == KeyAction.SUGGESTION_TOOLS) {
                val color = if (index == pressed) accent else text
                label(canvas, target.key.label, target.bounds, color, dp(15f))
                return@forEachIndexed
            }
            val primary = action == KeyAction.TEXT || action == KeyAction.HANGUL_JAMO ||
                action == KeyAction.CONSONANT || action == KeyAction.VOWEL || action == KeyAction.SPACE || action == KeyAction.PASTE_CLIP
            val activeShift = action == KeyAction.SHIFT && shift != ShiftState.OFF
            val held = index == pressed || typingTouches.isHeld(target)
            val elapsed = releasedKeys[target.bounds]?.let { now - it } ?: KEY_RELEASE_MS
            val fadeProgress = ((elapsed - KEY_TINT_HOLD_MS).toFloat() / (KEY_RELEASE_MS - KEY_TINT_HOLD_MS))
                .coerceIn(0f, 1f)
            // Keep the tint briefly, then ease it out independently of the key shape.
            val amount = if (held) 1f else 1f - fadeProgress * fadeProgress * (3f - 2f * fadeProgress)
            val baseColor = when {
                action == KeyAction.ENTER -> ColorUtils.blendARGB(utility, accent, if (dark) .32f else .19f)
                activeShift -> colors.active
                primary -> keyColor
                else -> utility
            }
            val background = if (amount > 0f) ColorUtils.blendARGB(baseColor, colors.active, amount) else baseColor
            val compression = if (held) 1f else (1f - elapsed / KEY_RETURN_MS.toFloat()).coerceIn(0f, 1f)
            // Ease past rest once, limiting the overshoot on wide space bars.
            val rebound = compression * compression * (3f * compression - 2f)
            val scale = if (animatePress) 1f - .045f * rebound else 1f
            val scaleX = if (scale > 1f) minOf(scale, 1f + dp(1.5f) / target.bounds.width()) else scale
            val save = if (scale != 1f) {
                canvas.save().also { canvas.scale(scaleX, scale, target.bounds.centerX(), target.bounds.centerY()) }
            } else {
                -1
            }
            scratch.set(target.bounds)
            scratch.inset(dp(3f), dp(3f))
            if (action != KeyAction.PANEL_STATUS) {
                val radius = minOf(dp(11f), scratch.width() * .34f, scratch.height() * .34f)
                val depth = dp(.9f) * (1f - compression)
                if (depth > 0f) {
                    paint.color = if (dark) 0x66000000 else 0x30212B43
                    scratch.offset(0f, depth)
                    canvas.drawRoundRect(scratch, radius, radius, paint)
                    scratch.offset(0f, -depth)
                }
                paint.color = background
                canvas.drawRoundRect(scratch, radius, radius, paint)
                if (amount > 0f) {
                    paint.color = ColorUtils.blendARGB(background, accent, amount * .38f)
                    paint.style = Paint.Style.STROKE
                    paint.strokeWidth = dp(1f)
                    canvas.drawRoundRect(scratch, radius, radius, paint)
                    paint.style = Paint.Style.FILL
                }
            }
            val size = if (primary) dp(23f) else dp(18f)
            val textSize = minOf(size * preferences.fontScale, target.bounds.height() * .6f)
            if (action == KeyAction.SHIFT || action == KeyAction.DELETE ||
                (action == KeyAction.ENTER && target.key.label == "↵")) {
                drawKeyIcon(canvas, action, target.bounds, if (activeShift) accent else text)
            } else {
                label(canvas, target.key.label, target.bounds, text, textSize)
            }
            target.key.alternate?.let { alternate ->
                paint.color = colors.secondaryText
                paint.textSize = minOf(dp(10f), target.bounds.height() * .26f)
                paint.textAlign = Paint.Align.RIGHT
                canvas.drawText(alternate, scratch.right - dp(5f), scratch.top + dp(3f) - paint.ascent(), paint)
            }
            if (save >= 0) canvas.restoreToCount(save)
        }
        if (releasedKeys.isNotEmpty()) postInvalidateOnAnimation()
    }

    private fun drawKeyIcon(canvas: Canvas, action: KeyAction, bounds: RectF, color: Int) {
        val side = minOf(dp(26f) * preferences.fontScale, bounds.width() * .78f, bounds.height() * .72f)
        val checkpoint = canvas.save()
        canvas.translate(bounds.centerX(), bounds.centerY())
        canvas.scale(side / 24f, side / 24f)
        glyphPaint.color = color
        glyphPaint.style = Paint.Style.STROKE
        glyph.rewind()
        when (action) {
            KeyAction.SHIFT -> {
                if (shift != ShiftState.OFF) glyphPaint.style = Paint.Style.FILL
                if (shift == ShiftState.LOCKED) {
                    canvas.drawLine(-5f, 9f, 5f, 9f, glyphPaint)
                    canvas.translate(0f, -2f)
                }
                glyph.moveTo(0f, -8f)
                glyph.lineTo(9f, 1f)
                glyph.lineTo(4.5f, 1f)
                glyph.lineTo(4.5f, 7f)
                glyph.lineTo(-4.5f, 7f)
                glyph.lineTo(-4.5f, 1f)
                glyph.lineTo(-9f, 1f)
                glyph.close()
            }
            KeyAction.DELETE -> {
                glyph.moveTo(-10f, 0f)
                glyph.lineTo(-4.5f, -7f)
                glyph.lineTo(8f, -7f)
                glyph.quadTo(10f, -7f, 10f, -5f)
                glyph.lineTo(10f, 5f)
                glyph.quadTo(10f, 7f, 8f, 7f)
                glyph.lineTo(-4.5f, 7f)
                glyph.close()
                glyph.moveTo(-1f, -3f)
                glyph.lineTo(5f, 3f)
                glyph.moveTo(5f, -3f)
                glyph.lineTo(-1f, 3f)
            }
            KeyAction.ENTER -> {
                glyph.moveTo(8f, -6f)
                glyph.lineTo(8f, 2f)
                glyph.lineTo(-8f, 2f)
                glyph.moveTo(-3f, -3f)
                glyph.lineTo(-8f, 2f)
                glyph.lineTo(-3f, 7f)
            }
            else -> Unit
        }
        canvas.drawPath(glyph, glyphPaint)
        canvas.restoreToCount(checkpoint)
    }

    private fun clipActionDisabled(action: KeyAction): Boolean =
        (action == KeyAction.CLIPBOARD_DELETE_SELECTION || action == KeyAction.CLIPBOARD_PIN_SELECTION) &&
            (clips.isEmpty() || selectingClips && selectedClips.isEmpty())

    private fun drawClipTool(
        canvas: Canvas, target: Target, text: Int, accent: Int, utility: Int, down: Boolean
    ) {
        val bounds = target.bounds
        val action = target.key.action
        val disabled = clipActionDisabled(action)
        val color = if (disabled) (text and 0x00ffffff) or 0x55000000 else text
        if (down && !disabled && action != KeyAction.PANEL_STATUS) {
            paint.color = utility
            canvas.drawRoundRect(bounds, dp(12f), dp(12f), paint)
        }
        if (action == KeyAction.PANEL_STATUS) {
            scratch.set(bounds)
            if (!selectingClips) scratch.right = minOf(scratch.right, scratch.left + dp(84f))
            label(canvas, target.key.label, scratch, if (selectingClips) accent else text, dp(15f))
            return
        }
        val selectAll = action == KeyAction.CLIPBOARD_SELECT_ALL
        if (selectAll) {
            scratch.set(bounds)
            scratch.left += dp(26f)
            scratch.right = minOf(bounds.right, scratch.left + dp(38f))
            label(canvas, target.key.label, scratch, text, dp(14f))
        }
        val save = canvas.save()
        canvas.translate(if (selectAll) bounds.left + dp(13f) else bounds.centerX(), bounds.centerY())
        val unit = minOf(dp(1f), bounds.width() / 26f)
        canvas.scale(unit, unit)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 1.7f
        paint.strokeCap = Paint.Cap.ROUND
        paint.color = color
        fun line(x: Int, y: Int, endX: Int, endY: Int) {
            canvas.drawLine(x.toFloat(), y.toFloat(), endX.toFloat(), endY.toFloat(), paint)
        }
        when (action) {
            KeyAction.CLOSE_PANEL -> {
                canvas.drawRoundRect(-10f, -7f, 10f, 7f, 3f, 3f, paint)
                for (x in -6..6 step 4) {
                    canvas.drawPoint(x.toFloat(), -3f, paint)
                    canvas.drawPoint(x.toFloat(), 0f, paint)
                }
                line(-4, 4, 4, 4)
            }
            KeyAction.CLIPBOARD_CANCEL_SELECTION -> {
                line(-7, 0, 7, 0)
                line(-7, 0, -1, -6)
                line(-7, 0, -1, 6)
            }
            KeyAction.CLIPBOARD_SELECT_ALL -> {
                if (allClipsSelected) {
                    paint.style = Paint.Style.FILL
                    paint.color = accent
                }
                canvas.drawCircle(0f, 0f, 9f, paint)
                if (allClipsSelected) {
                    paint.color = if (Color.luminance(accent) > .5f) Color.BLACK else Color.WHITE
                    line(-4, 0, -1, 3)
                    line(-1, 3, 5, -3)
                }
            }
            KeyAction.CLIPBOARD_PIN_SELECTION -> {
                canvas.rotate(35f)
                line(-5, -8, 5, -8)
                line(-4, -8, -4, -2)
                line(4, -8, 4, -2)
                line(-4, -2, -7, 2)
                line(4, -2, 7, 2)
                line(-7, 2, 7, 2)
                line(0, 2, 0, 10)
                if (selectedClips.isNotEmpty() && selectedClips.all(isPinned)) line(-10, 0, 10, 0)
            }
            KeyAction.CLIPBOARD_DELETE_SELECTION -> {
                line(-8, -6, 8, -6)
                line(-3, -9, 3, -9)
                line(-6, -6, -5, 8)
                line(6, -6, 5, 8)
                line(-5, 8, 5, 8)
                line(-2, -2, -2, 5)
                line(2, -2, 2, 5)
            }
            else -> Unit
        }
        paint.style = Paint.Style.FILL
        paint.strokeCap = Paint.Cap.BUTT
        canvas.restoreToCount(save)
    }

    private fun drawClip(canvas: Canvas, target: Target, text: Int, accent: Int) {
        val item = target.clip ?: return
        val save = canvas.save()
        imageMask.reset()
        imageMask.addRoundRect(scratch, dp(11f), dp(11f), Path.Direction.CW)
        canvas.clipPath(imageMask)
        when (item) {
            is ClipboardContent.Text -> {
                val bounds = target.clipDrawBounds ?: target.bounds
                val padding = minOf(dp(10f), minOf(bounds.width(), bounds.height()) / 6f)
                val translated = canvas.save()
                canvas.translate(bounds.left + padding, bounds.top + padding)
                target.preview?.let {
                    it.paint.color = text
                    it.draw(canvas)
                }
                canvas.restoreToCount(translated)
            }
            is ClipboardContent.Image -> {
                val bitmap = item.thumbnail
                val scale = minOf(bitmap.width / scratch.width(), bitmap.height / scratch.height())
                val width = (scratch.width() * scale).roundToInt().coerceIn(1, bitmap.width)
                val height = (scratch.height() * scale).roundToInt().coerceIn(1, bitmap.height)
                val x = (bitmap.width - width) / 2
                val y = (bitmap.height - height) / 2
                imageSource.set(x, y, x + width, y + height)
                canvas.drawBitmap(bitmap, imageSource, scratch, imagePaint)
            }
        }
        if (isPinned(item)) {
            paint.color = accent
            canvas.drawCircle(scratch.right - dp(6f), scratch.top + dp(6f), dp(2.5f), paint)
        }
        canvas.restoreToCount(save)
        if (selectingClips) {
            val x = scratch.left + dp(15f)
            val y = scratch.top + dp(15f)
            val selected = item in selectedClips
            paint.color = if (Color.luminance(accent) > .5f) 0xff252831.toInt() else Color.WHITE
            canvas.drawCircle(x, y, dp(10f), paint)
            paint.color = accent
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = dp(2f)
            if (selected) canvas.drawRoundRect(scratch, dp(11f), dp(11f), paint)
            else canvas.drawCircle(x, y, dp(8f), paint)
            paint.style = Paint.Style.FILL
            if (!selected) return
            canvas.drawCircle(x, y, dp(10f), paint)
            paint.color = if (Color.luminance(accent) > .5f) Color.BLACK else Color.WHITE
            paint.strokeWidth = dp(1.8f)
            canvas.drawLine(x - dp(4f), y, x - dp(1f), y + dp(3f), paint)
            canvas.drawLine(x - dp(1f), y + dp(3f), x + dp(5f), y - dp(3f), paint)
        }
    }

    private fun layoutQuickClip() {
        val span = reset.left - clipboard.right
        if (span < dp(48f) || toolbar.height() < dp(22f)) return
        val maxWidth = minOf(dp(240f), maxOf(dp(48f), span * .82f))
        val closeWidth = minOf(dp(28f), maxWidth * .4f)
        val leading = dp(30f)
        quickInk.textSize = dp(13f)
        val label = quickLabel()
        val room = (maxWidth - leading - closeWidth).coerceAtLeast(0f)
        quickPreview = TextUtils.ellipsize(label, quickInk, room, TextUtils.TruncateAt.END).toString()
        val width = minOf(maxWidth, leading + quickInk.measureText(quickPreview) + closeWidth)
        val left = toolbar.centerX() - width / 2f
        val split = left + width - closeWidth
        quickPaste.set(left, toolbar.top, split, toolbar.bottom)
        quickClose.set(split, toolbar.top, left + width, toolbar.bottom)
        val half = minOf(dp(12f), toolbar.height() / 2f)
        quickBubble.set(left, toolbar.centerY() - half, quickClose.right - dp(5f), toolbar.centerY() + half)
    }

    private fun drawQuickClip(canvas: Canvas, colors: Colors) {
        val item = quickClip ?: return
        val cy = quickBubble.centerY()
        val radius = quickBubble.height() / 2f
        val ink = quickInk
        ink.style = Paint.Style.FILL
        ink.color = ColorUtils.blendARGB(colors.key, colors.active,
            if (toolPressed == QUICK_PASTE_ID) .9f else .36f)
        canvas.drawRoundRect(quickBubble, radius, radius, ink)
        ink.style = Paint.Style.STROKE
        ink.strokeWidth = dp(.8f)
        ink.color = ColorUtils.setAlphaComponent(colors.accent, 48)
        canvas.drawRoundRect(quickBubble, radius, radius, ink)

        val cx = quickBubble.left + dp(15f)
        if (item is ClipboardContent.Image) {
            val bitmap = item.thumbnail
            val scale = dp(18f) / maxOf(bitmap.width, bitmap.height)
            val w = bitmap.width * scale / 2f
            val h = bitmap.height * scale / 2f
            scratch.set(cx - w, cy - h, cx + w, cy + h)
            canvas.drawBitmap(bitmap, null, scratch, imagePaint)
        } else {
            ink.strokeWidth = dp(1.35f)
            ink.color = colors.accent
            canvas.drawRoundRect(cx - dp(5f), cy - dp(5f), cx + dp(5f), cy + dp(6f),
                dp(1.6f), dp(1.6f), ink)
            ink.style = Paint.Style.FILL
            canvas.drawRoundRect(cx - dp(2.7f), cy - dp(7f), cx + dp(2.7f), cy - dp(3.6f),
                dp(1.2f), dp(1.2f), ink)
        }
        ink.style = Paint.Style.FILL
        ink.color = colors.text
        canvas.drawText(quickPreview, quickBubble.left + dp(30f), cy - (ink.ascent() + ink.descent()) / 2f, ink)

        // Keep a full-height hit area for the small badge, separate from paste.
        val x = quickClose.right - dp(9f)
        val y = quickClose.top + dp(9f)
        ink.color = colors.panel
        canvas.drawCircle(x, y, dp(9f), ink)
        ink.color = if (toolPressed == QUICK_CLOSE_ID) colors.accent
            else ColorUtils.blendARGB(colors.active, colors.accent, .22f)
        canvas.drawCircle(x, y, dp(7.5f), ink)
        ink.color = if (toolPressed == QUICK_CLOSE_ID) colors.panel else colors.text
        ink.strokeWidth = dp(1.4f)
        val d = dp(2.5f)
        canvas.drawLine(x - d, y - d, x + d, y + d, ink)
        canvas.drawLine(x + d, y - d, x - d, y + d, ink)
    }

    private fun drawToolbarButton(
        canvas: Canvas,
        bounds: RectF,
        icon: ToolbarIcon,
        colors: Colors,
        active: Boolean = false,
        pressed: Boolean = false
    ) {
        if (bounds.isEmpty) return
        val save = canvas.save()
        canvas.translate(bounds.centerX(), bounds.centerY())
        val unit = minOf(dp(1f), bounds.width() / 26f, bounds.height() / 26f)
        canvas.scale(unit, unit)
        paint.color = if (active || pressed) colors.active else ColorUtils.blendARGB(colors.panel, colors.utility, .42f)
        canvas.drawCircle(0f, 0f, 12f, paint)
        paint.color = if (active || pressed) colors.accent else colors.text
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 1.5f
        val previousCap = paint.strokeCap
        paint.strokeCap = Paint.Cap.ROUND
        when (icon) {
            ToolbarIcon.EMOJI -> {
                canvas.drawCircle(0f, 0f, 7.5f, paint)
                canvas.drawArc(-3.5f, -2.5f, 3.5f, 4f, 20f, 140f, false, paint)
                canvas.drawPoint(-2.5f, -2f, paint)
                canvas.drawPoint(2.5f, -2f, paint)
            }
            ToolbarIcon.CLIPBOARD -> {
                canvas.drawRoundRect(-6f, -6f, 6f, 7.5f, 1.8f, 1.8f, paint)
                paint.style = Paint.Style.FILL
                val ink = paint.color
                paint.color = if (pressed) colors.active else colors.utility
                canvas.drawRect(-3f, -8f, 3f, -4f, paint)
                paint.color = ink
                paint.style = Paint.Style.STROKE
                canvas.drawRoundRect(-3f, -8f, 3f, -4f, 1f, 1f, paint)
            }
            ToolbarIcon.RESET -> {
                canvas.drawArc(-6.5f, -6.5f, 6.5f, 6.5f, 215f, 295f, false, paint)
                canvas.drawLine(-5.3f, -3.7f, -5.3f, -7.4f, paint)
                canvas.drawLine(-5.3f, -3.7f, -1.6f, -3.7f, paint)
            }
            ToolbarIcon.SETTINGS -> {
                canvas.drawCircle(0f, 0f, 2.2f, paint)
                canvas.drawCircle(0f, 0f, 5.6f, paint)
                repeat(8) {
                    canvas.drawLine(0f, -7.4f, 0f, -5.6f, paint)
                    canvas.rotate(45f)
                }
            }
        }
        paint.strokeCap = previousCap
        paint.style = Paint.Style.FILL
        canvas.restoreToCount(save)
    }

    private fun drawEdgeGrip(canvas: Canvas, x: Float) {
        canvas.drawCircle(x, (panel.top + toolbar.top) / 2f, dp(1.5f), paint)
        canvas.drawRoundRect(x - dp(1f), panel.exactCenterY() - dp(12f), x + dp(1f),
            panel.exactCenterY() + dp(12f), dp(1f), dp(1f), paint)
    }

    private fun label(canvas: Canvas, label: String, bounds: RectF, color: Int, size: Float) {
        paint.color = color
        paint.typeface = Typeface.DEFAULT
        paint.textAlign = Paint.Align.CENTER
        paint.textSize = size
        val available = (bounds.width() - dp(6f)).coerceAtLeast(1f)
        val labelWidth = paint.measureText(label)
        if (labelWidth > available) paint.textSize *= available / labelWidth
        canvas.drawText(label, bounds.centerX(), bounds.centerY() - (paint.ascent() + paint.descent()) / 2, paint)
    }

    override fun dispatchHoverEvent(event: MotionEvent): Boolean =
        accessibility.dispatchHoverEvent(event) || super.dispatchHoverEvent(event)

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (handleEmojiTouch(event)) return true
        if (handleClipTouch(event)) return true
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (!panel.contains(event.x.toInt(), event.y.toInt())) return false
                if (startTypingTouch(event)) return true
                pointer = event.getPointerId(0)
                downX = event.rawX
                downY = event.rawY
                val edge = dp(10f)
                val top = event.y < toolbar.top
                toolPressed = toolbarActionAt(event.x, event.y)
                pressedQuickClip = quickClip
                pressed = targets.indexOfFirst { it.bounds.contains(event.x, event.y) }
                pressedSuggestion = targets.getOrNull(pressed)?.key?.takeIf {
                    it.action == KeyAction.SUGGESTION || it.action == KeyAction.SUGGESTION_TOOLS
                }
                // Only the visible center handle resizes height. The unused toolbar center
                // can move the keyboard without changing its size or bottom anchor.
                val centerHandle = top && kotlin.math.abs(event.x - panel.exactCenterX()) <= dp(24f)
                val emptyToolbar = activePanel == null && !showingSuggestions && !showingQuickClip &&
                    event.x >= (if (clipboardAvailable) clipboard.right else emoji.right) &&
                    event.x < reset.left && event.y < toolbar.bottom
                grip = when {
                    confirmingClipDeletion -> null
                    event.x < panel.left + edge -> if (top) Grip.TOP_LEFT else Grip.LEFT
                    event.x > panel.right - edge -> if (top) Grip.TOP_RIGHT else Grip.RIGHT
                    toolPressed != 0 || pressed >= 0 -> null
                    centerHandle -> Grip.TOP
                    emptyToolbar -> Grip.MOVE_HORIZONTAL
                    else -> null
                }
                dragStart = placement
                consumedPress = false
                if (pressed >= 0) {
                    haptic()
                    val target = targets[pressed]
                    val key = target.key
                    if (target.clip != null) {
                        clipboardPress.start(target.clip)
                        postDelayed(longPress, ClipboardPress.HOLD_MS)
                    } else if (preferences.repeatDelete && key.action == KeyAction.DELETE) {
                        postDelayed(longPress, 380)
                    } else if (key.alternate != null) {
                        postDelayed(longPress, 450)
                    }
                }
                invalidate()
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                if (pointer == MotionEvent.INVALID_POINTER_ID) {
                    for (i in 0 until gestures.size()) gestures.valueAt(i).disableCursor()
                    startTypingTouch(event)
                }
            }
            MotionEvent.ACTION_MOVE -> {
                if (pointer == MotionEvent.INVALID_POINTER_ID) {
                    for (index in 0 until event.pointerCount) {
                        val id = event.getPointerId(index)
                        val target = typingTouches.heldTarget(id) ?: continue
                        if (!trackTyping(event, index, target)) {
                            finishTypingTouch(id, accepted = false)
                        }
                    }
                    return true
                }
                val index = event.findPointerIndex(pointer)
                if (index < 0) return true
                val x = event.getX(index)
                val y = event.getY(index)
                val action = grip
                val start = dragStart
                if (action != null && start != null) {
                    val dx = event.rawX - event.x + x - downX
                    val dy = event.rawY - event.y + y - downY
                    if (placement == start) {
                        val distanceSquared = if (action == Grip.MOVE_HORIZONTAL) dx * dx else dx * dx + dy * dy
                        if (distanceSquared <= touchSlop * touchSlop) return true
                    }
                    val next = geometry?.drag(start, action, dx.roundToInt(), dy.roundToInt())
                    if (next != null && placement != next) {
                        val changedHeight = placement?.let { it.height + it.bottom } != next.height + next.bottom
                        placement = next
                        if (changedHeight && heightPreview == null) {
                            heightPreview = checkNotNull(geometry).beginHeightPreview(height)
                            requestLayout()
                        }
                        if (heightPreview != null) previewDirty = true else buildTargets()
                        invalidate()
                    }
                } else if (targets.getOrNull(pressed)?.let { !insideTarget(it, x, y) } == true) {
                    clipboardPress.cancel()
                    pressed = -1
                    removeCallbacks(longPress)
                    invalidate()
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                val index = event.actionIndex
                val id = event.getPointerId(index)
                val x = event.getX(index)
                val y = event.getY(index)
                if (id != pointer) {
                    val held = typingTouches.heldTarget(id) ?: return true
                    val accepted = !event.isCanceledPointerUp() && trackTyping(event, index, held) &&
                        gestures.get(id)?.dragging == false
                    finishTypingTouch(id, accepted)
                    return true
                }
                if (event.isCanceledPointerUp()) {
                    stopInput()
                    return true
                }
                val target = targets.getOrNull(pressed)?.takeIf {
                    insideTarget(it, x, y) && (pressedSuggestion == null || pressedSuggestion == it.key)
                }
                val placementChanged = placement != dragStart && grip != null
                if (placementChanged) {
                    val current = checkNotNull(placement)
                    localPlacement = geometry?.save(current, localPlacement, heightChanged = current.height != dragStart?.height)
                    dragStart = null
                    onPlacement(profile, localPlacement, preferences.resetGeneration)
                    // stopInput collapses a height preview. Width-only moves need a region update.
                    if (heightPreview == null) requestLayout()
                } else if (grip != null) {
                    // A resize/move gesture must never activate a toolbar item on release.
                } else if (toolPressed != 0 && toolPressed == toolbarActionAt(x, y)) {
                    haptic()
                    when (toolPressed) {
                        RESET_ID -> resetPlacement()
                        SETTINGS_ID -> onSettings()
                        EMOJI_ID -> togglePanel(KeyboardPanel.EMOJI)
                        CLIPBOARD_ID -> togglePanel(KeyboardPanel.CLIPBOARD)
                        QUICK_PASTE_ID -> if (pressedQuickClip == quickClip) pasteQuickClip()
                        QUICK_CLOSE_ID -> if (pressedQuickClip == quickClip) dismissQuickClip()
                    }
                } else if (target?.clip != null) {
                    clipboardPress.release(event.eventTime - event.downTime)
                } else if (target != null) {
                    val wasLongPress = consumedPress
                    stopInput()
                    if (activePanel != KeyboardPanel.CLIPBOARD &&
                        target.key.action != KeyAction.SUGGESTION && target.key.action != KeyAction.SUGGESTION_TOOLS
                    ) showKeyRelease(target)
                    if (!wasLongPress) activate(target)
                    return true
                }
                stopInput()
            }
            MotionEvent.ACTION_CANCEL -> stopInput()
        }
        return true
    }

    private fun insideTarget(target: Target, x: Float, y: Float): Boolean {
        val bounds = target.bounds
        if (target.clip == null) return bounds.contains(x, y)
        return x >= bounds.left - touchSlop && x < bounds.right + touchSlop &&
            y >= bounds.top - touchSlop && y < bounds.bottom + touchSlop
    }

    private fun startTypingTouch(event: MotionEvent): Boolean {
        if (activePanel != null) return false
        val index = event.actionIndex
        val x = event.getX(index)
        val y = event.getY(index)
        val target = targets.firstOrNull { it.bounds.contains(x, y) } ?: return false
        val key = target.key
        when (key.action) {
            KeyAction.TEXT, KeyAction.HANGUL_JAMO, KeyAction.CONSONANT, KeyAction.VOWEL, KeyAction.SPACE,
            KeyAction.DELETE, KeyAction.PUNCTUATION -> Unit
            else -> return false
        }

        val singleTouch = typingTouches.isEmpty
        if (!singleTouch) {
            // Overlapping typing taps take priority over starting a hold or repeating delete.
            if (typingLongPressConsumed) finishTypingTouch(typingLongPressPointer, accepted = false)
            clearTypingLongPress()
        }
        val id = event.getPointerId(index)
        gestures.put(id, TypingGesture(x / dp(1f), y / dp(1f), event.eventTime,
            event.pointerCount == 1 && key.action == KeyAction.SPACE))
        typingTouches.press(id, target)
        if (singleTouch) {
            val delay = when {
                preferences.repeatDelete && key.action == KeyAction.DELETE -> 380L
                key.alternate != null -> 450L
                else -> 0L
            }
            if (delay > 0L) {
                typingLongPressPointer = id
                postDelayed(longPress, delay)
            }
        }
        haptic()
        invalidate()
        return true
    }

    private fun trackTyping(event: MotionEvent, index: Int, target: Target): Boolean {
        val gesture = gestures.get(event.getPointerId(index)) ?: return false
        val x = event.getX(index)
        val y = event.getY(index)
        val density = dp(1f)
        val steps = gesture.cursorSteps(x / density, y / density)
        if (steps != 0) moveCursor(steps)
        if (gesture.dragging) return true
        val bounds = target.bounds
        val size = minOf(bounds.width(), bounds.height()) / density
        val base = minOf(touchSlop / density, 6f, size / 4f)
        val overlap = if (event.pointerCount > 1 && target.key.action in letterActions)
            gesture.overlapMargin(x / density, y / density, event.eventTime, size) else 0f
        val slop = if (target.key.action == KeyAction.DELETE) dp(base)
            else dp(gesture.tapSlop(x / density, y / density, event.eventTime, base, size) + overlap)
        return x >= bounds.left - slop && x < bounds.right + slop &&
            y >= bounds.top - slop && y < bounds.bottom + slop
    }

    private fun showKeyRelease(target: Target) {
        releasedKeys[target.bounds] = SystemClock.uptimeMillis()
    }

    private fun finishTypingTouch(id: Int, accepted: Boolean) {
        if (accepted) typingTouches.heldTarget(id)?.let(::showKeyRelease)
        val longPressConsumed = id == typingLongPressPointer && typingLongPressConsumed
        if (id == typingLongPressPointer) clearTypingLongPress()
        gestures.remove(id)
        typingTouches.finish(id, accepted && !longPressConsumed)
        while (true) {
            val target = typingTouches.nextReleased() ?: break
            // A preceding tap can consume one-shot Shift and redraw the same key in lowercase.
            val current = targets.firstOrNull { it.bounds == target.bounds && it.key.action == target.key.action }
            activate(current ?: target)
        }
        invalidate()
    }

    private fun clearTypingLongPress() {
        repeats = 0
        removeCallbacks(longPress)
        typingLongPressPointer = MotionEvent.INVALID_POINTER_ID
        typingLongPressConsumed = false
    }

    private fun MotionEvent.isCanceledPointerUp(): Boolean =
        Build.VERSION.SDK_INT >= 33 && flags and MotionEvent.FLAG_CANCELED != 0

    private fun toolbarActionAt(x: Float, y: Float) = when {
        quickClose.contains(x, y) -> QUICK_CLOSE_ID
        quickPaste.contains(x, y) -> QUICK_PASTE_ID
        emoji.contains(x, y) -> EMOJI_ID
        clipboardAvailable && clipboard.contains(x, y) -> CLIPBOARD_ID
        reset.contains(x, y) -> RESET_ID
        settings.contains(x, y) -> SETTINGS_ID
        else -> 0
    }

    private fun activate(target: Target) {
        if (clipActionDisabled(target.key.action)) return
        when (target.key.action) {
            KeyAction.SUGGESTION_TOOLS -> {
                showSuggestionTools = true
                buildTargets()
                invalidate()
                return
            }
            KeyAction.PANEL_PAGE -> {
                if (activePanel == KeyboardPanel.EMOJI) {
                    val category = target.key.value.toIntOrNull() ?: return
                    val row = gridRows.indexOfFirst { it.category == category }
                    if (row >= 0) {
                        emojiScroller.forceFinished(true)
                        scrollEmojiTo(row * emojiRowHeight)
                    }
                    return
                }
                return
            }
            KeyAction.PANEL_STATUS -> return
            KeyAction.PASTE_CLIP -> {
                val item = target.clip ?: return
                tapClip(item)
                return
            }
            KeyAction.CLIPBOARD_SYSTEM_PASTE -> {
                onSystemPaste()
                return
            }
            KeyAction.CLIPBOARD_CANCEL_SELECTION -> {
                clearClipSelection()
                return
            }
            KeyAction.CLIPBOARD_SELECT_ALL -> {
                val clearAll = allClipsSelected
                selectedClips.clear()
                if (!clearAll) selectedClips.addAll(clips)
                buildTargets()
                invalidate()
                return
            }
            KeyAction.CLIPBOARD_DELETE_SELECTION -> {
                confirmingClipDeletion = selectingClips
                selectingClips = true
                buildTargets()
                invalidate()
                return
            }
            KeyAction.CLIPBOARD_CANCEL_DELETE -> {
                clearClipSelection()
                return
            }
            KeyAction.CLIPBOARD_CONFIRM_DELETE -> {
                val items = selectedClips.toSet()
                confirmingClipDeletion = false
                clearClipSelection()
                onDeleteClips(items)
                return
            }
            KeyAction.CLIPBOARD_PIN_SELECTION -> {
                if (!selectingClips) {
                    selectingClips = true
                    buildTargets()
                    invalidate()
                } else {
                    val items = selectedClips.toSet()
                    clearClipSelection()
                    onPinClip(items)
                }
                return
            }
            KeyAction.CLOSE_PANEL -> {
                closePanel()
                return
            }
            else -> Unit
        }
        if (target.emojiDrawBounds != null) commitEmoji(target.key) else onKey(target.key)
    }

    private fun tapClip(item: ClipboardContent) {
        if (selectingClips) toggleClipSelection(item) else onPasteClip(item)
    }

    private fun toggleClipSelection(item: ClipboardContent) {
        selectingClips = true
        if (!selectedClips.add(item)) selectedClips.remove(item)
        buildTargets()
        invalidate()
    }

    fun clearClipSelection(): Boolean {
        if (!selectingClips) return false
        if (confirmingClipDeletion) confirmingClipDeletion = false else resetClipSelection()
        buildTargets()
        invalidate()
        return true
    }

    private fun resetClipSelection() {
        selectingClips = false
        confirmingClipDeletion = false
        selectedClips.clear()
    }

    private fun haptic() {
        val effect = when (preferences.haptics) {
            1 -> HapticFeedbackConstants.KEYBOARD_TAP
            2 -> HapticFeedbackConstants.LONG_PRESS
            else -> return
        }
        performHapticFeedback(effect)
    }

    private fun resetPlacement() {
        localPlacement = null
        placement = geometry?.restore(null)
        onPlacement(profile, null, preferences.resetGeneration)
        requestLayout()
        invalidate()
    }

    fun stopInput() {
        emojiScroller.forceFinished(true)
        finishEmojiTouch()
        clipScroller.forceFinished(true)
        finishClipTouch()
        val start = dragStart
        val restore = grip != null && start != null && placement != start
        if (restore) placement = start
        // Also collapse the preview after a round trip back to the starting height.
        val collapse = heightPreview != null
        heightPreview = null
        previewDirty = false
        if (restore || collapse) requestLayout()
        clipboardPress.cancel()
        clearTypingLongPress()
        gestures.clear()
        typingTouches.clear()
        releasedKeys.clear()
        pressed = -1
        grip = null
        dragStart = null
        pointer = MotionEvent.INVALID_POINTER_ID
        toolPressed = 0
        invalidate()
    }

    override fun onDetachedFromWindow() {
        stopInput()
        closePanel()
        super.onDetachedFromWindow()
    }

    private fun dp(value: Float) = value * resources.displayMetrics.density

    private companion object {
        val letterActions = setOf(KeyAction.TEXT, KeyAction.HANGUL_JAMO, KeyAction.CONSONANT, KeyAction.VOWEL)
        val darkColors = Colors(
            panel = 0xff191b20.toInt(),
            key = 0xff353840.toInt(),
            utility = 0xff252831.toInt(),
            text = 0xfff3f3f7.toInt(),
            secondaryText = 0xffbcc0cc.toInt(),
            grip = 0xff878c9a.toInt(),
            accent = 0xffe0d4ff.toInt(),
            active = 0xff554573.toInt(),
            dialog = 0xff252831.toInt(),
            destructive = 0xffff929c.toInt()
        )
        val dayColors = Colors(
            panel = 0xffe9ebf1.toInt(),
            key = Color.WHITE,
            utility = 0xffd7dbe6.toInt(),
            text = 0xff232632.toInt(),
            secondaryText = 0xff565d6d.toInt(),
            grip = 0xff71798c.toInt(),
            accent = 0xff4e347c.toInt(),
            active = 0xffe5daf8.toInt(),
            dialog = Color.WHITE,
            destructive = 0xffad1d36.toInt()
        )
        const val KEY_TINT_HOLD_MS = 45L
        const val KEY_RETURN_MS = 145L
        const val KEY_RELEASE_MS = 240L
        const val RESET_ID = 1000
        const val SETTINGS_ID = 1001
        const val EMOJI_ID = 1003
        const val CLIPBOARD_ID = 1004
        const val QUICK_PASTE_ID = 1005
        const val QUICK_CLOSE_ID = 1006
    }
}
