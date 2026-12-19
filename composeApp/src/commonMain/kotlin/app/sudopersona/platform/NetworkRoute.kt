package app.sudopersona.platform

import kotlin.concurrent.Volatile

/**
 * Where one profile's internet traffic goes: straight out, or through a private network proxy
 * running on this device. Every new connection reads this, so switching it on or off works right
 * away. Open connections are closed when it changes.
 *
 * Safe by default: while [torPort] is set, a connection that can't reach the proxy just fails. It
 * never goes straight out instead, and even looking up site names goes through the proxy.
 */
class NetworkRoute(torPort: Int? = null) {
    @Volatile
    var torPort: Int? = torPort
        set(value) {
            if (field == value) return
            field = value
            listeners.forEach { runCatching { it() } }
        }

    private val listeners = mutableListOf<() -> Unit>()

    /** Runs when the route changes, so old open connections can be closed. */
    fun onChange(listener: () -> Unit) {
        listeners += listener
    }

    val viaTor: Boolean get() = torPort != null

    companion object {
        /** One usual proxy port. */
        const val ARTI_PORT = 9150

        /** The other usual proxy port. */
        const val TOR_SERVICE_PORT = 9050
    }
}
