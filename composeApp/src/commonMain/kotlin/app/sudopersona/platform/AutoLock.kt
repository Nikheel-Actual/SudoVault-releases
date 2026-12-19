package app.sudopersona.platform

import app.sudopersona.core.AppJson
import kotlinx.serialization.Serializable

/** Lock settings for this device only. They aren't shared, since a phone and a computer usually need different times. */
@Serializable
data class LockPrefs(
    /** Lock after this many minutes with no typing or clicking. 0 means never. */
    val idleMinutes: Int = 15,
    /** Lock as soon as the window is minimized (computer) or the app leaves the screen (phone). */
    val lockOnBackground: Boolean = false,
    /** Idle time for each profile, in minutes (0 means never). Profiles not listed use [idleMinutes]. */
    val perProfile: Map<String, Int> = emptyMap(),
    /** Unlocking one profile locks all the others, so only one vault is ever open at a time. */
    val oneUnlocked: Boolean = false,
) {
    fun minutesFor(profileKey: String): Int = perProfile[profileKey] ?: idleMinutes
}

/**
 * Says whether the device's lock screen is showing. It's checked every few seconds while a vault is
 * open, and if it says yes, everything locks. Devices that can't tell always say no.
 */
expect fun isScreenLocked(): Boolean

object LockSettings {
    private const val FILE = "lock-settings.json"
    val idleChoices = listOf(1, 5, 15, 60, 0)

    fun load(): LockPrefs = Platform.readFile(FILE)?.let { runCatching { AppJson.decodeFromString(LockPrefs.serializer(), it) }.getOrNull() } ?: LockPrefs()

    fun save(p: LockPrefs) = Platform.writeFile(FILE, AppJson.encodeToString(LockPrefs.serializer(), p))

    fun label(minutes: Int): String = when (minutes) {
        0 -> "Never"
        1 -> "After 1 minute"
        60 -> "After 1 hour"
        else -> "After $minutes minutes"
    }
}

/** The app's start code calls this when the app goes into the background (window minimized, or the app left the screen). */
object AppLifecycle {
    var onBackground: (() -> Unit)? = null

    /** Set while the app opened a system window itself (like a file picker) and will come right back. */
    var expectingReturn = false

    fun backgrounded() {
        if (expectingReturn) return
        onBackground?.invoke()
    }
}
