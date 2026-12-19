@file:OptIn(kotlin.time.ExperimentalTime::class)

package app.sudopersona.persona

import app.sudopersona.bitwarden.VaultItem
import app.sudopersona.core.AppJson
import app.sudopersona.core.hostOf
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlin.time.Instant

/*
 * Deleting the account at the site itself. The kill switch stops the mail, but the account (and what
 * the site knows about you) stays until you delete it there. The app never does that for you: it
 * links to the site's deletion page and keeps track of the request, first Requested, then Confirmed,
 * before the login goes to the trash.
 */

/** How hard it is to delete an account at a site, according to the built-in list. */
enum class DeletionDifficulty(val id: String, val label: String, val explanation: String) {
    EASY("easy", "Easy", "A simple process on the site."),
    MEDIUM("medium", "Medium", "Some extra steps involved."),
    HARD("hard", "Hard", "Can't be fully deleted without contacting customer support."),
    LIMITED("limited", "Limited", "Only deleted for people in places with privacy laws (e.g. the EU, UK or California); elsewhere, ask anyway."),
    IMPOSSIBLE("impossible", "Impossible", "The site doesn't delete accounts. Asking under privacy law (GDPR, CCPA) may still work."),
    ;

    companion object {
        fun of(id: String?): DeletionDifficulty? = entries.firstOrNull { it.id == id }
    }
}

/** One site from the built-in list: where to delete an account, and how. */
@Serializable
data class DeletionSite(
    val name: String,
    /** The deletion page (or, for sites where you must send an email, the page that explains it). */
    val url: String = "",
    val difficulty: String = "",
    val domains: List<String> = emptyList(),
    val notes: String? = null,
    /** The address to email when you have to ask for deletion. */
    val email: String? = null,
    @SerialName("email_subject") val emailSubject: String? = null,
    @SerialName("email_body") val emailBody: String? = null,
) {
    val level: DeletionDifficulty? get() = DeletionDifficulty.of(difficulty)

    /** [notes] as plain text: line breaks kept, links shown as "text (address)", other formatting removed. */
    val plainNotes: String?
        get() = notes?.let(::plainText)?.takeIf { it.isNotBlank() }

    /** A subject and message to paste into an email. Nothing if the site doesn't delete accounts by email. */
    val emailTemplate: String?
        get() = if (email.isNullOrBlank()) null else listOfNotNull(
            emailSubject?.takeIf { it.isNotBlank() }?.let { "Subject: $it" },
            plainText(emailBody ?: "Please delete my account and all the personal data you hold about me."),
        ).joinToString("\n\n")
}

private fun plainText(s: String): String =
    s.replace(Regex("<br\\s*/?>", RegexOption.IGNORE_CASE), "\n")
        .replace(Regex("<[^>]+>"), "")
        .replace(Regex("\\[([^\\]]+)]\\((https?://[^)\\s]+)\\)")) { m -> "${m.groupValues[1]} (${m.groupValues[2]})" }
        .replace("**", "")
        .replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&#39;", "'")
        .trim()

/** The list of sites, looked up by web address. [bundled] is the copy built into the app. */
class DeletionDirectory(val sites: List<DeletionSite>) {
    private val byDomain: Map<String, DeletionSite> = buildMap {
        for (s in sites) for (d in s.domains) {
            val key = d.trim().lowercase().removePrefix("www.")
            if (key.isNotEmpty() && key !in this) put(key, s) // the first one listed is used
        }
    }

    /** The site for [host], also trying shorter names above it (accounts.example.com → example.com). */
    fun find(host: String?): DeletionSite? {
        val h = host?.takeIf { '.' in it } ?: return null
        return app.sudopersona.core.PublicSuffix.hostAndParents(h).firstNotNullOfOrNull { byDomain[it] }
    }

    /** The site for a login: by its web addresses first, then by the account's [website]. */
    fun forLogin(item: VaultItem, website: String? = null): DeletionSite? =
        (item.uris + listOfNotNull(website)).asSequence().mapNotNull { hostOf(it) }.mapNotNull { find(it) }.firstOrNull()

    companion object {
        const val SOURCE_NAME = "JustDeleteMe"
        const val SOURCE_URL = "https://justdeleteme.xyz"

        val bundled: DeletionDirectory by lazy {
            DeletionDirectory(runCatching { AppJson.decodeFromString(ListSerializer(DeletionSite.serializer()), JustDeleteMeData.json()) }.getOrDefault(emptyList()))
        }
    }
}

/** How far deleting the account at the site has got. Saved on the login ([Fields.DELETION]). */
enum class DeletionStatus(val id: String, val label: String) {
    /** On your to-do list (like after burning the persona). You haven't asked the site yet. */
    PLANNED("planned", "Deletion To Do"),

    /** You asked the site to delete it. The login stays until you confirm it's gone. */
    REQUESTED("requested", "Deletion Requested"),

    /** The site says it's gone (or you can't sign in any more). The login was moved to the trash. */
    CONFIRMED("confirmed", "Account Deleted"),
    ;

    companion object {
        fun of(id: String?): DeletionStatus? = entries.firstOrNull { it.id == id }

        /** After this many days with no answer, it's worth checking on (privacy laws usually give sites about a month). */
        const val FOLLOW_UP_DAYS = 30
    }
}

fun VaultItem.deletionStatus(): DeletionStatus? = DeletionStatus.of(field(Fields.DELETION))

fun VaultItem.deletionRequestedAt(): String? = field(Fields.DELETION_REQUESTED)

fun VaultItem.deletionConfirmedAt(): String? = field(Fields.DELETION_CONFIRMED)

/** Puts this login on the deletion to-do list at time [at]. The site hasn't been asked yet. */
fun VaultItem.withDeletionPlanned(at: String): VaultItem =
    withField(Fields.DELETION, DeletionStatus.PLANNED.id).withField(Fields.DELETION_PLANNED, at)
        .withField(Fields.DELETION_REQUESTED, null).withField(Fields.DELETION_CONFIRMED, null)

/** Marks this login as "deletion requested" at time [at]. */
fun VaultItem.withDeletionRequested(at: String): VaultItem =
    withField(Fields.DELETION, DeletionStatus.REQUESTED.id).withField(Fields.DELETION_REQUESTED, at).withField(Fields.DELETION_CONFIRMED, null)

/** Marks this login as deleted at the site at time [at]. The date it was requested is kept. */
fun VaultItem.withDeletionConfirmed(at: String): VaultItem =
    withField(Fields.DELETION, DeletionStatus.CONFIRMED.id)
        .withField(Fields.DELETION_REQUESTED, deletionRequestedAt() ?: at)
        .withField(Fields.DELETION_CONFIRMED, at)

/** This login with its deletion record removed. */
fun VaultItem.withoutDeletion(): VaultItem =
    withField(Fields.DELETION, null).withField(Fields.DELETION_PLANNED, null).withField(Fields.DELETION_REQUESTED, null).withField(Fields.DELETION_CONFIRMED, null)

/** How many whole days since deletion was requested. Nothing if it wasn't requested (or the date can't be read). */
fun VaultItem.daysSinceDeletionRequested(now: Instant): Int? =
    deletionRequestedAt()?.let { runCatching { (now - Instant.parse(it)).inWholeDays.toInt() }.getOrNull() }

/** Says yes if a deletion request has been waiting [DeletionStatus.FOLLOW_UP_DAYS] days or more. */
fun VaultItem.deletionOverdue(now: Instant): Boolean =
    deletionStatus() == DeletionStatus.REQUESTED && (daysSinceDeletionRequested(now) ?: 0) >= DeletionStatus.FOLLOW_UP_DAYS
