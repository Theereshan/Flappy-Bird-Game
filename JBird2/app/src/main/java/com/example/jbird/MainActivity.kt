package com.example.jbird

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity() {

    private lateinit var gameView: GameView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Ui.immersive(this)
        gameView = GameView(this).apply { onExitToMenu = { finish() } }
        setContentView(gameView)
    }

    override fun onResume() {
        super.onResume()
        gameView.resume()
    }

    override fun onPause() {
        super.onPause()
        gameView.pause()   // also auto-pauses a running game (tap to continue)
    }

    override fun onDestroy() {
        super.onDestroy()
        gameView.release()
    }
}
