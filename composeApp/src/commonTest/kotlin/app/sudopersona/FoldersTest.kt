package app.sudopersona

import app.sudopersona.bitwarden.ItemField
import app.sudopersona.bitwarden.ItemType
import app.sudopersona.bitwarden.VaultItem
import app.sudopersona.bitwarden.VaultSnapshot
import app.sudopersona.persona.Fields
import app.sudopersona.persona.Persona
import app.sudopersona.persona.Account
import app.sudopersona.persona.Profile
import app.sudopersona.persona.RESERVED_PERSONA_NAME
import app.sudopersona.persona.VaultNotes
import app.sudopersona.persona.duplicateFolders
import app.sudopersona.persona.ownedFolderNames
import app.sudopersona.persona.strayItems
import io.ktor.client.engine.mock.respond
import kotlin.test.Test
import kotlin.test.assertEquals

class FoldersTest {
    private val bank = Account("pr1", "Bank")
    private val main = Profile("h1", "Main", accounts = listOf(bank))
    private val finance = Persona("p1", "Finance", profiles = listOf(main))
    private val shopping = Persona("p2", "Shopping")

    private fun item(id: String, folderId: String?, persona: String? = null, profile: String? = null) = VaultItem(
        id = id, type = ItemType.LOGIN, folderId = folderId, name = id,
        fields = listOfNotNull(persona?.let { ItemField(Fields.PERSONA, it) }, profile?.let { ItemField(Fields.PROFILE, it) }),
    )

    @Test
    fun settingsNameIsReserved() {
        assertEquals("Settings", RESERVED_PERSONA_NAME)
        assertEquals(VaultNotes.FOLDER, Persona("x", RESERVED_PERSONA_NAME).folder) // exactly the clash being prevented
    }

    @Test
    fun ownedFoldersCoverPersonasProfilesAndSettings() {
        assertEquals(
            listOf("SudoPersona/Finance", "SudoPersona/Finance/Main", "SudoPersona/Finance/Main/Bank", "SudoPersona/Shopping", VaultNotes.FOLDER),
            ownedFolderNames(listOf(finance, shopping)),
        )
    }

    @Test
    fun itemsMovedOutOfSudoVaultFoldersAreFoundByTheirFields() {
        val snap = VaultSnapshot(
            folders = mapOf("f1" to "SudoPersona/Finance", "f2" to "SudoPersona/Finance/Main/Bank", "f3" to "SudoPersona/Shopping", "x" to "Banking"),
            items = listOf(
                item("home", "f2", "p1", "pr1"),          // where it belongs: not a stray
                item("toUserFolder", "x", "p1", "pr1"),   // moved to the user's own folder
                item("unfiled", null, "p1", "pr1"),       // moved to "No Folder"
                item("otherPersona", "f3", "p1", "pr1"),  // in another SudoVault folder: folder wins, not a stray
                item("foreign", "x"),                     // a normal vault item, so it's never taken over
                item("unknownPersona", null, "gone"),     // persona no longer exists: never claimed
            ),
            undecryptable = 0,
        )
        assertEquals(listOf("toUserFolder", "unfiled"), strayItems(snap, listOf(finance, shopping)).map { it.id })
    }

    @Test
    fun folderRenameAndDeleteCallsMatchBitwardensApi() = kotlinx.coroutines.test.runTest {
        val calls = mutableListOf<String>()
        val http = io.ktor.client.HttpClient(io.ktor.client.engine.mock.MockEngine { req ->
            val body = (req.body as? io.ktor.http.content.TextContent)?.text.orEmpty()
            calls += "${req.method.value} ${req.url.encodedPath} $body".trim()
            when {
                req.url.encodedPath.endsWith("/gone") -> respond("", io.ktor.http.HttpStatusCode.NotFound)
                else -> respond("""{"id":"f1"}""", io.ktor.http.HttpStatusCode.OK, io.ktor.http.headersOf(io.ktor.http.HttpHeaders.ContentType, "application/json"))
            }
        })
        val api = app.sudopersona.bitwarden.BitwardenApi(http, app.sudopersona.bitwarden.BitwardenApi.DeviceInfo(app.sudopersona.bitwarden.DeviceKind.LINUX, "dev"))
        val server = app.sudopersona.bitwarden.ServerConfig.selfHosted("https://vault.example.com")
        api.updateFolder(server, "tok", "f1", "2.encrypted")
        api.deleteFolder(server, "tok", "f1")
        api.deleteFolder(server, "tok", "gone") // already deleted elsewhere: not an error
        assertEquals(
            listOf("PUT /api/folders/f1 {\"name\":\"2.encrypted\"}", "DELETE /api/folders/f1", "DELETE /api/folders/gone"),
            calls,
        )
    }

    @Test
    fun duplicateFolderNamesAreReported() {
        val snap = VaultSnapshot(
            folders = mapOf("a" to "SudoPersona/Finance", "b" to "SudoPersona/Finance", "c" to "SudoPersona/Finance/Main/Bank", "d" to "Personal", "e" to "Personal"),
            items = emptyList(),
            undecryptable = 0,
        )
        // "Personal" isn't one of the app's folders, so it's left alone.
        assertEquals(mapOf("SudoPersona/Finance" to 2), duplicateFolders(snap, listOf(finance)))
        // An item in the second copy isn't in the folder the app uses, so it shows up as moved.
        val snap2 = snap.copy(items = listOf(item("inCopy", "b", "p1")))
        assertEquals(listOf("inCopy"), strayItems(snap2, listOf(finance)).map { it.id })
    }
}
