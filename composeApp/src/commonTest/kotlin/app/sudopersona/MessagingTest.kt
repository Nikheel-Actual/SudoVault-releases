package app.sudopersona

import app.sudopersona.core.AppJson
import app.sudopersona.core.UserError
import app.sudopersona.persona.InfoKind
import app.sudopersona.persona.Messenger
import app.sudopersona.persona.MessagingBook
import app.sudopersona.persona.MessagingId
import app.sudopersona.persona.Persona
import app.sudopersona.persona.RealInfo
import app.sudopersona.persona.RealInfoBook
import app.sudopersona.persona.Severity
import app.sudopersona.persona.VaultNotes
import app.sudopersona.persona.messagingFindings
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class MessagingTest {
    private fun id(app: Messenger, handle: String, n: String = handle) = MessagingId(n, app, handle, addedAt = "2026-12-18T12:00:00Z")

    @Test fun signalUsernamesAreChecked() {
        assertEquals("quietfox.42", id(Messenger.SIGNAL, " @quietfox.42 ").validated().handle)
        assertEquals("Quiet_Fox.123", id(Messenger.SIGNAL, "Quiet_Fox.123").validated().handle)
        for (bad in listOf("quietfox", "qf.42", "1fox.42", "quietfox.4", "quietfox.00", "quiet fox.42", "a".repeat(33) + ".42")) {
            assertFailsWith<UserError>(bad) { id(Messenger.SIGNAL, bad).validated() }
        }
    }

    @Test fun matrixIdsAreCheckedAndLowercased() {
        assertEquals("@quietfox:matrix.org", id(Messenger.MATRIX, "@QuietFox:Matrix.org").validated().handle.lowercase())
        assertEquals("@quietfox:matrix.org", id(Messenger.MATRIX, "@QuietFox:Matrix.org").validated().handle)
        id(Messenger.MATRIX, "@a.b_c=d:example.com:8448").validated()
        for (bad in listOf("quietfox:matrix.org", "@quietfox", "@quiet fox:matrix.org", "@:matrix.org")) {
            assertFailsWith<UserError>(bad) { id(Messenger.MATRIX, bad).validated() }
        }
    }

    @Test fun simplexAddressesAreChecked() {
        val link = "https://simplex.chat/contact#/?v=2-7&smp=smp%3A%2F%2Fabc%3D%40smp.example.com%2Fxyz"
        assertEquals(link, id(Messenger.SIMPLEX, "  $link\n").validated().handle)
        id(Messenger.SIMPLEX, "simplex:/contact#/?v=2-7&smp=abc").validated()
        for (bad in listOf("quietfox", "https://simplex.chat/contact", "https://simplex.chat/contact# with space")) {
            assertFailsWith<UserError>(bad) { id(Messenger.SIMPLEX, bad).validated() }
        }
        // A long address is cut short in lists, but the whole thing is kept.
        assertTrue(id(Messenger.SIMPLEX, link).shortHandle.endsWith("…"))
    }

    @Test fun bookRefusesTheSameIdentityTwiceButKeepsRetiredHistory() {
        val book = MessagingBook().save(id(Messenger.SIGNAL, "quietfox.42", "a"))
        assertFailsWith<UserError> { book.save(id(Messenger.SIGNAL, "QuietFox.42", "b")) }
        val retired = book.save(book.ids.single().copy(retiredAt = "2026-12-19T00:00:00Z"))
        val again = retired.save(id(Messenger.SIGNAL, "quietfox.42", "b"))
        assertEquals(listOf("b", "a"), again.sorted.map { it.id }) // active first
        // The same name in a different app counts as a different identity.
        again.save(id(Messenger.MATRIX, "@quietfox.42:matrix.org", "c"))
    }

    @Test fun profileScopeFallsBackToThePersona() {
        val book = MessagingBook(listOf(id(Messenger.SIGNAL, "quietfox.42").copy(profileId = "pr1")))
        assertEquals(1, book.ofProfile("pr1").size)
        assertEquals(null, book.unscope("pr1").ids.single().profileId)
    }

    @Test fun roundTripsAndOlderNotesDecode() {
        val book = MessagingBook(listOf(id(Messenger.MATRIX, "@quietfox:matrix.org").copy(displayName = "Quiet Fox", realInfoId = "e1")))
        assertEquals(book, AppJson.decodeFromString(MessagingBook.serializer(), AppJson.encodeToString(MessagingBook.serializer(), book)))
        assertEquals(MessagingBook(), AppJson.decodeFromString(MessagingBook.serializer(), "{}"))
        assertEquals("SudoPersona/Messaging/p1", VaultNotes.messaging("p1"))
    }

    @Test fun auditFlagsLinksBetweenPersonas() {
        val john = Persona("p1", "John")
        val jane = Persona("p2", "Jane")
        val phone = RealInfo("e1", "Real phone", InfoKind.PHONE, "••42")
        val info = RealInfoBook(listOf(phone))
        val books = mapOf(
            "p1" to MessagingBook(listOf(id(Messenger.SIGNAL, "quietfox.42", "a").copy(realInfoId = "e1"))),
            "p2" to MessagingBook(
                listOf(
                    id(Messenger.SIGNAL, "QuietFox.42", "b").copy(numberHidden = true),
                    id(Messenger.MATRIX, "@jane:matrix.org", "c").copy(realInfoId = "e1"),
                ),
            ),
        )
        val f = messagingFindings(listOf(john, jane), books, info, pseudonym = false)
        assertTrue(f.any { it.severity == Severity.HIGH && "quietfox.42" in it.message && "John and Jane" in it.message })
        assertTrue(f.any { it.severity == Severity.HIGH && "Real phone" in it.message && "provider can link" in it.message })
        // John's real number isn't hidden, so that's a medium warning. Jane's is hidden, so no warning.
        assertEquals(1, f.count { "may show or be found" in it.message })
        assertTrue(f.none { "Pseudonym" in it.message })
        val pseudo = messagingFindings(listOf(john, jane), books, info, pseudonym = true)
        assertEquals(2, pseudo.count { "Pseudonym vault" in it.message })
        // Retired identities are only history, so they give no warnings.
        val retired = books.mapValues { (_, b) -> MessagingBook(b.ids.map { it.copy(retiredAt = "2026-12-19T00:00:00Z") }) }
        assertTrue(messagingFindings(listOf(john, jane), retired, info, pseudonym = true).isEmpty())
    }
}
