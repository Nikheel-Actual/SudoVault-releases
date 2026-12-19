package app.sudopersona.platform

import app.sudopersona.core.AppJson
import kotlinx.serialization.Serializable

enum class ThemeMode(val label: String) { SYSTEM("Match System"), LIGHT("Light"), DARK("Dark") }

/** How the app looks on this device. It stays on this device, so each device can follow its own light or dark setting. */
@Serializable
data class AppearancePrefs(val theme: ThemeMode = ThemeMode.SYSTEM)

object AppearanceSettings {
    private const val FILE = "appearance.json"

    fun load(): AppearancePrefs =
        Platform.readFile(FILE)?.let { runCatching { AppJson.decodeFromString(AppearancePrefs.serializer(), it) }.getOrNull() } ?: AppearancePrefs()

    fun save(p: AppearancePrefs) = Platform.writeFile(FILE, AppJson.encodeToString(AppearancePrefs.serializer(), p))
}
