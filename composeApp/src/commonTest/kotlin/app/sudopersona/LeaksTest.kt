package app.sudopersona

import app.sudopersona.bitwarden.ItemType
import app.sudopersona.bitwarden.VaultItem
import app.sudopersona.persona.DeletionDirectory
import app.sudopersona.persona.DeletionSite
import app.sudopersona.persona.Fields
import app.sudopersona.persona.Persona
import app.sudopersona.persona.RelayCheck
import app.sudopersona.persona.emailChangePending
import app.sudopersona.persona.expectedSenderDomains
import app.sudopersona.persona.findAliasLeaks
import app.sudopersona.persona.trustedSenders
import app.sudopersona.persona.unknownSenders
import app.sudopersona.persona.withTrustedSenders
import app.sudopersona.relay.AddyRelay
import app.sudopersona.relay.AliasSender
import app.sudopersona.relay.AliasState
import app.sudopersona.relay.RelayConfig
import app.sudopersona.relay.RelayKind
import app.sudopersona.relay.RemoteAlias
import app.sudopersona.relay.SenderLog
import app.sudopersona.relay.SimpleLoginRelay
import app.sudopersona.relay.emailIn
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
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Tests for leak spotting: who counts as the site itself, and what each relay says about who sent mail. */
class LeaksTest {
    private val json = headersOf(HttpHeaders.ContentType, "application/json")
    private val noDirectory = DeletionDirectory(emptyList())

    private fun login(site: String, aliasId: String = "a1", status: String = "active") =
        VaultItem(id = "i-$aliasId", type = ItemType.LOGIN, name = "Discord", uris = listOf("https://$site"))
            .withField(Fields.PERSONA, "p1")
            .withField(Fields.RELAY, "r1")
            .withField(Fields.ALIAS_ID, aliasId)
            .withField(Fields.ALIAS_STATUS, status)

    @Test fun addressesAreParsedFromContacts() {
        assertEquals("a@b.com", emailIn("Some Name <A@B.com>"))
        assertEquals("x@y.org", emailIn(" x@y.org "))
        assertNull(emailIn("not an address"))
        assertNull(emailIn(null))
    }

    @Test fun theSiteItselfIsExpected() {
        val domains = expectedSenderDomains(login("discord.com"), website = null, directory = noDirectory)
        val senders = listOf(
            AliasSender("noreply@discord.com"),
            AliasSender("news@mail.discord.com"),
            AliasSender("deals@spammy.example"),
            AliasSender("friend@gmail.com", writtenTo = true),
        )
        assertEquals(listOf("deals@spammy.example"), unknownSenders(senders, domains, trusted = emptySet()).map { it.address })
        assertTrue(unknownSenders(senders, domains, trusted = setOf("deals@spammy.example")).isEmpty(), "trusted senders aren't flagged")
    }

    @Test fun justDeleteMeDomainsCountAsTheSite() {
        val dir = DeletionDirectory(listOf(DeletionSite("Google", "https://g.example", "easy", listOf("google.com", "google.co.uk", "youtube.com"))))
        val domains = expectedSenderDomains(login("accounts.google.com"), website = null, directory = dir)
        assertTrue("google.co.uk" in domains && "youtube.com" in domains)
        assertTrue(unknownSenders(listOf(AliasSender("no-reply@youtube.com")), domains, emptySet()).isEmpty())
    }

    @Test fun trustedSendersRoundTrip() {
        val item = login("discord.com").withTrustedSenders(listOf("B@x.com", "a@y.com")).withTrustedSenders(listOf("a@y.com"))
        assertEquals(setOf("a@y.com", "b@x.com"), item.trustedSenders())
        assertNull(login("discord.com").emailChangePending())
    }

    @Test fun leaksOnlyForLiveAliasesWithUnknownSenders() {
        val persona = Persona("p1", "John")
        val live = login("discord.com", "a1")
        val clean = login("reddit.com", "a2")
        val deleted = login("example.com", "a3", status = "deleted")
        val check = RelayCheck(
            "2026-12-18T00:00:00Z",
            senders = mapOf(
                "r1" to SenderLog(
                    mapOf(
                        "a1" to listOf(AliasSender("noreply@discord.com"), AliasSender("x@leak.example"), AliasSender("y@leak.example")),
                        "a2" to listOf(AliasSender("noreply@reddit.com")),
                        "a3" to listOf(AliasSender("z@leak.example")),
                    ),
                    complete = false,
                ),
            ),
        )
        val leaks = findAliasLeaks(listOf(persona to live, persona to clean, persona to deleted), mapOf("r1" to "Addy"), check, { null }, noDirectory)
        assertEquals(1, leaks.size)
        assertEquals("Discord's alias got mail from 2 unknown senders", leaks.single().headline("Discord"))
        assertFalse(leaks.single().complete)
    }

    @Test fun simpleLoginListsContactsOnlyForAliasesWithMail() = runTest {
        val asked = mutableListOf<String>()
        val http = HttpClient(MockEngine { req ->
            asked += "${req.url.encodedPath}?${req.url.parameters["page_id"]}"
            when (req.url.encodedPath) {
                "/api/aliases/7/contacts" -> respond(
                    if (req.url.parameters["page_id"] == "0") {
                        """{"contacts":[
                            {"id":1,"contact":"Spam Co <spam@leak.example>","creation_timestamp":1700000000,"block_forward":true,"last_email_sent_timestamp":null},
                            {"id":2,"contact":"pal@friend.example","creation_date":"2026-01-01","last_email_sent_timestamp":1700000500}
                        ]}"""
                    } else "{\"contacts\":[]}",
                    HttpStatusCode.OK,
                    json,
                )
                else -> respond("{}", HttpStatusCode.NotFound, json)
            }
        })
        val relay = SimpleLoginRelay(RelayConfig("r1", RelayKind.SIMPLELOGIN, "SL", token = "t"), http)
        val log = relay.senders(listOf(RemoteAlias("7", "a@sl.example", AliasState.ACTIVE, "3/1/0"), RemoteAlias("8", "b@sl.example", AliasState.ACTIVE, "0/0/0")))
        assertEquals(listOf("/api/aliases/7/contacts?0"), asked, "a page under 20 is the last; an alias with no mail isn't asked about")
        val seven = log.byAlias.getValue("7")
        assertEquals(listOf("spam@leak.example", "pal@friend.example"), seven.map { it.address })
        assertTrue(seven[0].blocked && !seven[0].writtenTo)
        assertEquals("2023-11-14T22:13:20Z", seven[0].firstSeen)
        assertTrue(seven[1].writtenTo)
        assertEquals(emptyList<AliasSender>(), log.byAlias.getValue("8"))
        assertTrue(log.complete)
        assertNull(log.error)
    }

    @Test fun simpleLoginKeepsWhatItGotWhenItStopsAnswering() = runTest {
        val http = HttpClient(MockEngine { req ->
            if (req.url.encodedPath == "/api/aliases/1/contacts") respond("""{"contacts":[{"contact":"x@leak.example"}]}""", HttpStatusCode.OK, json)
            else respond("""{"error":"Rate limit exceeded"}""", HttpStatusCode.TooManyRequests, json)
        })
        val relay = SimpleLoginRelay(RelayConfig("r1", RelayKind.SIMPLELOGIN, "SL", token = "t"), http)
        val log = relay.senders(listOf(RemoteAlias("1", "", AliasState.ACTIVE, "1/0/0"), RemoteAlias("2", "", AliasState.ACTIVE, "1/0/0")))
        assertEquals(listOf("x@leak.example"), log.byAlias["1"]?.map { it.address })
        assertNull(log.byAlias["2"])
        assertNotNull(log.error)
    }

    @Test fun addyOnlySeesFailedDeliveries() = runTest {
        val types = mutableListOf<String?>()
        val http = HttpClient(MockEngine { req ->
            types += req.url.parameters["filter[email_type]"]
            val body = if (req.url.parameters["filter[email_type]"] == "inbound") {
                """{"data":[
                    {"alias_id":"A","sender":"late@leak.example","attempted_at":"2026-03-01 10:00:00"},
                    {"alias_id":"A","sender":"late@leak.example","attempted_at":"2026-02-01 10:00:00"},
                    {"alias_id":"OTHER","sender":"x@else.example"}
                ],"meta":{"last_page":1}}"""
            } else """{"data":[{"alias_id":"A","sender":"Q <q@quarantine.example>","created_at":"2026-04-01 09:00:00"}],"meta":{"last_page":1}}"""
            respond(body, HttpStatusCode.OK, json)
        })
        val relay = AddyRelay(RelayConfig("r1", RelayKind.ADDY, "Addy", token = "t"), http)
        val log = relay.senders(listOf(RemoteAlias("A", "a@addy.example", AliasState.ACTIVE), RemoteAlias("B", "b@addy.example", AliasState.ACTIVE)))
        assertEquals(listOf<String?>("inbound", "inbound_quarantined"), types)
        assertFalse(log.complete, "Addy.io only shows bounced or quarantined mail")
        val a = log.byAlias.getValue("A")
        assertEquals(listOf("late@leak.example", "q@quarantine.example"), a.map { it.address })
        assertEquals("2026-02-01T10:00:00", a[0].firstSeen, "the earliest time a sender was seen")
        assertEquals(emptyList<AliasSender>(), log.byAlias.getValue("B"))
        assertNull(log.byAlias["OTHER"], "aliases nobody asked about are left out")
    }
}
