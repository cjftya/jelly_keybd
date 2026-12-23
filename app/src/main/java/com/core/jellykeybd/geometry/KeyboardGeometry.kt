package com.core.jellykeybd.geometry

import android.content.res.Configuration
import kotlin.math.roundToInt

data class SavedPlacement(
    val left: Float,
    val width: Float,
    // Legacy viewport fraction, retained for compatibility with older settings.
    val height: Float,
    val bottom: Float,
    val heightDp: Float? = null
)

// Keep the latest gesture authoritative until an explicit settings reset.
internal class PlacementOverrides {
    private var generation = 0
    private val overrides = mutableMapOf<String, SavedPlacement?>()

    fun reconcile(persisted: Map<String, SavedPlacement>, generation: Int): Map<String, SavedPlacement> {
        if (this.generation != generation) {
            this.generation = generation
            overrides.clear()
        }
        return persisted.toMutableMap().apply {
            overrides.forEach { (profile, value) ->
                if (value == null) remove(profile) else put(profile, value)
            }
        }
    }

    fun record(profile: String, value: SavedPlacement?, generation: Int): Boolean {
        if (this.generation != generation) return false
        overrides[profile] = value
        return true
    }
}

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
    navigationBottom: Int,
    landscape: Boolean = viewportWidth > viewportHeight
) {
    private val maxExtent = (.62f * (viewportHeight - navigationBottom)).roundToInt().coerceAtLeast(1)
    private val minHeight = dp(180).coerceAtMost(maxExtent)
    // Do not recalculate the requested height when the window temporarily shrinks.
    private val defaultHeightDp = if (landscape) 288f else 324f
    private val defaultHeight = (defaultHeightDp * density).roundToInt().coerceIn(minHeight, maxExtent)
    private val minWidth = dp(260).coerceAtMost(viewportWidth)

    fun beginHeightPreview(viewHeight: Int) = HeightPreview(viewHeight, maxExtent)

    fun restore(saved: SavedPlacement?): Placement {
        if (saved == null) {
            val width = dp(620).coerceAtMost(viewportWidth)
            return Placement((viewportWidth - width) / 2, width, defaultHeight, 0)
        }
        val width = (saved.width * viewportWidth).roundToInt().coerceIn(minWidth, viewportWidth)
        val height = (requestedHeightDp(saved) * density).roundToInt().coerceIn(minHeight, maxExtent)
        val left = (saved.left * viewportWidth).roundToInt().coerceIn(0, viewportWidth - width)
        // Ignore the legacy vertical offset; resizing is always anchored to the bottom.
        return Placement(left, width, height, 0)
    }

    private fun requestedHeightDp(saved: SavedPlacement): Float =
        saved.heightDp ?: (saved.height * viewportHeight / density)

    // Convert once at the first measured viewport; do not migrate a clamped height.
    fun migrate(saved: SavedPlacement): SavedPlacement =
        if (saved.heightDp != null) saved else saved.copy(heightDp = requestedHeightDp(saved))

    fun save(value: Placement, saved: SavedPlacement? = null, heightChanged: Boolean = true): SavedPlacement {
        // Horizontal adjustments must never persist a temporarily clamped height.
        val heightDp = if (heightChanged) value.height / density
            else saved?.let(::requestedHeightDp) ?: defaultHeightDp
        return SavedPlacement(
            value.left.toFloat() / viewportWidth, value.width.toFloat() / viewportWidth,
            (heightDp * density / viewportHeight), 0f, heightDp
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
