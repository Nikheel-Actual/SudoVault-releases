package app.sudopersona

import app.sudopersona.core.AppJson
import app.sudopersona.core.UserError
import app.sudopersona.persona.Account
import app.sudopersona.persona.InfoKind
import app.sudopersona.persona.Persona
import app.sudopersona.persona.Profile
import app.sudopersona.persona.RealInfo
import app.sudopersona.persona.RealInfoBook
import app.sudopersona.persona.Severity
import app.sudopersona.persona.VaultNotes
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class RealInfoTest {
    private val battlenet = Account("a1", "Battle.net")
    private val steam = Account("a2", "Steam")
    private val linkedin = Account("a3", "LinkedIn")
    private val gaming = Persona("p1", "Gaming", profiles = listOf(Profile("pr1", "Main", accounts = listOf(battlenet, steam))))
    private val work = Persona("p2", "Work", profiles = listOf(Profile("pr2", "Jobs", accounts = listOf(linkedin))))
    private val personas = listOf(gaming, work)
    private val phone = RealInfo("i1", "Real phone", InfoKind.PHONE, "••42")
    private val paypal = RealInfo("i2", "Sister's PayPal", InfoKind.PAYMENT)

    private fun book() = RealInfoBook().save(phone).save(paypal)

    @Test
    fun emptyAndOldNotesDecode() {
        assertEquals(RealInfoBook(), AppJson.decodeFromString(RealInfoBook.serializer(), "{}"))
        val b = book().link("a1", "i1", "2026-12-05T10:00:00Z")
        assertEquals(b, AppJson.decodeFromString(RealInfoBook.serializer(), AppJson.encodeToString(RealInfoBook.serializer(), b)))
        assertEquals("SudoPersona/RealInfo", VaultNotes.REAL_INFO)
    }

    @Test
    fun linkMarkRemovedAndUnlink() {
        var b = book().link("a1", "i1", "2026-01-01").link("a1", "i2", "2026-01-02")
        assertEquals(listOf("i1", "i2"), b.linksOf("a1").map { it.infoId })
        assertEquals(listOf(gaming to battlenet), b.accountsWith("i2", personas))

        b = b.markRemoved("a1", "i2", "2026-02-01")
        val removed = b.linksOf("a1").single { it.infoId == "i2" }
        assertEquals("2026-02-01", removed.removedAt)
        assertTrue(b.accountsWith("i2", personas).isEmpty(), "removed links leave the reverse lookup")

        // Linking again keeps the old removal as history and adds a new, active link.
        b = b.link("a1", "i2", "2026-03-01")
        assertEquals(2, b.linksOf("a1").count { it.infoId == "i2" })
        assertEquals(listOf(gaming to battlenet), b.accountsWith("i2", personas))

        b = b.unlink("a1", "i2")
        assertTrue(b.linksOf("a1").none { it.infoId == "i2" })
        b = b.unlink("a1", "i1")
        assertTrue("a1" !in b.links)
    }

    @Test
    fun crossPersonaLinkIsHighOnePersonaIsInfo() {
        val one = book().link("a1", "i1", "t").link("a2", "i1", "t")
        val f1 = one.findings(personas).single()
        assertEquals(Severity.INFO, f1.severity)
        assertTrue("2 accounts" in f1.message)

        val cross = one.link("a3", "i1", "t")
        val f2 = cross.findings(personas).single()
        assertEquals(Severity.HIGH, f2.severity)
        assertTrue("Gaming/Battle.net" in f2.message && "Work/LinkedIn" in f2.message)

        // Links that were removed don't count.
        assertEquals(Severity.INFO, cross.markRemoved("a3", "i1", "t2").findings(personas).single().severity)
    }

    @Test
    fun hintsCannotHoldTheFullValue() {
        assertFailsWith<UserError> { RealInfoBook().save(phone.copy(hint = "4165551234")) }
        assertFailsWith<UserError> { RealInfoBook().save(phone.copy(hint = "416-555 12")) }
        assertFailsWith<UserError> { RealInfoBook().save(phone.copy(label = "  ")) }
        assertFailsWith<UserError> { RealInfoBook().save(phone.copy(hint = "x".repeat(RealInfoBook.MAX_HINT + 1))) }
        assertEquals("••42", RealInfoBook().save(phone.copy(hint = " ••42 ")).entry("i1")?.hint)
        assertEquals("s***@gmail", RealInfoBook().save(paypal.copy(hint = "s***@gmail")).entry("i2")?.hint)
        assertEquals("moh***@hotmail.com", RealInfoBook().save(paypal.copy(hint = "moh***@hotmail.com")).entry("i2")?.hint)
    }

    @Test
    fun deletingAnEntryOrAccountDropsItsLinks() {
        val b = book().link("a1", "i1", "t").link("a1", "i2", "t").link("a3", "i1", "t")
        val noPhone = b.delete("i1")
        assertEquals(listOf("i2"), noPhone.linksOf("a1").map { it.infoId })
        assertTrue("a3" !in noPhone.links)
        assertTrue("a1" !in b.forgetAccount("a1").links)
        assertFailsWith<UserError> { b.link("a1", "missing", "t") }
    }

    @Test
    fun aBusyBookFitsInOneNote() {
        var b = RealInfoBook()
        repeat(15) { b = b.save(RealInfo("info-id-$it", "x".repeat(RealInfoBook.MAX_LABEL), InfoKind.OTHER, "••42")) }
        repeat(30) { a -> b = b.link("account-id-$a", "info-id-${a % 15}", "2026-12-05T10:00:00.000000Z") }
        assertTrue(AppJson.encodeToString(RealInfoBook.serializer(), b).length <= VaultNotes.MAX_PLAINTEXT)
    }
}
