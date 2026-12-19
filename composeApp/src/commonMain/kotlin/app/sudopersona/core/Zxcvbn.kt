@file:OptIn(kotlin.time.ExperimentalTime::class)

package app.sudopersona.core

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/*
 * The password strength checker (based on zxcvbn 4.4.2, MIT licence). It spots what someone
 * guessing tries first: common passwords, dictionary words, first and last names, rows of keys,
 * repeats, counting runs, years and dates, swapped letters like "@" for "a", backwards words, and
 * your own words (like a persona's name). It works out each guess step by step and runs on this device only.
 */

/** One part of a password and how it would be guessed. */
data class ZxMatch(
    val pattern: String,
    val i: Int,
    val j: Int,
    val token: String,
    val matchedWord: String = "",
    val rank: Int = 0,
    val dictionaryName: String = "",
    val reversed: Boolean = false,
    val l33t: Boolean = false,
    val sub: Map<Char, Char> = emptyMap(),
    val graph: String = "",
    val turns: Int = 0,
    val shiftedCount: Int = 0,
    val baseToken: String = "",
    val baseGuesses: Double = 0.0,
    val repeatCount: Double = 0.0,
    val ascending: Boolean = false,
    val regexName: String = "",
    val separator: String = "",
    val year: Int = 0,
) {
    var guesses: Double? = null
    val guessesLog10: Double get() = log10(guesses ?: 1.0)
}

/** The result: [score] from 0 to 4, how many [guesses] it takes, and why ([warning], [suggestions]). */
data class ZxResult(val guesses: Double, val score: Int, val sequence: List<ZxMatch>, val warning: String, val suggestions: List<String>)

object Zxcvbn {
    /** Longer passwords are cut here. Checking gets very slow on long text, and nothing after this changes the score. */
    const val MAX_LENGTH = 100

    private val rankedDictionaries: Map<String, Map<String, Int>> by lazy {
        ZxcvbnData.lists.mapValues { (_, csv) -> rankedDict(csv().split(',')) }
    }

    private fun rankedDict(words: List<String>): Map<String, Int> {
        val out = HashMap<String, Int>(words.size * 2)
        words.forEachIndexed { k, w -> if (w.isNotEmpty() && w !in out) out[w] = k + 1 }
        return out
    }

    /** Keyboard maps: each key and its neighbours in each direction (empty where there's no key). */
    private val graphs: Map<String, Map<Char, List<String?>>> by lazy {
        ZxcvbnData.graphs.mapValues { (_, json) ->
            (AppJson.parseToJsonElement(json) as JsonObject).entries.associate { (k, v) ->
                k[0] to (v as JsonArray).map { (it as? JsonPrimitive)?.contentOrNull }
            }
        }
    }

    private val l33tTable: Map<Char, List<Char>> = mapOf(
        'a' to listOf('4', '@'), 'b' to listOf('8'), 'c' to listOf('(', '{', '[', '<'), 'e' to listOf('3'),
        'g' to listOf('6', '9'), 'i' to listOf('1', '!', '|'), 'l' to listOf('1', '|', '7'), 'o' to listOf('0'),
        's' to listOf('$', '5'), 't' to listOf('+', '7'), 'x' to listOf('%'), 'z' to listOf('2'),
    )

    /** Years that count as recent, up to the 2020s. */
    private val recentYear = Regex("19\\d\\d|200\\d|201\\d|202\\d")

    private val referenceYear: Int by lazy { kotlin.time.Clock.System.now().toString().take(4).toIntOrNull() ?: 2026 }

    fun check(password: String, userInputs: List<String> = emptyList()): ZxResult {
        val pw = password.take(MAX_LENGTH)
        val dicts = rankedDictionaries + ("user_inputs" to rankedDict(userInputs.map { it.lowercase() }.filter { it.isNotBlank() }))
        val matcher = Matcher(dicts)
        val r = Scoring(referenceYear).mostGuessableMatchSequence(pw, matcher.omnimatch(pw), matcher)
        val score = when {
            r.first < 1e3 + 5 -> 0
            r.first < 1e6 + 5 -> 1
            r.first < 1e8 + 5 -> 2
            r.first < 1e10 + 5 -> 3
            else -> 4
        }
        val (warning, suggestions) = Feedback.of(score, r.second)
        return ZxResult(r.first, score, r.second, warning, suggestions)
    }

    /* ------------------------------------------------------------------ matching */

    private class Matcher(val dicts: Map<String, Map<String, Int>>) {
        fun omnimatch(password: String): List<ZxMatch> =
            sorted(
                dictionaryMatch(password) + reverseDictionaryMatch(password) + l33tMatch(password) + spatialMatch(password) +
                    repeatMatch(password) + sequenceMatch(password) + regexMatch(password) + dateMatch(password),
            )

        fun sorted(m: List<ZxMatch>) = m.sortedWith(compareBy({ it.i }, { it.j }))

        fun dictionaryMatch(password: String, d: Map<String, Map<String, Int>> = dicts): List<ZxMatch> {
            val out = mutableListOf<ZxMatch>()
            val lower = password.lowercase()
            if (lower.length != password.length) return out // changing to small letters changed the length, so skip it
            for ((name, ranked) in d) {
                for (i in password.indices) for (j in i until password.length) {
                    val word = lower.substring(i, j + 1)
                    val rank = ranked[word] ?: continue
                    out += ZxMatch("dictionary", i, j, password.substring(i, j + 1), matchedWord = word, rank = rank, dictionaryName = name)
                }
            }
            return sorted(out)
        }

        fun reverseDictionaryMatch(password: String): List<ZxMatch> {
            val n = password.length
            return sorted(dictionaryMatch(password.reversed()).map { m ->
                m.copy(token = m.token.reversed(), reversed = true, i = n - 1 - m.j, j = n - 1 - m.i)
            })
        }

        fun l33tMatch(password: String): List<ZxMatch> {
            val out = mutableListOf<ZxMatch>()
            val chars = password.toSet()
            val subtable = l33tTable.mapValues { (_, subs) -> subs.filter { it in chars } }.filterValues { it.isNotEmpty() }
            for (sub in enumerateL33tSubs(subtable)) {
                if (sub.isEmpty()) break
                val subbed = password.map { sub[it] ?: it }.joinToString("")
                for (m in dictionaryMatch(subbed)) {
                    val token = password.substring(m.i, m.j + 1)
                    if (token.lowercase() == m.matchedWord) continue
                    val matchSub = sub.filterKeys { it in token }
                    out += m.copy(l33t = true, token = token, sub = matchSub)
                }
            }
            return sorted(out.filter { it.token.length > 1 })
        }

        /** Every way to read swapped characters (like '1' as i or l), each as a list of character -> letter. */
        fun enumerateL33tSubs(table: Map<Char, List<Char>>): List<Map<Char, Char>> {
            var subs: List<List<Pair<Char, Char>>> = listOf(emptyList())
            for ((letter, l33ts) in table) {
                val next = mutableListOf<List<Pair<Char, Char>>>()
                for (l33tChr in l33ts) for (sub in subs) {
                    val dup = sub.indexOfFirst { it.first == l33tChr }
                    if (dup == -1) {
                        next += sub + (l33tChr to letter)
                    } else {
                        next += sub
                        next += sub.filterIndexed { k, _ -> k != dup } + (l33tChr to letter)
                    }
                }
                // Drop repeats (the same pairs in a different order).
                val seen = mutableSetOf<String>()
                subs = next.filter { s -> seen.add(s.map { (k, v) -> "$v,$k" }.sorted().joinToString("-")) }
            }
            return subs.map { it.toMap() }
        }

        fun spatialMatch(password: String): List<ZxMatch> =
            sorted(graphs.flatMap { (name, graph) -> spatialHelper(password, graph, name) })

        private val shifted = Regex("[~!@#$%^&*()_+QWERTYUIOP{}|ASDFGHJKL:\"ZXCVBNM<>?]")

        fun spatialHelper(password: String, graph: Map<Char, List<String?>>, name: String): List<ZxMatch> {
            val out = mutableListOf<ZxMatch>()
            var i = 0
            while (i < password.length - 1) {
                var j = i + 1
                var lastDirection: Int? = null
                var turns = 0
                var shiftedCount = if ((name == "qwerty" || name == "dvorak") && shifted.matches(password[i].toString())) 1 else 0
                while (true) {
                    val prev = password[j - 1]
                    var found = false
                    if (j < password.length) {
                        val cur = password[j]
                        for ((dir, adj) in (graph[prev] ?: emptyList()).withIndex()) {
                            if (adj != null && cur in adj) {
                                found = true
                                if (adj.indexOf(cur) == 1) shiftedCount++
                                if (lastDirection != dir) {
                                    turns++
                                    lastDirection = dir
                                }
                                break
                            }
                        }
                    }
                    if (found) {
                        j++
                    } else {
                        if (j - i > 2) out += ZxMatch("spatial", i, j - 1, password.substring(i, j), graph = name, turns = turns, shiftedCount = shiftedCount)
                        i = j
                        break
                    }
                }
            }
            return out
        }

        fun repeatMatch(password: String): List<ZxMatch> {
            val out = mutableListOf<ZxMatch>()
            val greedy = Regex("(.+)\\1+")
            val lazy = Regex("(.+?)\\1+")
            val lazyAnchored = Regex("^(.+?)\\1+$")
            var last = 0
            while (last < password.length) {
                val g = greedy.find(password, last) ?: break
                val l = lazy.find(password, last) ?: break
                val (match, base) = if (g.value.length > l.value.length) g to lazyAnchored.find(g.value)!!.groupValues[1] else l to l.groupValues[1]
                val i = match.range.first
                val j = match.range.last
                val baseAnalysis = Scoring(referenceYearOf(this)).mostGuessableMatchSequence(base, omnimatch(base), this)
                out += ZxMatch("repeat", i, j, match.value, baseToken = base, baseGuesses = baseAnalysis.first, repeatCount = match.value.length.toDouble() / base.length)
                last = j + 1
            }
            return out
        }

        fun sequenceMatch(password: String): List<ZxMatch> {
            if (password.length == 1) return emptyList()
            val out = mutableListOf<ZxMatch>()
            fun update(i: Int, j: Int, delta: Int) {
                if (j - i > 1 || abs(delta) == 1) {
                    if (abs(delta) in 1..5) {
                        out += ZxMatch("sequence", i, j, password.substring(i, j + 1), ascending = delta > 0)
                    }
                }
            }
            var i = 0
            var lastDelta: Int? = null
            for (k in 1 until password.length) {
                val delta = password[k].code - password[k - 1].code
                if (lastDelta == null) lastDelta = delta
                if (delta == lastDelta) continue
                val j = k - 1
                update(i, j, lastDelta)
                i = j
                lastDelta = delta
            }
            update(i, password.length - 1, lastDelta ?: 0)
            return out
        }

        fun regexMatch(password: String): List<ZxMatch> =
            recentYear.findAll(password).map { ZxMatch("regex", it.range.first, it.range.last, it.value, regexName = "recent_year") }.toList()

        private val dateSplits = mapOf(
            4 to listOf(1 to 2, 2 to 3), 5 to listOf(1 to 3, 2 to 3), 6 to listOf(1 to 2, 2 to 4, 4 to 5),
            7 to listOf(1 to 3, 2 to 3, 4 to 5, 4 to 6), 8 to listOf(2 to 4, 4 to 6),
        )
        private val noSeparator = Regex("^\\d{4,8}$")
        private val withSeparator = Regex("^(\\d{1,4})([\\s/\\\\_.-])(\\d{1,2})\\2(\\d{1,4})$")

        fun dateMatch(password: String): List<ZxMatch> {
            val ref = referenceYearOf(this)
            val out = mutableListOf<ZxMatch>()
            for (i in 0..password.length - 4) for (j in i + 3..i + 7) {
                if (j >= password.length) break
                val token = password.substring(i, j + 1)
                if (!noSeparator.matches(token)) continue
                val candidates = dateSplits.getValue(token.length).mapNotNull { (k, l) ->
                    mapIntsToDmy(listOf(token.substring(0, k).toInt(), token.substring(k, l).toInt(), token.substring(l).toInt()))
                }
                if (candidates.isEmpty()) continue
                val best = candidates.minByOrNull { abs(it - ref) }!! // if two are equal, keep the first
                out += ZxMatch("date", i, j, token, year = best)
            }
            for (i in 0..password.length - 6) for (j in i + 5..i + 9) {
                if (j >= password.length) break
                val token = password.substring(i, j + 1)
                val m = withSeparator.find(token) ?: continue
                val year = mapIntsToDmy(listOf(m.groupValues[1].toInt(), m.groupValues[3].toInt(), m.groupValues[4].toInt())) ?: continue
                out += ZxMatch("date", i, j, token, separator = m.groupValues[2], year = year)
            }
            return sorted(out.filter { m -> out.none { o -> o !== m && o.i <= m.i && o.j >= m.j } })
        }

        /** The year, if [ints] can be read as a day, month and year. Nothing if no reading makes sense. */
        fun mapIntsToDmy(ints: List<Int>): Int? {
            if (ints[1] > 31 || ints[1] <= 0) return null
            var over12 = 0
            var over31 = 0
            var under1 = 0
            for (n in ints) {
                if (n in 100 until 1000 || n > 2050) return null
                if (n > 31) over31++
                if (n > 12) over12++
                if (n <= 0) under1++
            }
            if (over31 >= 2 || over12 == 3 || under1 >= 2) return null
            val splits = listOf(ints[2] to listOf(ints[0], ints[1]), ints[0] to listOf(ints[1], ints[2]))
            for ((y, rest) in splits) {
                if (y in 1000..2050) return if (dm(rest)) y else null
            }
            for ((y, rest) in splits) {
                if (dm(rest)) return if (y > 99) y else if (y > 50) y + 1900 else y + 2000
            }
            return null
        }

        private fun dm(ints: List<Int>) = listOf(ints, ints.reversed()).any { (d, m) -> d in 1..31 && m in 1..12 }

        private fun referenceYearOf(@Suppress("UNUSED_PARAMETER") m: Matcher) = referenceYear
    }

    /* ------------------------------------------------------------------ scoring */

    private class Scoring(val referenceYear: Int) {
        private val keyboardDegree = averageDegree(graphs.getValue("qwerty"))
        private val keypadDegree = averageDegree(graphs.getValue("keypad"))
        private val keyboardStarts = graphs.getValue("qwerty").size.toDouble()
        private val keypadStarts = graphs.getValue("keypad").size.toDouble()

        private fun averageDegree(g: Map<Char, List<String?>>) = g.values.sumOf { n -> n.count { it != null } }.toDouble() / g.size

        /** Finds the easiest way to guess the password as a chain of parts, and how many guesses it takes. */
        fun mostGuessableMatchSequence(password: String, matches: List<ZxMatch>, matcher: Matcher, excludeAdditive: Boolean = false): Pair<Double, List<ZxMatch>> {
            val n = password.length
            if (n == 0) return 1.0 to emptyList()
            val byJ = List(n) { mutableListOf<ZxMatch>() }
            for (m in matches) byJ[m.j] += m
            byJ.forEach { l -> l.sortBy { it.i } }
            val optM = List(n) { sortedMapOf<Int, ZxMatch>() }
            val optPi = List(n) { sortedMapOf<Int, Double>() }
            val optG = List(n) { sortedMapOf<Int, Double>() }

            fun update(m: ZxMatch, l: Int) {
                val k = m.j
                var pi = estimateGuesses(m, password)
                if (l > 1) pi *= optPi[m.i - 1].getValue(l - 1)
                var g = factorial(l) * pi
                if (!excludeAdditive) g += 10000.0.pow(l - 1)
                for ((cl, cg) in optG[k]) {
                    if (cl > l) continue
                    if (cg <= g) return
                }
                optG[k][l] = g
                optM[k][l] = m
                optPi[k][l] = pi
            }

            fun bruteforce(i: Int, j: Int) = ZxMatch("bruteforce", i, j, password.substring(i, j + 1))

            for (k in 0 until n) {
                for (m in byJ[k]) {
                    if (m.i > 0) for (l in optM[m.i - 1].keys.toList()) update(m, l + 1) else update(m, 1)
                }
                update(bruteforce(0, k), 1)
                for (i in 1..k) {
                    val m = bruteforce(i, k)
                    for ((l, last) in optM[i - 1].entries.toList()) {
                        if (last.pattern == "bruteforce") continue
                        update(m, l + 1)
                    }
                }
            }
            // Walk back from the end along the easiest chain.
            val seq = ArrayDeque<ZxMatch>()
            var k = n - 1
            var l = optG[k].minByOrNull { it.value }!!.key
            while (k >= 0) {
                val m = optM[k].getValue(l)
                seq.addFirst(m)
                k = m.i - 1
                l--
            }
            return optG[n - 1].getValue(seq.size) to seq.toList()
        }

        fun estimateGuesses(m: ZxMatch, password: String): Double {
            m.guesses?.let { return it }
            val min = if (m.token.length < password.length) (if (m.token.length == 1) 10.0 else 50.0) else 1.0
            val g = when (m.pattern) {
                "bruteforce" -> max(10.0.pow(m.token.length).let { if (it.isInfinite()) Double.MAX_VALUE else it }, if (m.token.length == 1) 11.0 else 51.0)
                "dictionary" -> m.rank * uppercaseVariations(m.token) * l33tVariations(m) * (if (m.reversed) 2 else 1)
                "spatial" -> spatialGuesses(m)
                "repeat" -> m.baseGuesses * m.repeatCount
                "sequence" -> sequenceGuesses(m)
                "regex" -> max(abs((m.token.toIntOrNull() ?: referenceYear) - referenceYear), 20).toDouble()
                "date" -> max(abs(m.year - referenceYear), 20) * 365.0 * (if (m.separator.isNotEmpty()) 4 else 1)
                else -> 1.0
            }
            return max(g, min).also { m.guesses = it }
        }

        private fun sequenceGuesses(m: ZxMatch): Double {
            val first = m.token[0]
            var base = when {
                first in "aAzZ019" -> 4.0
                first.isDigit() -> 10.0
                else -> 26.0
            }
            if (!m.ascending) base *= 2
            return base * m.token.length
        }

        private fun spatialGuesses(m: ZxMatch): Double {
            val keyboard = m.graph == "qwerty" || m.graph == "dvorak"
            val s = if (keyboard) keyboardStarts else keypadStarts
            val d = if (keyboard) keyboardDegree else keypadDegree
            var guesses = 0.0
            val len = m.token.length
            for (i in 2..len) {
                for (j in 1..min(m.turns, i - 1)) guesses += nCk(i - 1, j - 1) * s * d.pow(j)
            }
            if (m.shiftedCount > 0) {
                val shiftedN = m.shiftedCount
                val unshifted = len - shiftedN
                guesses *= if (unshifted == 0) 2.0 else (1..min(shiftedN, unshifted)).sumOf { nCk(shiftedN + unshifted, it) }
            }
            return guesses
        }

        private fun uppercaseVariations(word: String): Double {
            if (word.none { it in 'A'..'Z' } || word.lowercase() == word) return 1.0
            if (Regex("^[A-Z][^A-Z]+$").matches(word) || Regex("^[^A-Z]+[A-Z]$").matches(word) || word.none { it in 'a'..'z' }) return 2.0
            val upper = word.count { it in 'A'..'Z' }
            val lower = word.count { it in 'a'..'z' }
            return (1..min(upper, lower)).sumOf { nCk(upper + lower, it) }
        }

        private fun l33tVariations(m: ZxMatch): Double {
            if (!m.l33t) return 1.0
            var variations = 1.0
            val chrs = m.token.lowercase()
            for ((subbed, unsubbed) in m.sub) {
                val s = chrs.count { it == subbed }
                val u = chrs.count { it == unsubbed }
                variations *= if (s == 0 || u == 0) 2.0 else (1..min(u, s)).sumOf { nCk(u + s, it) }
            }
            return variations
        }

        private fun nCk(n: Int, k: Int): Double {
            if (k > n) return 0.0
            if (k == 0) return 1.0
            var r = 1.0
            var nn = n.toDouble()
            for (d in 1..k) {
                r *= nn
                r /= d
                nn -= 1
            }
            return r
        }

        private fun factorial(n: Int): Double = (2..n).fold(1.0) { acc, k -> acc * k }
    }

    /* ------------------------------------------------------------------ feedback */

    private object Feedback {
        fun of(score: Int, sequence: List<ZxMatch>): Pair<String, List<String>> {
            if (sequence.isEmpty()) return "" to listOf("Use a few words, avoid common phrases.", "No need for symbols, digits, or uppercase letters.")
            if (score > 2) return "" to emptyList()
            val longest = sequence.maxByOrNull { it.token.length }!!
            val (warning, suggestions) = matchFeedback(longest, sequence.size == 1) ?: ("" to emptyList())
            return warning to (listOf("Add another word or two. Uncommon words are better.") + suggestions)
        }

        private fun matchFeedback(m: ZxMatch, sole: Boolean): Pair<String, List<String>>? = when (m.pattern) {
            "dictionary" -> dictionaryFeedback(m, sole)
            "spatial" -> (if (m.turns == 1) "Straight rows of keys are easy to guess." else "Short keyboard patterns are easy to guess.") to listOf("Use a longer keyboard pattern with more turns.")
            "repeat" -> (if (m.baseToken.length == 1) "Repeats like \"aaa\" are easy to guess." else "Repeats like \"abcabcabc\" are only slightly harder to guess than \"abc\".") to listOf("Avoid repeated words and characters.")
            "sequence" -> "Sequences like abc or 6543 are easy to guess." to listOf("Avoid sequences.")
            "regex" -> "Recent years are easy to guess." to listOf("Avoid recent years.", "Avoid years that are associated with you.")
            "date" -> "Dates are often easy to guess." to listOf("Avoid dates and years that are associated with you.")
            else -> null
        }

        private fun dictionaryFeedback(m: ZxMatch, sole: Boolean): Pair<String, List<String>> {
            val warning = when (m.dictionaryName) {
                "passwords" -> when {
                    sole && !m.l33t && !m.reversed -> when {
                        m.rank <= 10 -> "This is a top-10 common password."
                        m.rank <= 100 -> "This is a top-100 common password."
                        else -> "This is a very common password."
                    }
                    m.guessesLog10 <= 4 -> "This is similar to a commonly used password."
                    else -> ""
                }
                "english_wikipedia" -> if (sole) "A word by itself is easy to guess." else ""
                "surnames", "male_names", "female_names" -> if (sole) "Names and surnames by themselves are easy to guess." else "Common names and surnames are easy to guess."
                "user_inputs" -> "It contains the persona's own name or details, which anyone who knows the persona would try."
                else -> ""
            }
            val tips = mutableListOf<String>()
            val w = m.token
            if (Regex("^[A-Z][^A-Z]+$").matches(w)) tips += "Capitalization doesn't help very much."
            else if (w.none { it in 'a'..'z' } && w.lowercase() != w) tips += "All-uppercase is almost as easy to guess as all-lowercase."
            if (m.reversed && w.length >= 4) tips += "Reversed words aren't much harder to guess."
            if (m.l33t) tips += "Predictable substitutions like '@' instead of 'a' don't help very much."
            return warning to tips
        }
    }
}
