package com.example.jbird

import android.content.Context
import android.graphics.*
import android.view.View
import kotlin.math.cos
import kotlin.math.sin

/** Animated wardrobe preview: the bird hovering in a small winter sky, wearing the current outfit. */
class BirdPreviewView(context: Context) : View(context) {
    private val renderer = BirdRenderer()
    private val anim = BirdAnim()
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val clip = Path()
    private var bg: Shader? = null
    private var last = 0L
    var cornerRadius = 0f

    init { CustomizationManager.load(context) }

    fun celebrate() = anim.flap()

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        bg = LinearGradient(0f, 0f, 0f, h.toFloat(), intArrayOf(Color.parseColor("#1B3566"), Color.parseColor("#3C5E9E"), Color.parseColor("#E9C1AE")),
            floatArrayOf(0f, 0.7f, 1f), Shader.TileMode.CLAMP)
        clip.reset(); clip.addRoundRect(0f, 0f, w.toFloat(), h.toFloat(), cornerRadius, cornerRadius, Path.Direction.CW)
    }

    override fun onDraw(canvas: Canvas) {
        val now = System.nanoTime()
        val dt = if (last == 0L) 1f / 60f else ((now - last) / 1e9f).coerceIn(0f, 0.05f)
        last = now
        val w = width.toFloat(); val h = height.toFloat()
        canvas.save(); canvas.clipPath(clip)
        p.shader = bg; canvas.drawRect(0f, 0f, w, h, p); p.shader = null
        p.color = Color.argb(31, 255, 255, 255); canvas.drawOval(w / 2 - w * 0.22f, h * 0.81f, w / 2 + w * 0.22f, h * 0.91f, p)
        val t = anim.t
        val r = h * 0.17f; val x = w / 2f; val y = h * 0.5f + sin(t * 2.4f) * h * 0.03f
        anim.update(dt, cos(t * 2.4f) * 60f)
        if (sin(t * 2.4f) > 0.985f && anim.wing <= 0f) anim.flap()
        anim.updateScarf(dt, x - 0.62f * r, y + 0.24f * r, r, 240f)
        renderer.draw(canvas, CustomizationManager.currentCustomization, anim, x, y, r, sin(t * 2.4f) * -4f)
        canvas.restore()
        postInvalidateOnAnimation()
    }
}

/** Static shop-card thumbnail: shows ONLY this card's item on the player's colour, so every card reads clearly. */
class ItemThumbView(context: Context, private val cat: Category, private val index: Int) : View(context) {
    private val renderer = BirdRenderer()
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    var locked = false
        set(v) { field = v; invalidate() }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        setMeasuredDimension(w, w) // square
    }

    override fun onDraw(canvas: Canvas) {
        val sz = width.toFloat()
        path.reset(); path.addRoundRect(0f, 0f, sz, sz, sz * 0.08f, sz * 0.08f, Path.Direction.CW)
        canvas.save(); canvas.clipPath(path)
        p.shader = LinearGradient(0f, 0f, 0f, sz, Color.parseColor("#2A4A86"), Color.parseColor("#1A2F5C"), Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, sz, sz, p); p.shader = null
        val c = BirdCustomization(color = CustomizationManager.currentCustomization.color, scarf = 0)
        c[cat] = index
        val head = cat == Category.HATS || cat == Category.GLASSES; val feet = cat == Category.BOOTS
        val r = sz * (if (head) 0.3f else if (feet) 0.26f else 0.24f)
        val x = sz * (if (head) 0.42f else 0.5f); val y = sz * (if (head) 0.68f else if (feet) 0.4f else 0.53f)
        val an = BirdAnim().apply { t = 0.3f }
        repeat(40) { an.updateScarf(1f / 60f, x - 0.62f * r, y + 0.24f * r, r, 220f) }
        renderer.draw(canvas, c, an, x, y, r, -4f, shadow = false)
        if (cat == Category.TRAILS && index > 0) {
            val tr = Catalog.trails[index]
            for (k in 0 until 9) {
                val px = x - r * 1.2f - k * sz * 0.045f; val py = y + sin(k * 0.9f) * r * 0.25f
                p.color = if (k % 2 == 1) tr.c2 else tr.c1; p.alpha = ((1f - k / 10f) * 255).toInt()
                when (index) {
                    2 -> { BirdRenderer.star4(path, px, py, r * 0.18f); canvas.drawPath(path, p) }
                    4 -> { BirdRenderer.heartPath(path, px, py, r * 0.16f); canvas.drawPath(path, p) }
                    else -> canvas.drawCircle(px, py, r * (if (index == 3) 0.2f else 0.1f), p)
                }
            }
            p.alpha = 255
        }
        if (locked) { p.color = Color.argb(110, 10, 18, 40); canvas.drawRect(0f, 0f, sz, sz, p) }
        canvas.restore()
    }
}
