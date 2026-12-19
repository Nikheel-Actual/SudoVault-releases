package app.sudopersona.persona

/*
 * Works out which boxes of a sign-up or sign-in form to fill, from what the phone says about each one.
 * It uses no phone-only code, so it's shared and tested everywhere.
 */

enum class FieldKind { EMAIL, USERNAME, PASSWORD, FIRST_NAME, LAST_NAME, FULL_NAME }

/** What to put in a form: the login, plus the persona's cover name for sign-up forms that ask for a name. */
data class FillData(
    val email: String?,
    val username: String?,
    val password: String?,
    val firstName: String? = null,
    val lastName: String? = null,
)

/** What the form says about one text box. Any of it may be missing. */
data class FieldInfo(
    /** Autofill hints from the phone, like "emailAddress", "password" or "newUsername". */
    val hints: List<String> = emptyList(),
    /** The box's `type` on a web page. */
    val htmlType: String? = null,
    /** The box's `autocomplete` setting on a web page. */
    val autocomplete: String? = null,
    /** The box's name or id on a web page, or its id name in an app. */
    val name: String? = null,
    /** The grey hint text shown inside the box. */
    val placeholder: String? = null,
    /** The phone's number for what kind of text the box takes (0 when unknown). */
    val inputType: Int = 0,
)

private const val CLASS_MASK = 0x0F
private const val CLASS_TEXT = 0x01
private const val VARIATION_MASK = 0xFF0
private val PASSWORD_VARIATIONS = setOf(0x80, 0x90, 0xE0) // password, shown password, web page password
private val EMAIL_VARIATIONS = setOf(0x20, 0xD0) // email address, web page email address
private val NOT_TEXT_INPUTS = setOf("hidden", "checkbox", "radio", "submit", "button", "search", "number", "date", "file", "image", "reset", "range", "color")

/** What box [f] is for. Nothing if it isn't one the app fills (or it's a code box or a search box). */
fun classifyField(f: FieldInfo): FieldKind? {
    val hints = f.hints.map { it.lowercase() }
    val auto = f.autocomplete?.lowercase()?.split(' ')?.filter { it.isNotBlank() }.orEmpty()
    val type = f.htmlType?.lowercase()
    if (type in NOT_TEXT_INPUTS) return null
    if (auto.any { it == "one-time-code" } || hints.any { "otp" in it || "smsotp" in it || "2fa" in it }) return null

    if (type == "password" || auto.any { it == "current-password" || it == "new-password" } || hints.any { "password" in it }) return FieldKind.PASSWORD
    if (f.inputType and CLASS_MASK == CLASS_TEXT && (f.inputType and VARIATION_MASK) in PASSWORD_VARIATIONS) return FieldKind.PASSWORD
    if (type == "email" || auto.any { it == "email" } || hints.any { "email" in it }) return FieldKind.EMAIL
    if (f.inputType and CLASS_MASK == CLASS_TEXT && (f.inputType and VARIATION_MASK) in EMAIL_VARIATIONS) return FieldKind.EMAIL
    if (auto.any { it == "username" } || hints.any { "username" in it }) return FieldKind.USERNAME
    if (auto.any { it == "given-name" } || hints.any { it == "persongivenname" }) return FieldKind.FIRST_NAME
    if (auto.any { it == "family-name" } || hints.any { it == "personfamilyname" }) return FieldKind.LAST_NAME
    if (auto.any { it == "name" } || hints.any { it == "personname" || it == "name" }) return FieldKind.FULL_NAME
    // The hints didn't say, so guess from the box's name or grey hint text.
    if (auto.isNotEmpty() && auto.none { it == "on" }) return null // some other known kind of box (phone, address…)
    val words = listOfNotNull(f.name, f.placeholder).joinToString(" ").lowercase()
    return when {
        words.isBlank() -> null
        Regex("""passw|passwd|pwd|\bpass\b|kennwort|contraseña|mot de passe""").containsMatchIn(words) -> FieldKind.PASSWORD
        Regex("""e-?mail""").containsMatchIn(words) -> FieldKind.EMAIL
        Regex("""first[ _-]?name|given[ _-]?name|\bfname\b|forename""").containsMatchIn(words) -> FieldKind.FIRST_NAME
        Regex("""last[ _-]?name|family[ _-]?name|surname|\blname\b""").containsMatchIn(words) -> FieldKind.LAST_NAME
        Regex("""full[ _-]?name|your name""").containsMatchIn(words) -> FieldKind.FULL_NAME
        Regex("""user|login|account|identifier""").containsMatchIn(words) -> FieldKind.USERNAME
        else -> null
    }
}

/**
 * The text for each box, by its place in [kinds]. Email boxes get [email] (or else [username]).
 * Username boxes get [username], or [email] when there's no email box, since sites that sign in by
 * email often call it "username". Every password box (password and confirm) gets [password].
 */
fun fillValues(kinds: List<FieldKind?>, email: String?, username: String?, password: String?): Map<Int, String> =
    fillValues(kinds, FillData(email, username, password))

/** Like [fillValues], but with name boxes too: first name, last name, or both together for one "full name" box. */
fun fillValues(kinds: List<FieldKind?>, d: FillData): Map<Int, String> {
    val hasEmail = FieldKind.EMAIL in kinds
    return kinds.mapIndexedNotNull { i, k ->
        val v = when (k) {
            FieldKind.EMAIL -> d.email ?: d.username
            FieldKind.USERNAME -> if (hasEmail) d.username?.takeIf { it != d.email } else d.username ?: d.email
            FieldKind.PASSWORD -> d.password
            FieldKind.FIRST_NAME -> d.firstName
            FieldKind.LAST_NAME -> d.lastName
            FieldKind.FULL_NAME -> listOfNotNull(d.firstName, d.lastName).filter { it.isNotBlank() }.joinToString(" ").ifEmpty { null }
            null -> null
        }
        v?.takeIf { it.isNotEmpty() }?.let { i to it }
    }.toMap()
}
