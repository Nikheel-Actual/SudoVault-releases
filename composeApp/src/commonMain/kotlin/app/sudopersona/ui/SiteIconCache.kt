package app.sudopersona.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import app.sudopersona.bitwarden.ServerConfig
import app.sudopersona.bitwarden.SiteIcons
import app.sudopersona.platform.Platform
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/** Opens a small icon picture. Nothing if it isn't a picture or is bigger than [SiteIcons.MAX_PIXELS]. */
internal expect fun decodeSiteIcon(bytes: ByteArray): ImageBitmap?

/** The app's icon store, handed down from the top so any [SiteTile] can use it. */
internal val LocalSiteIcons = compositionLocalOf<SiteIconCache?> { null }

/**
 * Website icons for the open vault. They're kept in memory only, because the site names come from
 * the vault, so nothing is saved to disk. [clear] throws it all away on lock and sign-out. Each
 * site is asked for at most once per unlock (sites with no icon are remembered too).
 */
internal class SiteIconCache(
    /** Names this profile's settings file. */
    profileKey: String,
    /** The starting setting if it was never changed. It's off for Pseudonym, because the icon server would see its sites. */
    defaultOn: Boolean,
    /** The profile's route, so icons go through the private network when the profile does. */
    private val route: app.sudopersona.platform.NetworkRoute? = null,
    private val server: () -> ServerConfig?,
) {
    private val http by lazy { HttpClients.icons(route) }
    private val images = mutableStateMapOf<String, ImageBitmap?>()
    private val inFlight = mutableSetOf<String>()
    private val limit = Semaphore(4)
    private var generation = 0
    private val settingFile = "site-icons-$profileKey.txt"

    /**
     * "Show website icons" for this profile, on this device only. Each profile has its own switch,
     * because the icon server sees every site shown, from your internet address. If an older
     * version had icons turned off for everyone, they stay off until changed here.
     */
    var enabled by mutableStateOf(
        when (Platform.readFile(settingFile)?.trim()) {
            "on" -> true
            "off" -> false
            else -> defaultOn && Platform.readFile(LEGACY_SETTING_FILE)?.trim() != "off"
        },
    )
        private set

    fun setShown(on: Boolean) {
        Platform.writeFile(settingFile, if (on) "on" else "off")
        enabled = on
        if (!on) clear()
    }

    fun clear() {
        generation++
        images.clear()
        inFlight.clear()
    }

    /** The icon for [site] (a web address or site name), fetched in the background. Nothing until it arrives, or if there isn't one. */
    @Composable
    fun imageFor(site: String?): ImageBitmap? {
        if (!enabled) return null
        val host = remember(site) { SiteIcons.hostFor(site) } ?: return null
        val srv = server() ?: return null
        LaunchedEffect(host, srv) { load(srv, host) }
        return images[host]
    }

    private suspend fun load(srv: ServerConfig, host: String) {
        if (images.containsKey(host) || !inFlight.add(host)) return
        val gen = generation
        try {
            val image = try {
                limit.withPermit { SiteIcons.fetch(http, srv, host) }?.let { decodeSiteIcon(it) }
            } catch (e: CancellationException) {
                throw e // the tile left the screen before it finished, so try again next time it shows
            } catch (_: Exception) {
                null // no internet, a connection error or a bad picture: show a letter instead until the next unlock
            }
            if (gen == generation && enabled) images[host] = image
        } finally {
            if (gen == generation) inFlight.remove(host)
        }
    }

    private companion object {
        const val LEGACY_SETTING_FILE = "site-icons.txt"
    }
}
