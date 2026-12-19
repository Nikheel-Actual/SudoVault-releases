package app.sudopersona

import app.sudopersona.bitwarden.BitwardenApi
import app.sudopersona.bitwarden.VaultService
import app.sudopersona.persona.Account
import app.sudopersona.persona.ExtraProfiles
import app.sudopersona.persona.InfoKind
import app.sudopersona.persona.Persona
import app.sudopersona.persona.Profile
import app.sudopersona.persona.RealInfo
import app.sudopersona.persona.RealInfoBook
import app.sudopersona.persona.RiskProfile
import app.sudopersona.persona.Severity
import app.sudopersona.persona.profileHoldingAccount
import app.sudopersona.platform.Platform
import app.sudopersona.sdk.SdkVaultCore
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Tests that each risk profile is its own vault account, with its own files and device id. Test files go in build/test-data. */
class RiskProfilesTest {
    private val names = listOf("account.json", "device-id.json") +
        RiskProfile.entries.flatMap { listOf("account-${it.key}.json", "device-id-${it.key}.json") }

    @BeforeTest @AfterTest
    fun clean() = names.forEach { Platform.deleteFile(it) }

    private fun service(key: String) = VaultService(SdkVaultCore(), key) { BitwardenApi(Platform.httpClient(), it) }

    @Test fun legacyFilesMoveToTheAliasProfile() {
        Platform.writeFile("account.json", "{\"legacy\":true}")
        Platform.writeFile("device-id.json", "{\"id\":\"old-device\"}")
        VaultService.migrateLegacyFiles(RiskProfile.LEGACY.key)
        assertEquals("{\"legacy\":true}", Platform.readFile("account-alias.json"))
        assertEquals("{\"id\":\"old-device\"}", Platform.readFile("device-id-alias.json"))
        assertNull(Platform.readFile("account.json"))
        assertNull(Platform.readFile("device-id.json"))
    }

    @Test fun migrationNeverOverwritesAProfile() {
        Platform.writeFile("account-alias.json", "current")
        Platform.writeFile("account.json", "stale")
        VaultService.migrateLegacyFiles("alias")
        assertEquals("current", Platform.readFile("account-alias.json"))
        assertNull(Platform.readFile("account.json"))
    }

    @Test fun eachProfileHasItsOwnDeviceId() {
        RiskProfile.entries.forEach { service(it.key) }
        val ids = RiskProfile.entries.map { Platform.readFile("device-id-${it.key}.json") }
        assertTrue(ids.all { it != null })
        assertEquals(3, ids.toSet().size, "device ids must differ, or the server could link the accounts")
        // Stays the same after the app restarts.
        service(RiskProfile.VERIFIED.key)
        assertEquals(ids[0], Platform.readFile("device-id-verified.json"))
    }

    @Test fun profilesDontSeeEachOthersAccounts() {
        Platform.writeFile("account-alias.json", "not even valid json")
        val verified = service(RiskProfile.VERIFIED.key)
        assertEquals(false, verified.isSignedIn)
    }

    @Test fun sameAccountInTwoProfilesIsFound() {
        val others = mapOf(RiskProfile.ALIAS to ("user-1" to "Me@Proton.me"))
        assertEquals(RiskProfile.ALIAS, profileHoldingAccount("USER-1", "other@x.io", others))
        assertEquals(RiskProfile.ALIAS, profileHoldingAccount(null, " me@proton.me", others))
        assertNull(profileHoldingAccount("user-2", "someone@else.io", others))
    }

    @Test fun extraProfilesGetTheLowestFreeOtherName() {
        val tiers = RiskProfile.entries
        assertEquals("Other 1", RiskProfile.nextOtherLabel(tiers))
        val one = RiskProfile.other("extra-a", "Other 1")
        val three = RiskProfile.other("extra-c", "Other 3")
        assertEquals("Other 2", RiskProfile.nextOtherLabel(tiers + one + three))
    }

    @Test fun otherAccountsCanFollowATiersRules() {
        assertEquals(RiskProfile.PSEUDONYM, RiskProfile.PSEUDONYM.rules, "a tier follows its own rules")
        val reddit = RiskProfile.other("extra-r", "Reddit Alt")
        assertNull(reddit.rules, "an Other account follows none by default")
        val treated = reddit.treatedAs(RiskProfile.PSEUDONYM)
        assertEquals(RiskProfile.PSEUDONYM, treated.rules)
        assertEquals(RiskProfile.PSEUDONYM, treated.renamed("Forums").rules, "renaming keeps the rules")
        assertNull(treated.treatedAs(null).rules)
        assertNull(reddit.treatedAs(RiskProfile.other("extra-x", "X")).rules, "only a tier can be followed")
        assertEquals(RiskProfile.VERIFIED, RiskProfile.VERIFIED.treatedAs(RiskProfile.PSEUDONYM).rules, "tiers can't be re-pointed")
        try {
            ExtraProfiles.save(RiskProfile.entries + treated + RiskProfile.other("extra-f", "Family"))
            val loaded = ExtraProfiles.load()
            assertEquals(listOf(RiskProfile.PSEUDONYM, null), loaded.map { it.rules }, "survives a restart")
        } finally {
            ExtraProfiles.save(emptyList())
        }
    }

    @Test fun extraProfilesSurviveARestartAndKeepTheirKey() {
        val work = RiskProfile.other("extra-w", "Work")
        try {
            ExtraProfiles.save(RiskProfile.entries + work + RiskProfile.other("extra-f", "Family"))
            val loaded = ExtraProfiles.load()
            assertEquals(listOf("Work", "Family"), loaded.map { it.label })
            assertTrue(loaded.none { it.tier })
            // Renaming keeps the same key, so it's still the same profile with the same files.
            assertEquals(work, work.renamed("Office"))
            assertTrue(loaded.none { it.treatAs != null }, "no rules unless chosen")
            ExtraProfiles.save(RiskProfile.entries)
            assertTrue(ExtraProfiles.load().isEmpty())
        } finally {
            ExtraProfiles.save(emptyList())
        }
    }

    @Test fun realInfoInAPseudonymProfileIsHigh() {
        val account = Account(id = "a1", name = "Reddit", website = "reddit.com")
        val persona = Persona(id = "p1", name = "Ghost", profiles = listOf(Profile(id = "pr1", name = "Forums", accounts = listOf(account))))
        val empty = RealInfoBook(listOf(RealInfo("r1", "Real phone", InfoKind.PHONE, "••42")))
        assertTrue(empty.pseudonymFindings(listOf(persona)).isEmpty(), "not on any account: nothing to report")

        val linked = empty.link("a1", "r1", at = "2026-12-18T00:00:00Z")
        val findings = linked.pseudonymFindings(listOf(persona))
        assertEquals(1, findings.size)
        assertEquals(Severity.HIGH, findings[0].severity)
        assertTrue("Ghost/Reddit" in findings[0].message)

        val removed = linked.markRemoved("a1", "r1", at = "2026-12-18T01:00:00Z")
        assertTrue(removed.pseudonymFindings(listOf(persona)).isEmpty(), "taken off the site: no longer a finding")
    }
}
