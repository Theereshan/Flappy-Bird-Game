package com.example.jbird

import android.graphics.*
import kotlin.math.*
import kotlin.random.Random

/**
 * Winter-night backdrop: sky (aurora, moon, stars) + three parallax layers + scrolling snow ground
 * + two depths of snowfall. Everything is baked ONCE into bitmaps when the surface size is known
 * (the old version rebuilt gradients and re-randomised tree ornaments every frame, which caused
 * flicker and GC stutter). Layers are seamless tiles, so scrolling never shows a join.
 */
class SceneRenderer {
    var worldW = 600f; private set
    private var scale = 1f
    private var sky: Bitmap? = null; private var far: Bitmap? = null; private var mid: Bitmap? = null
    private var near: Bitmap? = null; private var ground: Bitmap? = null
    private val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val dst = RectF()

    private class Flake(var x: Float, var y: Float, val z: Float, val ph: Float)
    private val flakes = ArrayList<Flake>()
    val ready get() = sky != null

    /** worldW = visible width in world units, scale = pixels per world unit. */
    fun build(worldW: Float, scale: Float) {
        if (ready && abs(worldW - this.worldW) < 0.5f && abs(scale - this.scale) < 0.001f) return
        release()
        this.worldW = worldW; this.scale = scale
        sky = bakeSky()
        far = bakeRidge(0.5f, FAR_TOP, FAR_BOTTOM, FAR_PAD, "#6178AD", "#D7E3F6", floatArrayOf(3f, 120f, 7f, 45f, 13f, 18f), 1, false, 0)
        mid = bakeRidge(0.75f, MID_TOP, MID_BOTTOM, MID_PAD, "#3B5689", "#C9D9F0", floatArrayOf(2f, 50f, 5f, 26f, 11f, 10f), 2, true, Color.parseColor("#2C4676"))
        near = bakeRidge(1f, NEAR_TOP, NEAR_BOTTOM, NEAR_PAD, "#1E3561", "#E6F0FB", floatArrayOf(2f, 22f, 4f, 12f), 3, true, Color.parseColor("#172A4E"))
        ground = bakeGround()
        flakes.clear()
        val r = Random(3)
        repeat(80) { flakes.add(Flake(r.nextFloat() * worldW, r.nextFloat() * GameConfig.WORLD_H, 0.25f + r.nextFloat() * 0.95f, r.nextFloat() * 6.28f)) }
    }

    /**
     * Drop the bitmaps and let the GC free them. Not recycle(): the RenderThread can still be drawing the
     * last frame that uses them, and drawing a recycled bitmap crashes.
     */
    fun release() {
        sky = null; far = null; mid = null; near = null; ground = null
    }

    private fun mk(w: Float, h: Float, res: Float): Pair<Bitmap, Canvas> {
        val bmp = Bitmap.createBitmap(max(1, ceil(w * scale * res).toInt()), max(1, ceil(h * scale * res).toInt()), Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp); c.scale(scale * res, scale * res)
        return bmp to c
    }

    private fun bakeSky(): Bitmap {
        val H = GameConfig.WORLD_H; val W = worldW
        val (bmp, c) = mk(W, H, 0.5f)
        val q = Paint(Paint.ANTI_ALIAS_FLAG)
        q.shader = LinearGradient(0f, 0f, 0f, H,
            intArrayOf(col("#0B1838"), col("#24457E"), col("#6C7FB4"), col("#E9B9A4"), col("#F7DCC8"), col("#F7DCC8")),
            floatArrayOf(0f, 0.35f, 0.62f, 0.78f, 0.9f, 1f), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, W, H, q); q.shader = null
        val r = Random(7)
        repeat(90) {
            val x = r.nextFloat() * W; val y = r.nextFloat() * H * 0.5f
            q.color = withAlpha(Color.WHITE, (1 - y / (H * 0.5f)) * (0.4f + r.nextFloat() * 0.6f))
            c.drawCircle(x, y, 0.6f + r.nextFloat() * 1.4f, q)
        }
        // aurora ribbons
        val path = Path()
        for (k in 0 until 3) {
            q.shader = LinearGradient(0f, 120f, 0f, 380f, intArrayOf(Color.TRANSPARENT, withAlpha(col(if (k == 1) "#B388FF" else "#69F0AE"), 0.16f - k * 0.03f), Color.TRANSPARENT), null, Shader.TileMode.CLAMP)
            path.reset(); path.moveTo(-50f, 260f + k * 30)
            var x = -50f
            while (x <= W + 50) { path.lineTo(x, 200f + k * 35 + sin(x * 0.008f + k * 1.7f) * 55f); x += 20f }
            x = W + 50
            while (x >= -50) { path.lineTo(x, 330f + k * 35 + sin(x * 0.008f + k * 1.7f + 0.6f) * 45f); x -= 20f }
            path.close(); c.drawPath(path, q)
        }
        // moon + halo
        val mx = W * 0.8f; val my = 420f
        q.shader = RadialGradient(mx, my, 170f, withAlpha(col("#FFF4DC"), 0.55f), Color.TRANSPARENT, Shader.TileMode.CLAMP)
        c.drawCircle(mx, my, 170f, q); q.shader = null
        q.color = col("#FFF6E0"); c.drawCircle(mx, my, 42f, q)
        q.color = Color.argb(89, 200, 190, 170)
        c.drawCircle(mx - 12, my - 8, 9f, q); c.drawCircle(mx + 10, my + 12, 7f, q); c.drawCircle(mx + 14, my - 14, 5f, q)
        return bmp
    }

    /** waves = [freq, amp, freq, amp, ...] with integer frequencies → seamless over TILE. */
    private fun bakeRidge(res: Float, top: Float, bottom: Float, pad: Float, colHex: String, snowHex: String, waves: FloatArray, seed: Int, trees: Boolean, treeCol: Int): Bitmap {
        val hgt = bottom - top
        // pad = transparent headroom above the band so peaks and tall pines aren't sliced off
        val (bmp, c) = mk(TILE, hgt + pad, res)
        c.translate(0f, pad)
        val color = col(colHex); val snow = col(snowHex)
        fun yAt(x: Float): Float {
            var y = hgt * 0.45f
            var i = 0
            while (i < waves.size) { val f = waves[i]; y -= sin(x / TILE * 2 * PI.toFloat() * f + seed * 1.3f + f) * waves[i + 1]; i += 2 }
            return y
        }
        val q = Paint(Paint.ANTI_ALIAS_FLAG)
        val ridge = Path().apply {
            moveTo(0f, hgt); var x = 0f
            while (x <= TILE) { lineTo(x, yAt(x)); x += 8f }
            lineTo(TILE, hgt); close()
        }
        q.shader = LinearGradient(0f, 0f, 0f, hgt, shade(color, 1.12f), shade(color, 0.85f), Shader.TileMode.CLAMP)
        c.drawPath(ridge, q); q.shader = null
        if (!trees) {
            c.save(); c.clipPath(ridge)
            val cap = Path(); var x = 0f
            cap.moveTo(0f, yAt(0f))
            while (x <= TILE) { cap.lineTo(x, yAt(x)); x += 8f }
            x = TILE
            while (x >= 0f) { cap.lineTo(x, yAt(x) + 28f + sin(x * 0.09f) * 10f); x -= 8f }
            cap.close(); q.color = snow; c.drawPath(cap, q)
            q.color = Color.argb(46, 20, 40, 90)
            x = 0f
            while (x < TILE) { val t = Path(); t.moveTo(x, yAt(x)); t.lineTo(x + 40, hgt); t.lineTo(x + 60, hgt); t.close(); c.drawPath(t, q); x += 60f }
            c.restore()
        } else {
            val r = Random(seed * 97)
            val n = (TILE / (if (seed == 3) 70f else 40f)).roundToInt()
            for (i in 0 until n) {
                val x = (i + r.nextFloat() * 0.6f) * TILE / n
                val s = (if (seed == 3) 1.5f else 0.85f) * (0.7f + r.nextFloat() * 0.6f)
                for (ox in floatArrayOf(0f, -TILE, TILE)) pine(c, q, x + ox, yAt(x) + 8f, s, treeCol, snow)
            }
        }
        q.shader = LinearGradient(0f, hgt * 0.5f, 0f, hgt, Color.argb(0, 220, 232, 250), Color.argb(if (seed == 1) 140 else 89, 220, 232, 250), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, TILE, hgt, q)
        return bmp
    }

    private fun pine(c: Canvas, q: Paint, x: Float, base: Float, s: Float, color: Int, snow: Int) {
        val h = 110f * s; val w = 46f * s
        q.shader = null; q.color = shade(color, 0.7f); c.drawRect(x - 3 * s, base - 8 * s, x + 3 * s, base + 6 * s, q)
        val t = Path()
        for (k in 0 until 4) {
            val ty = base - h + k * h * 0.22f; val bw = w * (0.45f + k * 0.2f); val bh = h * 0.34f
            t.reset(); t.moveTo(x, ty); t.lineTo(x + bw, ty + bh); t.lineTo(x - bw, ty + bh); t.close(); q.color = color; c.drawPath(t, q)
            t.reset(); t.moveTo(x, ty); t.lineTo(x + bw * 0.55f, ty + bh * 0.55f); t.quadTo(x + bw * 0.1f, ty + bh * 0.45f, x - bw * 0.15f, ty + bh * 0.62f)
            t.lineTo(x - bw * 0.5f, ty + bh * 0.5f); t.close(); q.color = snow; c.drawPath(t, q)
        }
    }

    private fun bakeGround(): Bitmap {
        val gw = GROUND_TILE; val h = GameConfig.WORLD_H - GameConfig.GROUND_Y + 20f; val gy = 10f
        val (bmp, c) = mk(gw, h, 1f)
        val q = Paint(Paint.ANTI_ALIAS_FLAG)
        q.shader = LinearGradient(0f, gy, 0f, h, intArrayOf(Color.WHITE, col("#E3F0FC"), col("#A9C6E6")), floatArrayOf(0f, 0.25f, 1f), Shader.TileMode.CLAMP)
        val path = Path(); path.moveTo(0f, gy); var x = 0f
        while (x <= gw) { path.lineTo(x, gy + sin(x / gw * 2 * PI.toFloat() * 3) * 3f + sin(x / gw * 2 * PI.toFloat() * 7) * 1.5f); x += 10f }
        path.lineTo(gw, 200f); path.lineTo(0f, 200f); path.close(); c.drawPath(path, q); q.shader = null
        q.style = Paint.Style.STROKE; q.strokeWidth = 2f; q.color = Color.argb(128, 120, 160, 210)
        path.reset(); x = 0f; path.moveTo(0f, gy + 12f)
        while (x <= gw) { path.lineTo(x, gy + 12f + sin(x / gw * 2 * PI.toFloat() * 3) * 3f); x += 10f }
        c.drawPath(path, q); q.style = Paint.Style.FILL
        val r = Random(11)
        repeat(40) {
            val blue = r.nextFloat() < 0.5f
            q.color = if (blue) Color.argb((128 + r.nextFloat() * 127).toInt(), 160, 195, 235) else Color.argb((128 + r.nextFloat() * 127).toInt(), 255, 255, 255)
            c.drawCircle(r.nextFloat() * gw, gy + 20f + r.nextFloat() * 80f, 1f + r.nextFloat() * 2.5f, q)
        }
        return bmp
    }

    fun update(dt: Float, wind: Float) {
        for (f in flakes) {
            f.y += (30f + 60f * f.z) * dt
            f.x += (sin(f.ph + f.y * 0.01f) * 20f - wind * 0.15f * f.z) * dt
            if (f.y > GameConfig.WORLD_H + 10f) { f.y = -10f; f.x = Random.nextFloat() * worldW }
            if (f.x < -10f) f.x += worldW + 20f
            if (f.x > worldW + 10f) f.x -= worldW + 20f
        }
    }

    /** Canvas must already be scaled to world units. */
    fun drawBack(c: Canvas, scroll: Float) {
        sky?.let { dst.set(0f, 0f, worldW, GameConfig.WORLD_H); c.drawBitmap(it, null, dst, p) }
        layer(c, far, scroll * 0.08f, FAR_TOP - FAR_PAD, FAR_BOTTOM, TILE)
        layer(c, mid, scroll * 0.22f, MID_TOP - MID_PAD, MID_BOTTOM, TILE)
        layer(c, near, scroll * 0.45f, NEAR_TOP - NEAR_PAD, NEAR_BOTTOM, TILE)
        p.color = Color.WHITE
        for (f in flakes) if (f.z < 0.75f) { p.alpha = ((0.3f + f.z * 0.6f) * 255).toInt(); c.drawCircle(f.x, f.y, 0.8f + f.z * 2f, p) }
        p.alpha = 255
    }

    fun drawGround(c: Canvas, scroll: Float) =
        layer(c, ground, scroll, GameConfig.GROUND_Y - 10f, GameConfig.WORLD_H + 10f, GROUND_TILE)

    fun drawFront(c: Canvas) {
        p.color = Color.WHITE
        for (f in flakes) if (f.z >= 0.75f) {
            val r = 1.6f + f.z * 2.2f
            p.alpha = 64; c.drawCircle(f.x, f.y, r * 1.8f, p)
            p.alpha = 230; c.drawCircle(f.x, f.y, r, p)
        }
        p.alpha = 255
    }

    private fun layer(c: Canvas, bmp: Bitmap?, off: Float, top: Float, bottom: Float, tile: Float) {
        bmp ?: return
        var x = -(off % tile); if (x > 0) x -= tile
        while (x < worldW) { dst.set(x, top, x + tile + 1f, bottom); c.drawBitmap(bmp, null, dst, p); x += tile }
    }

    private fun col(h: String) = Color.parseColor(h)

    companion object {
        const val TILE = 1200f
        const val GROUND_TILE = 600f
        const val FAR_TOP = 430f; const val FAR_BOTTOM = 800f
        const val MID_TOP = 560f; const val MID_BOTTOM = 860f
        const val NEAR_TOP = 660f; const val NEAR_BOTTOM = 900f
        // headroom = tallest peak/tree above the band (wave amplitude + tree height), rounded up
        const val FAR_PAD = 40f; const val MID_PAD = 90f; const val NEAR_PAD = 150f
    }
}
