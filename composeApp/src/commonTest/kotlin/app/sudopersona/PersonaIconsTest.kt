package app.sudopersona

import androidx.compose.ui.graphics.Color
import app.sudopersona.persona.BuiltInTypes
import app.sudopersona.persona.Persona
import app.sudopersona.ui.PersonaIcon
import app.sudopersona.ui.vector
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class PersonaIconsTest {
    @Test
    fun everyIconBuilds() {
        // Reads every icon's drawing. A typo in one breaks this test, not the screen.
        PersonaIcon.entries.forEach { assertNotNull(it.vector(Color.Black), it.id) }
    }

    @Test
    fun storedIconsResolve() {
        assertEquals(PersonaIcon.CART, PersonaIcon.of("svg:cart"))
        assertEquals(PersonaIcon.PLANE, PersonaIcon.of("✈️")) // older emoji personas get the SVG
        assertEquals(PersonaIcon.MASK, PersonaIcon.of("🎭")) // the old default icon
        assertNull(PersonaIcon.of(Persona("x", "x").icon)) // new personas show their initials
        assertNull(PersonaIcon.of("svg:nope"))
        assertNull(PersonaIcon.of("🦊"))
        assertNull(PersonaIcon.of(""))
    }

    @Test
    fun builtInsAreAlphabeticalAndUseRealIcons() {
        val names = BuiltInTypes.all.map { it.name }
        assertEquals(listOf("Burner", "Financial", "Gaming", "Medical", "Relationship", "Shopping", "Travel", "Work"), names)
        BuiltInTypes.all.forEach { assertNotNull(PersonaIcon.of(it.icon), it.name) }
    }

    @Test
    fun addedBuiltInsAreNotOfferedAgain() {
        val have = listOf("shopping", "Travel")
        assertEquals(
            listOf("Burner", "Financial", "Gaming", "Medical", "Relationship", "Work"),
            BuiltInTypes.available(have).map { it.name },
        )
    }
}
