package com.core.jellykeybd.keyboard

import com.core.jellykeybd.geometry.Grip
import com.core.jellykeybd.geometry.KeyboardGeometry
import com.core.jellykeybd.geometry.Placement
import kotlin.math.roundToInt

internal object KeyboardResizeController {
    fun drag(geometry: KeyboardGeometry?, start: Placement, current: Placement?, grip: Grip,
             dx: Float, dy: Float, touchSlop: Float): Placement? {
        val delta = if (grip == Grip.TOP) dy else dx
        if (current == start && kotlin.math.abs(delta) <= touchSlop) return null
        return geometry?.drag(start, grip, dx.roundToInt(), dy.roundToInt())
    }
}
