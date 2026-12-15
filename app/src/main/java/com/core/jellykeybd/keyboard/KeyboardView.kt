package com.core.jellykeybd.keyboard

import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsets
import android.widget.Button
import android.widget.LinearLayout
import android.widget.PopupWindow
import androidx.core.view.ViewCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import androidx.customview.widget.ExploreByTouchHelper
import com.core.jellykeybd.data.KeyboardPreferences
import com.core.jellykeybd.data.KeyboardTheme
import com.core.jellykeybd.geometry.Grip
import com.core.jellykeybd.geometry.KeyboardGeometry
import com.core.jellykeybd.geometry.Placement
import com.core.jellykeybd.geometry.SavedPlacement
import com.core.jellykeybd.geometry.displayProfile
import kotlin.math.roundToInt

internal class KeyboardView(
    context: Context,
    private val onKey: (Key) -> Unit,
    private val onSettings: () -> Unit,
    private val onPlacement: (String, SavedPlacement?, Int) -> Unit
) : View(context) {
    private data class Target(val bounds: RectF, val key: Key)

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
    private val panel = Rect()
    private val toolbar = RectF()
    private val reset = RectF()
    private val settings = RectF()
    private val picker = RectF()
    private val move = RectF()
    private val scratch = RectF()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val targets = mutableListOf<Target>()
    private var rows = keyboardRows(KeyboardMode(), false, "↵")
    private var punctuationPopup: PopupWindow? = null
    private var pressed = -1
    private var toolPressed = 0
    private var grip: Grip? = null
    private var dragStart: Placement? = null
    private var downX = 0f
    private var downY = 0f
    private var pointer = MotionEvent.INVALID_POINTER_ID
    private var consumedPress = false

    private val longPress = object : Runnable {
        override fun run() {
            val key = targets.getOrNull(pressed)?.key ?: return
            val alternate = key.alternate
            if (alternate != null) {
                consumedPress = true
                onKey(Key(alternate))
            } else if (key.action == KeyAction.DELETE) {
                consumedPress = true
                onKey(key)
                postDelayed(this, 65)
            }
        }
    }

    private val accessibility = object : ExploreByTouchHelper(this) {
        override fun getVirtualViewAt(x: Float, y: Float): Int = when {
            reset.contains(x, y) -> RESET_ID
            settings.contains(x, y) -> SETTINGS_ID
            picker.contains(x, y) -> PICKER_ID
            else -> targets.indexOfFirst { it.bounds.contains(x, y) }.takeIf { it >= 0 } ?: INVALID_ID
        }

        override fun getVisibleVirtualViews(ids: MutableList<Int>) {
            ids.addAll(targets.indices)
            if (!panel.isEmpty) {
                ids.add(RESET_ID)
                ids.add(SETTINGS_ID)
                ids.add(PICKER_ID)
            }
        }

        @Suppress("DEPRECATION") // ExploreByTouchHelper 1.1.0 requires parent-relative bounds.
        override fun onPopulateNodeForVirtualView(id: Int, node: AccessibilityNodeInfoCompat) {
            val target = targets.getOrNull(id)
            val bounds = when (id) {
                RESET_ID -> reset
                SETTINGS_ID -> settings
                PICKER_ID -> picker
                else -> target?.bounds ?: RectF()
            }
            val rectangle = Rect()
            bounds.roundOut(rectangle)
            node.setBoundsInParent(rectangle)
            node.contentDescription = when (id) {
                RESET_ID -> "키보드 크기와 위치 초기화"
                SETTINGS_ID -> "키보드 설정"
                PICKER_ID -> "입력기 선택"
                else -> when (target?.key?.action) {
                    KeyAction.DELETE -> "삭제"
                    KeyAction.ENTER -> if (target.key.label == "↵") "줄바꿈" else target.key.label
                    KeyAction.SHIFT -> "대문자 전환"
                    KeyAction.SPACE -> "공백"
                    KeyAction.NEXT_SYMBOL_PAGE -> "기호 페이지 ${target.key.label}, 다음 페이지"
                    KeyAction.PUNCTUATION -> "빠른 구두점"
                    KeyAction.RETURN_TO_LETTERS -> "문자 키보드로 돌아가기"
                    else -> target?.key?.label ?: ""
                }
            }
            node.className = "android.widget.Button"
            node.isClickable = true
            node.addAction(AccessibilityNodeInfoCompat.ACTION_CLICK)
            target?.key?.alternate?.let { alternate ->
                node.isLongClickable = true
                node.addAction(AccessibilityNodeInfoCompat.AccessibilityActionCompat(
                    AccessibilityNodeInfoCompat.ACTION_LONG_CLICK, "$alternate 입력"
                ))
            }
        }

        override fun onPerformActionForVirtualView(id: Int, action: Int, arguments: android.os.Bundle?): Boolean {
            if (action == AccessibilityNodeInfoCompat.ACTION_LONG_CLICK) {
                val alternate = targets.getOrNull(id)?.key?.alternate ?: return false
                onKey(Key(alternate))
                return true
            }
            if (action != AccessibilityNodeInfoCompat.ACTION_CLICK) return false
            when (id) {
                RESET_ID -> resetPlacement()
                SETTINGS_ID -> onSettings()
                PICKER_ID -> openInputPicker()
                else -> activate(targets.getOrNull(id) ?: return false)
            }
            return true
        }
    }

    init {
        ViewCompat.setAccessibilityDelegate(this, accessibility)
    }

    fun setBoard(mode: KeyboardMode, shifted: Boolean, enterLabel: String) {
        punctuationPopup?.dismiss()
        rows = keyboardRows(mode, shifted, enterLabel)
        buildTargets()
        invalidate()
    }

    fun setPreferences(value: KeyboardPreferences) {
        val saved = value.placements[profile]
        val changed = saved != preferences.placements[profile] || value.resetGeneration != preferences.resetGeneration
        if (value.resetGeneration != preferences.resetGeneration) {
            stopInput()
            localPlacement = saved
        }
        preferences = value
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
            .takeIf { it > 0 } ?: resources.displayMetrics.heightPixels
        // The IME decor may already pad its input frame for the system bars.
        val parentView = parent as? View
        val left = (systemLeft - (parentView?.paddingLeft ?: 0)).coerceAtLeast(0)
        val right = (systemRight - (parentView?.paddingRight ?: 0)).coerceAtLeast(0)
        val bottom = (systemBottom - (parentView?.paddingBottom ?: 0)).coerceAtLeast(0)
        val effectiveWidth = (availableWidth - left - right).coerceAtLeast(1)
        val currentProfile = displayProfile(configuration, (effectiveWidth / density).roundToInt())
        if (profile != currentProfile || viewportWidth != effectiveWidth ||
            viewportHeight != availableHeight || navigationBottom != bottom ||
            safeLeft != left || safeRight != right
        ) {
            if (profile != currentProfile) localPlacement = preferences.placements[currentProfile]
            profile = currentProfile
            viewportWidth = effectiveWidth
            viewportHeight = availableHeight
            navigationBottom = bottom
            safeLeft = left
            safeRight = right
            geometry = KeyboardGeometry(effectiveWidth, availableHeight, density, bottom)
            placement = geometry?.restore(localPlacement)
        }
        val current = checkNotNull(placement)
        val desired = current.height + current.bottom + navigationBottom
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
        val current = placement ?: return
        val bottom = (height - navigationBottom - current.bottom).coerceAtLeast(0)
        if (bottom == 0 || width == 0) {
            panel.setEmpty()
            targets.clear()
            return
        }
        panel.set(current.left + safeLeft, (bottom - current.height).coerceAtLeast(0),
            current.left + safeLeft + current.width, bottom)
        val edge = dp(12f)
        val toolHeight = dp(36f)
        toolbar.set(panel.left + edge, panel.top.toFloat(), panel.right - edge, panel.top + toolHeight)
        val actionWidth = dp(42f)
        reset.set(toolbar.left, toolbar.top, toolbar.left + actionWidth, toolbar.bottom)
        picker.set(reset.right, toolbar.top, reset.right + actionWidth, toolbar.bottom)
        settings.set(toolbar.right - actionWidth, toolbar.top, toolbar.right, toolbar.bottom)
        move.set(toolbar.centerX() - dp(34f), toolbar.top, toolbar.centerX() + dp(34f), toolbar.bottom)
        val heightWeight = rows.sumOf { it.heightWeight.toDouble() }.toFloat()
        val heightUnit = (panel.bottom - toolbar.bottom - dp(4f)).coerceAtLeast(1f) / heightWeight
        targets.clear()
        var y = toolbar.bottom
        for (row in rows) {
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
        accessibility.invalidateRoot()
    }

    override fun onDraw(canvas: Canvas) {
        val dark = when (preferences.theme) {
            KeyboardTheme.DARK -> true
            KeyboardTheme.LIGHT -> false
            KeyboardTheme.SYSTEM -> resources.configuration.uiMode and
                Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        }
        val text = if (dark) 0xfff3ecfa.toInt() else 0xff221c30.toInt()
        val keyColor = if (dark) 0xff282338.toInt() else Color.WHITE
        val utility = if (dark) 0xff3f3456.toInt() else 0xffe2d9f3.toInt()
        val accent = if (dark) 0xffd7c5ff.toInt() else 0xff51378b.toInt()
        paint.color = if (dark) 0xff181523.toInt() else 0xfff1edf7.toInt()
        scratch.set(panel)
        canvas.drawRoundRect(scratch, dp(14f), dp(14f), paint)
        paint.color = accent
        val center = move.centerX()
        canvas.drawRoundRect(center - dp(17f), move.centerY() - dp(2f),
            center + dp(17f), move.centerY() + dp(2f), dp(2f), dp(2f), paint)
        drawEdgeGrip(canvas, panel.left + dp(6f))
        drawEdgeGrip(canvas, panel.right - dp(6f))
        label(canvas, "↺", reset, accent, dp(20f))
        label(canvas, "⚙", settings, accent, dp(19f))
        label(canvas, "◎", picker, accent, dp(19f))
        targets.forEachIndexed { index, target ->
            val action = target.key.action
            val primary = action == KeyAction.TEXT || action == KeyAction.CONSONANT ||
                action == KeyAction.VOWEL || action == KeyAction.SPACE
            paint.color = when {
                index == pressed -> if (dark) 0xff615084.toInt() else 0xffd1c0f5.toInt()
                primary -> keyColor
                else -> utility
            }
            scratch.set(target.bounds)
            scratch.inset(dp(2f), dp(2f))
            canvas.drawRoundRect(scratch, dp(8f), dp(8f), paint)
            val size = if (primary) dp(20f) else dp(15f)
            label(canvas, target.key.label, target.bounds, text,
                minOf(size * preferences.fontScale, target.bounds.height() * .6f))
            target.key.alternate?.let { alternate ->
                paint.color = if (dark) 0xffb8adc8.toInt() else 0xff645d70.toInt()
                paint.textSize = minOf(dp(10f), target.bounds.height() * .26f)
                paint.textAlign = Paint.Align.RIGHT
                canvas.drawText(alternate, scratch.right - dp(5f), scratch.top + dp(3f) - paint.ascent(), paint)
            }
        }
    }

    private fun drawEdgeGrip(canvas: Canvas, x: Float) {
        canvas.drawCircle(x, panel.top + dp(10f), dp(1.5f), paint)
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
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (!panel.contains(event.x.toInt(), event.y.toInt())) return false
                pointer = event.getPointerId(0)
                downX = event.rawX
                downY = event.rawY
                val edge = dp(12f)
                val top = event.y < toolbar.bottom
                grip = when {
                    event.x < panel.left + edge -> if (top) Grip.TOP_LEFT else Grip.LEFT
                    event.x > panel.right - edge -> if (top) Grip.TOP_RIGHT else Grip.RIGHT
                    move.contains(event.x, event.y) -> Grip.MOVE
                    event.y < panel.top + dp(8f) -> Grip.TOP
                    reset.contains(event.x, event.y) || settings.contains(event.x, event.y) ||
                        picker.contains(event.x, event.y) -> null
                    top -> Grip.TOP
                    else -> null
                }
                dragStart = placement
                toolPressed = when {
                    grip != null -> 0
                    reset.contains(event.x, event.y) -> RESET_ID
                    settings.contains(event.x, event.y) -> SETTINGS_ID
                    picker.contains(event.x, event.y) -> PICKER_ID
                    else -> 0
                }
                pressed = targets.indexOfFirst { it.bounds.contains(event.x, event.y) }
                consumedPress = false
                if (pressed >= 0) {
                    haptic()
                    val key = targets[pressed].key
                    if (preferences.repeatDelete && key.action == KeyAction.DELETE) {
                        postDelayed(longPress, 380)
                    } else if (key.alternate != null) {
                        postDelayed(longPress, 450)
                    }
                }
                invalidate()
            }
            MotionEvent.ACTION_MOVE -> {
                if (event.getPointerId(0) != pointer) return true
                val action = grip
                val start = dragStart
                if (action != null && start != null) {
                    val next = geometry?.drag(start, action, (event.rawX - downX).roundToInt(),
                        (event.rawY - downY).roundToInt())
                    if (next != null && placement != next) {
                        val changedHeight = placement?.let { it.height + it.bottom } != next.height + next.bottom
                        placement = next
                        if (changedHeight) requestLayout() else buildTargets()
                        invalidate()
                    }
                } else if (targets.getOrNull(pressed)?.bounds?.contains(event.x, event.y) == false) {
                    pressed = -1
                    removeCallbacks(longPress)
                    invalidate()
                }
            }
            MotionEvent.ACTION_UP -> {
                val target = targets.getOrNull(pressed)?.takeIf { it.bounds.contains(event.x, event.y) }
                val moved = placement != dragStart && grip != null
                if (moved) {
                    val current = checkNotNull(placement)
                    localPlacement = geometry?.save(current)
                    onPlacement(profile, localPlacement, preferences.resetGeneration)
                } else if (toolPressed == RESET_ID && reset.contains(event.x, event.y)) {
                    resetPlacement()
                } else if (toolPressed == SETTINGS_ID && settings.contains(event.x, event.y)) {
                    onSettings()
                } else if (toolPressed == PICKER_ID && picker.contains(event.x, event.y)) {
                    openInputPicker()
                } else if (target != null && !consumedPress) {
                    stopInput()
                    activate(target)
                    return true
                }
                stopInput()
            }
            MotionEvent.ACTION_POINTER_UP -> {
                if (event.getPointerId(event.actionIndex) == pointer) cancelGesture()
            }
            MotionEvent.ACTION_CANCEL -> cancelGesture()
        }
        return true
    }

    private fun activate(target: Target) {
        if (target.key.action != KeyAction.PUNCTUATION) {
            onKey(target.key)
            return
        }
        if (!isAttachedToWindow) return
        punctuationPopup?.dismiss()

        val choices = target.key.value
        val keyWidth = dp(48f).roundToInt().coerceAtMost((panel.width() / choices.length).coerceAtLeast(1))
        val popupWidth = keyWidth * choices.length
        val popupHeight = dp(48f).roundToInt()
        val buttons = LinearLayout(context)
        val popup = PopupWindow(buttons, popupWidth, popupHeight, false)
        popup.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        popup.isOutsideTouchable = true
        popup.elevation = dp(4f)
        popup.setOnDismissListener {
            if (punctuationPopup === popup) punctuationPopup = null
        }
        for (choice in choices) {
            val button = Button(context).apply {
                text = choice.toString()
                minWidth = 0
                minimumWidth = 0
                setPadding(0, 0, 0, 0)
                setOnClickListener {
                    popup.dismiss()
                    onKey(Key(choice.toString()))
                }
            }
            buttons.addView(button, LinearLayout.LayoutParams(keyWidth, popupHeight))
        }
        val x = (target.bounds.right.roundToInt() - popupWidth).coerceAtLeast(panel.left)
        val y = target.bounds.top.roundToInt() - height - popupHeight
        punctuationPopup = popup
        popup.showAsDropDown(this, x, y, Gravity.LEFT)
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

    private fun openInputPicker() {
        onKey(Key("◎", KeyAction.PICKER))
    }

    private fun cancelGesture() {
        if (grip != null) {
            placement = dragStart
            requestLayout()
        }
        stopInput()
    }

    fun stopInput() {
        punctuationPopup?.dismiss()
        removeCallbacks(longPress)
        pressed = -1
        grip = null
        dragStart = null
        pointer = MotionEvent.INVALID_POINTER_ID
        toolPressed = 0
        invalidate()
    }

    override fun onDetachedFromWindow() {
        cancelGesture()
        super.onDetachedFromWindow()
    }

    private fun dp(value: Float) = value * resources.displayMetrics.density

    private companion object {
        const val RESET_ID = 1000
        const val SETTINGS_ID = 1001
        const val PICKER_ID = 1002
    }
}
