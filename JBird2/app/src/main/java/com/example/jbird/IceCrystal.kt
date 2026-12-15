package com.example.jbird

import kotlin.random.Random

/**
 * One pair of ice pillars with a gap. The collision polygons are EXACTLY the outline that is drawn
 * (a rectangle with bevelled corners), so a hit always looks like a hit.
 */
class IceCrystal(var x: Float, val gapY: Float, val gap: Float, val seed: Int) {
    var passed = false
    val top get() = gapY - gap / 2f
    val bottom get() = gapY + gap / 2f

    // x,y pairs. Rebuilt in place every frame (no allocations in the game loop).
    val topPoly = FloatArray(12)
    val bottomPoly = FloatArray(12)
    val cracks: List<FloatArray> = Random(seed).let { r -> List(4) { floatArrayOf(r.nextFloat(), r.nextFloat(), r.nextFloat()) } }

    init { rebuild() }

    fun move(dx: Float) { x += dx; rebuild() }

    private fun rebuild() {
        val w = GameConfig.PILLAR_WIDTH; val b = GameConfig.PILLAR_BEVEL; val t = top; val bt = bottom
        val g = GameConfig.GROUND_Y
        topPoly.put(x, -60f, x + w, -60f, x + w, t - b, x + w - b, t, x + b, t, x, t - b)
        bottomPoly.put(x, bt + b, x + b, bt, x + w - b, bt, x + w, bt + b, x + w, g + 60f, x, g + 60f)
    }

    private fun FloatArray.put(vararg v: Float) { for (i in v.indices) this[i] = v[i] }

    fun isOffScreen() = x + GameConfig.PILLAR_WIDTH < -40f

    fun collidesWith(cx: Float, cy: Float, r: Float) =
        circleHitsPolygon(cx, cy, r, topPoly) || circleHitsPolygon(cx, cy, r, bottomPoly)

    companion object {
        /** Circle vs convex/concave polygon: centre inside, or any edge closer than r. */
        fun circleHitsPolygon(cx: Float, cy: Float, r: Float, p: FloatArray): Boolean {
            val n = p.size / 2
            var inside = false
            var j = n - 1
            for (i in 0 until n) {
                val xi = p[i * 2]; val yi = p[i * 2 + 1]; val xj = p[j * 2]; val yj = p[j * 2 + 1]
                if ((yi > cy) != (yj > cy) && cx < (xj - xi) * (cy - yi) / (yj - yi) + xi) inside = !inside
                j = i
            }
            if (inside) return true
            j = n - 1
            for (i in 0 until n) {
                val ax = p[j * 2]; val ay = p[j * 2 + 1]; val bx = p[i * 2]; val by = p[i * 2 + 1]
                val dx = bx - ax; val dy = by - ay
                val len2 = dx * dx + dy * dy
                val t = if (len2 == 0f) 0f else (((cx - ax) * dx + (cy - ay) * dy) / len2).coerceIn(0f, 1f)
                val px = ax + dx * t - cx; val py = ay + dy * t - cy
                if (px * px + py * py < r * r) return true
                j = i
            }
            return false
        }
    }
}

/** Collectable gem that floats in the middle of some gaps. */
class Gem(var x: Float, val y: Float) { var taken = false }
