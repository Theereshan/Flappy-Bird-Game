package com.example.jbird

import android.content.Intent
import android.graphics.*
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

class MainMenuActivity : AppCompatActivity() {

    private lateinit var scene: MenuSceneView
    private lateinit var bestChip: TextView
    private lateinit var gemChip: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Ui.immersive(this)
        CustomizationManager.load(this)
        val c = this

        val root = FrameLayout(c)
        scene = MenuSceneView(c)
        root.addView(scene, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))

        val col = LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(Ui.dpi(c, 28f), Ui.dpi(c, 36f), Ui.dpi(c, 28f), Ui.dpi(c, 36f))
        }

        val chips = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL }
        bestChip = Ui.chip(c, "")
        gemChip = Ui.chip(c, "")
        chips.addView(bestChip)
        chips.addView(View(c), LinearLayout.LayoutParams(0, 1, 1f))
        chips.addView(gemChip)
        col.addView(chips, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))

        val title = object : TextView(c) {
            // ice-gradient fill applied once the text has a size
            override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
                super.onSizeChanged(w, h, ow, oh)
                paint.shader = LinearGradient(0f, 0f, 0f, h.toFloat(),
                    intArrayOf(Color.WHITE, Color.parseColor("#D6F3FF"), Color.parseColor("#8FD3F0")), floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
            }
        }.apply {
            text = "J BIRD"; textSize = 76f; typeface = Ui.black; gravity = Gravity.CENTER
            setShadowLayer(Ui.dp(c, 1f), 0f, Ui.dp(c, 4f), Color.parseColor("#1B3A6B"))
            letterSpacing = 0.03f
        }
        col.addView(title, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = Ui.dpi(c, 48f) })

        val sub = TextView(c).apply {
            text = "WINTER EDITION"; textSize = 13f; typeface = Ui.black; letterSpacing = 0.45f
            setTextColor(Color.parseColor("#FFD9B0")); gravity = Gravity.CENTER
        }
        col.addView(sub, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))

        col.addView(View(c), LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))

        col.addView(Ui.gameButton(c, "PLAY", Color.parseColor("#45D98A"), Color.parseColor("#1FA35D")) {
            startActivity(Intent(c, MainActivity::class.java))
        }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        col.addView(Ui.gameButton(c, "CUSTOMISE", Color.parseColor("#5B9DFF"), Color.parseColor("#2E63D8")) {
            startActivity(Intent(c, CustomizationActivity::class.java))
        }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = Ui.dpi(c, 14f) })

        root.addView(col, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        setContentView(root)
    }

    override fun onResume() {
        super.onResume()
        Ui.immersive(this)
        bestChip.text = "🏆  ${CustomizationManager.bestScore}"
        gemChip.text = "💎  ${CustomizationManager.gems}"
        scene.invalidate()
    }

    override fun onStop() {
        super.onStop()
        scene.release() // don't hold the menu's backdrop bitmaps while the game is running
    }
}
