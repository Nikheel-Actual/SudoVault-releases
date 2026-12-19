package app.sudopersona.persona

import app.sudopersona.bitwarden.ItemType
import app.sudopersona.bitwarden.VaultItem
import app.sudopersona.core.UserError
import app.sudopersona.core.secureRandom
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.random.Random

/**
 * How a persona's usernames look. [HANDLE] keeps the name out of usernames completely (best for
 * made-up names). The others look like a real person's.
 */
@Serializable
enum class UsernameStyle(val label: String) {
    @SerialName("first_last") FIRST_LAST("First + Last (janesmith)"),
    @SerialName("first_dot_last") FIRST_DOT_LAST("First.Last (jane.smith)"),
    @SerialName("initial_last") INITIAL_LAST("Initial + Last (jsmith42)"),
    @SerialName("first_year") FIRST_YEAR("First + Birth Year (jane91)"),
    @SerialName("handle") HANDLE("Handle, No Name (quietfox42)"),
}

/**
 * The made-up details a persona uses everywhere: name, birthday, home city and username style.
 * They're kept in the persona's locked bio note ([Bios.cover]), so they sync with the vault.
 * The audit warns about items whose details don't match ([coverFindings]).
 */
@Serializable
data class CoverIdentity(
    val firstName: String,
    val lastName: String = "",
    /** Written like 1990-04-17, or empty. */
    val birthDate: String = "",
    val city: String = "",
    /** The state, province or county. */
    val region: String = "",
    val country: String = "",
    val usernameStyle: UsernameStyle = UsernameStyle.FIRST_LAST,
    /** The main word for [UsernameStyle.HANDLE], like "quietfox". */
    val handle: String = "",
) {
    val fullName: String get() = listOf(firstName, lastName).filter { it.isNotBlank() }.joinToString(" ")

    val place: String get() = listOf(city, region, country).filter { it.isNotBlank() }.joinToString(", ")

    /** A new username in this persona's style. The numbers change, so each site can get its own. */
    fun suggestUsername(random: Random = secureRandom()): String {
        val first = slug(firstName)
        val last = slug(lastName)
        val num = { random.nextInt(10, 100).toString() }
        val year = birthDate.take(4).takeIf { it.length == 4 && it.all(Char::isDigit) }?.takeLast(2)
        return when (usernameStyle) {
            UsernameStyle.FIRST_LAST -> first + last + (if (random.nextBoolean()) num() else "")
            UsernameStyle.FIRST_DOT_LAST -> listOf(first, last).filter { it.isNotEmpty() }.joinToString(".") + (if (random.nextBoolean()) num() else "")
            UsernameStyle.INITIAL_LAST -> first.take(1) + last.ifEmpty { first } + num()
            UsernameStyle.FIRST_YEAR -> first + (year ?: num())
            UsernameStyle.HANDLE -> slug(handle).ifEmpty { CoverGenerator.handle(random) } + num()
        }
    }

    /** How many whole years old on [today] (like 2026-12-18). Nothing if there's no good birthday. */
    fun ageOn(today: String): Int? {
        val b = CoverDates.parseIso(birthDate) ?: return null
        val t = CoverDates.parseIso(today.take(10)) ?: return null
        return t.first - b.first - (if (t.second * 100 + t.third < b.second * 100 + b.third) 1 else 0)
    }

    /** A tidied copy. If something can't be saved, it stops with a [UserError]. */
    fun validated(): CoverIdentity {
        val c = copy(
            firstName = firstName.trim(), lastName = lastName.trim(), birthDate = birthDate.trim(),
            city = city.trim(), region = region.trim(), country = country.trim(), handle = handle.trim(),
        )
        if (c.firstName.isEmpty()) throw UserError("Give the persona a first name.")
        listOf(c.firstName, c.lastName, c.city, c.region, c.country, c.handle).forEach {
            if (it.length > 60) throw UserError("Each detail can be up to 60 characters.")
        }
        if (c.birthDate.isNotEmpty() && CoverDates.parseIso(c.birthDate) == null) {
            throw UserError("Write the date of birth as YYYY-MM-DD, e.g. 1988-04-17.")
        }
        if (c.usernameStyle == UsernameStyle.HANDLE && slug(c.handle).isEmpty()) {
            throw UserError("Give the handle style a word to build usernames from, e.g. quietfox.")
        }
        return c
    }
}

/** Only small letters and numbers: "O'Brien-Smith" → "obriensmith". */
internal fun slug(s: String): String = s.lowercase().filter { it.isLetterOrDigit() }

/** Dates as year, month and day. Only what cover identities need. */
internal object CoverDates {
    private val months = listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec")

    fun daysIn(year: Int, month: Int): Int = when (month) {
        2 -> if ((year % 4 == 0 && year % 100 != 0) || year % 400 == 0) 29 else 28
        4, 6, 9, 11 -> 30
        else -> 31
    }

    private fun valid(y: Int, m: Int, d: Int) = y in 1900..2100 && m in 1..12 && d in 1..daysIn(y, m)

    fun iso(y: Int, m: Int, d: Int) = "$y-${m.toString().padStart(2, '0')}-${d.toString().padStart(2, '0')}"

    fun parseIso(s: String): Triple<Int, Int, Int>? {
        val m = Regex("""^(\d{4})-(\d{1,2})-(\d{1,2})$""").find(s.trim()) ?: return null
        val (y, mo, d) = m.destructured
        return Triple(y.toInt(), mo.toInt(), d.toInt()).takeIf { valid(it.first, it.second, it.third) }
    }

    /**
     * Every date [text] could mean, written like 1988-04-17. It reads "1988-04-17", "17/04/1988" and
     * "04/17/1988" (both day-first and month-first when it could be either), "April 17, 1988" and
     * "17 Apr 1988". Empty when it isn't a whole date.
     */
    fun readings(text: String): Set<String> {
        val t = text.trim().lowercase()
        val nums = Regex("""\d+""").findAll(t).map { it.value }.toList()
        val month = months.indexOfFirst { Regex("""\b$it""").containsMatchIn(t) }.takeIf { it >= 0 }?.plus(1)
        val out = mutableSetOf<String>()
        fun add(y: Int, m: Int, d: Int) { if (valid(y, m, d)) out += iso(y, m, d) }
        if (month != null && nums.size == 2) {
            val (a, b) = nums.map { it.toInt() }
            if (nums[1].length == 4) add(b, month, a) else if (nums[0].length == 4) add(a, month, b)
        } else if (nums.size == 3) {
            val (a, b, c) = nums.map { it.toInt() }
            if (nums[0].length == 4) add(a, b, c) else if (nums[2].length == 4) { add(c, a, b); add(c, b, a) }
        }
        return out
    }
}

/** Makes random cover identities that seem real. */
object CoverGenerator {
    private val firstNames = listOf(
        "Alex", "Amanda", "Andrew", "Angela", "Ben", "Brian", "Caitlin", "Chris", "Daniel", "Dana", "David", "Emily",
        "Eric", "Erin", "Grace", "Hannah", "Jacob", "Jamie", "Jason", "Jenna", "Jessica", "Jordan", "Julia", "Justin",
        "Kara", "Kevin", "Kyle", "Laura", "Lauren", "Liam", "Lisa", "Logan", "Maria", "Mark", "Megan", "Michael",
        "Nathan", "Nicole", "Noah", "Olivia", "Owen", "Rachel", "Ryan", "Samantha", "Sarah", "Scott", "Sean", "Sophie",
        "Steven", "Taylor", "Tyler", "Victoria", "Zoe", "Adam", "Claire", "Derek", "Kate", "Matt", "Paige", "Ross",
    )
    private val lastNames = listOf(
        "Anderson", "Baker", "Bennett", "Brooks", "Campbell", "Carter", "Clark", "Collins", "Cooper", "Davis", "Ellis",
        "Evans", "Fisher", "Foster", "Graham", "Grant", "Hall", "Harper", "Hayes", "Hughes", "Hunt", "Jensen", "Kelly",
        "Lawson", "Lewis", "Marshall", "Mason", "Mitchell", "Morgan", "Murphy", "Nelson", "Parker", "Porter", "Reed",
        "Reid", "Riley", "Russell", "Shaw", "Simmons", "Spencer", "Stewart", "Sullivan", "Taylor", "Turner", "Walsh",
        "Ward", "Watson", "Webb", "Wells", "Wilson", "Wright", "Young", "Bryant", "Fleming", "Gordon", "Holt", "Lane",
    )

    /** Middle-sized cities, so a persona doesn't stand out the way a tiny town would. */
    data class Place(val city: String, val region: String, val country: String)

    val countries = listOf("Canada", "United States", "United Kingdom", "Australia")

    private val places = listOf(
        Place("Hamilton", "Ontario", "Canada"), Place("London", "Ontario", "Canada"), Place("Kitchener", "Ontario", "Canada"),
        Place("Ottawa", "Ontario", "Canada"), Place("Halifax", "Nova Scotia", "Canada"), Place("Victoria", "British Columbia", "Canada"),
        Place("Kelowna", "British Columbia", "Canada"), Place("Calgary", "Alberta", "Canada"), Place("Edmonton", "Alberta", "Canada"),
        Place("Winnipeg", "Manitoba", "Canada"), Place("Saskatoon", "Saskatchewan", "Canada"), Place("Moncton", "New Brunswick", "Canada"),
        Place("Columbus", "Ohio", "United States"), Place("Raleigh", "North Carolina", "United States"), Place("Tucson", "Arizona", "United States"),
        Place("Omaha", "Nebraska", "United States"), Place("Boise", "Idaho", "United States"), Place("Richmond", "Virginia", "United States"),
        Place("Madison", "Wisconsin", "United States"), Place("Spokane", "Washington", "United States"), Place("Knoxville", "Tennessee", "United States"),
        Place("Albuquerque", "New Mexico", "United States"), Place("Des Moines", "Iowa", "United States"), Place("Sacramento", "California", "United States"),
        Place("Leeds", "West Yorkshire", "United Kingdom"), Place("Bristol", "Bristol", "United Kingdom"), Place("Nottingham", "Nottinghamshire", "United Kingdom"),
        Place("Leicester", "Leicestershire", "United Kingdom"), Place("Cardiff", "Wales", "United Kingdom"), Place("Brighton", "East Sussex", "United Kingdom"),
        Place("Reading", "Berkshire", "United Kingdom"), Place("York", "North Yorkshire", "United Kingdom"),
        Place("Newcastle", "New South Wales", "Australia"), Place("Geelong", "Victoria", "Australia"), Place("Adelaide", "South Australia", "Australia"),
        Place("Perth", "Western Australia", "Australia"), Place("Hobart", "Tasmania", "Australia"), Place("Canberra", "Australian Capital Territory", "Australia"),
    )
    private val adjectives = listOf(
        "quiet", "amber", "lucky", "silver", "rapid", "lunar", "misty", "cosmic", "rusty", "sunny", "frosty", "velvet",
        "hidden", "crimson", "golden", "polar", "wild", "brave", "cobalt", "dusty",
    )
    private val nouns = listOf(
        "fox", "otter", "falcon", "maple", "harbor", "comet", "pixel", "cedar", "raven", "badger", "lynx", "willow",
        "tiger", "ember", "pine", "wave", "orbit", "heron", "moose", "panda",
    )

    fun handle(random: Random = secureRandom()): String = adjectives.random(random) + nouns.random(random)

    /**
     * Makes a new cover identity. A person-type persona named like "Jane Smith" keeps that name;
     * otherwise one is picked. It avoids the last names, cities and handles in [taken] (other
     * personas' ones), since sharing them would tie personas together a little. [country] keeps the
     * city in one country. [today] is written like 2026-12-18. The persona ends up 24 to 58 years old.
     */
    fun generate(
        persona: Persona?,
        today: String,
        taken: List<CoverIdentity> = emptyList(),
        country: String? = null,
        style: UsernameStyle? = null,
        random: Random = secureRandom(),
    ): CoverIdentity {
        val named = persona?.takeIf { it.kind == Kind.PERSON }?.name?.trim()?.split(Regex("\\s+"))
            ?.filter { w -> w.any { it.isLetter() } && w.all { it.isLetter() || it == '-' || it == '\'' } }
            ?.takeIf { it.size >= 2 }
        val year = today.take(4).toIntOrNull() ?: 2026
        val pool = places.filter { country == null || it.country == country }.ifEmpty { places }
        var best: CoverIdentity? = null
        repeat(25) {
            val place = pool.random(random)
            val y = year - random.nextInt(24, 59)
            val m = random.nextInt(1, 13)
            val c = CoverIdentity(
                firstName = named?.first() ?: firstNames.random(random),
                lastName = named?.last() ?: lastNames.random(random),
                birthDate = CoverDates.iso(y, m, random.nextInt(1, CoverDates.daysIn(y, m) + 1)),
                city = place.city,
                region = place.region,
                country = place.country,
                usernameStyle = style ?: UsernameStyle.entries.random(random),
                handle = handle(random),
            )
            val clash = taken.any { t ->
                slug(t.lastName) == slug(c.lastName) || slug(t.city) == slug(c.city) || slug(t.handle) == slug(c.handle)
            }
            if (!clash) return c
            if (best == null) best = c
        }
        return best!!
    }
}

/** One persona's cover identity and its items, to check with [coverFindings]. */
data class CoverCheck(val persona: Persona, val cover: CoverIdentity?, val items: List<VaultItem>)

private val stopWords = setOf("of", "the", "and")

/** Says yes if two place names mean the same place: they're equal, or one is the short form of the other ("ON"/"Ontario", "UK"/"United Kingdom"). */
internal fun samePlace(a: String, b: String): Boolean {
    val x = slug(a)
    val y = slug(b)
    if (x.isEmpty() || y.isEmpty() || x == y) return true
    val (short, long) = if (x.length <= y.length) x to b else y to a
    if (short.length > 3) return false
    val words = long.lowercase().split(Regex("[^\\p{L}]+")).filter { it.isNotEmpty() && it !in stopWords }
    val initials = words.joinToString("") { it.take(1) }
    return initials.startsWith(short) || slug(long).startsWith(short)
}

/** Says yes if [name] (like a card's "J SMITH") fits [c]: the same last name, and the first name or its first letter. */
internal fun nameFits(name: String, c: CoverIdentity): Boolean {
    val words = name.lowercase().split(Regex("[^\\p{L}'-]+")).map(::slug).filter { it.isNotEmpty() }
    if (words.isEmpty()) return true
    val first = slug(c.firstName)
    val last = slug(c.lastName)
    val firstOk = words.first() == first || (words.first().length == 1 && first.startsWith(words.first()))
    val lastOk = last.isEmpty() || words.last() == last || (words.size == 1 && words.first() == first)
    return firstOk && lastOk
}

/** Says yes if [name] is clearly [c]'s name (first and last both match). Used to spot another persona's name. */
private fun nameIs(name: String, c: CoverIdentity): Boolean {
    if (c.lastName.isBlank()) return false
    val words = name.lowercase().split(Regex("[^\\p{L}'-]+")).map(::slug).filter { it.isNotEmpty() }
    return words.size >= 2 && words.first() == slug(c.firstName) && words.last() == slug(c.lastName)
}

/** Extra fields that hold a birthday (identity items have no box for one). */
internal fun isBirthField(name: String): Boolean {
    val n = slug(name)
    return n == "dob" || n.contains("birth") || n == "born"
}

/** Bits of text in a username that point to [c]: its full name (either way round) and its handle. */
private fun nameMarks(c: CoverIdentity): List<String> = listOfNotNull(
    (slug(c.firstName) + slug(c.lastName)).takeIf { c.lastName.isNotBlank() && it.length >= 6 },
    (slug(c.lastName) + slug(c.firstName)).takeIf { c.lastName.isNotBlank() && it.length >= 6 },
    slug(c.handle).takeIf { it.length >= 5 },
).distinct()

/**
 * Audit warnings for cover identities:
 * - an identity's name, city, region or country, a name on a card, or a birthday field that isn't
 *   the persona's (MEDIUM; HIGH in a Pseudonym vault, where the odd one out is often your real one);
 * - any of those, or a username, that belongs to another persona (HIGH: it ties the two together);
 * - a handle-style persona whose username has its name in it (LOW);
 * - two personas with the same name or handle (MEDIUM).
 */
fun coverFindings(checks: List<CoverCheck>, pseudonym: Boolean = false): List<Finding> {
    val out = mutableListOf<Finding>()
    val covered = checks.filter { it.cover != null }
    val mismatch = if (pseudonym) Severity.HIGH else Severity.MEDIUM
    for (check in checks) {
        val p = check.persona
        val c = check.cover
        val others = covered.filter { it.persona.id != p.id }
        fun otherOwning(test: (CoverIdentity) -> Boolean) = others.firstOrNull { test(it.cover!!) }?.persona
        for (item in check.items.filter { !it.deleted }) {
            val where = "${p.name} / ${item.name}"
            val names = buildList {
                item.identity?.let { i -> listOf(i.firstName, i.lastName).filter { !it.isNullOrBlank() }.joinToString(" ").takeIf { it.isNotBlank() }?.let { add("name" to it) } }
                item.card?.cardholderName?.takeIf { it.isNotBlank() }?.let { add("cardholder name" to it) }
            }
            for ((what, name) in names) {
                val owner = otherOwning { nameIs(name, it) }
                if (owner != null) {
                    out += Finding(Severity.HIGH, "$where: the $what ($name) is ${owner.name}'s cover name, which links the two personas.", p.id, item.id)
                } else if (c != null && !nameFits(name, c)) {
                    out += Finding(mismatch, "$where: the $what ($name) isn't ${p.name}'s cover name (${c.fullName}).", p.id, item.id)
                }
            }
            item.identity?.let { i ->
                listOf(
                    Triple("city", i.city, c?.city),
                    Triple("state or province", i.state, c?.region),
                    Triple("country", i.country, c?.country),
                ).forEach { (what, have, want) ->
                    if (have.isNullOrBlank() || want.isNullOrBlank() || samePlace(have, want)) return@forEach
                    out += Finding(mismatch, "$where: the $what ($have) isn't ${p.name}'s ($want).", p.id, item.id)
                }
            }
            for (f in item.fields.filter { isBirthField(it.name) && !it.value.isNullOrBlank() }) {
                val readings = CoverDates.readings(f.value!!)
                if (readings.isEmpty()) continue
                val owner = otherOwning { it.birthDate.isNotBlank() && it.birthDate in readings }
                if (c != null && c.birthDate.isNotBlank() && c.birthDate in readings) continue
                if (owner != null) {
                    out += Finding(Severity.HIGH, "$where: the ${f.name} (${f.value}) is ${owner.name}'s cover birthday, which links the two personas.", p.id, item.id)
                } else if (c != null && c.birthDate.isNotBlank()) {
                    out += Finding(mismatch, "$where: the ${f.name} (${f.value}) isn't ${p.name}'s cover birthday (${c.birthDate}).", p.id, item.id)
                }
            }
            val usernames = listOfNotNull(
                if (item.type == ItemType.LOGIN) item.loginUsername() ?: item.username?.takeIf { !it.contains('@') } else null,
                item.identity?.username,
            ).filter { it.isNotBlank() }
            for (u in usernames) {
                val s = slug(u)
                val owner = otherOwning { o -> nameMarks(o).any { it in s } }
                if (owner != null) {
                    out += Finding(Severity.HIGH, "$where: the username $u points at ${owner.name}'s cover identity, which links the two personas.", p.id, item.id)
                } else if (c != null && c.usernameStyle == UsernameStyle.HANDLE && c.lastName.isNotBlank() && slug(c.lastName).length >= 4 && slug(c.lastName) in s) {
                    out += Finding(Severity.LOW, "$where: the username $u contains ${p.name}'s last name, though its username style keeps names out.", p.id, item.id)
                }
            }
        }
    }
    for (i in covered.indices) for (j in i + 1 until covered.size) {
        val a = covered[i]
        val b = covered[j]
        val ca = a.cover!!
        val cb = b.cover!!
        if (slug(ca.fullName) == slug(cb.fullName)) {
            out += Finding(Severity.MEDIUM, "${a.persona.name} and ${b.persona.name} have the same cover name (${ca.fullName}). Give one of them a new one.", a.persona.id)
        }
        if (ca.usernameStyle == UsernameStyle.HANDLE && cb.usernameStyle == UsernameStyle.HANDLE && slug(ca.handle).isNotEmpty() && slug(ca.handle) == slug(cb.handle)) {
            out += Finding(Severity.MEDIUM, "${a.persona.name} and ${b.persona.name} use the same handle (${ca.handle}). Give one of them a new one.", a.persona.id)
        }
    }
    return out
}
