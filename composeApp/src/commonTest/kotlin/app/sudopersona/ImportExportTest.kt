package app.sudopersona

import app.sudopersona.bitwarden.CardData
import app.sudopersona.bitwarden.ItemField
import app.sudopersona.bitwarden.ItemType
import app.sudopersona.bitwarden.VaultItem
import app.sudopersona.bitwarden.VaultSnapshot
import app.sudopersona.persona.Account
import app.sudopersona.persona.Bios
import app.sudopersona.persona.ExportInput
import app.sudopersona.persona.ExportOptions
import app.sudopersona.persona.Fields
import app.sudopersona.persona.InfoKind
import app.sudopersona.persona.NO_FOLDER
import app.sudopersona.persona.Persona
import app.sudopersona.persona.Profile
import app.sudopersona.persona.RealInfo
import app.sudopersona.persona.RealInfoBook
import app.sudopersona.persona.RelayCheck
import app.sudopersona.persona.aliasDrift
import app.sudopersona.persona.defaultImportTarget
import app.sudopersona.persona.importSources
import app.sudopersona.persona.personaSummary
import app.sudopersona.persona.planAccounts
import app.sudopersona.persona.summaryFileName
import app.sudopersona.relay.AliasState
import app.sudopersona.relay.RelayConfig
import app.sudopersona.relay.RelayKind
import app.sudopersona.relay.RemoteAlias
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ImportExportTest {
    private fun login(id: String, name: String, url: String?, folder: String? = null, vararg fields: Pair<String, String>) = VaultItem(
        id = id, type = ItemType.LOGIN, folderId = folder, name = name,
        uris = listOfNotNull(url), fields = fields.map { ItemField(it.first, it.second) },
    )

    /* ---------------------------------------------------------------- import */

    @Test
    fun importSkipsSudoVaultFoldersTaggedItemsAndSettingsNotes() {
        val xbox = Account("a1", "Xbox")
        val john = Persona("p1", "John Smith", profiles = listOf(Profile("pr1", "Gaming", accounts = listOf(xbox))))
        val snap = VaultSnapshot(
            folders = mapOf("f1" to "Gaming", "f2" to "SudoPersona/John Smith/Gaming/Xbox", "f3" to "SudoPersona/Settings", "f4" to "Gaming/Consoles"),
            items = listOf(
                login("1", "Steam", "https://store.steampowered.com", "f1"),
                login("2", "Xbox", "https://xbox.com", "f2"),                      // already filed by SudoVault
                login("3", "Stray", "https://x.com", "f1", Fields.PERSONA to "p1"), // moved out, still John's
                VaultItem(id = "4", type = ItemType.SECURE_NOTE, folderId = "f3", name = "SudoPersona/Personas"),
                login("5", "PSN", "https://playstation.com", "f4"),
                login("6", "Loose", "https://example.com", null),
            ),
            undecryptable = 0,
        )
        val sources = importSources(snap, listOf(john))
        assertEquals(listOf("Gaming", "Gaming/Consoles", NO_FOLDER), sources.map { it.folderName })
        assertEquals(listOf("1"), sources[0].items.map { it.id })
    }

    @Test
    fun foldersMapToPersonaAndProfile() {
        val existing = listOf(Persona("p1", "gaming"))
        val src = { name: String -> importSources(VaultSnapshot(mapOf("f" to name), listOf(login("1", "a", null, "f")), 0), emptyList()).single() }
        defaultImportTarget(src("Gaming/Consoles/Retro"), existing).let {
            assertEquals("gaming", it.persona) // reuses the existing persona's spelling
            assertEquals("Consoles - Retro", it.profile)
        }
        defaultImportTarget(src("Shopping"), existing).let { assertEquals("Shopping" to "Shopping", it.persona to it.profile) }
        defaultImportTarget(src("Settings"), existing).let { assertEquals("Settings (Imported)", it.persona) } // reserved name
        val loose = importSources(VaultSnapshot(emptyMap(), listOf(login("1", "a", null)), 0), emptyList()).single()
        defaultImportTarget(loose, existing).let { assertEquals("Imported" to "Unsorted", it.persona to it.profile) }
    }

    @Test
    fun loginsGroupBySiteAndOtherItemsJoinTheAccountTheyMention() {
        val items = listOf(
            login("1", "xbox.com", "https://www.xbox.com"),
            login("2", "Xbox (old)", "https://account.xbox.com"),
            login("3", "Instagram", "https://instagram.com"),
            login("4", "BBC", "https://www.bbc.co.uk"),
            login("5", "Router", null),
            VaultItem(id = "6", type = ItemType.SECURE_NOTE, name = "Xbox recovery codes"),
            VaultItem(id = "7", type = ItemType.CARD, name = "Visa"),
        )
        val plan = planAccounts(items).associateBy { it.name }
        assertEquals(setOf("BBC", "Instagram", "Router", "Xbox", "Other Items"), plan.keys)
        assertEquals(listOf("1", "2", "6"), plan.getValue("Xbox").items.map { it.id })
        assertEquals("xbox.com", plan.getValue("Xbox").website)
        assertEquals("bbc.co.uk", plan.getValue("BBC").website)
        assertEquals(listOf("7"), plan.getValue("Other Items").items.map { it.id })
        assertEquals("", plan.getValue("Router").website)
    }

    @Test
    fun accountNamesAreUniqueAndSlashFree() {
        val plan = planAccounts(listOf(login("1", "Mail/Work", "https://a.com"), login("2", "Mail-Work", "https://b.com")))
        assertEquals(listOf("Mail-Work", "Mail-Work (2)"), plan.map { it.name })
    }

    /* ---------------------------------------------------------------- alias status from the relay */

    private val john = Persona("p1", "John Smith")

    private fun aliased(id: String, status: String, changed: String = "2026-01-01T00:00:00Z") =
        login("i$id", "Login $id", "https://s$id.com", null, Fields.RELAY to "r1", Fields.ALIAS_ID to id, Fields.ALIAS_STATUS to status, Fields.ALIAS_CHANGED to changed)

    @Test
    fun driftFlagsAliasesTurnedOffOrDeletedAtTheRelay() {
        val check = RelayCheck(
            checkedAt = "2026-06-01T00:00:00Z",
            remote = mapOf("r1" to listOf(RemoteAlias("1", "a@x", AliasState.ACTIVE), RemoteAlias("2", "b@x", AliasState.DISABLED), RemoteAlias("5", "e@x", AliasState.DELETED)).associateBy { it.id }),
        )
        val logins = listOf(
            aliased("1", "active"),   // matches
            aliased("2", "active"),   // turned off in the relay's app
            aliased("3", "active"),   // gone from the relay
            aliased("4", "deleted"),  // gone, and the vault knows: fine
            aliased("5", "disabled"), // deleted at the relay
            aliased("6", "active", changed = "2026-07-01T00:00:00Z"), // changed after the check: skipped
        ).map { john to it }
        val drift = aliasDrift(logins, mapOf("r1" to "Addy.io"), check)
        assertEquals(listOf("2" to "disabled", "3" to "deleted", "5" to "deleted"), drift.map { it.item.field(Fields.ALIAS_ID) to it.relayStatus })
        assertTrue(drift.all { it.relayName == "Addy.io" })
    }

    @Test
    fun relaysThatDidNotAnswerAreNotCompared() {
        val drift = aliasDrift(listOf(john to aliased("1", "active")), emptyMap(), RelayCheck("2026-06-01T00:00:00Z", failed = mapOf("Addy.io" to "offline")))
        assertTrue(drift.isEmpty())
    }

    /* ---------------------------------------------------------------- export */

    @Test
    fun summaryListsAccountsAliasesAndRealInfoButNoSecrets() {
        val xbox = Account("a1", "Xbox Live", website = "xbox.com")
        val p = Persona("p1", "John Smith", relayId = "r1", profiles = listOf(Profile("pr1", "Gaming", accounts = listOf(xbox))))
        val login = login(
            "i1", "Xbox", "https://xbox.com", null,
            Fields.RELAY to "r1", Fields.ALIAS_ID to "99", Fields.ALIAS_EMAIL to "xbox.lumen27@relay.example",
            Fields.EMAIL to "xbox.lumen27@relay.example", Fields.ALIAS_STATUS to "active",
        ).copy(password = "hunter2-very-secret", totp = "JBSWY3DPEHPK3PXP", notes = "my secret note")
        val card = VaultItem(id = "c1", type = ItemType.CARD, name = "Visa", card = CardData(brand = "Visa", number = "4111111111111111", code = "123"))
        val phone = RealInfo("ri1", "Real phone", InfoKind.PHONE, "••42")
        val book = RealInfoBook(listOf(phone)).link("a1", "ri1", "2026-02-03T00:00:00Z")
        val text = personaSummary(
            ExportInput(p, mapOf("a1" to listOf(login, card)), emptyList(), listOf(RelayConfig("r1", RelayKind.ADDY, "Addy.io")), Bios("Gamer"), realInfo = book, riskProfile = "Verified Alias", date = "2026-12-18"),
        )
        listOf("John Smith", "Gaming", "Xbox Live", "xbox.lumen27@relay.example", "Addy.io", "Active", "Authenticator App", "Real phone (••42)", "Gamer", "Visa card").forEach {
            assertTrue(text.contains(it), "missing $it")
        }
        listOf("hunter2", "JBSWY3DPEHPK3PXP", "my secret note", "4111", "123 ").forEach { assertFalse(text.contains(it), "leaked $it") }

        val bare = personaSummary(
            ExportInput(p, mapOf("a1" to listOf(login)), emptyList(), emptyList(), Bios("Gamer"), realInfo = book, riskProfile = "Verified Alias", date = "2026-12-18"),
            ExportOptions(usernames = false, bios = false, realInfo = false),
        )
        assertFalse(bare.contains("Gamer"))
        assertFalse(bare.contains("Real phone"))
        assertTrue(bare.contains("xbox.lumen27@relay.example")) // aliases are always listed
    }

    @Test
    fun summaryFileNameDropsCharactersWindowsRefuses() {
        assertEquals("Persona - SudoVault summary.md", summaryFileName(Persona("p", "???")))
        assertEquals("ACDC fan - SudoVault summary.md", summaryFileName(Persona("p", "AC/DC fan?")))
    }
}
