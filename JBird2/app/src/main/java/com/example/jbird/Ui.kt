package com.example.jbird

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import android.widget.TextView
import kotlin.math.cos
import kotlin.math.sin

/** Small UI kit so every screen shares the same look. */
object Ui {
    val NAVY = Color.parseColor("#0E1A33")
    val NAVY_2 = Color.parseColor("#16264A")
    val GOLD = Color.parseColor("#FFC83D")
    val ICE = Color.parseColor("#9EE3F7")
    val black: Typeface = Typeface.create("sans-serif-black", Typeface.NORMAL)
    val bold: Typeface = Typeface.create("sans-serif", Typeface.BOLD)

    fun dp(c: Context, v: Float) = v * c.resources.displayMetrics.density
    fun dpi(c: Context, v: Float) = dp(c, v).toInt()

    fun rounded(color: Int, radius: Float, strokeColor: Int = 0, strokeW: Int = 0) = GradientDrawable().apply {
        setColor(color); cornerRadius = radius
        if (strokeW > 0) setStroke(strokeW, strokeColor)
    }

    fun gradient(top: Int, bottom: Int, radius: Float) =
        GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(top, bottom)).apply { cornerRadius = radius }

    /** Chunky game button with a pressed animation. */
    @SuppressLint("ClickableViewAccessibility")
    fun gameButton(c: Context, label: String, top: Int, bottom: Int, onClick: () -> Unit) = TextView(c).apply {
        text = label; textSize = 19f; typeface = black; letterSpacing = 0.08f
        setTextColor(Color.WHITE); gravity = android.view.Gravity.CENTER
        background = gradient(top, bottom, dp(c, 18f))
        elevation = dp(c, 6f)
        setPadding(0, dpi(c, 17f), 0, dpi(c, 17f))
        isClickable = true
        setOnTouchListener { v, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> v.animate().scaleX(0.97f).scaleY(0.97f).translationY(dp(c, 3f)).setDuration(70).start()
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> v.animate().scaleX(1f).scaleY(1f).translationY(0f).setDuration(120).start()
            }
            false
        }
        setOnClickListener { onClick() }
    }

    fun chip(c: Context, txt: String) = TextView(c).apply {
        text = txt; textSize = 14f; typeface = black; setTextColor(Color.WHITE)
        background = rounded(Color.argb(140, 9, 18, 40), dp(c, 999f), Color.argb(36, 255, 255, 255), dpi(c, 1f))
        setPadding(dpi(c, 12f), dpi(c, 7f), dpi(c, 12f), dpi(c, 7f))
    }

    /**
     * Full screen with the status/nav bars hidden (swipe to peek).
     * Uses androidx WindowInsetsControllerCompat, which works on every API level. `window.decorView`
     * is read first: it creates the decor view, which must exist before an insets controller does
     * (calling window.insetsController before setContentView returned a null decor and crashed on launch).
     */
    fun immersive(a: Activity) {
        val w = a.window
        w.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val decor = w.decorView
        WindowCompat.setDecorFitsSystemWindows(w, false)
        WindowInsetsControllerCompat(w, decor).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }
}

/** Main-menu backdrop: the same animated winter scene as the game, with the player's bird hovering. */
class MenuSceneView(context: Context) : View(context) {
    private val scene = SceneRenderer()
    private val renderer = BirdRenderer()
    private val anim = BirdAnim()
    private var scroll = 0f
    private var last = 0L
    private var scale = 1f

    override fun onDraw(canvas: Canvas) {
        if (width == 0 || height == 0) return
        scale = height / GameConfig.WORLD_H
        scene.build(width / scale, scale)
        val now = System.nanoTime()
        val dt = if (last == 0L) 1f / 60f else ((now - last) / 1e9f).coerceIn(0f, 0.05f)
        last = now
        scroll += 215f * dt
        scene.update(dt, 215f)
        canvas.save(); canvas.scale(scale, scale)
        scene.drawBack(canvas, scroll)
        scene.drawGround(canvas, scroll)
        val t = anim.t
        val x = scene.worldW / 2f; val y = 520f + sin(t * 2.2f) * 18f; val r = 48f
        anim.update(dt, cos(t * 2.2f) * 40f)
        if (sin(t * 2.2f) > 0.97f && anim.wing <= 0f) anim.flap()
        anim.updateScarf(dt, x - 0.62f * r, y + 0.24f * r, r, 200f)
        renderer.draw(canvas, CustomizationManager.currentCustomization, anim, x, y, r, sin(t * 2.2f) * -5f)
        scene.drawFront(canvas)
        canvas.restore()
        postInvalidateOnAnimation()
    }

    /** Free the baked bitmaps while the game screen is in front (they're rebuilt on the next draw). */
    fun release() = scene.release()
}
