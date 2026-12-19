package app.sudopersona

import app.sudopersona.core.AppJson
import app.sudopersona.persona.Bios
import app.sudopersona.persona.Profile
import app.sudopersona.persona.VaultNotes
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class BiosTest {
    @Test
    fun biosRoundTripAndLookUpByProfile() {
        val gaming = Profile("pr1", "Gaming")
        val bios = Bios(persona = "John Smith, 34, Toronto.", profiles = mapOf("pr1" to "Plays Halo on weekends."))
        val back = AppJson.decodeFromString(Bios.serializer(), AppJson.encodeToString(Bios.serializer(), bios))
        assertEquals(bios, back)
        assertEquals("Plays Halo on weekends.", back.of(gaming))
        assertEquals("", back.of(Profile("other", "Other")))
        // An old or empty note reads as empty bios.
        assertEquals(Bios(), AppJson.decodeFromString(Bios.serializer(), "{}"))
    }

    @Test
    fun aPersonaWithSeveralFullBiosFitsInOneNote() {
        val full = "x".repeat(VaultNotes.MAX_BIO)
        val bios = Bios(full, (1..3).associate { "profile-id-$it" to full })
        assertTrue(AppJson.encodeToString(Bios.serializer(), bios).length <= VaultNotes.MAX_PLAINTEXT)
        assertEquals("SudoPersona/Bio/p1", VaultNotes.bio("p1"))
    }
}
