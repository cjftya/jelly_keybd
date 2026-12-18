package com.core.jellykeybd.geometry

import android.content.res.Configuration
import kotlin.math.roundToInt

data class SavedPlacement(val left: Float, val width: Float, val height: Float, val bottom: Float)

internal data class Placement(val left: Int, val width: Int, val height: Int, val bottom: Int) {
    fun fitHeight(availableHeight: Int): Placement {
        if (height + bottom <= availableHeight) return this
        val fittedHeight = height.coerceAtMost(availableHeight)
        return copy(height = fittedHeight, bottom = availableHeight - fittedHeight)
    }
}

internal enum class Grip { TOP, LEFT, RIGHT, TOP_LEFT, TOP_RIGHT, MOVE_HORIZONTAL }

// Reserve drawing room once. Keep the host's inset tied to the actual pre-drag
// height, which can be smaller than the saved height in multi-window mode.
internal class HeightPreview(private val initialHeight: Int, val extent: Int) {
    fun insetOffset(actualHeight: Int) = (actualHeight - initialHeight).coerceAtLeast(0)
}

internal class KeyboardGeometry(
    private val viewportWidth: Int,
    private val viewportHeight: Int,
    private val density: Float,
    navigationBottom: Int
) {
    private val maxExtent = (.62f * (viewportHeight - navigationBottom)).roundToInt().coerceAtLeast(1)
    private val minHeight = dp(180).coerceAtMost(maxExtent)
    // Give the portrait keyboard more breathing room without taking extra space in landscape.
    private val landscape = viewportWidth > viewportHeight
    private val defaultHeight = ((if (landscape) .35f else .39f) * viewportHeight).roundToInt()
        .coerceIn(minHeight, dp(if (landscape) 288 else 324).coerceAtMost(maxExtent))
    private val minWidth = dp(260).coerceAtMost(viewportWidth)

    fun beginHeightPreview(viewHeight: Int) = HeightPreview(viewHeight, maxExtent)

    fun restore(saved: SavedPlacement?): Placement {
        if (saved == null) {
            val width = dp(620).coerceAtMost(viewportWidth)
            return Placement((viewportWidth - width) / 2, width, defaultHeight, 0)
        }
        val width = (saved.width * viewportWidth).roundToInt().coerceIn(minWidth, viewportWidth)
        val height = (saved.height * viewportHeight).roundToInt().coerceIn(minHeight, maxExtent)
        val left = (saved.left * viewportWidth).roundToInt().coerceIn(0, viewportWidth - width)
        // Ignore the legacy vertical offset; resizing is always anchored to the bottom.
        return Placement(left, width, height, 0)
    }

    fun save(value: Placement, saved: SavedPlacement? = null, heightChanged: Boolean = true): SavedPlacement {
        // Changing width should preserve the requested height when it is temporarily limited.
        val height = if (heightChanged) value.height.toFloat() / viewportHeight
            else saved?.height ?: (defaultHeight.toFloat() / viewportHeight)
        return SavedPlacement(
            value.left.toFloat() / viewportWidth, value.width.toFloat() / viewportWidth,
            height, 0f
        )
    }

    fun drag(start: Placement, grip: Grip, dx: Int, dy: Int): Placement {
        if (grip == Grip.MOVE_HORIZONTAL) {
            return start.copy(left = (start.left + dx).coerceIn(0, viewportWidth - start.width), bottom = 0)
        }
        val right = start.left + start.width
        val left = when (grip) {
            Grip.LEFT, Grip.TOP_LEFT -> (start.left + dx).coerceIn(0, right - minWidth)
            else -> start.left
        }
        val newRight = when (grip) {
            Grip.RIGHT, Grip.TOP_RIGHT -> (right + dx).coerceIn(left + minWidth, viewportWidth)
            else -> right
        }
        val height = when (grip) {
            Grip.TOP, Grip.TOP_LEFT, Grip.TOP_RIGHT ->
                (start.height - dy).coerceIn(minHeight, maxExtent)
            else -> start.height
        }
        return start.copy(left = left, width = newRight - left, height = height, bottom = 0)
    }

    private fun dp(value: Int) = (value * density).roundToInt()
}

internal fun displayProfile(configuration: Configuration, widthDp: Int): String {
    val orientation = if (configuration.orientation == Configuration.ORIENTATION_LANDSCAPE) "landscape" else "portrait"
    // Width buckets also serve as a fallback for foldables that expose no posture to the IME.
    val form = when {
        configuration.smallestScreenWidthDp >= 720 -> "tablet"
        widthDp >= 600 && configuration.smallestScreenWidthDp >= 500 -> "expanded"
        widthDp < 380 -> "compact"
        else -> "standard"
    }
    return "${form}_$orientation"
}
