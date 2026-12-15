package com.example.jbird

import android.graphics.*
import kotlin.math.*
import kotlin.random.Random

private val TAU = (PI * 2).toFloat()

/** Lighten (f > 1, toward white) or darken (f < 1) a colour. */
fun shade(color: Int, f: Float): Int {
    var r = Color.red(color).toFloat(); var g = Color.green(color).toFloat(); var b = Color.blue(color).toFloat()
    if (f >= 1f) { r += (255 - r) * (f - 1); g += (255 - g) * (f - 1); b += (255 - b) * (f - 1) } else { r *= f; g *= f; b *= f }
    return Color.argb(Color.alpha(color), r.toInt().coerceIn(0, 255), g.toInt().coerceIn(0, 255), b.toInt().coerceIn(0, 255))
}

fun withAlpha(color: Int, a: Float) = Color.argb((a.coerceIn(0f, 1f) * 255).toInt(), Color.red(color), Color.green(color), Color.blue(color))

/**
 * Per-bird animation state: wing beat, blinking, a physics-simulated scarf tail and a lagging Santa-hat tip.
 */
class BirdAnim {
    var t = 0f
    var wing = 0f            // 1 → 0 over one down-stroke after a flap
    var blink = 0f
    private var nextBlink = 2f
    var santaLag = 0f
    val scarfX = FloatArray(SCARF_N); val scarfY = FloatArray(SCARF_N)
    private val prevX = FloatArray(SCARF_N); private val prevY = FloatArray(SCARF_N)
    private var scarfInit = false

    fun flap() { wing = 1f }

    fun update(dt: Float, vy: Float) {
        t += dt
        wing = max(0f, wing - dt / 0.26f)
        nextBlink -= dt
        if (nextBlink <= 0f) { blink = 1f; nextBlink = 2f + Random.nextFloat() * 3f }
        blink = max(0f, blink - dt / 0.14f)
        santaLag += ((-vy / 900f).coerceIn(-0.6f, 0.6f) - santaLag) * min(1f, dt * 6f)
    }

    /** Verlet rope anchored at the neck (world coords). wind = scroll speed blowing the scarf back. */
    fun updateScarf(dt: Float, ax: Float, ay: Float, r: Float, wind: Float) {
        val seg = 0.2f * r
        if (!scarfInit) {
            for (i in 0 until SCARF_N) { scarfX[i] = ax - i * seg; scarfY[i] = ay; prevX[i] = scarfX[i]; prevY[i] = ay }
            scarfInit = true
        }
        scarfX[0] = ax; scarfY[0] = ay; prevX[0] = ax; prevY[0] = ay
        val g = 420f * (r / 34f)
        val flutter = sin(t * 13f)
        for (i in 1 until SCARF_N) {
            val vx = (scarfX[i] - prevX[i]) * 0.96f; val vy = (scarfY[i] - prevY[i]) * 0.96f
            prevX[i] = scarfX[i]; prevY[i] = scarfY[i]
            scarfX[i] += vx - wind * dt * dt * 30f
            scarfY[i] += vy + g * dt * dt + flutter * sin(t * 9f + i) * 0.12f * (r / 34f) * i * 0.3f
        }
        repeat(4) {
            for (i in 1 until SCARF_N) {
                val dx = scarfX[i] - scarfX[i - 1]; val dy = scarfY[i] - scarfY[i - 1]
                val d = max(1e-4f, sqrt(dx * dx + dy * dy)); val f = (d - seg) / d
                if (i == 1) { scarfX[i] -= dx * f; scarfY[i] -= dy * f }
                else { scarfX[i - 1] += dx * f * 0.5f; scarfY[i - 1] += dy * f * 0.5f; scarfX[i] -= dx * f * 0.5f; scarfY[i] -= dy * f * 0.5f }
            }
        }
    }

    companion object { const val SCARF_N = 8 }
}

/**
 * Draws the bird and everything it wears. Shared by the game, the menu, the wardrobe preview and
 * the shop thumbnails so they always match. All bird geometry is in local units (body radius = 1);
 * the canvas is scaled by the bird's size, so outfits scale perfectly with the bird.
 */
class BirdRenderer {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val s = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val path = Path(); private val path2 = Path(); private val seg = Path()
    private val pm = PathMeasure()
    private val oval = RectF()

    // Shaders depend only on colours (geometry is in fixed local units) → build once per outfit.
    private var cached: BirdCustomization? = null
    private lateinit var shBody: Shader; private lateinit var shBelly: Shader; private lateinit var shTail: Shader
    private lateinit var shWing: Shader; private lateinit var shIris: Shader; private lateinit var shBeakU: Shader
    private lateinit var shBeakL: Shader; private var shCoat: Shader? = null; private var shBoot: Shader? = null
    private var shHat: Shader? = null; private var shHatCuff: Shader? = null; private var shGoggle: Shader? = null

    private fun prepare(c: BirdCustomization) {
        if (cached == c) return
        val body = c.body.c1; val light = c.body.c2
        shBody = RadialGradient(-0.35f, -0.45f, 1.45f, intArrayOf(shade(light, 1.08f), body, shade(body, 0.62f)), floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP)
        shBelly = RadialGradient(0.3f, 0.45f, 0.85f, intArrayOf(shade(light, 1.25f), withAlpha(Color.WHITE, 0f)), null, Shader.TileMode.CLAMP)
        shTail = LinearGradient(-0.6f, 0f, 0f, 0f, shade(body, 0.55f), shade(body, 0.9f), Shader.TileMode.CLAMP)
        val wingBase = if (c.coat > 0) Catalog.coats[c.coat].c1 else body
        shWing = LinearGradient(0f, -0.3f, -0.6f, 0.5f, shade(wingBase, 1.12f), shade(wingBase, 0.72f), Shader.TileMode.CLAMP)
        shIris = RadialGradient(0.52f, -0.26f, 0.17f, Color.parseColor("#6B4A2B"), Color.parseColor("#24170C"), Shader.TileMode.CLAMP)
        shBeakU = LinearGradient(0.85f, -0.15f, 1.4f, 0.1f, Color.parseColor("#FFC857"), Color.parseColor("#F08C1A"), Shader.TileMode.CLAMP)
        shBeakL = LinearGradient(0.85f, 0.05f, 1.25f, 0.2f, Color.parseColor("#F5A623"), Color.parseColor("#D9730D"), Shader.TileMode.CLAMP)
        shCoat = if (c.coat > 0) Catalog.coats[c.coat].c1.let { LinearGradient(-1f, 0f, 1f, 1f, shade(it, 1.15f), shade(it, 0.7f), Shader.TileMode.CLAMP) } else null
        shBoot = if (c.boots > 0) Catalog.boots[c.boots].c1.let { LinearGradient(-0.15f, 0.1f, 0.25f, 0.5f, shade(it, 1.2f), shade(it, 0.75f), Shader.TileMode.CLAMP) } else null
        val hat = Catalog.hats[c.hat].c1
        shHat = when (c.hatStyle) {
            HatStyle.TOP_HAT -> LinearGradient(-0.45f, 0f, 0.45f, 0f, intArrayOf(Color.parseColor("#3A3A3A"), Color.parseColor("#1A1A1A"), Color.BLACK), floatArrayOf(0f, 0.35f, 1f), Shader.TileMode.CLAMP)
            HatStyle.CROWN -> LinearGradient(0f, -0.6f, 0f, 0.1f, intArrayOf(Color.parseColor("#FFE57F"), Color.parseColor("#FFC107"), Color.parseColor("#C68A00")), floatArrayOf(0f, 0.6f, 1f), Shader.TileMode.CLAMP)
            HatStyle.NONE, HatStyle.EAR_MUFFS, HatStyle.ANTLERS -> null
            else -> LinearGradient(-0.6f, -0.7f, 0.6f, 0.1f, shade(hat, 1.25f), shade(hat, 0.75f), Shader.TileMode.CLAMP)
        }
        shHatCuff = LinearGradient(0f, -0.05f, 0f, 0.2f, shade(hat, 1.05f), shade(hat, 0.65f), Shader.TileMode.CLAMP)
        shGoggle = LinearGradient(0.22f, -0.47f, 0.82f, -0.07f, intArrayOf(Color.parseColor("#FFB74D"), Color.parseColor("#FF5E7E"), Color.parseColor("#7C4DFF")), null, Shader.TileMode.CLAMP)
        cached = c.copy()
    }

    // ------------------------------------------------------------------ main entry
    fun draw(canvas: Canvas, c: BirdCustomization, an: BirdAnim, x: Float, y: Float, r: Float, angleDeg: Float, shadow: Boolean = true) {
        prepare(c)
        val body = c.body.c1
        if (c.scarf > 0) scarfTail(canvas, Catalog.scarves[c.scarf], an, r)
        canvas.save()
        canvas.translate(x, y); canvas.rotate(angleDeg); canvas.scale(r, r)
        if (shadow) { p.shader = null; p.color = Color.argb(46, 5, 15, 40); canvas.drawOval(0.08f - 1.05f, 0.14f - 0.95f, 0.08f + 1.05f, 0.14f + 0.95f, p) }
        legs(canvas, c, an)
        tail(canvas, body)
        farWing(canvas, c, an)
        // body + belly + texture, clipped to the body outline
        bodyPath(); p.shader = shBody; canvas.drawPath(path, p); p.shader = null
        canvas.save(); canvas.clipPath(path)
        canvas.save(); canvas.rotate(-11.5f, 0.3f, 0.45f); p.shader = shBelly; canvas.drawOval(0.3f - 0.8f, 0.45f - 0.62f, 0.3f + 0.8f, 0.45f + 0.62f, p); p.shader = null; canvas.restore()
        s.color = withAlpha(shade(body, 0.78f), 0.35f); s.strokeWidth = 0.035f
        for ((fx, fy) in FEATHERS) { oval.set(fx - 0.13f, fy - 0.13f, fx + 0.13f, fy + 0.13f); canvas.drawArc(oval, 11f, 158f, false, s) }
        if (c.coat > 0) coat(canvas, Catalog.coats[c.coat])
        s.color = withAlpha(Color.WHITE, 0.35f); s.strokeWidth = 0.06f
        oval.set(-1f, -0.9f, 1f, 0.9f); canvas.drawArc(oval, 189f, 90f, false, s)
        canvas.restore()
        s.color = shade(body, 0.5f); s.strokeWidth = 0.045f; canvas.drawPath(path, s)
        if (c.hatStyle == HatStyle.NONE) tuft(canvas, body)
        p.color = Color.argb(89, 255, 120, 150); canvas.drawOval(0.46f, 0.02f, 0.78f, 0.22f, p)
        eye(canvas, body, an)
        beak(canvas, an, c.hatStyle == HatStyle.ANTLERS)
        if (c.scarf > 0) scarfNeck(canvas, Catalog.scarves[c.scarf])
        wing(canvas, c, an)
        if (c.glasses > 0) glasses(canvas, c.glasses)
        if (c.hatStyle != HatStyle.NONE) hat(canvas, c.hatStyle, Catalog.hats[c.hat], an)
        canvas.restore()
    }

    private fun bodyPath() { path.reset(); path.addOval(-1.05f, -0.95f, 1.05f, 0.95f, Path.Direction.CW) }

    private fun tuft(cv: Canvas, body: Int) {
        p.color = shade(body, 0.85f)
        for ((a, l) in TUFT) {
            cv.save(); cv.translate(0.05f, -0.88f); cv.rotate(Math.toDegrees(a.toDouble()).toFloat())
            path2.reset(); path2.moveTo(-0.06f, 0.05f); path2.quadTo(0f, -l * 1.1f, 0.07f, 0.05f); cv.drawPath(path2, p)
            cv.restore()
        }
    }

    private fun tail(cv: Canvas, body: Int) {
        for (i in 0 until 3) {
            cv.save(); cv.translate(-0.85f, 0.1f); cv.rotate(Math.toDegrees(-0.35 + i * 0.32).toFloat())
            path2.reset(); path2.moveTo(0.1f, -0.12f); path2.quadTo(-0.45f, -0.2f, -0.62f, 0f); path2.quadTo(-0.45f, 0.16f, 0.1f, 0.12f); path2.close()
            p.shader = shTail; cv.drawPath(path2, p); p.shader = null
            s.color = shade(body, 0.45f); s.strokeWidth = 0.025f; cv.drawLine(0.05f, 0f, -0.55f, 0f, s)
            cv.restore()
        }
    }

    private fun wingAngle(an: BirdAnim, phase: Float): Float {
        if (an.wing > 0f) {
            val pr = 1f - an.wing; val e = 1f - (1f - pr).pow(3)
            return 1.05f + (-0.55f - 1.05f) * e + sin(pr * PI.toFloat()) * 0.1f
        }
        return sin(an.t * 7f + phase) * 0.18f + 0.05f
    }

    private fun wingShape() {
        path2.reset(); path2.moveTo(0.05f, -0.08f); path2.cubicTo(-0.3f, -0.32f, -0.85f, -0.2f, -1.02f, 0.12f)
        path2.quadTo(-0.9f, 0.2f, -0.95f, 0.3f); path2.quadTo(-0.78f, 0.32f, -0.8f, 0.45f); path2.quadTo(-0.6f, 0.42f, -0.55f, 0.55f)
        path2.cubicTo(-0.3f, 0.5f, 0f, 0.35f, 0.08f, 0.15f); path2.close()
    }

    private fun farWing(cv: Canvas, c: BirdCustomization, an: BirdAnim) {
        cv.save(); cv.translate(-0.05f, -0.12f); cv.rotate(Math.toDegrees((wingAngle(an, 0.6f) * 0.85f).toDouble()).toFloat()); cv.scale(0.85f, 0.85f)
        wingShape(); p.color = shade(if (c.coat > 0) Catalog.coats[c.coat].c1 else c.body.c1, 0.55f); cv.drawPath(path2, p)
        cv.restore()
    }

    private fun wing(cv: Canvas, c: BirdCustomization, an: BirdAnim) {
        val a = wingAngle(an, 0f)
        val base = if (c.coat > 0) Catalog.coats[c.coat].c1 else c.body.c1
        cv.save(); cv.translate(-0.05f, 0.08f); cv.rotate(Math.toDegrees(a.toDouble()).toFloat()); cv.scale(1f, 1f - max(0f, a) * 0.25f)
        if (c.coat > 0) { // feather tips peek out of the jacket sleeve
            cv.save(); cv.translate(-0.12f, 0.05f); wingShape(); p.color = shade(c.body.c1, 0.8f); cv.drawPath(path2, p); cv.restore()
        }
        wingShape(); p.shader = shWing; cv.drawPath(path2, p); p.shader = null
        s.color = shade(base, 0.5f); s.strokeWidth = 0.04f; cv.drawPath(path2, s)
        s.color = shade(base, 0.62f); s.strokeWidth = 0.03f
        for (f in WING_LINES) {
            path2.reset(); path2.moveTo(f[0], f[1]); path2.quadTo((f[0] + f[2]) / 2f, (f[1] + f[3]) / 2f - 0.08f, f[2], f[3]); cv.drawPath(path2, s)
        }
        if (c.coat > 0) { // sleeve cuff
            s.color = Catalog.coats[c.coat].c2; s.strokeWidth = 0.09f
            path2.reset(); path2.moveTo(-0.02f, -0.05f); path2.quadTo(0.08f, 0.06f, 0.06f, 0.17f); cv.drawPath(path2, s)
        }
        cv.restore()
    }

    private fun eye(cv: Canvas, body: Int, an: BirdAnim) {
        val ex = 0.44f; val ey = -0.28f
        p.color = Color.WHITE; cv.drawOval(ex - 0.25f, ey - 0.28f, ex + 0.25f, ey + 0.28f, p)
        s.color = Color.argb(64, 0, 0, 0); s.strokeWidth = 0.03f; cv.drawOval(ex - 0.25f, ey - 0.28f, ex + 0.25f, ey + 0.28f, s)
        p.shader = shIris; cv.drawCircle(ex + 0.08f, ey + 0.02f, 0.16f, p); p.shader = null
        p.color = Color.parseColor("#050505"); cv.drawCircle(ex + 0.1f, ey + 0.02f, 0.085f, p)
        p.color = Color.WHITE; cv.drawCircle(ex + 0.14f, ey - 0.05f, 0.055f, p)
        p.color = Color.argb(153, 255, 255, 255); cv.drawCircle(ex + 0.03f, ey + 0.09f, 0.03f, p)
        if (an.blink > 0f) {
            val b = sin(an.blink * PI.toFloat())
            cv.save(); path2.reset(); path2.addOval(ex - 0.27f, ey - 0.3f, ex + 0.27f, ey + 0.3f, Path.Direction.CW); cv.clipPath(path2)
            p.color = body; cv.drawRect(ex - 0.3f, ey - 0.32f, ex + 0.3f, ey - 0.32f + 0.62f * b, p)
            s.color = shade(body, 0.5f); s.strokeWidth = 0.035f; cv.drawLine(ex - 0.27f, ey - 0.31f + 0.62f * b, ex + 0.27f, ey - 0.31f + 0.62f * b, s)
            cv.restore()
        }
        s.color = shade(body, 0.45f); s.strokeWidth = 0.06f
        path2.reset(); path2.moveTo(ex - 0.2f, ey - 0.33f); path2.quadTo(ex + 0.02f, ey - 0.42f, ex + 0.24f, ey - 0.33f); cv.drawPath(path2, s)
    }

    private fun beak(cv: Canvas, an: BirdAnim, reindeer: Boolean) {
        val open = if (an.wing > 0f) sin((1f - an.wing) * PI.toFloat()) * 0.08f else 0f
        s.color = Color.parseColor("#B85A00"); s.strokeWidth = 0.03f
        path2.reset(); path2.moveTo(0.84f, -0.14f); path2.quadTo(1.22f, -0.12f, 1.42f, 0.04f - open * 0.3f); path2.quadTo(1.15f, 0.08f, 0.86f, 0.06f); path2.close()
        p.shader = shBeakU; cv.drawPath(path2, p); p.shader = null; cv.drawPath(path2, s)
        path2.reset(); path2.moveTo(0.86f, 0.07f + open); path2.quadTo(1.12f, 0.1f + open, 1.28f, 0.12f + open * 1.4f); path2.quadTo(1.05f, 0.25f + open, 0.84f, 0.2f); path2.close()
        p.shader = shBeakL; cv.drawPath(path2, p); p.shader = null; cv.drawPath(path2, s)
        p.color = Color.parseColor("#9A4A00"); cv.drawOval(1.005f, -0.08f, 1.075f, -0.04f, p)
        if (reindeer) {
            p.color = Color.argb(90, 255, 80, 80); cv.drawCircle(1.38f, 0.02f, 0.2f, p)
            p.color = Color.parseColor("#E53935"); cv.drawCircle(1.38f, 0.02f, 0.09f, p)
            p.color = Color.WHITE; cv.drawCircle(1.36f, -0.01f, 0.03f, p)
        }
    }

    private fun legs(cv: Canvas, c: BirdCustomization, an: BirdAnim) {
        val sw = sin(an.t * 4f) * 0.12f
        for (i in 0..1) {
            val lx = if (i == 0) -0.25f else 0.12f
            cv.save(); cv.translate(lx, 0.8f); cv.rotate(Math.toDegrees((0.35f + sw * (if (i == 1) 1f else -1f)).toDouble()).toFloat())
            s.color = Color.parseColor("#E08A1E"); s.strokeWidth = 0.09f; cv.drawLine(0f, 0f, 0f, 0.32f, s)
            if (c.boots > 0) boot(cv, Catalog.boots[c.boots])
            else {
                s.strokeWidth = 0.06f
                cv.drawLine(0f, 0.32f, 0.16f, 0.36f, s); cv.drawLine(0f, 0.32f, -0.1f, 0.38f, s); cv.drawLine(0f, 0.32f, 0.06f, 0.42f, s)
            }
            cv.restore()
        }
    }

    private fun boot(cv: Canvas, b: Item) {
        path2.reset(); path2.moveTo(-0.13f, 0.12f); path2.lineTo(0.12f, 0.12f); path2.lineTo(0.13f, 0.34f); path2.quadTo(0.32f, 0.34f, 0.33f, 0.44f)
        path2.lineTo(-0.15f, 0.46f); path2.quadTo(-0.17f, 0.3f, -0.13f, 0.12f); path2.close()
        p.shader = shBoot; cv.drawPath(path2, p); p.shader = null
        s.color = shade(b.c1, 0.45f); s.strokeWidth = 0.025f; cv.drawPath(path2, s)
        p.color = shade(b.c1, 0.4f); cv.drawRect(-0.16f, 0.43f, 0.34f, 0.48f, p)
        p.color = b.c2; cv.drawRoundRect(-0.17f, 0.06f, 0.16f, 0.16f, 0.05f, 0.05f, p)
        p.color = Color.argb(89, 255, 255, 255); cv.drawOval(-0.08f, 0.17f, -0.02f, 0.31f, p)
    }

    private fun coat(cv: Canvas, coat: Item) {
        path2.reset(); path2.moveTo(-1.2f, -0.05f); path2.quadTo(0f, 0.12f, 1.2f, -0.15f); path2.lineTo(1.2f, 1.2f); path2.lineTo(-1.2f, 1.2f); path2.close()
        p.shader = shCoat; cv.drawPath(path2, p); p.shader = null
        s.color = shade(coat.c1, 0.7f); s.strokeWidth = 0.035f
        for (yy in floatArrayOf(0.3f, 0.58f)) { path2.reset(); path2.moveTo(-1.1f, yy); path2.quadTo(0f, yy + 0.14f, 1.1f, yy - 0.06f); cv.drawPath(path2, s) }
        // zipper
        path2.reset(); path2.moveTo(0.55f, 0f); path2.quadTo(0.68f, 0.45f, 0.5f, 0.92f)
        s.color = Color.parseColor("#B0BEC5"); s.strokeWidth = 0.05f; cv.drawPath(path2, s)
        stripes(cv, path2, 0.02f, 0.03f, 0.04f, Color.parseColor("#607D8B"))
        p.color = Color.parseColor("#CFD8DC"); cv.drawRoundRect(0.55f, 0.08f, 0.62f, 0.22f, 0.03f, 0.03f, p)
        // collar
        path2.reset(); path2.moveTo(-0.9f, -0.08f); path2.quadTo(0f, 0.2f, 1.0f, -0.18f); path2.lineTo(1.0f, -0.02f); path2.quadTo(0f, 0.34f, -0.95f, 0.08f); path2.close()
        p.color = coat.c2; cv.drawPath(path2, p)
        cv.save(); cv.rotate(-17f, -0.35f, 0.35f); p.color = Color.argb(31, 255, 255, 255); cv.drawOval(-0.7f, 0.17f, 0f, 0.53f, p); cv.restore()
    }

    /** Transverse stripes along a path — same look as a dashed stroke but works on every GPU path. */
    private fun stripes(cv: Canvas, src: Path, width: Float, on: Float, off: Float, color: Int) {
        pm.setPath(src, false)
        val len = pm.length
        val cap = s.strokeCap
        s.strokeCap = Paint.Cap.BUTT; s.color = color; s.strokeWidth = width
        var d = 0f
        while (d < len) { seg.reset(); pm.getSegment(d, min(len, d + on), seg, true); cv.drawPath(seg, s); d += on + off }
        s.strokeCap = cap
    }

    private fun scarfNeck(cv: Canvas, sc: Item) {
        path2.reset(); path2.moveTo(-0.72f, 0.18f); path2.quadTo(0.05f, 0.5f, 0.8f, 0.12f)
        s.color = shade(sc.c1, 0.65f); s.strokeWidth = 0.27f; cv.drawPath(path2, s)
        path2.reset(); path2.moveTo(-0.72f, 0.14f); path2.quadTo(0.05f, 0.46f, 0.8f, 0.08f)
        s.color = sc.c1; s.strokeWidth = 0.22f; cv.drawPath(path2, s)
        stripes(cv, path2, 0.2f, 0.07f, 0.13f, sc.c2)
        path2.reset(); path2.moveTo(-0.6f, 0.08f); path2.quadTo(0.05f, 0.38f, 0.7f, 0.04f)
        s.color = Color.argb(64, 255, 255, 255); s.strokeWidth = 0.04f; cv.drawPath(path2, s)
        p.color = shade(sc.c1, 0.85f); cv.drawOval(-0.77f, 0.09f, -0.47f, 0.35f, p)
    }

    private fun scarfTail(cv: Canvas, sc: Item, an: BirdAnim, r: Float) {
        val xs = an.scarfX; val ys = an.scarfY; val n = BirdAnim.SCARF_N
        path.reset(); path.moveTo(xs[0], ys[0])
        for (i in 1 until n - 1) path.quadTo(xs[i], ys[i], (xs[i] + xs[i + 1]) / 2f, (ys[i] + ys[i + 1]) / 2f)
        path.lineTo(xs[n - 1], ys[n - 1])
        s.color = shade(sc.c1, 0.6f); s.strokeWidth = 0.26f * r; cv.drawPath(path, s)
        s.color = sc.c1; s.strokeWidth = 0.2f * r; cv.drawPath(path, s)
        stripes(cv, path, 0.2f * r, 0.07f * r, 0.13f * r, sc.c2)
        val ang = atan2(ys[n - 1] - ys[n - 2], xs[n - 1] - xs[n - 2])
        s.color = sc.c1; s.strokeWidth = 0.035f * r
        for (k in -2..2) {
            val ox = cos(ang + PI.toFloat() / 2) * k * 0.04f * r; val oy = sin(ang + PI.toFloat() / 2) * k * 0.04f * r
            cv.drawLine(xs[n - 1] + ox, ys[n - 1] + oy, xs[n - 1] + ox + cos(ang) * 0.12f * r, ys[n - 1] + oy + sin(ang) * 0.12f * r, s)
        }
    }

    private fun glasses(cv: Canvas, i: Int) {
        val ex = 0.5f; val ey = -0.27f
        when (i) {
            1 -> { // ski goggles
                path2.reset(); path2.moveTo(ex - 0.2f, ey); path2.quadTo(-0.3f, ey - 0.2f, -0.95f, ey + 0.05f)
                s.color = Color.parseColor("#263238"); s.strokeWidth = 0.13f; cv.drawPath(path2, s)
                s.color = Color.parseColor("#FF7043"); s.strokeWidth = 0.07f; cv.drawPath(path2, s)
                p.color = Color.parseColor("#263238"); cv.drawOval(ex + 0.02f - 0.36f, ey - 0.27f, ex + 0.02f + 0.36f, ey + 0.27f, p)
                p.shader = shGoggle; cv.drawOval(ex + 0.02f - 0.29f, ey - 0.21f, ex + 0.02f + 0.29f, ey + 0.21f, p); p.shader = null
                cv.save(); cv.rotate(-23f, ex - 0.08f, ey - 0.08f); p.color = Color.argb(140, 255, 255, 255); cv.drawOval(ex - 0.18f, ey - 0.12f, ex + 0.02f, ey - 0.04f, p); cv.restore()
            }
            2 -> { // shades
                s.color = Color.parseColor("#111111"); s.strokeWidth = 0.05f; cv.drawLine(ex - 0.15f, ey - 0.08f, -0.35f, ey - 0.12f, s)
                path2.reset(); path2.moveTo(ex - 0.22f, ey - 0.14f); path2.lineTo(ex + 0.3f, ey - 0.14f); path2.quadTo(ex + 0.3f, ey + 0.2f, ex + 0.05f, ey + 0.18f)
                path2.quadTo(ex - 0.22f, ey + 0.16f, ex - 0.22f, ey - 0.14f); path2.close()
                p.color = Color.parseColor("#151515"); cv.drawPath(path2, p)
                path2.reset(); path2.moveTo(ex - 0.12f, ey - 0.1f); path2.lineTo(ex + 0.02f, ey - 0.1f); path2.lineTo(ex - 0.1f, ey + 0.08f); path2.close()
                p.color = Color.argb(102, 255, 255, 255); cv.drawPath(path2, p)
            }
            3, 5 -> { // round specs / monocle
                p.color = Color.argb(64, 187, 222, 251); cv.drawCircle(ex + 0.04f, ey, 0.22f, p)
                s.color = Color.parseColor("#C9A227"); s.strokeWidth = 0.05f; cv.drawCircle(ex + 0.04f, ey, 0.22f, s)
                if (i == 3) { s.strokeWidth = 0.035f; cv.drawLine(ex - 0.18f, ey - 0.02f, -0.35f, ey - 0.08f, s) }
                else { s.strokeWidth = 0.02f; path2.reset(); path2.moveTo(ex + 0.04f, ey + 0.22f); path2.quadTo(ex - 0.1f, ey + 0.7f, -0.2f, ey + 0.55f); cv.drawPath(path2, s) }
                p.color = Color.argb(153, 255, 255, 255); cv.drawOval(ex - 0.11f, ey - 0.13f, ex + 0.03f, ey - 0.07f, p)
            }
            4 -> { // heart shades
                s.color = Color.parseColor("#AD1457"); s.strokeWidth = 0.04f; cv.drawLine(ex - 0.15f, ey - 0.08f, -0.35f, ey - 0.12f, s)
                p.color = Color.parseColor("#E91E63"); heartPath(path2, ex + 0.04f, ey - 0.02f, 0.3f); cv.drawPath(path2, p)
                p.color = Color.argb(115, 255, 255, 255); cv.drawOval(ex - 0.12f, ey - 0.13f, ex, ey - 0.07f, p)
            }
        }
    }

    private fun fluffy(cv: Canvas, x: Float, y: Float, r: Float, col: Int) {
        p.color = shade(col, 0.85f); cv.drawCircle(x + 0.02f, y + 0.02f, r, p)
        p.color = col
        for (k in 0 until 10) { val a = k / 10f * TAU; cv.drawCircle(x + cos(a) * r * 0.55f, y + sin(a) * r * 0.55f, r * 0.5f, p) }
        p.color = Color.argb(128, 255, 255, 255); cv.drawCircle(x - r * 0.3f, y - r * 0.3f, r * 0.28f, p)
    }

    private fun hat(cv: Canvas, style: HatStyle, h: Item, an: BirdAnim) {
        cv.save(); cv.translate(0.02f, -0.72f); cv.rotate(-6.9f)
        when (style) {
            HatStyle.BEANIE_RED, HatStyle.BLUE_BEANIE, HatStyle.WINTER_CAP, HatStyle.POMPOM -> {
                path2.reset(); path2.moveTo(-0.7f, 0.08f); path2.cubicTo(-0.72f, -0.6f, 0.72f, -0.62f, 0.72f, 0.06f); path2.close()
                p.shader = shHat; cv.drawPath(path2, p); p.shader = null
                s.color = shade(h.c1, 0.7f); s.strokeWidth = 0.03f
                for (k in -3..3) { path2.reset(); path2.moveTo(k * 0.17f, 0.02f); path2.quadTo(k * 0.12f, -0.3f, k * 0.05f, -0.46f); cv.drawPath(path2, s) }
                if (style == HatStyle.BLUE_BEANIE) { s.color = h.c2; s.strokeWidth = 0.08f; path2.reset(); path2.moveTo(-0.66f, -0.22f); path2.quadTo(0f, -0.34f, 0.66f, -0.24f); cv.drawPath(path2, s) }
                p.shader = shHatCuff; cv.drawRoundRect(-0.76f, -0.04f, 0.76f, 0.2f, 0.1f, 0.1f, p); p.shader = null
                s.color = shade(h.c1, 0.6f); s.strokeWidth = 0.03f
                for (k in -7..7) cv.drawLine(k * 0.1f, -0.01f, k * 0.1f, 0.17f, s)
                if (style != HatStyle.BLUE_BEANIE) fluffy(cv, 0.02f, -0.55f, 0.2f, if (style == HatStyle.BEANIE_RED) Color.WHITE else h.c2)
            }
            HatStyle.SANTA -> {
                val tipX = -0.95f + an.santaLag * 0.2f; val tipY = -0.55f + an.santaLag * 0.5f
                path2.reset(); path2.moveTo(-0.68f, 0.08f); path2.cubicTo(-0.6f, -0.6f, 0.1f, -0.95f, tipX, tipY); path2.cubicTo(0.1f, -0.7f, 0.72f, -0.4f, 0.7f, 0.06f); path2.close()
                p.shader = shHat; cv.drawPath(path2, p); p.shader = null
                s.color = shade(h.c1, 0.6f); s.strokeWidth = 0.03f
                path2.reset(); path2.moveTo(-0.1f, -0.5f); path2.quadTo(-0.3f, -0.55f, tipX + 0.15f, tipY + 0.05f); cv.drawPath(path2, s)
                p.color = Color.parseColor("#F5F5F5"); cv.drawRoundRect(-0.78f, -0.06f, 0.78f, 0.2f, 0.13f, 0.13f, p)
                p.color = Color.WHITE; for (k in -6..6) cv.drawCircle(k * 0.12f, -0.04f + (if (k and 1 != 0) 0.03f else 0f), 0.07f, p)
                fluffy(cv, tipX, tipY, 0.17f, Color.WHITE)
            }
            HatStyle.EAR_MUFFS -> {
                path2.reset(); path2.moveTo(-0.55f, 0.2f); path2.cubicTo(-0.55f, -0.55f, 0.45f, -0.55f, 0.35f, 0.1f)
                s.color = shade(h.c1, 0.7f); s.strokeWidth = 0.09f; cv.drawPath(path2, s)
                s.color = h.c1; s.strokeWidth = 0.05f; cv.drawPath(path2, s)
                fluffy(cv, -0.2f, 0.38f, 0.24f, h.c2); p.color = h.c1; cv.drawCircle(-0.2f, 0.38f, 0.13f, p)
            }
            HatStyle.TOP_HAT -> {
                cv.translate(0f, -0.05f)
                path2.reset(); path2.moveTo(-0.42f, 0f); path2.lineTo(-0.46f, -0.85f); path2.quadTo(0f, -0.92f, 0.46f, -0.85f); path2.lineTo(0.42f, 0f); path2.close()
                p.shader = shHat; cv.drawPath(path2, p); p.shader = null
                p.color = h.c2; cv.drawRect(-0.43f, -0.24f, 0.43f, -0.09f, p)
                p.color = Color.parseColor("#111111"); cv.drawOval(-0.75f, -0.1f, 0.75f, 0.14f, p)
                p.color = Color.argb(46, 255, 255, 255); cv.drawRect(-0.34f, -0.8f, -0.26f, -0.28f, p)
            }
            HatStyle.CROWN -> {
                cv.translate(0f, -0.02f)
                path2.reset(); path2.moveTo(-0.55f, 0.1f); path2.lineTo(-0.6f, -0.45f); path2.lineTo(-0.3f, -0.18f); path2.lineTo(0f, -0.6f)
                path2.lineTo(0.3f, -0.18f); path2.lineTo(0.6f, -0.45f); path2.lineTo(0.55f, 0.1f); path2.close()
                p.shader = shHat; cv.drawPath(path2, p); p.shader = null
                s.color = Color.parseColor("#A66F00"); s.strokeWidth = 0.03f; cv.drawPath(path2, s)
                for ((gx, gc) in CROWN_GEMS) {
                    p.color = gc; cv.drawCircle(gx, if (gx == 0f) -0.05f else -0.02f, 0.07f, p)
                    p.color = Color.argb(178, 255, 255, 255); cv.drawCircle(gx - 0.02f, (if (gx == 0f) -0.05f else -0.02f) - 0.02f, 0.025f, p)
                }
                p.color = Color.parseColor("#FFF3C4")
                cv.drawCircle(-0.6f, -0.45f, 0.06f, p); cv.drawCircle(0f, -0.6f, 0.06f, p); cv.drawCircle(0.6f, -0.45f, 0.06f, p)
            }
            HatStyle.ANTLERS -> {
                for (side in intArrayOf(-1, 1)) {
                    cv.save(); cv.translate(side * 0.25f, 0.05f); cv.scale(side.toFloat(), 1f)
                    s.color = shade(h.c1, 0.75f); s.strokeWidth = 0.11f
                    path2.reset(); path2.moveTo(0f, 0f); path2.quadTo(0.1f, -0.45f, 0.35f, -0.75f); cv.drawPath(path2, s)
                    s.strokeWidth = 0.08f; cv.drawLine(0.12f, -0.35f, 0.35f, -0.42f, s); cv.drawLine(0.22f, -0.58f, 0.12f, -0.82f, s)
                    s.color = shade(h.c1, 1.15f); s.strokeWidth = 0.03f
                    path2.reset(); path2.moveTo(0f, -0.05f); path2.quadTo(0.08f, -0.4f, 0.3f, -0.7f); cv.drawPath(path2, s)
                    cv.restore()
                }
            }
            HatStyle.NONE -> {}
        }
        cv.restore()
    }

    companion object {
        private val FEATHERS = listOf(-0.55f to -0.1f, -0.3f to 0.2f, -0.6f to 0.35f, -0.2f to -0.45f, 0.05f to 0.6f, -0.35f to 0.6f)
        private val TUFT = listOf(-0.35f to 0.32f, 0f to 0.4f, 0.3f to 0.28f)
        private val WING_LINES = listOf(floatArrayOf(-0.2f, 0.05f, -0.78f, 0.28f), floatArrayOf(-0.15f, 0.15f, -0.62f, 0.42f), floatArrayOf(-0.25f, -0.05f, -0.85f, 0.12f))
        private val CROWN_GEMS = listOf(-0.3f to Color.parseColor("#E53935"), 0f to Color.parseColor("#1E88E5"), 0.3f to Color.parseColor("#43A047"))

        fun heartPath(path: Path, x: Float, y: Float, sz: Float) {
            path.reset(); path.moveTo(x, y + sz * 0.75f)
            path.cubicTo(x - sz * 1.1f, y + sz * 0.05f, x - sz * 0.55f, y - sz * 0.75f, x, y - sz * 0.2f)
            path.cubicTo(x + sz * 0.55f, y - sz * 0.75f, x + sz * 1.1f, y + sz * 0.05f, x, y + sz * 0.75f); path.close()
        }

        fun star4(path: Path, x: Float, y: Float, sz: Float) {
            path.reset(); path.moveTo(x, y - sz); path.quadTo(x, y, x + sz, y); path.quadTo(x, y, x, y + sz)
            path.quadTo(x, y, x - sz, y); path.quadTo(x, y, x, y - sz); path.close()
        }
    }
}
