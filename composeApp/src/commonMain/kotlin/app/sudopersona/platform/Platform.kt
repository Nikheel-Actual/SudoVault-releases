package app.sudopersona.platform

import app.sudopersona.bitwarden.DeviceKind
import io.ktor.client.HttpClient

/** Things each kind of device does its own way. Computers and phones share one version; iPhone has its own. */
expect object Platform {
    val deviceKind: DeviceKind

    /** A web connection maker for this device, sent the way [route] says (through the private network, or straight out). */
    fun httpClient(route: NetworkRoute? = null): HttpClient

    /**
     * A web connection maker just for website icons. It never follows "go over there" answers,
     * keeps no cookies or saved copies, and never sends sign-in or device details. A request
     * carries nothing but the site's name.
     */
    fun iconHttpClient(route: NetworkRoute? = null): HttpClient

    /** The port of a private network proxy running on this device (9150 or 9050), or nothing if there isn't one. */
    fun findTorPort(): Int?

    /** Reads one of the app's small private files. Nothing if it isn't there. */
    fun readFile(name: String): String?

    /** Saves one of the app's small private files, all in one go so it's never half-written. */
    fun writeFile(name: String, text: String)

    fun deleteFile(name: String)

    /**
     * Copies a secret. Where the device allows it, it's kept out of clipboard history and other
     * devices, and it's cleared after [clearAfterSeconds] if it's still on the clipboard.
     */
    fun copySecret(text: String, clearAfterSeconds: Int)

    fun copyPlain(text: String)

    /** Opens a web address in the usual browser (for help pages or a server's website). */
    fun openExternal(url: String)
}
