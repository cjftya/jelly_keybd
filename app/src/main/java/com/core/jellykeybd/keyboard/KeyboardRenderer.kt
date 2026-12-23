package com.core.jellykeybd.keyboard

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.text.StaticLayout
import com.core.jellykeybd.geometry.Grip
import com.core.jellykeybd.ime.ClipboardContent

internal data class Target(
    val bounds: RectF,
    val key: Key,
    val clip: ClipboardContent? = null,
    val preview: StaticLayout? = null,
    val emojiDrawBounds: RectF? = null,
    val clipDrawBounds: RectF? = null
)

internal class KeyboardRenderer(private val dp: (Float) -> Float, private val paint: Paint) {
    private val scratch = RectF()

    fun drawFrame(canvas: Canvas, panel: Rect, toolbar: RectF, colors: Colors, grip: Grip?) {
        val accent = colors.accent
        paint.color = colors.panel
        scratch.set(panel)
        canvas.drawRoundRect(scratch, dp(14f), dp(14f), paint)
        // The centered grip belongs to the top edge, not the toolbar.
        paint.color = when (grip) {
            Grip.TOP -> accent
            else -> colors.grip
        }
        val center = panel.exactCenterX()
        val handleY = (panel.top + toolbar.top) / 2f
        val handleRadius = minOf(dp(14f), panel.width() / 2f)
        canvas.drawRoundRect(center - handleRadius, handleY - dp(1f),
            center + handleRadius, handleY + dp(1f), dp(1f), dp(1f), paint)
        paint.color = if (grip != null && grip != Grip.TOP && grip != Grip.MOVE_HORIZONTAL) accent else colors.grip
        drawEdgeGrip(canvas, panel, toolbar, panel.left + dp(6f))
        drawEdgeGrip(canvas, panel, toolbar, panel.right - dp(6f))
    }

    private fun drawEdgeGrip(canvas: Canvas, panel: Rect, toolbar: RectF, x: Float) {
        canvas.drawCircle(x, (panel.top + toolbar.top) / 2f, dp(1.5f), paint)
        canvas.drawRoundRect(x - dp(1f), panel.exactCenterY() - dp(12f), x + dp(1f),
            panel.exactCenterY() + dp(12f), dp(1f), dp(1f), paint)
    }

    fun label(canvas: Canvas, label: String, bounds: RectF, color: Int, size: Float) {
        paint.color = color
        paint.typeface = Typeface.DEFAULT
        paint.textAlign = Paint.Align.CENTER
        paint.textSize = size
        val available = (bounds.width() - dp(6f)).coerceAtLeast(1f)
        val labelWidth = paint.measureText(label)
        if (labelWidth > available) paint.textSize *= available / labelWidth
        canvas.drawText(label, bounds.centerX(), bounds.centerY() - (paint.ascent() + paint.descent()) / 2, paint)
    }

}
