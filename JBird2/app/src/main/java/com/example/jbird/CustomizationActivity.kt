package com.example.jbird

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.*
import androidx.appcompat.app.AppCompatActivity

/** Wardrobe: live preview, category tabs, item cards with real thumbnails, gem prices and persistence. */
class CustomizationActivity : AppCompatActivity() {

    private lateinit var preview: BirdPreviewView
    private lateinit var tabs: LinearLayout
    private lateinit var grid: GridLayout
    private lateinit var gemsLabel: TextView
    private var current = Category.COLORS
    private var toast: Toast? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Ui.immersive(this)
        CustomizationManager.load(this)
        val c = this

        val root = LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.gradient(Ui.NAVY, Color.parseColor("#0B1428"), 0f)
        }

        // header
        val header = LinearLayout(c).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(Ui.dpi(c, 16f), Ui.dpi(c, 18f), Ui.dpi(c, 16f), Ui.dpi(c, 6f))
        }
        val back = TextView(c).apply {
            text = "‹"; textSize = 26f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
            background = Ui.rounded(Color.argb(20, 255, 255, 255), Ui.dp(c, 12f))
            setOnClickListener { finish() }
        }
        header.addView(back, LinearLayout.LayoutParams(Ui.dpi(c, 42f), Ui.dpi(c, 42f)))
        header.addView(TextView(c).apply {
            text = "WARDROBE"; textSize = 18f; typeface = Ui.black; letterSpacing = 0.06f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
        }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        gemsLabel = Ui.chip(c, "")
        header.addView(gemsLabel)
        root.addView(header)

        // live preview
        preview = BirdPreviewView(c).apply { cornerRadius = Ui.dp(c, 22f) }
        root.addView(preview, LinearLayout.LayoutParams(MATCH_PARENT, 0, 0.42f).apply {
            setMargins(Ui.dpi(c, 16f), Ui.dpi(c, 6f), Ui.dpi(c, 16f), 0)
        })

        // category tabs
        tabs = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL; setPadding(Ui.dpi(c, 16f), Ui.dpi(c, 12f), Ui.dpi(c, 16f), Ui.dpi(c, 8f)) }
        for (cat in Category.values()) {
            tabs.addView(TextView(c).apply {
                text = cat.title; textSize = 13f; typeface = Ui.black
                setPadding(Ui.dpi(c, 14f), Ui.dpi(c, 8f), Ui.dpi(c, 14f), Ui.dpi(c, 8f))
                setOnClickListener { load(cat) }
            }, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginEnd = Ui.dpi(c, 8f) })
        }
        root.addView(HorizontalScrollView(c).apply { isHorizontalScrollBarEnabled = false; addView(tabs) })

        // item grid
        grid = GridLayout(c).apply { columnCount = 3; setPadding(Ui.dpi(c, 11f), Ui.dpi(c, 2f), Ui.dpi(c, 11f), Ui.dpi(c, 16f)) }
        root.addView(ScrollView(c).apply { addView(grid) }, LinearLayout.LayoutParams(MATCH_PARENT, 0, 0.58f))

        // play
        root.addView(Ui.gameButton(c, "START PLAYING", Color.parseColor("#45D98A"), Color.parseColor("#1FA35D")) {
            startActivity(Intent(c, MainActivity::class.java)); finish()
        }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { setMargins(Ui.dpi(c, 16f), Ui.dpi(c, 4f), Ui.dpi(c, 16f), Ui.dpi(c, 20f)) })

        setContentView(root)
        load(Category.COLORS)
    }

    private fun refreshGems() { gemsLabel.text = "💎  ${CustomizationManager.gems}" }

    private fun load(cat: Category) {
        current = cat
        refreshGems()
        for (i in 0 until tabs.childCount) {
            val tv = tabs.getChildAt(i) as TextView
            val on = i == cat.ordinal
            tv.background = Ui.rounded(if (on) Color.WHITE else Color.argb(18, 255, 255, 255), Ui.dp(this, 999f))
            tv.setTextColor(if (on) Ui.NAVY else Color.parseColor("#B9C7E6"))
        }
        grid.removeAllViews()
        val equipped = CustomizationManager.currentCustomization[cat]
        Catalog.items(cat).forEachIndexed { i, item -> grid.addView(card(cat, i, item, equipped == i)) }
    }

    private fun card(cat: Category, i: Int, item: Item, equipped: Boolean): View {
        val c = this
        val owned = CustomizationManager.isOwned(cat, i)
        val card = LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.dpi(c, 6f), Ui.dpi(c, 6f), Ui.dpi(c, 6f), Ui.dpi(c, 8f))
            background = Ui.rounded(Ui.NAVY_2, Ui.dp(c, 16f), if (equipped) Ui.GOLD else Color.argb(15, 255, 255, 255), Ui.dpi(c, if (equipped) 2.5f else 1f))
            layoutParams = GridLayout.LayoutParams().apply {
                width = 0; height = WRAP_CONTENT
                columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                setMargins(Ui.dpi(c, 5f), Ui.dpi(c, 5f), Ui.dpi(c, 5f), Ui.dpi(c, 5f))
            }
        }
        card.addView(ItemThumbView(c, cat, i).apply { locked = !owned }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        card.addView(TextView(c).apply {
            text = item.name; textSize = 11f; typeface = Ui.bold; setTextColor(Color.parseColor("#DCE6FA"))
            gravity = Gravity.CENTER; maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END
            setPadding(0, Ui.dpi(c, 5f), 0, 0)
        })
        card.addView(TextView(c).apply {
            text = when { equipped -> "EQUIPPED"; owned -> "OWNED"; else -> "💎 ${item.price}" }
            textSize = 11f; typeface = Ui.black; gravity = Gravity.CENTER
            setTextColor(when { equipped -> Ui.GOLD; owned -> Color.parseColor("#8FA3CC"); else -> Ui.ICE })
        })
        card.setOnClickListener {
            val wasOwned = owned
            if (CustomizationManager.selectOrBuy(c, cat, i)) {
                if (!wasOwned) say("Unlocked ${item.name}!")
                preview.celebrate()
                load(cat)
            } else {
                card.animate().translationX(Ui.dp(c, 6f)).setDuration(50).withEndAction {
                    card.animate().translationX(-Ui.dp(c, 6f)).setDuration(70).withEndAction {
                        card.animate().translationX(0f).setDuration(50).start()
                    }.start()
                }.start()
                say("Need ${item.price - CustomizationManager.gems} more 💎 – grab gems between the ice!")
            }
        }
        return card
    }

    private fun say(msg: String) {
        toast?.cancel()
        toast = Toast.makeText(this, msg, Toast.LENGTH_SHORT).also { it.show() }
    }
}
