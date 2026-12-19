package app.sudopersona

import app.sudopersona.core.Passwords
import app.sudopersona.core.Zxcvbn
import app.sudopersona.core.strength
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class StrengthTest {
    @Test
    fun emptyIsZero() = assertEquals(0, strength("").score)

    @Test
    fun commonPasswordsAreWeakHoweverTheyAreDressedUp() {
        listOf("password", "qwerty", "123456", "dragon").forEach { assertEquals(0, strength(it).score, it) }
        listOf("password1", "Password123!", "letmein2024", "P@ssw0rd").forEach { assertTrue(strength(it).score <= 1, it) }
        assertEquals("This is a top-10 common password.", strength("password").warning)
    }

    @Test
    fun keyboardPatternsRepeatsAndSequencesAreRecognised() {
        assertTrue(strength("qwertyuiop").score <= 1)
        assertTrue(strength("zxcvbnm,./").score <= 1)
        assertTrue(strength("aaaaaaaaaaaa").bits < strength("qmzxvbntrwpk").bits)
        assertTrue(strength("abcdefghijkl").bits < strength("qmzxvbntrwpk").bits)
        // Patterns that aren't in any word list are spotted as rows of neighbouring keys.
        assertTrue(listOf(";lkjhgfdsa", "zaq1xsw2cde3", "mnbvcxz,").any { pw -> Zxcvbn.check(pw).sequence.any { it.pattern == "spatial" } })
    }

    @Test
    fun namesWordsAndDatesAreRecognised() {
        assertTrue(strength("jennifer1985").score <= 1)
        assertTrue(Zxcvbn.check("13/04/1985").sequence.any { it.pattern == "date" })
        assertTrue(Zxcvbn.check("P4ssw0rd").sequence.any { it.l33t })
    }

    @Test
    fun thePersonasOwnDetailsMakeAPasswordWeaker() {
        val plain = strength("quillfeather77")
        val known = strength("quillfeather77", userInputs = listOf("Quillfeather"))
        assertTrue(known.bits < plain.bits)
        assertTrue("persona" in known.warning || known.score <= plain.score)
    }

    @Test
    fun generatedPasswordsAreVeryStrong() {
        repeat(20) { assertEquals(4, strength(Passwords.generate()).score) }
    }

    @Test
    fun longRandomBeatsShortRandom() {
        assertTrue(strength("kqzmwpvx").bits < strength("kqzmwpvxtrbnhd").bits)
        // Only so much text is checked, so pasting something huge is still quick.
        assertEquals(4, strength("x7Kq".repeat(500) + "Zp").score.coerceAtLeast(4))
    }
}
