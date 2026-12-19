package com.core.jellykeybd.keyboard

import android.graphics.RectF
import android.os.Build
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.widget.OverScroller
import kotlin.math.abs
import kotlin.math.roundToInt

internal fun MotionEvent.isCanceledPointerUp(): Boolean =
    Build.VERSION.SDK_INT >= 33 && flags and MotionEvent.FLAG_CANCELED != 0

/** Owns the pointer and velocity tracker from grid DOWN until release or cancellation. */
internal class PanelTouch(
    private val view: View,
    private val grid: RectF,
    private val scroller: OverScroller,
    private val scroll: () -> Float,
    private val limit: () -> Float,
    private val scrollTo: (Float) -> Unit,
    private val press: (Float, Float) -> Unit,
    private val release: (Float, Float, Long) -> Unit,
    private val cancelPress: () -> Unit
) {
    private val config = ViewConfiguration.get(view.context)
    private var pointer = MotionEvent.INVALID_POINTER_ID
    private var velocity: VelocityTracker? = null
    private var downX = 0f
    private var downY = 0f
    private var lastY = 0f
    private var dragging = false

    fun finish() {
        velocity?.recycle()
        velocity = null
        pointer = MotionEvent.INVALID_POINTER_ID
        cancelPress()
        view.invalidate()
    }

    fun handle(event: MotionEvent, enabled: Boolean): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            if (!enabled) return false
            val moving = !scroller.isFinished
            scroller.forceFinished(true)
            if (!grid.contains(event.x, event.y)) return false
            finish()
            pointer = event.getPointerId(0)
            downX = event.x
            downY = event.y
            lastY = downY
            dragging = moving
            if (!moving) press(downX, downY)
            velocity = VelocityTracker.obtain().also { it.addMovement(event) }
            view.invalidate()
            return true
        }
        if (pointer == MotionEvent.INVALID_POINTER_ID) return false
        velocity?.addMovement(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_MOVE -> {
                val index = event.findPointerIndex(pointer)
                if (index < 0) {
                    finish()
                    return true
                }
                val y = event.getY(index)
                if (!dragging && (abs(y - downY) > config.scaledTouchSlop ||
                        abs(event.getX(index) - downX) > config.scaledTouchSlop)) {
                    dragging = true
                    cancelPress()
                }
                if (dragging) scrollTo(scroll() + lastY - y)
                lastY = y
                view.invalidate()
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                dragging = true
                cancelPress()
                view.invalidate()
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                val index = event.actionIndex
                if (event.getPointerId(index) != pointer) return true
                if (!event.isCanceledPointerUp()) {
                    if (dragging) fling()
                    else release(event.getX(index), event.getY(index), event.eventTime - event.downTime)
                }
                finish()
            }
            MotionEvent.ACTION_CANCEL -> finish()
        }
        return true
    }

    private fun fling() {
        if (limit() <= 0f) return
        val tracker = velocity ?: return
        tracker.computeCurrentVelocity(1000, config.scaledMaximumFlingVelocity.toFloat())
        val speed = -tracker.getYVelocity(pointer)
        if (abs(speed) >= config.scaledMinimumFlingVelocity) {
            scroller.fling(0, scroll().roundToInt(), 0, speed.roundToInt(), 0, 0, 0, limit().roundToInt())
            view.postInvalidateOnAnimation()
        }
    }
}
