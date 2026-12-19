@file:OptIn(kotlin.time.ExperimentalTime::class)

package app.sudopersona.persona

import app.sudopersona.bitwarden.VaultItem
import app.sudopersona.core.AppJson
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlin.time.Instant

/*
 * Sites that were broken into. A public list of break-ins is downloaded in full and compared with
 * each login's website on this device, so nothing about you is sent anywhere.
 */

/** One break-in from the public list. [breachDate] is a day and [addedDate] is a time, both written like 2026-12-18. */
data class Breach(
    val name: String,
    val title: String,
    /** The website that was broken into, like example.com. */
    val domain: String,
    val breachDate: String,
    /** When it was added to the list. A password change before this can't have been because of it. */
    val addedDate: String,
    /** What leaked, like "Email addresses" or "Passwords". */
    val dataClasses: List<String> = emptyList(),
    val verified: Boolean = true,
) {
    val leakedPasswords: Boolean get() = dataClasses.any { it.equals("Passwords", ignoreCase = true) }
}

object Breaches {
    const val URL = "https://haveibeenpwned.com/api/v3/breaches"

    /**
     * Reads the downloaded list of break-ins. It leaves out ones with no website (nothing to match),
     * and ones marked fake, spam lists, or stolen from people's computers (not a break-in at the site).
     */
    fun parse(json: String): List<Breach> {
        val root = runCatching { AppJson.parseToJsonElement(json) as? JsonArray }.getOrNull() ?: return emptyList()
        return root.mapNotNull { e ->
            val o = e as? JsonObject ?: return@mapNotNull null
            fun str(k: String) = (o[k] as? JsonPrimitive)?.takeIf { it.isString }?.content
            fun flag(k: String) = (o[k] as? JsonPrimitive)?.booleanOrNull == true
            val domain = str("Domain")?.trim()?.lowercase()?.removePrefix("www.")?.takeIf { it.contains('.') } ?: return@mapNotNull null
            if (flag("IsFabricated") || flag("IsSpamList") || flag("IsMalware")) return@mapNotNull null
            Breach(
                name = str("Name") ?: domain,
                title = str("Title") ?: str("Name") ?: domain,
                domain = domain,
                breachDate = str("BreachDate").orEmpty(),
                addedDate = str("AddedDate").orEmpty(),
                dataClasses = (o["DataClasses"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.content }.orEmpty(),
                verified = (o["IsVerified"] as? JsonPrimitive)?.booleanOrNull ?: true,
            )
        }
    }

    /** Break-ins at [item]'s site, matched by main web address: its web addresses, its account's [website], and other known addresses of that site. */
    fun forLogin(item: VaultItem, website: String?, breaches: List<Breach>, directory: DeletionDirectory = DeletionDirectory.bundled): List<Breach> {
        val domains = expectedSenderDomains(item, website, directory)
        if (domains.isEmpty()) return emptyList()
        return breaches.filter { registrableDomain(it.domain) in domains }
    }
}

private fun instant(iso: String?): Instant? = iso?.takeIf { it.isNotBlank() }?.let { runCatching { Instant.parse(it) }.getOrNull() }

/** When the login's password last changed (when the old one stopped being used). Nothing if it never changed. */
fun VaultItem.passwordChangedAt(): String? = passwordHistory.firstOrNull()?.lastUsedDate

/** When you marked this login's break-ins as checked ([Fields.BREACH_REVIEWED]). */
fun VaultItem.breachReviewedAt(): String? = field(Fields.BREACH_REVIEWED)?.takeIf { it.isNotBlank() }

/** Says yes when nothing more is needed for [breach]: the password changed, or you checked it, after it was added to the list. */
fun VaultItem.breachHandled(breach: Breach): Boolean {
    val added = instant(breach.addedDate) ?: return false
    return listOfNotNull(instant(passwordChangedAt()), instant(breachReviewedAt())).any { it >= added }
}

/** The audit warning for [breach] at [item] in [persona]. */
fun breachFinding(persona: Persona, item: VaultItem, breach: Breach): Finding {
    val when_ = breach.breachDate.take(10).ifEmpty { "an unknown date" }
    val what = breach.dataClasses.take(5).joinToString(", ").ifEmpty { "unknown data" }
    val unverified = if (breach.verified) "" else " (unverified)"
    val advice = if (breach.leakedPasswords)
        "This password hasn't changed since. Change it, and anywhere it was reused."
    else
        "If this alias starts getting spam or phishing, use the kill switch on it."
    return Finding(
        if (breach.leakedPasswords) Severity.HIGH else Severity.MEDIUM,
        "${persona.name} / ${item.name}: ${breach.title}$unverified was breached on $when_ ($what). $advice " +
            "If you made this account after that, mark it reviewed.",
        persona.id,
        item.id,
        FindingAction.REVIEW_BREACH,
    )
}
