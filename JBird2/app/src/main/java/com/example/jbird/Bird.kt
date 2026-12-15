package com.example.jbird

import kotlin.math.min

/**
 * Bird physics in WORLD units (the world is always 1000 units tall, see GameConfig),
 * driven by real elapsed seconds — so it feels identical on every phone and refresh rate.
 */
class Bird(var x: Float, var y: Float) {
    var vy = 0f
    var angle = 0f          // degrees, + = nose down
    var alive = true

    fun flap() {
        // Set (not add) the upward speed: every tap gives the same, predictable lift.
        vy = GameConfig.FLAP_VELOCITY
    }

    fun step(dt: Float) {
        vy = min(vy + GameConfig.GRAVITY * dt, GameConfig.MAX_FALL_SPEED)
        y += vy * dt
        // Soft ceiling: stop at the top instead of dying off-screen.
        val top = -40f + GameConfig.BIRD_RADIUS
        if (y < top) { y = top; if (vy < 0f) vy = 0f }
    }

    /** Smoothly tilt toward the velocity: quick nose-up on flap, gradual nose-dive while falling. */
    fun updateTilt(dt: Float) {
        val target = if (vy < 0f) -24f else min(90f, -24f + (vy - 120f) * 0.16f)
        val rate = if (target > angle) (if (vy > 500f) 7f else 3.5f) else 14f
        angle += (target - angle) * min(1f, dt * rate)
    }
}
