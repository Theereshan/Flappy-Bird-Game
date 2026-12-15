package com.example.jbird

import android.content.Context
import android.graphics.*
import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.SurfaceHolder
import android.view.SurfaceView
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.math.*
import kotlin.random.Random

/**
 * Game screen.
 *  - Fixed 120 Hz physics step driven by real time (old version: +1 per frame with sleep(17), so speed
 *    depended on the device and stuttered whenever a frame was slow).
 *  - World is 1000 units tall and scaled to the screen (old version used raw pixels, so the gap and
 *    bird size changed with screen resolution).
 *  - Pixel-accurate polygon collision with a forgiving round hitbox (old version used rectangles,
 *    so you died touching empty space around the diamond-shaped crystals).
 */
class GameView(context: Context) : SurfaceView(context), Runnable, SurfaceHolder.Callback {

    var onExitToMenu: (() -> Unit)? = null

    private enum class State { READY, PLAYING, DYING, OVER, PAUSED }

    @Volatile private var running = false
    private var thread: Thread? = null
    @Volatile private var surfaceReady = false
    @Volatile private var pendingW = 0
    @Volatile private var pendingH = 0
    private val taps = ConcurrentLinkedQueue<FloatArray>()

    // world
    private var scale = 1f
    private var worldW = 600f
    private val scene = SceneRenderer()
    private val birdRenderer = BirdRenderer()
    private var cust = BirdCustomization()

    private var state = State.READY
    private var stateBeforePause = State.READY
    private lateinit var bird: Bird
    private var anim = BirdAnim()
    private val pillars = ArrayList<IceCrystal>()
    private val gems = ArrayList<Gem>()
    private var scroll = 0f
    private var distToNext = 0f
    private var lastGapY = 470f
    private var score = 0
    private var gemsRun = 0
    private var newBest = false
    private var t = 0f
    private var shake = 0f
    private var flash = 0f
    private var overT = 0f
    private var trailAcc = 0f

    // particles (pooled → no allocations during play)
    private class Particle { var x = 0f; var y = 0f; var vx = 0f; var vy = 0f; var life = 0f; var max = 1f; var size = 0f; var color = 0; var kind = 0; var g = 0f; var rot = 0f }
    private val parts = ArrayList<Particle>()
    private val pool = ArrayList<Particle>()
    private val auroraX = FloatArray(26); private val auroraY = FloatArray(26); private var auroraN = 0

    private class Popup(var x: Float, var y: Float, var t: Float, val text: String)
    private val popups = ArrayList<Popup>()

    // drawing
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val s = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeJoin = Paint.Join.ROUND; strokeCap = Paint.Cap.ROUND }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; typeface = Typeface.create("sans-serif-black", Typeface.NORMAL) }
    private val path = Path()
    private val rect = RectF()
    private val retryBtn = RectF(); private val menuBtn = RectF(); private val pauseBtn = RectF()
    private val pillarShader = LinearGradient(0f, 0f, GameConfig.PILLAR_WIDTH, 0f,
        intArrayOf(c("#F2FDFF"), c("#CDF3FF"), c("#8FD8F2"), c("#3E9CCB")), floatArrayOf(0f, 0.18f, 0.55f, 1f), Shader.TileMode.CLAMP)
    private val gemShader = LinearGradient(-14f, -20f, 14f, 20f, intArrayOf(Color.WHITE, c("#9EE3F7"), c("#2B7FD8")), floatArrayOf(0f, 0.4f, 1f), Shader.TileMode.CLAMP)
    private val glowTop = LinearGradient(0f, -260f, 0f, 0f, Color.TRANSPARENT, Color.argb(89, 255, 255, 255), Shader.TileMode.CLAMP)
    private val glowBottom = LinearGradient(0f, 260f, 0f, 0f, Color.TRANSPARENT, Color.argb(89, 255, 255, 255), Shader.TileMode.CLAMP)
    private val fontBlack = Typeface.create("sans-serif-black", Typeface.NORMAL)
    private val fontBold = Typeface.create("sans-serif", Typeface.BOLD)
    private val gemGlow = RadialGradient(0f, 0f, 34f, Color.argb(153, 160, 235, 255), Color.TRANSPARENT, Shader.TileMode.CLAMP)

    init {
        holder.addCallback(this)
        isFocusable = true
        CustomizationManager.load(context)
    }

    // ------------------------------------------------------------------ lifecycle
    override fun surfaceCreated(h: SurfaceHolder) { surfaceReady = true }
    override fun surfaceChanged(h: SurfaceHolder, format: Int, width: Int, height: Int) { pendingW = width; pendingH = height }
    override fun surfaceDestroyed(h: SurfaceHolder) { surfaceReady = false }

    fun resume() {
        if (running) return
        running = true
        thread = Thread(this, "JBirdLoop").also { it.start() }
    }

    fun pause() {
        running = false
        try { thread?.join(500) } catch (e: InterruptedException) {}
        thread = null
        if (state == State.PLAYING) { stateBeforePause = State.PLAYING; state = State.PAUSED }
    }

    fun release() = scene.release()

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (e.actionMasked == MotionEvent.ACTION_DOWN || e.actionMasked == MotionEvent.ACTION_POINTER_DOWN) {
            val i = e.actionIndex
            taps.add(floatArrayOf(e.getX(i), e.getY(i)))
        }
        return true
    }

    // ------------------------------------------------------------------ loop
    override fun run() {
        var last = System.nanoTime()
        var acc = 0f
        while (running) {
            if (!surfaceReady || (pendingW == 0 && !scene.ready)) { sleepQuiet(16); last = System.nanoTime(); continue }
            if (pendingW > 0) { applySize(pendingW, pendingH); pendingW = 0 }
            val now = System.nanoTime()
            val dt = min(0.05f, (now - last) / 1e9f); last = now
            acc += dt
            handleTaps()
            while (acc >= GameConfig.STEP) { update(GameConfig.STEP); acc -= GameConfig.STEP }
            render()
        }
    }

    private fun applySize(w: Int, h: Int) {
        scale = h / GameConfig.WORLD_H
        worldW = w / scale
        scene.build(worldW, scale)
        if (!::bird.isInitialized) resetRun()
        else bird.x = birdX()
    }

    private fun sleepQuiet(ms: Long) = try { Thread.sleep(ms) } catch (e: InterruptedException) {}

    private fun birdX() = min(worldW * 0.3f, 220f)

    private fun resetRun() {
        cust = CustomizationManager.currentCustomization.copy()
        bird = Bird(birdX(), 470f)
        anim = BirdAnim()
        pillars.clear(); gems.clear(); popups.clear()
        while (parts.isNotEmpty()) pool.add(parts.removeAt(parts.size - 1))
        auroraN = 0
        score = 0; gemsRun = 0; newBest = false
        distToNext = worldW * 0.65f; lastGapY = 470f
        shake = 0f; flash = 0f; overT = 0f
        state = State.READY
    }

    // ------------------------------------------------------------------ input
    private fun handleTaps() {
        while (true) {
            val tap = taps.poll() ?: break
            val wx = tap[0] / scale; val wy = tap[1] / scale
            when (state) {
                State.READY -> { state = State.PLAYING; flap() }
                State.PLAYING -> if (pauseBtn.contains(wx, wy)) { stateBeforePause = State.PLAYING; state = State.PAUSED } else flap()
                State.PAUSED -> state = stateBeforePause
                State.OVER -> if (overT > 0.6f) {
                    if (retryBtn.contains(wx, wy)) resetRun()
                    else if (menuBtn.contains(wx, wy)) post { onExitToMenu?.invoke() }
                }
                State.DYING -> {}
            }
        }
    }

    private fun flap() {
        bird.flap(); anim.flap()
        repeat(6) { spawn(KIND_PUFF, bird.x - 20f, bird.y + 10f, -60f - Random.nextFloat() * 90f, (Random.nextFloat() * 2 - 1) * 60f + 40f, 0.5f, 3f + Random.nextFloat() * 4f, Color.WHITE, 0f) }
    }

    private fun die() {
        if (!bird.alive) return
        bird.alive = false
        state = State.DYING
        shake = 0.35f; flash = 1f
        bird.vy = min(bird.vy, -200f)
        repeat(22) {
            val a = Random.nextFloat() * 6.283f; val sp = 80f + Random.nextFloat() * 260f
            spawn(KIND_FEATHER, bird.x, bird.y, cos(a) * sp, sin(a) * sp, 0.8f, 5f + Random.nextFloat() * 5f, cust.body.c1, 0f).rot = Random.nextFloat() * 6.28f
        }
        newBest = CustomizationManager.submitRun(context, score, gemsRun)
        post { performHapticFeedback(HapticFeedbackConstants.LONG_PRESS) }
    }

    // ------------------------------------------------------------------ simulation
    private fun update(dt: Float) {
        t += dt
        if (state == State.PAUSED) return
        val sp = if (state == State.PLAYING || state == State.READY) GameConfig.speed(score) else 0f
        scroll += sp * dt
        scene.update(dt, sp)

        when (state) {
            State.READY -> { bird.y = 470f + sin(t * 3f) * 14f; bird.vy = cos(t * 3f) * 42f; bird.angle = sin(t * 3f) * -6f }
            State.PLAYING, State.DYING -> {
                bird.step(dt)
                if (bird.y + GameConfig.BIRD_HIT_RADIUS >= GameConfig.GROUND_Y) {
                    bird.y = GameConfig.GROUND_Y - GameConfig.BIRD_HIT_RADIUS
                    if (state == State.PLAYING) die()
                    state = State.OVER; overT = 0f
                }
                bird.updateTilt(dt)
            }
            State.OVER -> overT += dt
            State.PAUSED -> {}
        }
        anim.update(dt, bird.vy)
        // scarf anchor at the back of the neck, in world space
        val r = GameConfig.BIRD_RADIUS; val a = Math.toRadians(bird.angle.toDouble()).toFloat()
        val lx = -0.62f; val ly = 0.24f
        anim.updateScarf(dt, bird.x + (lx * cos(a) - ly * sin(a)) * r, bird.y + (lx * sin(a) + ly * cos(a)) * r, r,
            if (state == State.OVER) 0f else max(sp, 140f))

        if (state == State.PLAYING) {
            distToNext -= sp * dt
            if (distToNext <= 0f) { spawnPillar(); distToNext += GameConfig.PILLAR_SPACING }
            for (pl in pillars) {
                pl.move(-sp * dt)
                if (pl.collidesWith(bird.x, bird.y, GameConfig.BIRD_HIT_RADIUS)) { die(); break }
                if (!pl.passed && pl.x + GameConfig.PILLAR_WIDTH / 2f < bird.x) {
                    pl.passed = true; score++
                    popups.add(Popup(bird.x, bird.y - 60f, 0f, "+1"))
                }
            }
            for (g in gems) {
                g.x -= sp * dt
                if (!g.taken && hypot(g.x - bird.x, g.y - bird.y) < GameConfig.BIRD_HIT_RADIUS + 18f) {
                    g.taken = true; gemsRun++
                    for (k in 0 until 12) { val ang = k / 12f * 6.283f; spawn(KIND_SPARK, g.x, g.y, cos(ang) * 160f, sin(ang) * 160f, 0.45f, 4f, c("#BFF2FF"), 0f) }
                    popups.add(Popup(g.x, g.y - 30f, 0f, "+1 gem"))
                }
            }
            pillars.removeAll { it.isOffScreen() }
            gems.removeAll { it.taken || it.x < -40f }
            emitTrail(dt)
        }
        // aurora ribbon history
        if (cust.trail == 3) {
            for (i in 0 until auroraN) auroraX[i] -= sp * dt
            if (state == State.PLAYING) {
                for (i in min(auroraN, auroraX.size - 1) downTo 1) { auroraX[i] = auroraX[i - 1]; auroraY[i] = auroraY[i - 1] }
                auroraX[0] = bird.x - r * 0.8f; auroraY[0] = bird.y + 4f
                auroraN = min(auroraN + 1, auroraX.size)
            }
        }
        var i = parts.size - 1
        while (i >= 0) {
            val q = parts[i]
            q.life -= dt; q.x += q.vx * dt; q.y += q.vy * dt
            when (q.kind) {
                KIND_FEATHER -> { q.vy += 500f * dt; q.vx *= 0.98f; q.rot += dt * 6f }
                KIND_TRAIL -> { q.x -= sp * dt * 0.6f; q.vy += q.g * dt }
            }
            if (q.life <= 0f) { parts[i] = parts[parts.size - 1]; parts.removeAt(parts.size - 1); pool.add(q) }
            i--
        }
        popups.forEach { it.t += dt }
        popups.removeAll { it.t >= 0.8f }
        shake = max(0f, shake - dt); flash = max(0f, flash - dt * 3f)
    }

    private fun spawnPillar() {
        val gap = GameConfig.gap(score)
        val minY = 150f + gap / 2f; val maxY = GameConfig.GROUND_Y - 110f - gap / 2f
        // limit how far the gap can jump from the previous one, so every layout is beatable
        val gy = (lastGapY + (Random.nextFloat() * 2 - 1) * 260f).coerceIn(minY, maxY)
        lastGapY = gy
        val pl = IceCrystal(worldW + 40f, gy, gap, Random.nextInt())
        pillars.add(pl)
        if (Random.nextFloat() < GameConfig.GEM_CHANCE) gems.add(Gem(pl.x + GameConfig.PILLAR_WIDTH / 2f, gy))
    }

    private fun emitTrail(dt: Float) {
        val k = cust.trail
        if (k == 0 || k == 3) return
        trailAcc += dt
        if (trailAcc < 0.03f) return
        trailAcc = 0f
        val tr = Catalog.trails[k]
        val x = bird.x - GameConfig.BIRD_RADIUS * 0.9f; val y = bird.y + (Random.nextFloat() * 2 - 1) * 10f
        val col = if (Random.nextBoolean()) tr.c1 else tr.c2
        when (k) {
            1 -> spawn(KIND_TRAIL, x, y, -20f, (Random.nextFloat() * 2 - 1) * 20f, 0.7f, 2f + Random.nextFloat() * 4f, col, 30f).rot = 0f
            2 -> spawn(KIND_TRAIL, x, y, -10f, (Random.nextFloat() * 2 - 1) * 30f, 0.6f, 4f + Random.nextFloat() * 5f, col, 0f).rot = 1f
            4 -> spawn(KIND_TRAIL, x, y, -10f, -30f - Random.nextFloat() * 30f, 0.8f, 5f + Random.nextFloat() * 4f, col, -20f).rot = 2f
        }
    }

    private fun spawn(kind: Int, x: Float, y: Float, vx: Float, vy: Float, life: Float, size: Float, color: Int, g: Float): Particle {
        val q = if (pool.isEmpty()) Particle() else pool.removeAt(pool.size - 1)
        q.kind = kind; q.x = x; q.y = y; q.vx = vx; q.vy = vy; q.life = life; q.max = life; q.size = size; q.color = color; q.g = g; q.rot = 0f
        parts.add(q)
        return q
    }

    // ------------------------------------------------------------------ rendering
    private fun render() {
        val h = holder
        val canvas = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) h.lockHardwareCanvas() else h.lockCanvas()
        } catch (e: Exception) { null }
        if (canvas == null) { sleepQuiet(8); return }
        try {
            canvas.save()
            canvas.scale(scale, scale)
            if (shake > 0f) { val m = shake * 28f; canvas.translate((Random.nextFloat() * 2 - 1) * m, (Random.nextFloat() * 2 - 1) * m) }
            scene.drawBack(canvas, scroll)
            for (pl in pillars) drawPillar(canvas, pl)
            for (g in gems) drawGem(canvas, g.x, g.y, true)
            scene.drawGround(canvas, scroll)
            drawAurora(canvas)
            drawParticles(canvas)
            birdRenderer.draw(canvas, cust, anim, bird.x, bird.y, GameConfig.BIRD_RADIUS, bird.angle)
            scene.drawFront(canvas)
            canvas.restore()
            canvas.save(); canvas.scale(scale, scale)
            drawHud(canvas)
            canvas.restore()
        } finally {
            try { h.unlockCanvasAndPost(canvas) } catch (e: IllegalStateException) { /* surface went away mid-frame */ }
        }
    }

    private fun drawPillar(cv: Canvas, pl: IceCrystal) {
        drawPillarHalf(cv, pl, pl.topPoly, true)
        drawPillarHalf(cv, pl, pl.bottomPoly, false)
    }

    private fun polyPath(poly: FloatArray) {
        path.reset(); path.moveTo(poly[0], poly[1])
        var i = 2
        while (i < poly.size) { path.lineTo(poly[i], poly[i + 1]); i += 2 }
        path.close()
    }

    private fun drawPillarHalf(cv: Canvas, pl: IceCrystal, poly: FloatArray, isTop: Boolean) {
        val x = pl.x; val w = GameConfig.PILLAR_WIDTH; val bev = GameConfig.PILLAR_BEVEL
        val end = if (isTop) pl.top else pl.bottom
        // soft drop shadow (offset copy) – cheaper and more compatible than blur shadows
        cv.save(); cv.translate(7f, 0f); polyPath(poly); p.shader = null; p.color = Color.argb(60, 10, 30, 70); cv.drawPath(path, p); cv.restore()
        polyPath(poly)
        cv.save(); cv.translate(x, 0f); path.offset(-x, 0f)
        p.shader = pillarShader; cv.drawPath(path, p); p.shader = null
        cv.clipPath(path)
        p.color = Color.argb(140, 255, 255, 255); cv.drawRect(w * 0.16f, -100f, w * 0.26f, 1100f, p)
        p.color = Color.argb(64, 255, 255, 255); cv.drawRect(w * 0.32f, -100f, w * 0.37f, 1100f, p)
        p.color = Color.argb(41, 20, 80, 140); cv.drawRect(w * 0.68f, -100f, w * 0.82f, 1100f, p)
        // glow toward the open end
        cv.save(); cv.translate(0f, end)
        p.shader = if (isTop) glowTop else glowBottom
        cv.drawRect(0f, if (isTop) -260f else 0f, w, if (isTop) 0f else 260f, p); p.shader = null
        cv.restore()
        s.color = Color.argb(140, 255, 255, 255); s.strokeWidth = 1.6f
        for (cr in pl.cracks) {
            val sy = if (isTop) end - 40f - cr[0] * 300f else end + 40f + cr[0] * 300f
            val sx = w * (0.25f + cr[1] * 0.5f); val dir = if (isTop) -1f else 1f
            cv.drawLine(sx, sy, sx + (cr[2] - 0.5f) * 30f, sy + dir * 22f, s)
            cv.drawLine(sx + (cr[2] - 0.5f) * 30f, sy + dir * 22f, sx + (cr[2] - 0.5f) * 14f - 8f, sy + dir * 46f, s)
        }
        cv.restore()
        polyPath(poly)
        s.color = c("#2D86B8"); s.strokeWidth = 3f; cv.drawPath(path, s)
        s.color = Color.argb(204, 255, 255, 255); s.strokeWidth = 2f
        val ey = if (isTop) end - 2f else end + 2f
        cv.drawLine(x + bev + 2f, ey, x + w - bev - 2f, ey, s)
        if (isTop) {
            // icicles: purely decorative and short, inside the hitbox's forgiveness margin
            val r = Random(pl.seed + 5)
            p.color = Color.argb(242, 220, 246, 255)
            for (k in 0 until 4) {
                val ix = x + bev + 8f + k * (w - 2 * bev - 16f) / 3f; val il = 8f + r.nextFloat() * 12f
                path.reset(); path.moveTo(ix - 5f, end - 1f); path.lineTo(ix, end + il); path.lineTo(ix + 5f, end - 1f); path.close(); cv.drawPath(path, p)
            }
        } else {
            path.reset()
            path.moveTo(x - 6f, end + 16f); path.quadTo(x - 6f, end - 12f, x + 20f, end - 12f); path.lineTo(x + w - 20f, end - 12f)
            path.quadTo(x + w + 6f, end - 12f, x + w + 6f, end + 16f); path.quadTo(x + w - 10f, end + 10f, x + w - 24f, end + 20f)
            path.quadTo(x + w - 40f, end + 8f, x + w / 2f, end + 12f); path.quadTo(x + 30f, end + 24f, x + 16f, end + 12f)
            path.quadTo(x + 4f, end + 8f, x - 6f, end + 16f); path.close()
            p.color = Color.WHITE; cv.drawPath(path, p)
            p.color = Color.argb(115, 150, 190, 230); cv.drawOval(x + w / 2f - w * 0.42f, end + 4f, x + w / 2f + w * 0.42f, end + 12f, p)
        }
    }

    private fun drawGem(cv: Canvas, gx: Float, gy0: Float, animate: Boolean) {
        val y = if (animate) gy0 + sin(t * 3f + gx * 0.01f) * 6f else gy0
        val sx = if (animate) abs(cos(t * 2.4f + gx * 0.01f)) * 0.6f + 0.4f else 1f
        cv.save(); cv.translate(gx, y)
        p.shader = gemGlow; cv.drawCircle(0f, 0f, 34f, p); p.shader = null
        cv.scale(sx, 1f)
        path.reset(); path.moveTo(0f, -20f); path.lineTo(15f, -4f); path.lineTo(0f, 20f); path.lineTo(-15f, -4f); path.close()
        p.shader = gemShader; cv.drawPath(path, p); p.shader = null
        s.color = c("#1D5FA8"); s.strokeWidth = 2f; cv.drawPath(path, s)
        path.reset(); path.moveTo(0f, -20f); path.lineTo(-15f, -4f); path.lineTo(0f, -4f); path.close()
        p.color = Color.argb(178, 255, 255, 255); cv.drawPath(path, p)
        cv.restore()
    }

    private fun drawAurora(cv: Canvas) {
        if (cust.trail != 3 || auroraN < 3) return
        for (i in 1 until auroraN) {
            val f = 1f - i.toFloat() / auroraN
            s.color = if (i % 2 == 1) Color.argb((f * 153).toInt(), 105, 240, 174) else Color.argb((f * 153).toInt(), 179, 136, 255)
            s.strokeWidth = 14f * f + 2f
            cv.drawLine(auroraX[i - 1], auroraY[i - 1], auroraX[i], auroraY[i], s)
        }
    }

    private fun drawParticles(cv: Canvas) {
        for (q in parts) {
            val a = (q.life / q.max).coerceIn(0f, 1f)
            p.color = q.color; p.alpha = (a * 255).toInt()
            when (q.kind) {
                KIND_PUFF -> { p.color = Color.WHITE; p.alpha = (a * 255).toInt(); cv.drawCircle(q.x, q.y, q.size * (1.5f - a * 0.5f), p) }
                KIND_FEATHER -> { cv.save(); cv.translate(q.x, q.y); cv.rotate(Math.toDegrees(q.rot.toDouble()).toFloat()); cv.drawOval(-q.size * 1.6f, -q.size * 0.6f, q.size * 1.6f, q.size * 0.6f, p); cv.restore() }
                KIND_SPARK -> { BirdRenderer.star4(path, q.x, q.y, q.size * 1.5f); cv.drawPath(path, p) }
                KIND_TRAIL -> when (q.rot) {
                    1f -> { BirdRenderer.star4(path, q.x, q.y, q.size); cv.drawPath(path, p) }
                    2f -> { BirdRenderer.heartPath(path, q.x, q.y, q.size); cv.drawPath(path, p) }
                    else -> cv.drawCircle(q.x, q.y, q.size, p)
                }
            }
        }
        p.alpha = 255
    }

    // ------------------------------------------------------------------ HUD
    private fun outlined(cv: Canvas, str: String, x: Float, y: Float, size: Float, fill: Int = Color.WHITE, stroke: Int = c("#13284F")) {
        text.textSize = size
        val base = y - (text.descent() + text.ascent()) / 2f
        text.style = Paint.Style.STROKE; text.strokeWidth = size * 0.16f; text.strokeJoin = Paint.Join.ROUND; text.color = stroke
        cv.drawText(str, x, base + size * 0.06f, text); cv.drawText(str, x, base, text)
        text.style = Paint.Style.FILL; text.color = fill
        cv.drawText(str, x, base, text)
    }

    private fun label(cv: Canvas, str: String, x: Float, y: Float, size: Float, color: Int, align: Paint.Align, bold: Boolean = false) {
        text.textAlign = align; text.textSize = size; text.style = Paint.Style.FILL; text.color = color
        text.typeface = if (bold) fontBlack else fontBold
        cv.drawText(str, x, y, text)
        text.textAlign = Paint.Align.CENTER; text.typeface = fontBlack
    }

    private fun drawHud(cv: Canvas) {
        val W = worldW
        if (state == State.PLAYING || state == State.DYING || state == State.PAUSED) {
            outlined(cv, score.toString(), W / 2f, 110f, 86f)
            p.color = Color.argb(115, 9, 18, 40); rect.set(18f, 30f, 122f, 72f); cv.drawRoundRect(rect, 21f, 21f, p)
            cv.save(); cv.translate(44f, 51f); cv.scale(0.75f, 0.75f); drawGem(cv, 0f, 0f, false); cv.restore()
            outlined(cv, gemsRun.toString(), 92f, 51f, 26f, Color.WHITE, c("#0E1A33"))
            // pause button
            pauseBtn.set(W - 76f, 26f, W - 22f, 80f)
            p.color = Color.argb(115, 9, 18, 40); cv.drawRoundRect(pauseBtn, 16f, 16f, p)
            p.color = Color.WHITE
            cv.drawRoundRect(W - 58f, 40f, W - 52f, 66f, 3f, 3f, p); cv.drawRoundRect(W - 46f, 40f, W - 40f, 66f, 3f, 3f, p)
        }
        for (q in popups) { text.alpha = 255; outlined(cv, q.text, q.x, q.y - q.t * 50f, 28f, c("#FFE082")) }
        when (state) {
            State.READY -> {
                outlined(cv, "Get Ready", W / 2f, 250f, 64f)
                val pulse = 1f + sin(t * 6f) * 0.06f
                cv.save(); cv.translate(W / 2f, 640f); cv.scale(pulse, pulse)
                p.color = Color.argb(128, 9, 18, 40); rect.set(-120f, -34f, 120f, 34f); cv.drawRoundRect(rect, 34f, 34f, p)
                outlined(cv, "TAP TO FLAP", 0f, 0f, 26f, Color.WHITE, c("#0E1A33"))
                cv.restore()
                path.reset(); path.moveTo(W / 2f, 560f - abs(sin(t * 6f)) * 12f); path.lineTo(W / 2f - 16f, 585f); path.lineTo(W / 2f + 16f, 585f); path.close()
                p.color = Color.argb(217, 255, 255, 255); cv.drawPath(path, p)
            }
            State.PAUSED -> {
                p.color = Color.argb(115, 6, 12, 30); cv.drawRect(0f, 0f, W, GameConfig.WORLD_H, p)
                outlined(cv, "Paused", W / 2f, 420f, 64f)
                outlined(cv, "Tap to continue", W / 2f, 510f, 28f, Color.WHITE, c("#0E1A33"))
            }
            State.OVER -> drawGameOver(cv)
            else -> {}
        }
        if (flash > 0f) { p.color = Color.argb((flash * 217).toInt(), 255, 255, 255); cv.drawRect(0f, 0f, W, GameConfig.WORLD_H, p) }
    }

    private fun easeOutBack(x: Float): Float { val s = 1.6f; val t = x.coerceIn(0f, 1f) - 1f; return t * t * ((s + 1) * t + s) + 1f }

    private fun drawGameOver(cv: Canvas) {
        val W = worldW; val tt = overT
        p.color = Color.argb((min(0.45f, tt * 1.2f) * 255).toInt(), 6, 12, 30); cv.drawRect(0f, 0f, W, GameConfig.WORLD_H, p)
        val k = easeOutBack(tt / 0.45f); val pw = min(W - 60f, 440f); val px = (W - pw) / 2f; val py = 300f + (1f - k) * 500f
        outlined(cv, "Game Over", W / 2f, 220f - (1f - min(1f, tt / 0.3f)) * 120f, 70f, Color.WHITE, c("#7A1C2E"))
        p.color = Color.argb(70, 0, 0, 0); rect.set(px, py + 10f, px + pw, py + 270f); cv.drawRoundRect(rect, 28f, 28f, p)
        p.color = c("#F7FBFF"); rect.set(px, py, px + pw, py + 260f); cv.drawRoundRect(rect, 28f, 28f, p)
        p.color = c("#E3EEF9"); rect.set(px + 14f, py + 14f, px + pw - 14f, py + 246f); cv.drawRoundRect(rect, 20f, 20f, p)
        // medal
        val sc = score
        val medal: Triple<String, Int, Int>? = when {
            sc >= 100 -> Triple("PLATINUM", c("#E5F4FF"), c("#9FC6E6"))
            sc >= 50 -> Triple("GOLD", c("#FFD54F"), c("#C79100"))
            sc >= 25 -> Triple("SILVER", c("#ECEFF1"), c("#90A4AE"))
            sc >= 10 -> Triple("BRONZE", c("#E0A066"), c("#8D5524"))
            else -> null
        }
        val mx = px + 90f; val my = py + 130f
        label(cv, "MEDAL", mx, py + 58f, 16f, c("#7C8DB0"), Paint.Align.CENTER)
        if (medal != null) {
            p.shader = RadialGradient(mx - 12f, my - 12f, 58f, intArrayOf(Color.WHITE, medal.second, medal.third), floatArrayOf(0f, 0.35f, 1f), Shader.TileMode.CLAMP)
            cv.drawCircle(mx, my, 44f, p); p.shader = null
            s.color = medal.third; s.strokeWidth = 4f; cv.drawCircle(mx, my, 44f, s)
            p.color = Color.argb(230, 255, 255, 255); BirdRenderer.star4(path, mx, my, 20f); cv.drawPath(path, p)
            label(cv, medal.first, mx, my + 70f, 13f, c("#5C6B8A"), Paint.Align.CENTER)
        } else {
            s.color = c("#C6D4E8"); s.strokeWidth = 3f; s.pathEffect = DashPathEffect(floatArrayOf(6f, 6f), 0f)
            cv.drawCircle(mx, my, 44f, s); s.pathEffect = null
            label(cv, "10 for bronze", mx, my + 70f, 12f, c("#9AA8C4"), Paint.Align.CENTER)
        }
        val rx = px + pw - 40f
        label(cv, "SCORE", rx, py + 58f, 16f, c("#7C8DB0"), Paint.Align.RIGHT)
        label(cv, sc.toString(), rx, py + 118f, 52f, c("#13284F"), Paint.Align.RIGHT, true)
        label(cv, "BEST", rx, py + 156f, 16f, c("#7C8DB0"), Paint.Align.RIGHT)
        label(cv, CustomizationManager.bestScore.toString(), rx, py + 206f, 40f, c("#13284F"), Paint.Align.RIGHT, true)
        if (newBest) {
            p.color = c("#FF5252"); rect.set(rx - 118f, py + 139f, rx - 60f, py + 163f); cv.drawRoundRect(rect, 12f, 12f, p)
            label(cv, "NEW", rx - 89f, py + 156f, 13f, Color.WHITE, Paint.Align.CENTER, true)
        }
        label(cv, "+$gemsRun gems collected", px + pw / 2f, py + 238f, 15f, c("#2B7FD8"), Paint.Align.CENTER)
        val by = py + 290f; val bw = (pw - 16f) / 2f
        retryBtn.set(px, by, px + bw, by + 70f); menuBtn.set(px + bw + 16f, by, px + pw, by + 70f)
        if (tt > 0.35f) {
            button(cv, retryBtn, "PLAY AGAIN", c("#45D98A"), c("#1FA35D"))
            button(cv, menuBtn, "MENU", c("#5B9DFF"), c("#2E63D8"))
        }
    }

    private fun button(cv: Canvas, r: RectF, str: String, c1: Int, c2: Int) {
        p.color = Color.argb(64, 0, 0, 0); rect.set(r.left, r.top + 6f, r.right, r.bottom + 6f); cv.drawRoundRect(rect, 22f, 22f, p)
        p.shader = LinearGradient(0f, r.top, 0f, r.bottom, c1, c2, Shader.TileMode.CLAMP); cv.drawRoundRect(r, 22f, 22f, p); p.shader = null
        text.textSize = 22f; text.color = Color.WHITE; text.style = Paint.Style.FILL
        cv.drawText(str, r.centerX(), r.centerY() - (text.descent() + text.ascent()) / 2f, text)
    }

    private fun c(hex: String) = Color.parseColor(hex)

    companion object {
        private const val KIND_PUFF = 0; private const val KIND_FEATHER = 1; private const val KIND_SPARK = 2; private const val KIND_TRAIL = 3
    }
}
