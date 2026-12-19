package app.sudopersona.platform

import app.sudopersona.bitwarden.DeviceKind
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.win32.StdCallLibrary

/**
 * Says yes while the computer's lock screen is showing. On Windows the lock screen is a special
 * screen normal apps can't open, so failing to open it means the computer is locked. On Mac and
 * Linux this always says no; the idle check and "lock when minimized" handle those.
 */
actual fun isScreenLocked(): Boolean = when (Platform.deviceKind) {
    DeviceKind.WINDOWS -> WinDesktop.locked()
    else -> false
}

private object WinDesktop {
    private const val DESKTOP_SWITCHDESKTOP = 0x0100

    @Suppress("FunctionName")
    private interface User32 : StdCallLibrary {
        fun OpenInputDesktop(dwFlags: Int, fInherit: Boolean, dwDesiredAccess: Int): Pointer?
        fun SwitchDesktop(hDesktop: Pointer): Boolean
        fun CloseDesktop(hDesktop: Pointer): Boolean
    }

    private val user32: User32? by lazy { runCatching { Native.load("user32", User32::class.java) }.getOrNull() }

    fun locked(): Boolean {
        val u = user32 ?: return false
        return runCatching {
            val desk = u.OpenInputDesktop(0, false, DESKTOP_SWITCHDESKTOP) ?: return@runCatching true
            try {
                !u.SwitchDesktop(desk) // this fails while the lock screen has the keyboard and mouse
            } finally {
                u.CloseDesktop(desk)
            }
        }.getOrDefault(false)
    }
}
