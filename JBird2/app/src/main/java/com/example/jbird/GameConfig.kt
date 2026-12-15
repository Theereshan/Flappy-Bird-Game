package com.example.jbird

/**
 * All tuning in one place. Units are WORLD units: the visible world is always 1000 units tall and
 * the canvas is scaled to fit, so difficulty is the same on a 720p phone and a 1440p tablet.
 * Speeds are units/second, gravity units/second².
 */
object GameConfig {
    const val WORLD_H = 1000f
    const val GROUND_Y = 890f
    const val STEP = 1f / 120f            // fixed physics step

    const val GRAVITY = 1900f
    const val FLAP_VELOCITY = -600f
    const val MAX_FALL_SPEED = 850f

    const val BIRD_RADIUS = 36f           // visual size
    const val BIRD_HIT_RADIUS = 27f       // forgiving hitbox (feathers can brush the ice)

    const val PILLAR_WIDTH = 118f
    const val PILLAR_BEVEL = 16f
    const val PILLAR_SPACING = 330f       // distance between pillars, not frames
    const val GEM_CHANCE = 0.45f

    fun speed(score: Int) = minOf(290f, 215f + score * 1.3f)
    fun gap(score: Int) = maxOf(215f, 282f - score * 1.3f)
}
