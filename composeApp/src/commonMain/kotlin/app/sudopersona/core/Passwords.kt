package app.sudopersona.core

import kotlin.math.floor
import kotlin.math.log2
import kotlin.random.Random

/**
 * Makes passwords. It uses the device's secure random numbers ([secureRandom]), picks each
 * character fairly, and starts over if a password is missing a kind of character you asked for.
 * That way every allowed password is just as likely.
 */
object Passwords {
    private const val LOWER = "abcdefghijklmnopqrstuvwxyz"
    private const val UPPER = "ABCDEFGHIJKLMNOPQRSTUVWXYZ"
    private const val DIGITS = "0123456789"
    private const val SYMBOLS = "!@#$%^&*-_=+?"

    fun generate(length: Int = 24, symbols: Boolean = true, random: Random = secureRandom()): String {
        require(length in 12..256) { "Password length must be between 12 and 256." }
        val sets = listOfNotNull(LOWER, UPPER, DIGITS, if (symbols) SYMBOLS else null)
        val alphabet = sets.joinToString("")
        while (true) {
            val pw = buildString(length) { repeat(length) { append(alphabet[random.nextInt(alphabet.length)]) } }
            if (sets.all { set -> pw.any { it in set } }) return pw
        }
    }

    fun entropyBits(length: Int = 24, symbols: Boolean = true): Int =
        floor(length * log2((62 + if (symbols) SYMBOLS.length else 0).toDouble())).toInt()
}

/** The device's own secure random number maker. */
expect fun secureRandom(): Random
