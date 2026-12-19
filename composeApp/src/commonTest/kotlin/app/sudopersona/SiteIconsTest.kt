package app.sudopersona

import app.sudopersona.bitwarden.ServerConfig
import app.sudopersona.bitwarden.SiteIcons
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SiteIconsTest {
    @Test
    fun onlyTheHostnameIsUsed() {
        assertEquals("accounts.google.com", SiteIcons.hostFor("https://accounts.google.com/login?user=me@example.com#x"))
        assertEquals("www.examplebank.com", SiteIcons.hostFor("http://WWW.ExampleBank.com:8443/path"))
        assertEquals("examplebank.com", SiteIcons.hostFor("examplebank.com"))
        assertEquals("example.com", SiteIcons.hostFor("https://user:secret@example.com/"))
        assertEquals("example.com", SiteIcons.hostFor("example.com."))
    }

    @Test
    fun privateOrNonWebSitesAreNeverSent() {
        listOf(
            null, "", "   ", "localhost", "http://localhost:3000", "https://router", "192.168.1.1", "https://10.0.0.5/admin",
            "http://[::1]/", "https://nas.local", "printer.lan", "https://intranet.corp", "http://abc.onion",
            "https://router.home.arpa", "androidapp://com.example.app", "iosapp://com.example", "ftp://example.com",
            "javascript:alert(1)", "https://exa mple.com", "https://-bad-.com", "https://a..b.com",
        ).forEach { assertNull(SiteIcons.hostFor(it), "should not look up: $it") }
    }

    @Test
    fun iconsComeFromTheAccountsOwnServer() {
        assertEquals("https://icons.bitwarden.net/example.com/icon.png", SiteIcons.iconUrl(ServerConfig(ServerConfig.Kind.CLOUD_US), "example.com"))
        assertEquals("https://icons.bitwarden.eu/example.com/icon.png", SiteIcons.iconUrl(ServerConfig(ServerConfig.Kind.CLOUD_EU), "example.com"))
        assertEquals("https://vault.me.org/bw/icons/example.com/icon.png", SiteIcons.iconUrl(ServerConfig.selfHosted("https://vault.me.org/bw/"), "example.com"))
    }

    private val png = byteArrayOf(0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte(), 1, 2, 3)

    @Test
    fun requestCarriesNothingButTheHostname() = runTest {
        var seen: io.ktor.client.request.HttpRequestData? = null
        val http = HttpClient(MockEngine { req ->
            seen = req
            respond(png, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "image/png"))
        }) { followRedirects = false }
        assertContentEquals(png, SiteIcons.fetch(http, ServerConfig(ServerConfig.Kind.CLOUD_US), "example.com"))
        val req = seen!!
        assertEquals("https://icons.bitwarden.net/example.com/icon.png", req.url.toString())
        assertEquals("GET", req.method.value)
        listOf(HttpHeaders.Authorization, HttpHeaders.Cookie, HttpHeaders.Referrer, "Device-Type", "Bitwarden-Client-Name").forEach {
            assertNull(req.headers[it], "unexpected header $it")
        }
    }

    @Test
    fun redirectsMissesAndNonImagesGiveNoIcon() = runTest {
        val server = ServerConfig.selfHosted("https://vault.example.com")
        val calls = mutableListOf<String>()
        fun client(status: HttpStatusCode, type: String, body: ByteArray = png, extra: Pair<String, String>? = null) =
            HttpClient(MockEngine { req ->
                calls += req.url.toString()
                val headers = listOfNotNull(HttpHeaders.ContentType to listOf(type), extra?.let { it.first to listOf(it.second) })
                respond(body, status, headersOf(*headers.toTypedArray()))
            }) { followRedirects = false }

        // Some servers answer with "go look over there" instead of a picture. That must never be followed.
        calls.clear()
        assertNull(SiteIcons.fetch(client(HttpStatusCode.Found, "text/html", extra = HttpHeaders.Location to "https://www.google.com/s2/favicons?domain=example.com"), server, "example.com"))
        assertEquals(listOf("https://vault.example.com/icons/example.com/icon.png"), calls)

        assertNull(SiteIcons.fetch(client(HttpStatusCode.NotFound, "image/png", ByteArray(0)), server, "example.com"))
        assertNull(SiteIcons.fetch(client(HttpStatusCode.OK, "text/html"), server, "example.com"))
        assertNull(SiteIcons.fetch(client(HttpStatusCode.OK, "image/png", ByteArray(SiteIcons.MAX_BYTES + 1)), server, "example.com"))
        assertTrue(SiteIcons.fetch(client(HttpStatusCode.OK, "image/x-icon"), server, "example.com") != null)
    }
}
