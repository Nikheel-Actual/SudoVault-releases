package app.sudopersona.core

import kotlin.math.log2
import kotlin.math.roundToInt

/**
 * How strong a password is: [score] from 0 (very weak) to 4 (very strong), [bits] (roughly how
 * many guesses it takes, as a power of two), and what makes it weak ([warning], [suggestions]).
 */
data class Strength(val score: Int, val bits: Int, val warning: String = "", val suggestions: List<String> = emptyList()) {
    val label: String get() = LABELS[score]

    companion object {
        val LABELS = listOf("Very Weak", "Weak", "Fair", "Strong", "Very Strong")
    }
}

/**
 * Guesses how strong a password is ([Zxcvbn]). It spots common passwords, words, names, rows of
 * keys, repeats, counting runs, dates and swapped letters like "@" for "a", so "P@ssw0rd2024" is
 * weak no matter how many kinds of character it has. [userInputs] are words about who the password
 * is for (a persona's name, the site), which someone guessing would try first. It runs on the device only.
 */
fun strength(password: String, userInputs: List<String> = emptyList()): Strength {
    if (password.isEmpty()) return Strength(0, 0)
    val r = Zxcvbn.check(password, userInputs)
    return Strength(r.score, log2(r.guesses).roundToInt(), r.warning, r.suggestions)
}
