@file:OptIn(kotlin.time.ExperimentalTime::class)

package app.sudopersona

import app.sudopersona.bitwarden.ItemType
import app.sudopersona.bitwarden.VaultItem
import app.sudopersona.core.UserError
import app.sudopersona.persona.Canary
import app.sudopersona.persona.Fields
import app.sudopersona.persona.Persona
import app.sudopersona.persona.RealInfo
import app.sudopersona.persona.RelayCheck
import app.sudopersona.persona.Severity
import app.sudopersona.persona.SignupMoment
import app.sudopersona.persona.canaryAlerts
import app.sudopersona.persona.chainFindings
import app.sudopersona.persona.heldInboxes
import app.sudopersona.persona.highValueReason
import app.sudopersona.persona.inboxPrint
import app.sudopersona.persona.recoveryChains
import app.sudopersona.persona.sharedInboxFindings
import app.sudopersona.persona.timingWarning
import app.sudopersona.relay.AddyRelay
import app.sudopersona.relay.AliasSender
import app.sudopersona.relay.AliasState
import app.sudopersona.relay.RelayConfig
import app.sudopersona.relay.RelayKind
import app.sudopersona.relay.RemoteAlias
import app.sudopersona.relay.SenderLog
import app.sudopersona.relay.SimpleLoginRelay
import app.sudopersona.relay.validateRelay
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

/** Tests for what one break-in can reach: recovery chains, two-step keys kept here, canaries, shared inboxes and sign-up timing. */
class BlastRadiusTest {
    private val json = headersOf(HttpHeaders.ContentType, "application/json")
    private val john = Persona("p1", "John")
    private val alex = Persona("p2", "Alex")
    private val addy = RelayConfig("r1", RelayKind.ADDY, "Addy", token = "t")
    private val ddg = RelayConfig("r2", RelayKind.DUCKDUCKGO, "Duck", token = "t")

    private fun login(id: String, site: String, email: String, relay: String? = null, totp: String? = null, twoStep: String? = null) =
        VaultItem(id = id, type = ItemType.LOGIN, name = site, uris = listOf("https://$site"), username = email, totp = totp)
            .withField(Fields.EMAIL, email)
            .withField(Fields.RELAY, relay)
            .withField(Fields.ALIAS_ID, if (relay != null) "a-$id" else null)
            .withField(Fields.TWO_FACTOR, twoStep)

    @Test fun chainsFollowRelaysToTheirInboxes() {
        val discord = login("1", "discord.com", "x1@addy.example", relay = "r1")
        val reddit = login("2", "reddit.com", "x2@addy.example", relay = "r1")
        val duck = login("3", "forum.example", "q@duck.example", relay = "r2")
        val direct = login("4", "bank.example", "me@proton.me")
        val proton = login("5", "account.proton.me", "me@proton.me", twoStep = "security_key")
        val addyLogin = login("6", "app.addy.io", "me@proton.me", totp = "SECRET")
        val chains = recoveryChains(
            logins = listOf(john to discord, alex to reddit, john to duck, john to direct, john to proton),
            relays = listOf(addy, ddg),
            inboxesByRelay = mapOf("r1" to listOf("me@proton.me")),
            vaultLogins = listOf(discord, reddit, duck, direct, proton, addyLogin),
            recoveryOf = { if (it.id == "5") listOf(RealInfo("i1", "Phone", hint = "••42")) else emptyList() },
        )
        val inbox = chains.first { it.inbox == "me@proton.me" }
        assertEquals(setOf("1", "2", "4"), inbox.accounts.map { it.second.id }.toSet(), "the inbox's own login isn't counted as an account it resets")
        assertEquals("me@proton.me can reset 3 accounts", inbox.headline())
        assertEquals("5", inbox.inboxLink?.login?.id)
        assertEquals("6", inbox.relayLinks.single().login?.id)
        assertTrue(inbox.relayLinks.single().keyStoredHere)
        assertEquals(listOf("Phone (••42)"), inbox.recovery.map { it.display })
        val unknown = chains.first { it.inbox == null }
        assertEquals(listOf("Duck"), unknown.relays.map { it.name }, "no API and no Forwards To: the inbox is unknown")

        val findings = chainFindings(chains)
        assertTrue(findings.any { it.severity == Severity.INFO && "Duck" in it.message })
        assertFalse(findings.any { "account.proton.me" in it.message }, "a security key is fine")
    }

    @Test fun forwardsToFillsInRelaysWithoutAnApi() {
        val duck = login("3", "forum.example", "q@duck.example", relay = "r2")
        val chains = recoveryChains(listOf(john to duck), listOf(ddg.copy(forwardsTo = listOf("me@tuta.com"))), emptyMap(), listOf(duck)) { emptyList() }
        assertEquals("me@tuta.com", chains.single().inbox)
    }

    @Test fun anInboxWithoutTwoStepIsFlaggedByItsReach() {
        val accounts = (1..12).map { login("s$it", "site$it.example", "me@gmail.com") }
        val gmail = login("g", "accounts.google.com", "me@gmail.com")
        val chains = recoveryChains(accounts.map { john to it } + (john to gmail), emptyList(), emptyMap(), accounts + gmail) { emptyList() }
        val f = chainFindings(chains).single()
        assertEquals(Severity.HIGH, f.severity, "12 accounts hang off it")
        assertTrue("can reset 12 accounts" in f.message)
    }

    @Test fun importantLoginsAreRecognised() {
        val relays = listOf(addy)
        assertEquals("your vault account", highValueReason(login("1", "vault.bitwarden.com", "a@b.c"), relays, "vault.bitwarden.com", false))
        assertEquals("a relay account", highValueReason(login("2", "app.addy.io", "a@b.c"), relays, null, false))
        assertEquals("a mailbox", highValueReason(login("3", "mail.proton.me", "a@proton.me"), relays, null, false))
        assertEquals("a financial account", highValueReason(login("4", "bank.example", "a@b.c"), relays, null, true))
        assertNull(highValueReason(login("5", "game.example", "a@b.c"), relays, null, false))
        assertEquals(setOf("a@proton.me"), heldInboxes(listOf(login("3", "mail.proton.me", "a@proton.me"), login("5", "game.example", "a@b.c"))))
    }

    @Test fun canariesGoOffOnMailOrWhenTheyVanish() {
        val quiet = Canary("c1", "r1", "A", "q@addy.example", "2026-12-01T00:00:00Z")
        val loud = Canary("c2", "r1", "B", "l@addy.example", "2026-12-01T00:00:00Z")
        val gone = Canary("c3", "r1", "C", "g@addy.example", "2026-12-01T00:00:00Z")
        val check = RelayCheck(
            "2026-12-18T00:00:00Z",
            remote = mapOf("r1" to mapOf("A" to RemoteAlias("A", "", AliasState.ACTIVE, mailCount = 0), "B" to RemoteAlias("B", "", AliasState.ACTIVE, mailCount = 2))),
            senders = mapOf("r1" to SenderLog(mapOf("B" to listOf(AliasSender("spy@evil.example"))), complete = false)),
        )
        val alerts = canaryAlerts(listOf(quiet, loud, gone), listOf(addy), check).associateBy { it.canary.id }
        assertNull(alerts["c1"])
        assertEquals(2, alerts.getValue("c2").mail)
        assertEquals(listOf("spy@evil.example"), alerts.getValue("c2").senders)
        assertTrue(alerts.getValue("c3").gone)
        assertTrue(canaryAlerts(listOf(loud), listOf(addy), null).isEmpty(), "nothing to say before a check")
    }

    @Test fun inboxesLinkingProfilesAreFlagged() {
        val proton = inboxPrint("Me@Proton.me ")
        assertEquals(inboxPrint("me@proton.me"), proton, "case and spaces don't change the fingerprint")
        val findings = sharedInboxFindings(
            forwards = mapOf("Pseudonym" to setOf(proton), "Verified Alias" to setOf(proton), "Verified" to emptySet()),
            held = mapOf("Verified" to setOf(proton), "Pseudonym" to emptySet()),
        )
        assertEquals(1, findings.count { "same inbox" in it.message })
        assertEquals(2, findings.count { "whose login is kept in your Verified profile" in it.message }, "both profiles forward into Verified's inbox")
        assertTrue(findings.all { it.severity == Severity.HIGH })
    }

    @Test fun signupsForTwoPersonasCloseTogetherWarn() {
        val t = Instant.parse("2026-12-18T12:00:00Z")
        val recent = listOf(SignupMoment("alias", "p1", "John", t))
        assertTrue(timingWarning(recent, "alias", "p2", t + 12.minutes, viaTorBrowser = false)!!.startsWith("You signed up as John 12 minutes ago."))
        assertTrue(timingWarning(recent, "pseudonym", "p9", t + 5.minutes, viaTorBrowser = false) != null, "across risk profiles too")
        assertNull(timingWarning(recent, "alias", "p1", t + 5.minutes, viaTorBrowser = false), "the same persona again is fine")
        assertNull(timingWarning(recent, "alias", "p2", t + 31.minutes, viaTorBrowser = false))
        assertNull(timingWarning(recent, "alias", "p2", t + 5.minutes, viaTorBrowser = true), "Tor Browser uses a separate circuit per site")
    }

    @Test fun hiddenSitesAreNeverSentToTheRelay() = runTest {
        val bodies = mutableListOf<String>()
        val params = mutableListOf<String?>()
        val http = HttpClient(MockEngine { req ->
            bodies += String(req.body.toByteArray())
            params += req.url.parameters["hostname"]
            if (req.url.encodedPath.startsWith("/api/v1")) respond("""{"data":{"id":"1","email":"a@addy.example"}}""", HttpStatusCode.Created, json)
            else respond("""{"id":2,"email":"b@sl.example"}""", HttpStatusCode.Created, json)
        })
        AddyRelay(addy.copy(hideSite = true), http).create("discord.com", "discord.com")
        SimpleLoginRelay(RelayConfig("r3", RelayKind.SIMPLELOGIN, "SL", token = "t", hideSite = true), http).create("discord.com", "discord.com")
        assertTrue(bodies.none { "discord" in it }, "no note or description mentions the site: $bodies")
        assertEquals(listOf<String?>(null, null), params)

        bodies.clear()
        AddyRelay(addy, http).create("discord.com", "discord.com")
        assertTrue("discord.com" in bodies.single(), "shown by default, as before")
    }

    @Test fun relaysSayWhereTheyForwardAndForgetSites() = runTest {
        val calls = mutableListOf<String>()
        val http = HttpClient(MockEngine { req ->
            calls += "${req.method.value} ${req.url.encodedPath} ${String(req.body.toByteArray())}".trim()
            when (req.url.encodedPath) {
                "/api/v1/recipients" -> respond("""{"data":[{"email":"Me@Proton.me"},{"email":"other@tuta.com"}]}""", HttpStatusCode.OK, json)
                "/api/v2/mailboxes" -> respond("""{"mailboxes":[{"email":"a@b.example","verified":true},{"email":"pending@b.example","verified":false}]}""", HttpStatusCode.OK, json)
                else -> respond("{}", HttpStatusCode.OK, json)
            }
        })
        val a = AddyRelay(addy, http)
        val s = SimpleLoginRelay(RelayConfig("r3", RelayKind.SIMPLELOGIN, "SL", token = "t"), http)
        assertEquals(listOf("me@proton.me", "other@tuta.com"), a.inboxes())
        assertEquals(listOf("a@b.example"), s.inboxes(), "unverified mailboxes don't receive mail")
        a.forgetSite("A1")
        s.forgetSite("7")
        assertTrue(calls.contains("PATCH /api/v1/aliases/A1 {\"description\":\"\"}"), calls.toString())
        assertTrue(calls.contains("PATCH /api/aliases/7 {\"note\":\"\"}"), calls.toString())
    }

    @Test fun forwardsToMustBeAddresses() {
        assertEquals(listOf("me@tuta.com"), validateRelay(ddg.copy(forwardsTo = listOf(" Me@Tuta.com ", "me@tuta.com"))).forwardsTo)
        assertFailsWith<UserError> { validateRelay(ddg.copy(forwardsTo = listOf("not-an-address"))) }
    }
}
