package app.sudopersona

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import app.sudopersona.platform.AndroidContext
import app.sudopersona.ui.App

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AndroidContext.app = applicationContext
        // Don't let screenshots, screen recordings or the recent-apps view show what's on screen.
        window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        enableEdgeToEdge()
        val model = SharedModel.get(this)
        setContent { App(model) }
    }

    override fun onStop() {
        super.onStop()
        // The app left the screen (home button, another app, screen off). "Lock when leaving the app" uses this.
        if (!isChangingConfigurations) app.sudopersona.platform.AppLifecycle.backgrounded()
    }
}
