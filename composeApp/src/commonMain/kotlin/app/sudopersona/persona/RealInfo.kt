@file:OptIn(kotlin.time.ExperimentalTime::class)

package app.sudopersona.persona

import app.sudopersona.core.UserError
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.time.Instant

/** What kind of real info this is (it only changes the icon and wording). */
@Serializable
enum class InfoKind(val label: String) {
    @SerialName("phone") PHONE("Phone"),
    @SerialName("email") EMAIL("Email"),
    @SerialName("payment") PAYMENT("Payment"),
    @SerialName("address") ADDRESS("Address"),
    @SerialName("name") NAME("Name"),
    @SerialName("id_document") ID_DOCUMENT("ID Document"),
    @SerialName("other") OTHER("Other"),
}

/**
 * A real detail you've given to sites, like "Sister's PayPal" or "Real phone". The full value is
 * never kept: only a name and a short [hint] such as "••42", so even an open screen or a vault
 * export shows very little.
 */
@Serializable
data class RealInfo(val id: String, val label: String, val kind: InfoKind = InfoKind.OTHER, val hint: String = "") {
    /** Shows "Real phone (••42)", or just the name. */
    val display: String get() = if (hint.isBlank()) label else "$label ($hint)"
}

/** Real info tied to one account. If [removedAt] is set, it was taken off the site and is kept as history. */
@Serializable
data class InfoLink(val infoId: String, val addedAt: String, val removedAt: String? = null, val note: String = "") {
    val active: Boolean get() = removedAt == null
}

/**
 * Your real info and which accounts have it ([links] maps each account id to its links). It's saved
 * as one locked vault note ([VaultNotes.REAL_INFO]). Changes here only make a new copy;
 * [PersonaService] saves it.
 */
@Serializable
data class RealInfoBook(
    val entries: List<RealInfo> = emptyList(),
    val links: Map<String, List<InfoLink>> = emptyMap(),
    /**
     * Real info this vault's own login account uses (its email, backup email, two-step phone, the
     * card that pays for it). Kept in this vault's list, since each profile is its own account.
     */
    val vault: List<InfoLink> = emptyList(),
    /** Removals from people-search sites, for each real-info entry and site ([Brokers]). */
    val optOuts: List<OptOut> = emptyList(),
    /** People-search sites you added on top of [Brokers.builtIn]. */
    val customBrokers: List<Broker> = emptyList(),
    /** Where you live, for the people-search checklist (empty means not picked yet). */
    val region: Region? = null,
) {
    fun entry(id: String): RealInfo? = entries.firstOrNull { it.id == id }

    /* ------------------------------------------------------------ people-search sites */

    /** The built-in people-search sites, then yours (every region). */
    val brokers: List<Broker> get() = Brokers.builtIn + customBrokers

    /** The sites for [region]: what the checklist shows and reminds you about. */
    val regionBrokers: List<Broker> get() = Brokers.forRegion(brokers, region)

    fun withRegion(r: Region?): RealInfoBook = copy(region = r)

    fun broker(id: String): Broker? = brokers.firstOrNull { it.id == id }

    fun optOut(infoId: String, brokerId: String): OptOut? = optOuts.firstOrNull { it.infoId == infoId && it.brokerId == brokerId }

    /**
     * Saves how far [infoId]'s removal at [brokerId] has got. Setting the same status again counts as
     * checking again (it moves [OptOut.checkedAt] and keeps [OptOut.since]). Empty forgets it (back to
     * to-do, like after a site lists you again).
     */
    fun setOptOut(infoId: String, brokerId: String, status: OptOutStatus?, at: String): RealInfoBook {
        if (entry(infoId) == null) throw UserError("That real info no longer exists.")
        if (broker(brokerId) == null) throw UserError("That broker is no longer on the list.")
        val old = optOut(infoId, brokerId)
        val rest = optOuts.filterNot { it.infoId == infoId && it.brokerId == brokerId }
        val new = when {
            status == null -> null
            old != null && old.status == status -> old.copy(checkedAt = at)
            else -> OptOut(infoId, brokerId, status, since = at)
        }
        return copy(optOuts = rest + listOfNotNull(new))
    }

    fun addBroker(b: Broker): RealInfoBook {
        val v = Brokers.validatedCustom(b)
        if (brokers.any { it.id != v.id && it.name.equals(v.name, ignoreCase = true) }) throw UserError("${v.name} is already on the list.")
        val i = customBrokers.indexOfFirst { it.id == v.id }
        return copy(customBrokers = if (i < 0) customBrokers + v else customBrokers.toMutableList().also { it[i] = v })
    }

    /** Removes a site you added, and its removal records. Built-in sites can't be removed. */
    fun removeBroker(brokerId: String): RealInfoBook {
        if (customBrokers.none { it.id == brokerId }) return this
        return copy(customBrokers = customBrokers.filterNot { it.id == brokerId }, optOuts = optOuts.filterNot { it.brokerId == brokerId })
    }

    /** Removals that need you at [now]: requests to ask about again and removals to check again, for entries that still exist. */
    fun optOutsDue(now: Instant): List<OptOutDue> = optOuts.mapNotNull { o ->
        val e = entry(o.infoId)?.takeIf { Brokers.appliesTo(it.kind) } ?: return@mapNotNull null
        val b = regionBrokers.firstOrNull { it.id == o.brokerId } ?: return@mapNotNull null
        o.due(b, now)?.let { OptOutDue(e, b, it) }
    }

    /** One LOW warning for each entry with removals due, naming the sites. */
    fun brokerFindings(now: Instant): List<Finding> = optOutsDue(now).groupBy { it.info }.map { (e, due) ->
        val recheck = due.filter { it.reason == DueReason.RECHECK }.map { it.broker.name }
        val chase = due.filter { it.reason == DueReason.FOLLOW_UP }.map { it.broker.name }
        val parts = listOfNotNull(
            recheck.takeIf { it.isNotEmpty() }?.let { "check again that ${it.joinToString()} still don't list you (brokers re-list people)" },
            chase.takeIf { it.isNotEmpty() }?.let { "see whether ${it.joinToString()} acted on your request" },
        )
        Finding(Severity.LOW, "Data brokers for ${e.display}: ${parts.joinToString("; ")}. Settings › Real Info › Brokers.")
    }

    /** Real info on the vault's own account whose entry still exists, current ones first. */
    val vaultLinks: List<InfoLink> get() = vault.filter { entry(it.infoId) != null }.sortedBy { if (it.active) 0 else 1 }

    /** Marks that the vault's own account uses [infoId] (a new current link replaces the old current one). */
    fun linkVault(infoId: String, at: String, note: String = ""): RealInfoBook {
        if (entry(infoId) == null) throw UserError("That real info no longer exists.")
        return copy(vault = vault.filterNot { it.infoId == infoId && it.active } + InfoLink(infoId, at, note = note.trim().take(MAX_NOTE)))
    }

    /** Marks it as taken off the vault account (like a changed backup email). It's kept as history. */
    fun markVaultRemoved(infoId: String, at: String): RealInfoBook =
        copy(vault = vault.map { if (it.infoId == infoId && it.active) it.copy(removedAt = at) else it })

    fun unlinkVault(infoId: String): RealInfoBook = copy(vault = vault.filterNot { it.infoId == infoId })

    /**
     * Real info on this vault's own account. Under Pseudonym rules that is HIGH: the vault account
     * (or a leak of it) ties the whole vault to you, whatever the personas inside do.
     */
    fun vaultAccountFindings(pseudonym: Boolean): List<Finding> = vaultLinks.filter { it.active }.mapNotNull { l ->
        val e = entry(l.infoId) ?: return@mapNotNull null
        if (pseudonym) {
            Finding(
                Severity.HIGH,
                "This vault's own Bitwarden account uses ${e.display}, but this profile follows Pseudonym rules. Bitwarden, or anyone who " +
                    "breaches or subpoenas that account, can tie every persona here to you. Change it in the account's settings, then mark it removed.",
            )
        } else {
            Finding(Severity.INFO, "This vault's own Bitwarden account uses ${e.display}.")
        }
    }

    /** The links of [accountId] whose entry still exists, current ones first. */
    fun linksOf(accountId: String): List<InfoLink> =
        links[accountId].orEmpty().filter { entry(it.infoId) != null }.sortedBy { if (it.active) 0 else 1 }

    fun save(e: RealInfo): RealInfoBook {
        val v = validated(e)
        val i = entries.indexOfFirst { it.id == v.id }
        return copy(entries = if (i < 0) entries + v else entries.toMutableList().also { it[i] = v })
    }

    /** Removes the entry and every link to it. */
    fun delete(infoId: String): RealInfoBook =
        copy(
            entries = entries.filterNot { it.id == infoId },
            links = links.mapValues { (_, l) -> l.filterNot { it.infoId == infoId } }.filterValues { it.isNotEmpty() },
            vault = vault.filterNot { it.infoId == infoId },
            optOuts = optOuts.filterNot { it.infoId == infoId },
        )

    /** Links [infoId] to [accountId]. Old removed links stay as history; a current one is replaced. */
    fun link(accountId: String, infoId: String, at: String, note: String = ""): RealInfoBook {
        if (entry(infoId) == null) throw UserError("That real info no longer exists.")
        val kept = links[accountId].orEmpty().filterNot { it.infoId == infoId && it.active }
        return copy(links = links + (accountId to kept + InfoLink(infoId, at, note = note.trim().take(MAX_NOTE))))
    }

    /** Marks the link as taken off the site, keeping when it was there. */
    fun markRemoved(accountId: String, infoId: String, at: String): RealInfoBook =
        copy(links = links + (accountId to links[accountId].orEmpty().map { if (it.infoId == infoId && it.active) it.copy(removedAt = at) else it }))

    /** Forgets the link entirely (no history). */
    fun unlink(accountId: String, infoId: String): RealInfoBook {
        val rest = links[accountId].orEmpty().filterNot { it.infoId == infoId }
        return copy(links = if (rest.isEmpty()) links - accountId else links + (accountId to rest))
    }

    /** Removes every link of an account (the account was deleted). */
    fun forgetAccount(accountId: String): RealInfoBook = copy(links = links - accountId)

    /** Accounts that currently hold [infoId], in persona order. */
    fun accountsWith(infoId: String, personas: List<Persona>): List<Pair<Persona, Account>> =
        personas.flatMap { p -> p.accounts.filter { a -> links[a.id].orEmpty().any { it.infoId == infoId && it.active } }.map { p to it } }

    /** Audit warnings: one detail that ties personas together is HIGH; otherwise it just says where it is. */
    fun findings(personas: List<Persona>): List<Finding> = entries.mapNotNull { e ->
        val holders = accountsWith(e.id, personas)
        if (holders.isEmpty()) return@mapNotNull null
        val where = holders.joinToString { (p, a) -> "${p.name}/${a.name}" }
        if (holders.map { it.first.id }.toSet().size > 1) {
            Finding(Severity.HIGH, "${e.display} links different personas: $where. Remove it from all but one of them.")
        } else {
            Finding(Severity.INFO, "${e.display} is on ${holders.size} account${if (holders.size == 1) "" else "s"}: $where.", holders.first().first.id)
        }
    }

    /** For a Pseudonym risk profile: any real info on its accounts breaks what it's for. */
    fun pseudonymFindings(personas: List<Persona>): List<Finding> = entries.mapNotNull { e ->
        val holders = accountsWith(e.id, personas)
        if (holders.isEmpty()) return@mapNotNull null
        Finding(
            Severity.HIGH,
            "${e.display} is real info, but this profile follows Pseudonym rules: ${holders.joinToString { (p, a) -> "${p.name}/${a.name}" }}. " +
                "Remove it from the site, or keep that account in a Verified profile.",
            holders.first().first.id,
        )
    }

    companion object {
        const val MAX_LABEL = 60
        const val MAX_HINT = 40
        const val MAX_NOTE = 120

        /** Tidies and checks an entry. A hint that looks like a whole number is refused. */
        fun validated(e: RealInfo): RealInfo {
            val label = e.label.trim()
            val hint = e.hint.trim()
            if (label.isEmpty()) throw UserError("Give it a name, e.g. Real phone.")
            if (label.length > MAX_LABEL) throw UserError("Names can be up to $MAX_LABEL characters.")
            if (hint.length > MAX_HINT) throw UserError("Hints can be up to $MAX_HINT characters.")
            if (Regex("\\d{5,}").containsMatchIn(hint.filterNot { it == ' ' || it == '-' })) {
                throw UserError("A hint is a reminder, not the number itself. Use the last 2–4 digits, e.g. ••42.")
            }
            return e.copy(label = label, hint = hint)
        }
    }
}
