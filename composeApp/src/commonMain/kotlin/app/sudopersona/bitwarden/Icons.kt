package app.sudopersona.bitwarden

import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentLength
import io.ktor.http.contentType
import io.ktor.utils.io.readRemaining
import kotlinx.io.readByteArray

/**
 * Gets website icons from the account's own server: `GET {iconsUrl}/{hostname}/icon.png`.
 *
 * Only the site's name leaves the device. No page address, username or other item details, and no
 * sign-in token, cookies or device details (callers use [app.sudopersona.platform.Platform.iconHttpClient]).
 * "Go look over there" answers are never followed. If a server is set up to send icon requests on
 * to someone else, the site gets a letter instead, so its name isn't passed on.
 */
object SiteIcons {
    /** The biggest icon file allowed. Icons are usually under 5 KB. */
    const val MAX_BYTES = 64 * 1024

    /** The biggest picture size allowed once opened. This stops tiny files that open into huge pictures. */
    const val MAX_PIXELS = 512 * 512

    /** Site names that only work on your own network or on private networks. These are never sent anywhere. */
    private val privateSuffixes = listOf(
        ".local", ".localhost", ".internal", ".intranet", ".lan", ".home", ".corp", ".private",
        ".home.arpa", ".arpa", ".test", ".example", ".invalid", ".onion", ".i2p",
    )

    private val label = Regex("^[a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?$")

    /**
     * The site name to ask about, from a saved address or a plain site name ("example.com"). Nothing
     * if this site gets no icon: not a web address, a number address, a one-word or private name, or broken.
     */
    fun hostFor(uri: String?): String? {
        val raw = uri?.trim().orEmpty()
        if (raw.isEmpty()) return null
        val hasScheme = Regex("^[a-zA-Z][a-zA-Z0-9+.-]*:").containsMatchIn(raw)
        val withScheme = if (hasScheme) raw else "https://$raw"
        val m = Regex("^https?://(?:[^@/?#]*@)?([^/?#:\\[\\]]+)(?::\\d+)?(?:[/?#]|$)", RegexOption.IGNORE_CASE).find(withScheme)
            ?: return null
        val host = m.groupValues[1].lowercase().trimEnd('.')
        if (host.length > 253 || !host.contains('.')) return null
        val labels = host.split('.')
        if (!labels.all { label.matches(it) }) return null
        if (labels.last().all { it.isDigit() }) return null // a number address
        if (privateSuffixes.any { host.endsWith(it) }) return null
        return host
    }

    fun iconUrl(server: ServerConfig, host: String): String = "${server.iconsUrl}/$host/icon.png"

    /**
     * The icon's bytes. Nothing if the server has none, said "go look over there", sent something
     * that isn't a small picture, or couldn't be reached.
     */
    suspend fun fetch(http: HttpClient, server: ServerConfig, host: String): ByteArray? {
        val resp = http.get(iconUrl(server, host))
        if (resp.status != HttpStatusCode.OK) return null
        val type = resp.contentType()
        if (type == null || type.contentType != "image") return null
        if ((resp.contentLength() ?: 0L) > MAX_BYTES) return null
        val bytes = resp.bodyAsChannel().readRemaining(MAX_BYTES + 1L).readByteArray()
        return bytes.takeIf { it.isNotEmpty() && it.size <= MAX_BYTES }
    }
}
