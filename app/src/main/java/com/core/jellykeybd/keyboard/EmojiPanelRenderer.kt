package com.core.jellykeybd.keyboard

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF

internal class EmojiPanelRenderer(
    private val dp: (Float) -> Float,
    private val icons: KeyboardIcons,
    private val renderer: KeyboardRenderer
) {
    private val scratch = RectF()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    fun draw(canvas: Canvas, colors: Colors, category: Int, targets: List<Target>,
             tabCount: Int, emojiGrid: RectF, emojiTap: Key?, emojiMaxScroll: Float, emojiScroll: Float) {
        for (index in 0 until tabCount) {
            val target = targets[index]
            val selected = target.key.value.toIntOrNull() == category
            if (selected) {
                scratch.set(target.bounds)
                scratch.inset(dp(3f), dp(4f))
                paint.color = colors.active
                canvas.drawRoundRect(scratch, dp(10f), dp(10f), paint)
            }
            icons.drawCategoryIcon(canvas, target.bounds, target.key.value.toInt(),
                if (selected) colors.accent else colors.secondaryText)
        }
        paint.color = colors.utility
        canvas.drawRect(emojiGrid.left, emojiGrid.top - dp(1f), emojiGrid.right, emojiGrid.top, paint)
        val saved = canvas.save()
        canvas.clipRect(emojiGrid)
        targets.forEach { target ->
            val bounds = target.emojiDrawBounds ?: return@forEach
            if (emojiTap == target.key) {
                scratch.set(bounds)
                scratch.inset(dp(4f), dp(4f))
                paint.color = colors.active
                canvas.drawRoundRect(scratch, dp(10f), dp(10f), paint)
            }
            renderer.label(canvas, target.key.label, bounds, colors.text, minOf(dp(27f), bounds.height() * .67f))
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
}
