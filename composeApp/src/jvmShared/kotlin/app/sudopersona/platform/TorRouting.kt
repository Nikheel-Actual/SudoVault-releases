package app.sudopersona.platform

import okhttp3.ConnectionPool
import okhttp3.OkHttpClient
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.ProxySelector
import java.net.Socket
import java.net.SocketAddress
import java.net.URI

/**
 * Sends a web connection the way [route] says: straight out, or through the private network's
 * proxy running on this device. With the proxy, even looking up site names goes through it.
 * While it's on, the proxy is the only way out, so nothing can quietly go straight out.
 */
fun OkHttpClient.Builder.routeThrough(route: NetworkRoute?): OkHttpClient.Builder {
    if (route == null) return this
    val pool = ConnectionPool()
    // When the setting changes, old connections are closed so none of them is used again.
    route.onChange { pool.evictAll() }
    return connectionPool(pool).proxySelector(
        object : ProxySelector() {
            override fun select(uri: URI?): List<Proxy> {
                val port = route.torPort ?: return listOf(Proxy.NO_PROXY)
                return listOf(Proxy(Proxy.Type.SOCKS, InetSocketAddress.createUnresolved("127.0.0.1", port)))
            }

            override fun connectFailed(uri: URI?, sa: SocketAddress?, ioe: IOException?) = Unit
        },
    )
}

/** Finds which of the usual proxy ports has something listening on this device ([NetworkRoute.ARTI_PORT] first). Nothing if none. */
fun findTorPort(candidates: List<Int> = listOf(NetworkRoute.ARTI_PORT, NetworkRoute.TOR_SERVICE_PORT)): Int? =
    candidates.firstOrNull { port ->
        runCatching { Socket().use { it.connect(InetSocketAddress("127.0.0.1", port), 500) } }.isSuccess
    }
