package app.sudopersona.platform

import app.sudopersona.core.AppJson
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer

/**
 * What your own server's certificates looked like the first time this device connected:
 * [keys] are fingerprints of every public key in the chain, and [anchor] is the name of the
 * trusted root the chain leads up to.
 */
@Serializable
data class TlsPin(val anchor: String, val keys: List<String>, val since: String)

/**
 * Trust the first time for servers you run yourself. Every certificate is still checked the normal
 * way. On top of that, a remembered server must keep showing the same keys, or a chain from the same
 * root. Normal renewals (new key, same root) pass and are remembered. A chain from a different root
 * (a bad root, or something in the middle listening in) is refused until you trust it in Settings.
 * The hosted service's servers aren't remembered this way, because their roots can change.
 */
object TlsPins {
    private const val FILE = "tls-pins.json"
    const val MISMATCH_PREFIX = "Certificate changed:"

    private val serializer = MapSerializer(String.serializer(), TlsPin.serializer())
    private val watched = mutableSetOf<String>()
    private var pins: MutableMap<String, TlsPin>? = null

    private fun all(): MutableMap<String, TlsPin> = pins ?: (
        SealedFiles.read(FILE)?.let { runCatching { AppJson.decodeFromString(serializer, it) }.getOrNull() }.orEmpty().toMutableMap()
        ).also { pins = it }

    private fun save() = SealedFiles.write(FILE, AppJson.encodeToString(serializer, all()))

    /** The server name in a web address ("https://vault.example.com:8443/x" -> "vault.example.com"). */
    fun hostOf(url: String): String = url.substringAfter("://").substringBefore('/').substringBefore(':').lowercase()

    /** Start remembering [host] from its next connection (one of your own servers this device signs in to). */
    @Synchronized
    fun watch(host: String) {
        if (host.isNotBlank()) watched += host.lowercase()
    }

    @Synchronized
    fun isWatched(host: String): Boolean = host.lowercase().let { it in watched || it in all() }

    @Synchronized
    fun pinOf(host: String): TlsPin? = all()[host.lowercase()]

    /**
     * Checks an already-checked chain ([anchor], [keys]) for a watched server, remembering it the
     * first time. Gives back nothing if it's fine, or else the message to stop the connection with.
     */
    @Synchronized
    fun check(host: String, anchor: String, keys: List<String>, now: String): String? {
        val h = host.lowercase()
        val map = all()
        val pin = map[h]
        when {
            pin == null -> map[h] = TlsPin(anchor, keys, now)
            keys.any { it in pin.keys } -> return null
            anchor.isNotEmpty() && anchor == pin.anchor -> map[h] = pin.copy(keys = keys) // renewed, same root
            else -> return "$MISMATCH_PREFIX $host now presents a certificate from a different authority than when you first connected " +
                "(${pin.since.take(10)}). Someone may be intercepting the connection. If you moved your server to a new certificate " +
                "authority yourself, choose Trust New Certificate in Settings."
        }
        save()
        return null
    }

    /** "Trust New Certificate": forget what was remembered for [host]. The next connection is remembered instead. */
    @Synchronized
    fun forget(host: String) {
        if (all().remove(host.lowercase()) != null) save()
    }
}
