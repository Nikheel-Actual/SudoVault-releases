package app.sudopersona

import app.sudopersona.bitwarden.BitwardenApi
import app.sudopersona.bitwarden.DeviceKind
import app.sudopersona.bitwarden.ItemJson
import app.sudopersona.bitwarden.ItemType
import app.sudopersona.bitwarden.PasswordHistoryEntry
import app.sudopersona.bitwarden.ServerConfig
import app.sudopersona.bitwarden.VaultItem
import app.sudopersona.core.Sha1
import app.sudopersona.persona.ExposureChecker
import app.sudopersona.persona.Persona
import app.sudopersona.persona.Account
import app.sudopersona.persona.Profile
import app.sudopersona.persona.searchVault
import app.sudopersona.platform.LockSettings
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Tests for trash, search, auto-lock labels, old passwords, and the audit's online checks. */
class VaultFeaturesTest {
    private val json = headersOf(HttpHeaders.ContentType, "application/json")

    @Test
    fun trashCallsMatchBitwardensApi() = runTest {
        val calls = mutableListOf<String>()
        val http = HttpClient(MockEngine { req ->
            calls += "${req.method.value} ${req.url.encodedPath}"
            when {
                req.url.encodedPath.endsWith("/gone") -> respond("", HttpStatusCode.NotFound)
                req.method.value == "GET" -> respond("""{"id":"c1","type":1}""", HttpStatusCode.OK, json)
                else -> respond("", HttpStatusCode.OK)
            }
        })
        val api = BitwardenApi(http, BitwardenApi.DeviceInfo(DeviceKind.LINUX, "dev"))
        val server = ServerConfig.selfHosted("https://vault.example.com")
        api.softDeleteCipher(server, "tok", "c1")
        val restored = api.restoreCipher(server, "tok", "c1")
        api.deleteCipher(server, "tok", "c1")
        api.deleteCipher(server, "tok", "gone") // already purged elsewhere: not an error
        assertEquals("c1", (restored["id"] as kotlinx.serialization.json.JsonPrimitive).content)
        assertEquals(
            listOf("PUT /api/ciphers/c1/delete", "PUT /api/ciphers/c1/restore", "GET /api/ciphers/c1", "DELETE /api/ciphers/c1", "DELETE /api/ciphers/gone"),
            calls,
        )
    }

    @Test
    fun sha1MatchesKnownVectors() {
        assertEquals("DA39A3EE5E6B4B0D3255BFEF95601890AFD80709", Sha1.hex(""))
        assertEquals("A9993E364706816ABA3E25717850C26C9CD0D89D", Sha1.hex("abc"))
        assertEquals("5BAA61E4C9B93F3F0682250B6CF8331B7EE68FD8", Sha1.hex("password"))
        // Text long enough to need two chunks checks the tricky padding case.
        assertEquals("84983E441C3BD26EBAAE4AA1F95129E5E54670F1", Sha1.hex("abcdbcdecdefdefgefghfghighijhijkijkljklmklmnlmnomnopnopq"))
    }

    @Test
    fun hibpSendsOnlyAPrefixAndMatchesLocally() = runTest {
        val requested = mutableListOf<String>()
        val http = HttpClient(MockEngine { req ->
            requested += req.url.toString()
            assertEquals("true", req.headers["Add-Padding"])
            // The fingerprint of "password" starts 5BAA6, then 1E4C9B93…. Filler lines have a count of 0.
            respond("0018A45C4D1DEF81644B54AB7F969B88D65:1\r\n1E4C9B93F3F0682250B6CF8331B7EE68FD8:9659365\r\nFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFF:0", HttpStatusCode.OK)
        })
        val counts = ExposureChecker(http).pwnedCounts(listOf("password", "password", ""))
        assertEquals(mapOf("password" to 9659365), counts)
        assertEquals(listOf("https://api.pwnedpasswords.com/range/5BAA6"), requested)
        assertEquals(0, ExposureChecker.rangeCount("FFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFF:0", "FFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFF"))
    }

    @Test
    fun twoFactorDirectoryParsingAndMatching() {
        val domains = ExposureChecker.parseTotpDirectory(
            """[["Example",{"domain":"example.com","additional-domains":["example.ca"],"tfa":["totp"]}],["Bad"],["WWW",{"domain":"www.bank.com"}]]""",
        )
        assertEquals(setOf("example.com", "example.ca", "bank.com"), domains)
        assertTrue(ExposureChecker.supportsTotp("login.example.com", domains))
        assertTrue(ExposureChecker.supportsTotp("www.bank.com", domains))
        assertFalse(ExposureChecker.supportsTotp("notexample.com", domains))
        assertFalse(ExposureChecker.supportsTotp("com", domains))
        assertEquals(emptySet(), ExposureChecker.parseTotpDirectory("not json"))
    }

    @Test
    fun searchMatchesEveryWordAndHidesRepromptNotes() {
        val bank = Account("pr1", "Example Bank", website = "examplebank.com")
        val me = Profile("h1", "JaneQ", accounts = listOf(bank))
        val finance = Persona("p1", "Finance", profiles = listOf(me))
        val shopping = Persona("p2", "Shopping")
        val login = VaultItem(id = "i1", name = "Online Banking", username = "me@alias.example", uris = listOf("https://www.examplebank.com"))
        val secretNote = VaultItem(id = "i2", type = ItemType.SECURE_NOTE, name = "Codes", notes = "recovery 1234", reprompt = true)
        val openNote = VaultItem(id = "i3", type = ItemType.SECURE_NOTE, name = "Branch", notes = "recovery desk on floor 2")
        fun search(q: String) = searchVault(
            listOf(finance, shopping),
            { _, a -> if (a.id == "pr1") listOf(login, secretNote, openNote) else emptyList() },
            { emptyList() },
            q,
        )
        assertEquals(listOf("i1"), search("banking alias").mapNotNull { it.item?.id })
        assertEquals("pr1", search("example").first().account?.id)
        assertEquals("h1", search("example").first().profile?.id)
        assertEquals("h1", search("janeq").first { it.account == null }.profile?.id)
        assertEquals(listOf("i3"), search("recovery").mapNotNull { it.item?.id }) // re-prompt note's text isn't searched
        assertEquals(listOf("i2"), search("codes").mapNotNull { it.item?.id }) // its name is
        assertTrue(search("examplebank").any { it.item?.id == "i1" })
        assertEquals("p2", search("shop").single().persona.id)
        assertTrue(search("   ").isEmpty())
    }

    @Test
    fun itemJsonKeepsTrashAndHistory() {
        val i = VaultItem(
            id = "x", name = "n", deleted = true, deletedDate = "2026-12-01T10:00:00Z",
            passwordHistory = listOf(PasswordHistoryEntry("old", "2026-11-01T00:00:00Z")),
        )
        val back = ItemJson.decode(ItemJson.encode(i))
        assertEquals(i.deletedDate, back.deletedDate)
        assertEquals(i.passwordHistory, back.passwordHistory)
    }

    @Test
    fun lockLabels() {
        assertEquals("Never", LockSettings.label(0))
        assertEquals("After 1 minute", LockSettings.label(1))
        assertEquals("After 15 minutes", LockSettings.label(15))
        assertEquals("After 1 hour", LockSettings.label(60))
    }
}
