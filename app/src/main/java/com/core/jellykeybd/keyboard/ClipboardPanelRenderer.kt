package com.core.jellykeybd.keyboard

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import com.core.jellykeybd.ime.ClipboardContent
import kotlin.math.roundToInt

internal class ClipboardPanelRenderer(
    private val dp: (Float) -> Float,
    private val renderer: KeyboardRenderer,
    private val isPinned: (ClipboardContent) -> Boolean
) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val scratch = RectF()
    private val imagePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val imageMask = Path()
    private val imageSource = Rect()

    fun drawTool(
        canvas: Canvas, target: Target, text: Int, accent: Int, utility: Int, down: Boolean,
        disabled: Boolean, selectingClips: Boolean, allClipsSelected: Boolean, selectedClips: Set<ClipboardContent>
    ) {
        val bounds = target.bounds
        val action = target.key.action
        val color = if (disabled) (text and 0x00ffffff) or 0x55000000 else text
        if (down && !disabled && action != KeyAction.PANEL_STATUS) {
            paint.color = utility
            canvas.drawRoundRect(bounds, dp(12f), dp(12f), paint)
        }
        if (action == KeyAction.PANEL_STATUS) {
            scratch.set(bounds)
            if (!selectingClips) scratch.right = minOf(scratch.right, scratch.left + dp(84f))
            renderer.label(canvas, target.key.label, scratch, if (selectingClips) accent else text, dp(15f))
            return
        }
        val selectAll = action == KeyAction.CLIPBOARD_SELECT_ALL
        if (selectAll) {
            scratch.set(bounds)
            scratch.left += dp(26f)
            scratch.right = minOf(bounds.right, scratch.left + dp(38f))
            renderer.label(canvas, target.key.label, scratch, text, dp(14f))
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

    fun drawClip(canvas: Canvas, target: Target, text: Int, accent: Int, scratch: RectF,
                 selectingClips: Boolean, selectedClips: Set<ClipboardContent>) {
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
}
