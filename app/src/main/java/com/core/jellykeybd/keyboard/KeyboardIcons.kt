package com.core.jellykeybd.keyboard

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import androidx.core.graphics.ColorUtils

internal data class Colors(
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

internal enum class ToolbarIcon { EMOJI, CLIPBOARD, RESET, SETTINGS }

internal class KeyboardIcons(private val dp: (Float) -> Float) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glyph = Path()
    private val glyphPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        strokeWidth = 1.8f
    }
    fun drawCategoryIcon(canvas: Canvas, bounds: RectF, category: Int, color: Int) {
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

    fun drawKeyIcon(canvas: Canvas, action: KeyAction, bounds: RectF, color: Int, shift: ShiftState, fontScale: Float) {
        val side = minOf(dp(26f) * fontScale, bounds.width() * .78f, bounds.height() * .72f)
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

    fun drawToolbarButton(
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
}
