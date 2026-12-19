@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlinx.cinterop.BetaInteropApi::class)

package app.sudopersona.ios

import androidx.compose.ui.window.ComposeUIViewController
import app.sudopersona.ui.App
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import platform.Security.SecRandomCopyBytes
import platform.Security.kSecRandomDefault
import platform.UIKit.UIViewController
import kotlin.random.Random

/** Where the iPhone app starts. The iPhone side calls this after it connects the vault library. */
fun MainViewController(): UIViewController = ComposeUIViewController { App() }

/** Random numbers from the phone's own secure random number maker. */
internal object IosSecureRandom : Random() {
    override fun nextBits(bitCount: Int): Int {
        val buf = ByteArray(4)
        buf.usePinned { SecRandomCopyBytes(kSecRandomDefault, 4u, it.addressOf(0)) }
        val v = (buf[0].toInt() and 0xff) or ((buf[1].toInt() and 0xff) shl 8) or ((buf[2].toInt() and 0xff) shl 16) or ((buf[3].toInt() and 0xff) shl 24)
        return if (bitCount == 0) 0 else (v ushr (32 - bitCount)) and (-bitCount shr 31)
    }
}
