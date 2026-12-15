package com.example.jbird

import android.content.Context
import android.graphics.Color

/**
 * Catalogue of everything the bird can wear.
 * c1 = main colour, c2 = accent colour, price = gems (0 = free).
 */
data class Item(val name: String, val c1: Int, val c2: Int, val price: Int)

private fun item(name: String, c1: String?, c2: String?, price: Int) =
    Item(name, if (c1 == null) Color.TRANSPARENT else Color.parseColor(c1),
        if (c2 == null) Color.TRANSPARENT else Color.parseColor(c2), price)

enum class Category(val title: String) {
    COLORS("Colours"), HATS("Hats"), SCARVES("Scarves"), COATS("Coats"),
    BOOTS("Boots"), GLASSES("Eyewear"), TRAILS("Trails")
}

/** Hat shapes, index-aligned with Catalog.hats. */
enum class HatStyle { NONE, BEANIE_RED, SANTA, BLUE_BEANIE, EAR_MUFFS, WINTER_CAP, TOP_HAT, POMPOM, CROWN, ANTLERS }

object Catalog {
    val colors = listOf(
        item("Rose", "#F06292", "#FFB3CF", 0), item("Cardinal", "#E53935", "#FF8A80", 0),
        item("Sky", "#1E88E5", "#90CAF9", 0), item("Plum", "#8E24AA", "#E1BEE7", 15),
        item("Leaf", "#43A047", "#A5D6A7", 15), item("Tangerine", "#FB8C00", "#FFCC80", 15),
        item("Sunny", "#FDD835", "#FFF59D", 20), item("Lagoon", "#00897B", "#80CBC4", 20),
        item("Cocoa", "#6D4C41", "#BCAAA4", 20), item("Slate", "#546E7A", "#B0BEC5", 25),
        item("Arctic", "#ECEFF1", "#FFFFFF", 40), item("Midnight", "#283593", "#7986CB", 50)
    )
    val scarves = listOf(
        item("None", null, null, 0), item("Classic Red", "#E53935", "#FFEB3B", 0),
        item("Candy Cane", "#FFFFFF", "#E53935", 10), item("Blue Stripes", "#1976D2", "#FFFFFF", 10),
        item("Green Plaid", "#2E7D32", "#FFD700", 15), item("Purple Sparkle", "#7B1FA2", "#E1BEE7", 20),
        item("Orange Warm", "#F57C00", "#FFF3E0", 15), item("Pink Fluffy", "#EC407A", "#F8BBD0", 20)
    )
    val coats = listOf(
        item("None", null, null, 0), item("Puffy Red", "#C62828", "#EF5350", 0),
        item("Denim", "#1565C0", "#42A5F5", 20), item("Winter Green", "#2E7D32", "#66BB6A", 20),
        item("Raincoat", "#F9A825", "#FDD835", 25), item("Purple Vest", "#6A1B9A", "#BA68C8", 25),
        item("Leather", "#5D4037", "#8D6E63", 35), item("Teal Parka", "#00796B", "#26A69A", 35)
    )
    val boots = listOf(
        item("None", null, null, 0), item("Red Rubber", "#D32F2F", "#FFCDD2", 0),
        item("Yellow Rain", "#FBC02D", "#FFF9C4", 10), item("Brown Winter", "#5D4037", "#D7CCC8", 15),
        item("Black Snow", "#212121", "#9E9E9E", 15), item("Green Wellies", "#388E3C", "#C8E6C9", 15),
        item("Pink Fluffy", "#C2185B", "#F8BBD0", 20), item("Blue Thermal", "#1565C0", "#BBDEFB", 20)
    )
    val hats = listOf(
        item("None", null, null, 0), item("Red Beanie", "#C62828", "#FFFFFF", 0),
        item("Santa Hat", "#E53935", "#FFFFFF", 15), item("Blue Beanie", "#1565C0", "#FFEB3B", 10),
        item("Ear Muffs", "#EC407A", "#F8BBD0", 15), item("Winter Cap", "#2E7D32", "#FFF9C4", 15),
        item("Top Hat", "#212121", "#E53935", 30), item("Pompom Hat", "#7B1FA2", "#FFFFFF", 20),
        item("Crown", "#FFC107", "#E53935", 60), item("Antlers", "#8D6E63", "#E53935", 40)
    )
    val glasses = listOf(
        item("None", null, null, 0), item("Ski Goggles", "#FF7043", "#7C4DFF", 20),
        item("Shades", "#111111", "#555555", 15), item("Round Specs", "#C9A227", "#BBDEFB", 15),
        item("Heart Shades", "#E91E63", "#F48FB1", 25), item("Monocle", "#C9A227", "#E3F2FD", 30)
    )
    val trails = listOf(
        item("None", null, null, 0), item("Frost", "#FFFFFF", "#BBDEFB", 20),
        item("Sparkle", "#FFD54F", "#FFF8E1", 30), item("Aurora", "#69F0AE", "#B388FF", 50),
        item("Hearts", "#FF4081", "#FF80AB", 35)
    )

    fun items(c: Category): List<Item> = when (c) {
        Category.COLORS -> colors; Category.HATS -> hats; Category.SCARVES -> scarves
        Category.COATS -> coats; Category.BOOTS -> boots; Category.GLASSES -> glasses
        Category.TRAILS -> trails
    }
}

/** What the bird is wearing, as indices into the catalogue. */
data class BirdCustomization(
    var color: Int = 0, var hat: Int = 0, var scarf: Int = 1, var coat: Int = 0,
    var boots: Int = 0, var glasses: Int = 0, var trail: Int = 0
) {
    operator fun get(c: Category): Int = when (c) {
        Category.COLORS -> color; Category.HATS -> hat; Category.SCARVES -> scarf
        Category.COATS -> coat; Category.BOOTS -> boots; Category.GLASSES -> glasses
        Category.TRAILS -> trail
    }

    operator fun set(c: Category, v: Int) {
        when (c) {
            Category.COLORS -> color = v; Category.HATS -> hat = v; Category.SCARVES -> scarf = v
            Category.COATS -> coat = v; Category.BOOTS -> boots = v; Category.GLASSES -> glasses = v
            Category.TRAILS -> trail = v
        }
    }

    val body get() = Catalog.colors[color]
    val hatStyle get() = HatStyle.values()[hat]
}

/**
 * Persistent player state (best score, gems, owned + equipped items).
 * Replaces the old in-memory CustomizationManager, which forgot everything on restart.
 */
object CustomizationManager {
    private const val PREFS = "jbird_v2"
    var currentCustomization = BirdCustomization()
        private set
    var bestScore = 0
        private set
    var gems = 0
        private set
    private val owned = mutableSetOf<String>()
    private var loaded = false

    fun load(context: Context) {
        if (loaded) return
        val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        bestScore = p.getInt("best", 0)
        gems = p.getInt("gems", 30) // small starter balance so the shop is usable immediately
        owned.clear(); owned.addAll(p.getStringSet("owned", emptySet()) ?: emptySet())
        val c = BirdCustomization()
        for (cat in Category.values()) {
            val v = p.getInt("eq_${cat.name}", c[cat])
            c[cat] = v.coerceIn(0, Catalog.items(cat).size - 1)
        }
        currentCustomization = c
        loaded = true
    }

    private fun save(context: Context) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().apply {
            putInt("best", bestScore); putInt("gems", gems); putStringSet("owned", HashSet(owned))
            for (cat in Category.values()) putInt("eq_${cat.name}", currentCustomization[cat])
        }.apply()
    }

    fun isOwned(cat: Category, i: Int) = Catalog.items(cat)[i].price == 0 || owned.contains("${cat.name}:$i")

    /** Equips if owned, buys + equips if affordable. Returns false when the player can't afford it. */
    fun selectOrBuy(context: Context, cat: Category, i: Int): Boolean {
        if (!isOwned(cat, i)) {
            val price = Catalog.items(cat)[i].price
            if (gems < price) return false
            gems -= price
            owned.add("${cat.name}:$i")
        }
        currentCustomization[cat] = i
        save(context)
        return true
    }

    /** Called once per run when the bird dies. Returns true on a new best. */
    fun submitRun(context: Context, score: Int, gemsCollected: Int): Boolean {
        val newBest = score > bestScore
        if (newBest) bestScore = score
        gems += gemsCollected
        save(context)
        return newBest
    }
}
