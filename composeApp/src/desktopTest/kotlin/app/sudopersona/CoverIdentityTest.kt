package app.sudopersona

import app.sudopersona.bitwarden.CardData
import app.sudopersona.bitwarden.IdentityData
import app.sudopersona.bitwarden.ItemField
import app.sudopersona.bitwarden.ItemType
import app.sudopersona.bitwarden.VaultItem
import app.sudopersona.core.UserError
import app.sudopersona.persona.CoverCheck
import app.sudopersona.persona.CoverDates
import app.sudopersona.persona.CoverGenerator
import app.sudopersona.persona.CoverIdentity
import app.sudopersona.persona.Kind
import app.sudopersona.persona.Persona
import app.sudopersona.persona.Severity
import app.sudopersona.persona.UsernameStyle
import app.sudopersona.persona.coverFindings
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class CoverIdentityTest {
    private val jane = CoverIdentity("Jane", "Smith", "1988-04-17", "Hamilton", "Ontario", "Canada", UsernameStyle.FIRST_LAST, "quietfox")
    private val mark = CoverIdentity("Mark", "Walsh", "1979-11-02", "Leeds", "West Yorkshire", "United Kingdom", UsernameStyle.HANDLE, "rustyotter")
    private val pJane = Persona("p1", "Jane")
    private val pMark = Persona("p2", "Mark")

    private fun identity(id: String, i: IdentityData) = VaultItem(id = id, type = ItemType.IDENTITY, name = "Id $id", identity = i)

    private fun findings(janeItems: List<VaultItem>, markItems: List<VaultItem> = emptyList(), pseudonym: Boolean = false) =
        coverFindings(listOf(CoverCheck(pJane, jane, janeItems), CoverCheck(pMark, mark, markItems)), pseudonym)

    @Test
    fun generatorIsBelievableAndAvoidsTakenDetails() {
        repeat(50) { n ->
            val c = CoverGenerator.generate(null, "2026-12-18", taken = listOf(jane), random = Random(n))
            val age = c.ageOn("2026-12-18")!!
            assertTrue(age in 23..58, "age $age")
            assertNotEquals("Smith", c.lastName)
            assertNotEquals("Hamilton", c.city)
            c.validated()
        }
        val named = CoverGenerator.generate(Persona("x", "Jane Doe", kind = Kind.PERSON), "2026-12-18", random = Random(1))
        assertEquals("Jane" to "Doe", named.firstName to named.lastName)
        val uk = CoverGenerator.generate(null, "2026-12-18", country = "United Kingdom", random = Random(3))
        assertEquals("United Kingdom", uk.country)
    }

    @Test
    fun usernamesFollowTheStyle() {
        val r = Random(7)
        assertTrue(jane.suggestUsername(r).startsWith("janesmith"))
        assertTrue(jane.copy(usernameStyle = UsernameStyle.FIRST_DOT_LAST).suggestUsername(r).startsWith("jane.smith"))
        assertTrue(Regex("^jsmith\\d{2}$").matches(jane.copy(usernameStyle = UsernameStyle.INITIAL_LAST).suggestUsername(r)))
        assertEquals("jane88", jane.copy(usernameStyle = UsernameStyle.FIRST_YEAR).suggestUsername(r))
        assertTrue(Regex("^rustyotter\\d{2}$").matches(mark.suggestUsername(r)))
    }

    @Test
    fun datesAreReadEveryWayTheyCouldBeMeant() {
        assertEquals(setOf("1988-04-17"), CoverDates.readings("1988-04-17"))
        assertEquals(setOf("1988-04-17"), CoverDates.readings("17/04/1988"))
        assertEquals(setOf("1988-04-05", "1988-05-04"), CoverDates.readings("04/05/1988"))
        assertEquals(setOf("1988-04-17"), CoverDates.readings("April 17, 1988"))
        assertEquals(setOf("1988-04-17"), CoverDates.readings("17 Apr 1988"))
        assertTrue(CoverDates.readings("1988").isEmpty())
        assertEquals(37, jane.ageOn("2026-04-16"))
        assertEquals(38, jane.ageOn("2026-04-17"))
    }

    @Test
    fun validationCatchesBadInput() {
        assertFailsWith<UserError> { jane.copy(firstName = " ").validated() }
        assertFailsWith<UserError> { jane.copy(birthDate = "17/04/1988").validated() }
        assertFailsWith<UserError> { jane.copy(birthDate = "1988-02-30").validated() }
        assertFailsWith<UserError> { mark.copy(handle = "!!").validated() }
        assertEquals("Jane", jane.copy(firstName = " Jane ").validated().firstName)
    }

    @Test
    fun matchingDetailsRaiseNothing() {
        val items = listOf(
            identity("a", IdentityData(firstName = "Jane", lastName = "Smith", city = "hamilton", state = "ON", country = "CA")),
            VaultItem(id = "b", type = ItemType.CARD, name = "Visa", card = CardData(cardholderName = "J SMITH")),
            VaultItem(id = "c", name = "Shop", username = "janesmith42", fields = listOf(ItemField("Date of Birth", "April 17, 1988"))),
        )
        assertEquals(emptyList(), findings(items))
    }

    @Test
    fun mismatchesAreFlagged() {
        val items = listOf(
            identity("a", IdentityData(firstName = "Janet", lastName = "Smith", city = "Toronto", country = "United States")),
            VaultItem(id = "b", type = ItemType.CARD, name = "Visa", card = CardData(cardholderName = "Robert Brown")),
            VaultItem(id = "c", name = "Shop", fields = listOf(ItemField("DOB", "1990-01-01"))),
        )
        val f = findings(items)
        assertEquals(5, f.size, f.joinToString("\n") { it.message })
        assertTrue(f.all { it.severity == Severity.MEDIUM })
        assertTrue(findings(items, pseudonym = true).all { it.severity == Severity.HIGH })
    }

    @Test
    fun anotherPersonasDetailsLinkThem() {
        val items = listOf(
            identity("a", IdentityData(firstName = "Mark", lastName = "Walsh")),
            VaultItem(id = "b", name = "Forum", username = "RustyOtter77"),
            VaultItem(id = "c", name = "Shop", fields = listOf(ItemField("Birthday", "02/11/1979"))),
        )
        val f = findings(items)
        assertEquals(3, f.size, f.joinToString("\n") { it.message })
        assertTrue(f.all { it.severity == Severity.HIGH && "Mark" in it.message })
    }

    @Test
    fun handleStyleKeepsNamesOutAndDuplicatesAreFlagged() {
        val leak = findings(emptyList(), listOf(VaultItem(id = "m", name = "Forum", username = "walsh_gamer")))
        assertEquals(Severity.LOW, leak.single().severity)
        val twins = coverFindings(listOf(CoverCheck(pJane, jane, emptyList()), CoverCheck(pMark, jane.copy(city = "Leeds"), emptyList())))
        assertEquals(1, twins.size)
        assertTrue("same cover name" in twins.single().message)
    }
}
