package app.sudopersona

import app.sudopersona.persona.InfoKind
import app.sudopersona.persona.RealInfo
import app.sudopersona.persona.RealInfoBook
import app.sudopersona.persona.Severity
import app.sudopersona.persona.relayPrints
import app.sudopersona.persona.sharedRelayPrints
import app.sudopersona.platform.LockPrefs
import app.sudopersona.platform.Platform
import app.sudopersona.platform.SealedFiles
import app.sudopersona.platform.TlsPins
import app.sudopersona.platform.isSealed
import app.sudopersona.relay.RelayConfig
import app.sudopersona.relay.RelayKind
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Tests for locked files, pinned server certificates, relay fingerprints, real info on the vault account, and lock times per profile. */
class PrivacyHardeningTest {
    private val host = "vault.pin-test.example"

    @AfterTest
    fun clean() {
        Platform.deleteFile("sealed-test.json")
        TlsPins.forget(host)
    }

    @Test fun plainFilesAreSealedOnFirstRead() {
        Platform.writeFile("sealed-test.json", """{"email":"me@example.com"}""")
        assertEquals("""{"email":"me@example.com"}""", SealedFiles.read("sealed-test.json"))
        val onDisk = Platform.readFile("sealed-test.json")!!
        assertTrue(isSealed(onDisk), "rewritten sealed")
        assertFalse("me@example.com" in onDisk)
        assertEquals("""{"email":"me@example.com"}""", SealedFiles.read("sealed-test.json"))
    }

    @Test fun aFileSealedElsewhereReadsAsMissing() {
        Platform.writeFile("sealed-test.json", "sv1:dpapi:AAAA")
        assertNull(SealedFiles.read("sealed-test.json"))
    }

    @Test fun pinnedHostAcceptsRenewalFromSameCaButRefusesAnotherCa() {
        TlsPins.watch(host)
        assertNull(TlsPins.check(host, "CN=Root A", listOf("leaf1", "int1"), "2026-12-18T00:00:00Z"), "first use pins")
        assertNotNull(TlsPins.pinOf(host))
        assertNull(TlsPins.check(host, "CN=Root A", listOf("leaf1", "int1"), "later"), "same keys")
        assertNull(TlsPins.check(host, "CN=Root A", listOf("leaf2", "int2"), "later"), "renewed, same CA")
        assertEquals(listOf("leaf2", "int2"), TlsPins.pinOf(host)!!.keys, "pin follows the renewal")
        val refused = TlsPins.check(host, "CN=Evil Root", listOf("leaf3"), "later")
        assertTrue(refused!!.startsWith(TlsPins.MISMATCH_PREFIX))
        TlsPins.forget(host)
        assertNull(TlsPins.check(host, "CN=Evil Root", listOf("leaf3"), "later"), "trusted again after Trust New Certificate")
    }

    @Test fun hostOfStripsSchemePortAndPath() {
        assertEquals("vault.example.com", TlsPins.hostOf("https://Vault.Example.com:8443/bw"))
    }

    @Test fun relayFingerprintsMatchAcrossProfilesWithoutKeepingTokens() {
        val addy = RelayConfig(id = "1", kind = RelayKind.ADDY, name = "Addy", token = "secret-token")
        val sameAccount = RelayConfig(id = "2", kind = RelayKind.ADDY, name = "Addy copy", token = "secret-token")
        val other = RelayConfig(id = "3", kind = RelayKind.ADDY, name = "Other", token = "another-token")
        val prints = relayPrints(listOf(addy))
        assertFalse(prints.single().id.contains("secret-token"))
        val shared = sharedRelayPrints(listOf("Verified" to prints, "Pseudonym" to relayPrints(listOf(sameAccount)), "Alias" to relayPrints(listOf(other))))
        assertEquals(listOf("Addy" to listOf("Verified", "Pseudonym")), shared)
    }

    @Test fun realInfoOnTheVaultAccountIsHighUnderPseudonymRules() {
        val book = RealInfoBook(listOf(RealInfo("r1", "Real Gmail", InfoKind.EMAIL, "m***@gmail")))
        assertTrue(book.vaultAccountFindings(pseudonym = true).isEmpty())
        val linked = book.linkVault("r1", "2026-12-18T00:00:00Z")
        assertEquals(Severity.HIGH, linked.vaultAccountFindings(pseudonym = true).single().severity)
        assertEquals(Severity.INFO, linked.vaultAccountFindings(pseudonym = false).single().severity)
        assertTrue(linked.markVaultRemoved("r1", "later").vaultAccountFindings(pseudonym = true).isEmpty(), "changed on the account: no finding")
        assertTrue(linked.delete("r1").vault.isEmpty(), "deleting the entry drops its vault link")
    }

    @Test fun eachProfileCanHaveItsOwnLockTime() {
        val prefs = LockPrefs(idleMinutes = 15, perProfile = mapOf("verified" to 1))
        assertEquals(1, prefs.minutesFor("verified"))
        assertEquals(15, prefs.minutesFor("pseudonym"))
    }
}
