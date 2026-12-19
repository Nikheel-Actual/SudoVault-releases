package app.sudopersona

import app.sudopersona.bitwarden.ItemType
import app.sudopersona.bitwarden.PasswordHistoryEntry
import app.sudopersona.bitwarden.VaultItem
import app.sudopersona.persona.Breach
import app.sudopersona.persona.Breaches
import app.sudopersona.persona.Fields
import app.sudopersona.persona.FindingAction
import app.sudopersona.persona.Persona
import app.sudopersona.persona.Severity
import app.sudopersona.persona.breachFinding
import app.sudopersona.persona.breachHandled
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class BreachesTest {
    private val sample = """
        [
          {"Name":"Discord","Title":"Discord","Domain":"discord.com","BreachDate":"2026-05-03","AddedDate":"2026-06-01T10:00:00Z",
           "DataClasses":["Email addresses","Passwords"],"IsVerified":true,"IsFabricated":false,"IsSpamList":false,"IsMalware":false},
          {"Name":"ShopUK","Title":"Shop UK","Domain":"www.example.co.uk","BreachDate":"2025-01-02","AddedDate":"2025-02-01T00:00:00Z",
           "DataClasses":["Email addresses","Phone numbers"],"IsVerified":false},
          {"Name":"Fake","Title":"Fake","Domain":"fake.com","BreachDate":"2024-01-01","AddedDate":"2024-01-01T00:00:00Z","DataClasses":[],"IsFabricated":true},
          {"Name":"Spam","Title":"Spam","Domain":"spam.com","BreachDate":"2024-01-01","AddedDate":"2024-01-01T00:00:00Z","DataClasses":[],"IsSpamList":true},
          {"Name":"Logs","Title":"Stealer logs","Domain":"","BreachDate":"2024-01-01","AddedDate":"2024-01-01T00:00:00Z","DataClasses":["Passwords"]}
        ]
    """.trimIndent()

    private val breaches = Breaches.parse(sample)
    private val discord = breaches.first { it.name == "Discord" }
    private val shop = breaches.first { it.name == "ShopUK" }
    private val persona = Persona(id = "p1", name = "Gamer")

    private fun login(uri: String, vararg history: String, reviewed: String? = null) = VaultItem(
        id = "i1",
        type = ItemType.LOGIN,
        name = "Site",
        password = "pw",
        uris = listOf(uri),
        passwordHistory = history.map { PasswordHistoryEntry("old", it) },
    ).let { if (reviewed != null) it.withField(Fields.BREACH_REVIEWED, reviewed) else it }

    @Test fun parsesAndDropsFabricatedSpamAndDomainless() {
        assertEquals(listOf("Discord", "ShopUK"), breaches.map { it.name })
        assertEquals("example.co.uk", shop.domain)
        assertEquals(listOf("Email addresses", "Passwords"), discord.dataClasses)
        assertFalse(shop.verified)
        assertTrue(Breaches.parse("not json").isEmpty())
    }

    @Test fun matchesByRegistrableDomain() {
        assertEquals(listOf(discord), Breaches.forLogin(login("https://login.discord.com/x"), null, breaches))
        assertEquals(listOf(shop), Breaches.forLogin(login("https://shop.example.co.uk"), null, breaches))
        assertTrue(Breaches.forLogin(login("https://notdiscord.com"), null, breaches).isEmpty())
        // If the login has no web address, the account's website is used instead.
        val bare = VaultItem(id = "i2", type = ItemType.LOGIN, name = "Discord")
        assertEquals(listOf(discord), Breaches.forLogin(bare, "discord.com", breaches))
    }

    @Test fun handledWhenPasswordChangedOrReviewedAfterPublication() {
        assertFalse(login("https://discord.com").breachHandled(discord), "never changed")
        assertFalse(login("https://discord.com", "2026-05-20T00:00:00Z").breachHandled(discord), "changed before HIBP published it")
        assertTrue(login("https://discord.com", "2026-06-02T08:30:00.123Z").breachHandled(discord), "changed after")
        assertTrue(login("https://discord.com", reviewed = "2026-07-01T00:00:00Z").breachHandled(discord))
        assertFalse(login("https://discord.com", reviewed = "2026-01-01T00:00:00Z").breachHandled(discord), "reviewed before it was published")
    }

    @Test fun severityFollowsLeakedPasswords() {
        val item = login("https://discord.com")
        val high = breachFinding(persona, item, discord)
        assertEquals(Severity.HIGH, high.severity)
        assertEquals(FindingAction.REVIEW_BREACH, high.action)
        assertTrue("2026-05-03" in high.message && "Passwords" in high.message)
        val medium = breachFinding(persona, item, shop)
        assertEquals(Severity.MEDIUM, medium.severity)
        assertTrue("unverified" in medium.message)
    }

    @Test fun breachWithoutPasswordsIsNotPasswordLeak() {
        assertFalse(Breach("x", "X", "x.com", "2020-01-01", "2020-01-01T00:00:00Z", listOf("Email addresses")).leakedPasswords)
    }
}
