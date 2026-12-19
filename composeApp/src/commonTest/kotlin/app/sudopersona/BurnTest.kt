package app.sudopersona

import app.sudopersona.bitwarden.CardData
import app.sudopersona.bitwarden.IdentityData
import app.sudopersona.bitwarden.ItemField
import app.sudopersona.bitwarden.ItemType
import app.sudopersona.bitwarden.VaultItem
import app.sudopersona.persona.BurnReport
import app.sudopersona.persona.DeletionSite
import app.sudopersona.persona.DeletionStatus
import app.sudopersona.persona.Fields
import app.sudopersona.persona.KillMode
import app.sudopersona.persona.KillReport
import app.sudopersona.persona.MessagingBook
import app.sudopersona.persona.MessagingId
import app.sudopersona.persona.Messenger
import app.sudopersona.persona.Persona
import app.sudopersona.persona.Profile
import app.sudopersona.persona.burnChecklist
import app.sudopersona.persona.burnPlan
import app.sudopersona.persona.deletionStatus
import app.sudopersona.persona.withDeletionPlanned
import app.sudopersona.persona.withDeletionRequested
import app.sudopersona.persona.withoutDeletion
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BurnTest {
    private val p = Persona("p1", "Jane")

    private fun login(id: String, status: String? = "active") = VaultItem(
        id = id, type = ItemType.LOGIN, name = "Site $id",
        fields = if (status == null) emptyList() else listOf(ItemField(Fields.ALIAS_ID, "a$id"), ItemField(Fields.ALIAS_STATUS, status)),
    )

    private val items = listOf(
        login("1"),
        login("2", "disabled"),
        login("3", null),
        login("4").withDeletionRequested("2026-12-01T00:00:00Z"),
        login("5").copy(deleted = true),
        VaultItem(id = "c", type = ItemType.CARD, name = "Visa", card = CardData(brand = "Visa", number = "4242 4242 4242 4242")),
        VaultItem(id = "i", type = ItemType.IDENTITY, name = "KYC", identity = IdentityData(phone = "+1 (555) 010-0117")),
        VaultItem(id = "n", type = ItemType.SECURE_NOTE, name = "Note"),
    )
    private val book = MessagingBook(
        listOf(
            MessagingId("m1", Messenger.SIGNAL, "quietfox.42", registeredWith = "VoIP ••17"),
            MessagingId("m2", Messenger.MATRIX, "@old:matrix.org", retiredAt = "2026-01-01T00:00:00Z"),
        ),
    )

    @Test
    fun planCoversEverythingLiveAndSkipsTheRest() {
        val plan = burnPlan(p, items, book, KillMode.DEACTIVATE)
        assertEquals(listOf("1", "4"), plan.aliases.map { it.id }, "only active aliases can be deactivated; trash is skipped")
        assertEquals(listOf("1", "2", "3"), plan.toMark.map { it.id }, "logins with no deletion record yet")
        assertEquals(1, plan.alreadyDeleting)
        assertEquals(listOf("c"), plan.cards.map { it.id })
        assertEquals(listOf("KYC: ••17"), plan.numbers, "only the last two digits")
        assertEquals(listOf("m1"), plan.messaging.map { it.id }, "retired identities are history")
        assertFalse(plan.isEmpty)
        assertEquals(listOf("1", "2", "4"), burnPlan(p, items, book, KillMode.DELETE).aliases.map { it.id })
        assertTrue(burnPlan(p, emptyList(), MessagingBook(), KillMode.DEACTIVATE).isEmpty)
    }

    @Test
    fun plannedDeletionCanBeRequestedOrCleared() {
        val planned = login("1").withDeletionPlanned("2026-12-18T00:00:00Z")
        assertEquals(DeletionStatus.PLANNED, planned.deletionStatus())
        assertEquals(DeletionStatus.REQUESTED, planned.withDeletionRequested("2026-12-19T00:00:00Z").deletionStatus())
        assertNull(planned.withoutDeletion().deletionStatus())
        assertNull(planned.withoutDeletion().field(Fields.DELETION_PLANNED))
    }

    @Test
    fun checklistSaysWhatWasDoneAndWhatIsLeft() {
        val plan = burnPlan(p, items, book, KillMode.DEACTIVATE)
        val report = BurnReport(plan, KillReport(atRelay = 1, markedOnly = 1, failed = emptyList()), marked = 2, markFailed = listOf("Site 3: offline"), at = "2026-12-18T12:00:00Z")
        val text = burnChecklist(report) { if (it.id == "1") DeletionSite("Site One", "https://one.example/delete", "easy") else null }
        assertTrue(text.startsWith("Burned Jane on 2026-12-18"))
        assertTrue("Aliases: 2 deactivated (1 only recorded" in text)
        assertTrue("- Site 1 (Easy: https://one.example/delete)" in text)
        assertTrue("- Site 2\n" in text)
        assertFalse("- Site 3\n" in text, "a login that couldn't be marked isn't listed as marked")
        assertTrue("Couldn't mark: Site 3: offline" in text)
        assertTrue("- Visa (Visa ••4242)" in text)
        assertTrue("- KYC: ••17" in text)
        assertTrue("- Signal quietfox.42 (registered with VoIP ••17)" in text)
        assertFalse("4242 4242" in text, "never the full card number")
    }

    @Test
    fun aProfileBurnOnlyListsItsOwnMessagingIdentities() {
        val gaming = Profile("g", "Gaming")
        val scoped = MessagingBook(book.ids + MessagingId("m3", Messenger.SIMPLEX, "https://simplex.chat/contact#x", profileId = "g"))
        val plan = burnPlan(p, items, scoped, KillMode.DEACTIVATE, gaming)
        assertEquals(listOf("m3"), plan.messaging.map { it.id })
        assertEquals("Jane › Gaming", plan.title)
        assertEquals("Jane", burnPlan(p, items, scoped, KillMode.DEACTIVATE).title)
        val text = burnChecklist(BurnReport(plan, KillReport(0, 0, emptyList()), 0, emptyList(), "2026-12-18T00:00:00Z")) { null }
        assertTrue(text.startsWith("Burned Jane › Gaming on 2026-12-18"))
    }
}
