package app.sudopersona.platform

import android.app.KeyguardManager
import android.content.Context

/** Says yes while the phone's lock screen is showing, like right after the screen turns off. */
actual fun isScreenLocked(): Boolean = runCatching {
    (AndroidContext.app.getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager).isKeyguardLocked
}.getOrDefault(false)
