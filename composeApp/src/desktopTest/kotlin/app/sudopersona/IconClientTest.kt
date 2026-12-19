package app.sudopersona

import app.sudopersona.platform.Platform
import com.sun.net.httpserver.HttpServer
import io.ktor.client.request.get
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.runBlocking
import java.net.InetSocketAddress
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Tests the real icon downloader: what it sends, and that it never follows "go look over there" answers. */
class IconClientTest {
    @Test
    fun sendsOnlyGenericHeadersAndRefusesRedirects() = runBlocking {
        val seen = mutableListOf<Pair<String, Map<String, List<String>>>>()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { ex ->
            seen += ex.requestURI.toString() to ex.requestHeaders.mapKeys { it.key.lowercase() }
            if (ex.requestURI.path.startsWith("/icons/redirect")) {
                ex.responseHeaders.add("Location", "/third-party/example.com")
                ex.sendResponseHeaders(302, -1)
            } else {
                ex.responseHeaders.add("Set-Cookie", "track=1")
                ex.responseHeaders.add("Content-Type", "image/png")
                ex.sendResponseHeaders(200, 4)
                ex.responseBody.write(byteArrayOf(1, 2, 3, 4))
            }
            ex.close()
        }
        server.start()
        try {
            val base = "http://127.0.0.1:${server.address.port}"
            val http = Platform.iconHttpClient()

            assertEquals(HttpStatusCode.Found, http.get("$base/icons/redirect.com/icon.png").status)
            assertEquals(listOf("/icons/redirect.com/icon.png"), seen.map { it.first }, "redirect must not be followed")

            http.get("$base/icons/a.com/icon.png")
            http.get("$base/icons/b.com/icon.png") // a cookie set by the previous response must not come back
            val headers = seen.last().second
            val allowed = setOf("host", "accept", "accept-charset", "accept-encoding", "user-agent", "connection", "content-length")
            assertTrue(headers.keys.all { it in allowed }, "unexpected headers: ${headers.keys - allowed}")
            assertTrue("cookie" !in headers)
        } finally {
            server.stop(0)
        }
    }
}
