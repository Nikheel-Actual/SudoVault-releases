package app.sudopersona

import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import app.sudopersona.persona.siteFromText
import app.sudopersona.platform.AppLifecycle
import app.sudopersona.platform.WindowsHotkey
import app.sudopersona.ui.App
import app.sudopersona.ui.QuickMintHotkey
import app.sudopersona.ui.QuickMintSettings
import org.jetbrains.skia.Image
import java.awt.Toolkit
import java.awt.datatransfer.DataFlavor
import javax.swing.SwingUtilities

/** The picture shown on the window and taskbar. The installer uses composeApp/packaging/icon.*. */
private val appIcon by lazy {
    val bytes = checkNotNull(Thread.currentThread().contextClassLoader.getResourceAsStream("icon.png")) { "icon.png missing" }
        .use { it.readBytes() }
    BitmapPainter(Image.makeFromEncoded(bytes).toComposeImageBitmap())
}

/** If you copied a web address (like a sign-up page), this gives back its website. Otherwise nothing. */
private fun clipboardSite(): String? = runCatching {
    siteFromText(Toolkit.getDefaultToolkit().systemClipboard.getData(DataFlavor.stringFlavor) as? String)
}.getOrNull()

fun main() = application {
    val state = rememberWindowState(width = 1100.dp, height = 760.dp)
    // Tell the app when the window is minimized, for the "Lock when minimized" setting.
    LaunchedEffect(state) {
        snapshotFlow { state.isMinimized }.collect { if (it) AppLifecycle.backgrounded() }
    }
    Window(
        onCloseRequest = ::exitApplication,
        title = "SudoVault",
        icon = appIcon,
        state = state,
    ) {
        val frame = window
        // Ctrl+Alt+M brings the app to the front with New Identity open (Settings → Mint at Signup).
        DisposableEffect(Unit) {
            val hotkey = if (WindowsHotkey.supported) {
                WindowsHotkey {
                    SwingUtilities.invokeLater {
                        state.isMinimized = false
                        frame.isVisible = true
                        // Briefly put the window on top of everything so it really comes to the front.
                        frame.isAlwaysOnTop = true
                        frame.toFront()
                        frame.requestFocus()
                        frame.isAlwaysOnTop = false
                        QuickMintHotkey.onPress?.invoke(clipboardSite())
                    }
                }
            } else {
                null
            }
            QuickMintHotkey.controller = hotkey
            if (hotkey != null && QuickMintSettings.load().hotkey) hotkey.setEnabled(true)
            onDispose {
                hotkey?.setEnabled(false)
                QuickMintHotkey.controller = null
            }
        }
        App()
    }
}
