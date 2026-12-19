package app.sudopersona

import app.sudopersona.bitwarden.ItemField
import app.sudopersona.bitwarden.VaultItem
import app.sudopersona.core.AppJson
import app.sudopersona.persona.Account
import app.sudopersona.persona.Fields
import app.sudopersona.persona.Persona
import app.sudopersona.persona.Profile
import app.sudopersona.persona.accountId
import app.sudopersona.persona.defaultProfileId
import app.sudopersona.persona.upgradeToProfiles
import kotlinx.serialization.builtins.ListSerializer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** Tests for Persona › Profile › Account › Items, and moving the older Persona › Account layout to it. */
class ProfilesTest {
    private val list = ListSerializer(Persona.serializer())

    @Test
    fun olderPersonasNoteDecodesItsAccountsAsLegacy() {
        // Saved by an older version, where "profiles" meant what are now accounts.
        val old = """[{"id":"p1","name":"Gaming","folder":"SudoPersona/Gaming","profiles":[{"id":"a1","name":"Discord","website":"discord.com"}]}]"""
        val p = AppJson.decodeFromString(list, old).single()
        assertTrue(p.profiles.isEmpty())
        assertEquals(listOf("Discord"), p.legacyAccounts.map { it.name })
    }

    @Test
    fun upgradePutsOldAccountsUnderOneProfileNamedAfterThePersona() {
        val p = Persona("p1", "Gaming", legacyAccounts = listOf(Account("a1", "Discord"), Account("a2", "Steam")))
        val up = upgradeToProfiles(p)
        val profile = up.profiles.single()
        assertEquals(defaultProfileId(p), profile.id) // the same id on every device
        assertEquals("Gaming", profile.name)
        assertEquals(listOf("a1", "a2"), up.accounts.map { it.id })
        assertTrue(up.legacyAccounts.isEmpty())
        assertEquals("SudoPersona/Gaming/Gaming/Discord", up.accountFolder(up.accounts.first()))
        // Already moved to the new layout, so nothing changes.
        val fresh = Persona("p2", "Work")
        assertSame(fresh, upgradeToProfiles(fresh))
    }

    @Test
    fun newLayoutRoundTripsAndOldKeyStaysEmpty() {
        val p = Persona("p1", "Gaming", profiles = listOf(Profile("h1", "XboxShooter96", relayId = "r2", accounts = listOf(Account("a1", "Discord")))))
        val json = AppJson.encodeToString(list, listOf(p))
        val back = AppJson.decodeFromString(list, json).single()
        assertEquals(p, back)
        assertTrue(back.legacyAccounts.isEmpty())
        assertEquals("SudoPersona/Gaming/XboxShooter96", back.profileFolder(back.profiles.single()))
        assertEquals("XboxShooter96", back.profileOf(back.accounts.single())?.name)
    }

    @Test
    fun profileRelayOverridesThePersonas() {
        val own = Profile("h1", "A", relayId = "r2")
        val inherit = Profile("h2", "B")
        val p = Persona("p1", "Gaming", relayId = "r1", profiles = listOf(own, inherit))
        assertEquals("r2", p.relayFor(own))
        assertEquals("r1", p.relayFor(inherit))
        assertEquals("r1", p.relayFor(null))
        assertNull(Persona("p2", "X").relayFor(inherit))
    }

    @Test
    fun itemsFindTheirAccountInOldAndNewFields() {
        fun item(vararg f: Pair<String, String>) = VaultItem(id = "i", name = "i", fields = f.map { ItemField(it.first, it.second) })
        assertEquals("a1", item(Fields.PROFILE to "a1").accountId()) // older items: the account id was in "profile"
        assertEquals("a1", item(Fields.PROFILE to "h1", Fields.ACCOUNT to "a1").accountId())
        assertNull(item().accountId())
    }

    @Test
    fun profilesSavedBeforeTheCreatorCardStillLoad() {
        val old = """[{"id":"p1","name":"John Doe","handles":[{"id":"h1","name":"Gaming","accounts":[]}]}]"""
        val pr = AppJson.decodeFromString(list, old).single().profiles.single()
        assertEquals("", pr.icon)
        assertNull(pr.color)
        assertEquals(false, pr.reprompt)
    }

    @Test
    fun repromptAppliesIfPersonaOrProfileAsks() {
        val plain = Profile("h1", "Gaming")
        val guarded = Profile("h2", "Financial", reprompt = true)
        val p = Persona("p1", "John Doe", profiles = listOf(plain, guarded))
        assertEquals(false, p.repromptFor(plain))
        assertEquals(true, p.repromptFor(guarded))
        assertEquals(true, p.copy(reprompt = true).repromptFor(plain))
        assertEquals(false, p.repromptFor(null))
    }

    @Test
    fun avatarsFallBackToInitials() {
        assertEquals("JD", app.sudopersona.persona.initialsOf("John Doe"))
        assertEquals("JS", app.sudopersona.persona.initialsOf("  john   smith  jr "))
        assertEquals("G", app.sudopersona.persona.initialsOf("Gaming"))
        assertEquals("?", app.sudopersona.persona.initialsOf("  "))
    }

    @Test
    fun kindsDefaultSensiblyAndRoundTrip() {
        val old = """[{"id":"p1","name":"Gaming","handles":[{"id":"h1","name":"XboxShooter69"}]}]"""
        val p = AppJson.decodeFromString(list, old).single()
        assertEquals(app.sudopersona.persona.Kind.PERSON, p.kind)
        assertEquals(app.sudopersona.persona.Kind.CATEGORY, p.profiles.single().kind)
        val cat = p.copy(kind = app.sudopersona.persona.Kind.CATEGORY, profiles = listOf(p.profiles.single().copy(kind = app.sudopersona.persona.Kind.PROFILE)))
        assertEquals(cat, AppJson.decodeFromString(list, AppJson.encodeToString(list, listOf(cat))).single())
        assertTrue(AppJson.encodeToString(list, listOf(cat)).contains("\"kind\":\"profile\""))
    }

    @Test
    fun accountRelayOverridesProfileAndPersona() {
        val own = Account("a1", "Discord", relayId = "r3")
        val inherit = Account("a2", "Xbox")
        val p = Persona("p1", "John Doe", relayId = "r1", profiles = listOf(Profile("h1", "Gaming", relayId = "r2", accounts = listOf(own, inherit))))
        assertEquals("r3", p.relayFor(own))
        assertEquals("r2", p.relayFor(inherit))
        assertEquals("r1", p.copy(profiles = listOf(Profile("h1", "Gaming", accounts = listOf(inherit)))).relayFor(inherit))
    }
}
