package app.sudopersona.persona

import app.sudopersona.core.UserError
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/*
 * Chat identities: the usernames and addresses each persona uses in chat apps. They're saved so
 * you always give out the right one, and so the audit can spot one that ties two personas together.
 */

/** A chat app, with what its identity is called and what it looks like. */
@Serializable
enum class Messenger(val label: String, val handleLabel: String, val placeholder: String, val help: String) {
    @SerialName("signal")
    SIGNAL(
        "Signal",
        "Username",
        "quietfox.42",
        "Share the username, never the number. Signal still needs a phone number to register: record which one below, " +
            "and set Settings › Privacy › Phone Number to Nobody for both options.",
    ),

    @SerialName("simplex")
    SIMPLEX(
        "SimpleX",
        "Contact Address",
        "https://simplex.chat/contact#/?v=…",
        "SimpleX has no user IDs or phone numbers: paste the persona's contact address (Settings › Your SimpleX Address). " +
            "Use a separate chat profile, or better an incognito one, per persona.",
    ),

    @SerialName("matrix")
    MATRIX(
        "Matrix",
        "Matrix ID",
        "@quietfox:matrix.org",
        "The full ID, with the homeserver. The homeserver sees the email or phone you signed up with, so use the persona's alias.",
    ),
}

/** One chat identity of a persona, like the username quietfox.42 for John Smith › Gaming. */
@Serializable
data class MessagingId(
    val id: String,
    val app: Messenger,
    /** The username, contact address or id in the app, as checked by [validated]. */
    val handle: String,
    /** The name other people see in the app. */
    val displayName: String = "",
    /** The profile it belongs to. Empty means the whole persona. */
    val profileId: String? = null,
    /**
     * The real info it was signed up with (like a checked phone number or an email), so the Real
     * Info audit knows about it. Empty means the persona's own number or alias, or nothing.
     */
    val realInfoId: String? = null,
    /** What it was signed up with when that isn't real info, like "Persona VoIP ••17" or an alias. */
    val registeredWith: String = "",
    /** The app is set so nobody can see the phone number or find you by it. */
    val numberHidden: Boolean = false,
    val note: String = "",
    val addedAt: String = "",
    /** When it was deleted or replaced by a new address. It's kept as history. */
    val retiredAt: String? = null,
) {
    val active: Boolean get() = retiredAt == null

    /** What two records must share to be the same identity (capital letters don't matter for most apps). */
    val key: String get() = "${app.name}:" + if (app == Messenger.SIMPLEX) handle else handle.lowercase()

    /** Like "quietfox.42", or a long address cut short for a list. */
    val shortHandle: String get() = if (app == Messenger.SIMPLEX && handle.length > 44) handle.take(40) + "…" else handle

    /** Tidies and checks this identity. If something's wrong, it stops with a [UserError] saying what to fix. */
    fun validated(): MessagingId {
        val h = handle.trim().let { if (app == Messenger.SIGNAL) it.removePrefix("@") else it }
        if (h.isEmpty()) throw UserError("Enter the ${app.label} ${app.handleLabel.lowercase()}.")
        when (app) {
            Messenger.SIGNAL -> if (!SIGNAL_USERNAME.matches(h) || h.substringAfterLast('.').all { it == '0' }) {
                throw UserError(
                    "Signal usernames look like quietfox.42: 3–32 letters, numbers or underscores (not starting with a number), " +
                        "a dot, then two or more digits.",
                )
            }
            Messenger.SIMPLEX -> if (h.length > MAX_SIMPLEX || h.any { it.isWhitespace() } || '#' !in h ||
                !(h.startsWith("simplex:/", ignoreCase = true) || h.startsWith("https://", ignoreCase = true))
            ) {
                throw UserError("Paste the whole SimpleX contact address: it starts with https:// or simplex:/ and has a # in it.")
            }
            Messenger.MATRIX -> if (h.length > 255 || !MATRIX_ID.matches(h)) {
                throw UserError("Matrix IDs look like @quietfox:matrix.org: an @, the username, a colon, then the homeserver.")
            }
        }
        if (displayName.trim().length > 60) throw UserError("Display names can be up to 60 characters.")
        if (registeredWith.trim().length > 80) throw UserError("Keep \"Registered With\" short (up to 80 characters), e.g. \"Persona VoIP ••17\".")
        if (note.trim().length > 300) throw UserError("Notes can be up to 300 characters.")
        return copy(
            handle = if (app == Messenger.MATRIX) h.lowercase() else h,
            displayName = displayName.trim(),
            registeredWith = registeredWith.trim(),
            note = note.trim(),
            numberHidden = app == Messenger.SIGNAL && numberHidden,
        )
    }

    companion object {
        private val SIGNAL_USERNAME = Regex("^[A-Za-z_][A-Za-z0-9_]{2,31}\\.[0-9]{2,9}$")
        private val MATRIX_ID = Regex("^@[A-Za-z0-9._=/+\\-]+:[A-Za-z0-9.\\-]+(:[0-9]{1,5})?$")
        private const val MAX_SIMPLEX = 1500
    }
}

/** A persona's chat identities, saved as one locked note ([VaultNotes.messaging]). */
@Serializable
data class MessagingBook(val ids: List<MessagingId> = emptyList()) {
    /** The ones in use first (by app, then name), retired ones after. */
    val sorted: List<MessagingId> get() = ids.sortedWith(compareBy({ !it.active }, { it.app.ordinal }, { it.handle.lowercase() }))

    /** Adds or replaces [m]. It won't allow two in-use records of the same identity. */
    fun save(m: MessagingId): MessagingBook {
        val v = m.validated()
        if (v.active && ids.any { it.id != v.id && it.active && it.key == v.key }) {
            throw UserError("${v.app.label} ${v.shortHandle} is already recorded here.")
        }
        return copy(ids = if (ids.any { it.id == v.id }) ids.map { if (it.id == v.id) v else it } else ids + v)
    }

    fun delete(id: String) = copy(ids = ids.filterNot { it.id == id })

    /** Identities that belonged to [profileId] now belong to the whole persona, because the profile is gone. */
    fun unscope(profileId: String) = copy(ids = ids.map { if (it.profileId == profileId) it.copy(profileId = null) else it })

    fun ofProfile(profileId: String) = ids.filter { it.profileId == profileId }
}

/** Audit warnings for every persona's chat identities ([books] by persona id). */
fun messagingFindings(personas: List<Persona>, books: Map<String, MessagingBook>, realInfo: RealInfoBook, pseudonym: Boolean): List<Finding> {
    val out = mutableListOf<Finding>()
    val active = personas.flatMap { p -> books[p.id]?.ids.orEmpty().filter { it.active }.map { p to it } }
    // One identity saved in two personas: anyone who talks to both knows they're the same person.
    active.groupBy { it.second.key }.values.filter { list -> list.map { it.first.id }.toSet().size > 1 }.forEach { list ->
        val m = list.first().second
        out += Finding(
            Severity.HIGH,
            "${m.app.label} ${m.shortHandle} is recorded in ${list.joinToString(" and ") { it.first.name }}: anyone who talks to both can link them. " +
                "Give each persona its own ${m.app.label} identity.",
            list.first().first.id,
        )
    }
    // One real number or email behind identities of different personas ties them together at the chat app.
    active.filter { it.second.realInfoId != null }.groupBy { it.second.realInfoId!! }.forEach { (infoId, list) ->
        val e = realInfo.entry(infoId) ?: return@forEach
        val names = list.map { it.first }.distinctBy { it.id }
        if (names.size > 1) {
            out += Finding(
                Severity.HIGH,
                "${e.display} is behind messaging identities of ${names.joinToString(" and ") { it.name }}, so the provider can link them.",
                names.first().id,
            )
        }
    }
    for ((p, m) in active) {
        val e = m.realInfoId?.let { realInfo.entry(it) }
        if (pseudonym && e != null) {
            out += Finding(
                Severity.HIGH,
                "${p.name}: ${m.app.label} ${m.shortHandle} is registered with your real ${e.kind.label.lowercase()} (${e.display}) in a Pseudonym vault. " +
                    "Register it with a number or alias that isn't yours.",
                p.id,
            )
        }
        if (m.app == Messenger.SIGNAL && !m.numberHidden) {
            out += Finding(
                if (e != null) Severity.MEDIUM else Severity.LOW,
                "${p.name}: Signal ${m.handle} may show or be found by its phone number${e?.let { " (${it.display})" }.orEmpty()}. " +
                    "In Signal set Settings › Privacy › Phone Number to Nobody for both options, then mark it here.",
                p.id,
            )
        }
    }
    return out
}
