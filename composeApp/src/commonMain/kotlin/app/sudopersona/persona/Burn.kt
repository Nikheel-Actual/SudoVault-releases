package app.sudopersona.persona

import app.sudopersona.bitwarden.ItemType
import app.sudopersona.bitwarden.VaultItem

/*
 * Burning a persona: one action that turns off every alias (at the relay, where the relay allows it),
 * puts every account on the deletion to-do list, and lists what the app can't switch off itself
 * (cards, phone numbers, chat identities) as a checklist. Vault items are kept, so you can still
 * sign in to delete the accounts.
 */

/** What burning [persona] would change, worked out before anything is changed. */
data class BurnPlan(
    val persona: Persona,
    /** Just this profile of [persona] (its accounts and chat identities). Empty means the whole persona. */
    val profile: Profile? = null,
    val mode: KillMode,
    /** Logins whose alias can still be changed by [mode]. */
    val aliases: List<VaultItem>,
    /** Logins not yet marked for deletion. They go on the to-do list. */
    val toMark: List<VaultItem>,
    /** Logins already planned, asked for, or deleted at their site. They're left as they are. */
    val alreadyDeleting: Int,
    /** Cards: cancel or freeze them with the bank. */
    val cards: List<VaultItem>,
    /** Phone numbers on the persona's identity items, shown like "item: ••17". */
    val numbers: List<String>,
    /** Chat identities still in use, to delete in their apps. */
    val messaging: List<MessagingId>,
) {
    val isEmpty: Boolean get() = aliases.isEmpty() && toMark.isEmpty() && cards.isEmpty() && numbers.isEmpty() && messaging.isEmpty()

    /** Like "Jane" or "Jane › Gaming". */
    val title: String get() = profile?.let { "${persona.name} › ${it.name}" } ?: persona.name
}

/** What burning did: [kill] for the aliases, and [marked] accounts put on the deletion to-do list. */
data class BurnReport(val plan: BurnPlan, val kill: KillReport, val marked: Int, val markFailed: List<String>, val at: String)

/** Only the last two digits of a phone number, like "••17". Never the whole number. */
internal fun maskedNumber(phone: String): String = "••" + phone.filter(Char::isDigit).takeLast(2)

/** A short name for a card, like "Visa ••4242", from what's saved on it. */
internal fun cardLabel(item: VaultItem): String {
    val c = item.card
    val last4 = c?.number?.filter(Char::isDigit)?.takeLast(4)?.takeIf { it.isNotEmpty() }
    val detail = listOfNotNull(c?.brand?.takeIf { it.isNotBlank() }, last4?.let { "••$it" }).joinToString(" ")
    return if (detail.isEmpty()) item.name else "${item.name} ($detail)"
}

/** Works out what burning [persona] (or just its [profile], whose items are [items]) would change. */
fun burnPlan(persona: Persona, items: List<VaultItem>, messaging: MessagingBook, mode: KillMode, profile: Profile? = null): BurnPlan {
    val live = items.filter { !it.deleted }
    val logins = live.filter { it.type == ItemType.LOGIN }
    return BurnPlan(
        persona = persona,
        profile = profile,
        mode = mode,
        aliases = logins.filter { AliasStatus.allows(AliasStatus.of(it), mode) },
        toMark = logins.filter { it.deletionStatus() == null && it.readOnlyReason == null },
        alreadyDeleting = logins.count { it.deletionStatus() != null },
        cards = live.filter { it.type == ItemType.CARD },
        numbers = live.filter { it.type == ItemType.IDENTITY && !it.identity?.phone.isNullOrBlank() }
            .map { "${it.name}: ${maskedNumber(it.identity!!.phone!!)}" },
        messaging = (if (profile == null) messaging.ids else messaging.ofProfile(profile.id)).filter { it.active },
    )
}

/**
 * The report as plain text to copy or keep: what was done, then what's left to do by hand.
 * [siteOf] finds each account's deletion page, if it's known.
 */
fun burnChecklist(r: BurnReport, siteOf: (VaultItem) -> DeletionSite?): String = buildString {
    val p = r.plan
    appendLine("Burned ${p.title} on ${r.at.take(10)}")
    appendLine()
    val k = r.kill
    append("Aliases: ${k.total} ${p.mode.verb}")
    if (k.markedOnly > 0) append(" (${k.markedOnly} only recorded: turn those off in their relay or mail server)")
    appendLine(".")
    k.failed.forEach { appendLine("  Failed: $it") }
    if (r.marked > 0 || r.markFailed.isNotEmpty()) {
        appendLine()
        appendLine("Accounts to delete at their sites (${r.marked}):")
        p.toMark.filter { item -> r.markFailed.none { it.startsWith("${item.name}:") } }.forEach { item ->
            val site = siteOf(item)
            val how = site?.let { s -> listOfNotNull(s.level?.label, s.url.takeIf { it.isNotBlank() }).joinToString(": ") }
            appendLine("- ${item.name}${how?.takeIf { it.isNotEmpty() }?.let { " ($it)" } ?: ""}")
        }
        r.markFailed.forEach { appendLine("  Couldn't mark: $it") }
    }
    if (p.cards.isNotEmpty()) {
        appendLine()
        appendLine("Cards to cancel or freeze with the issuer:")
        p.cards.forEach { appendLine("- ${cardLabel(it)}") }
    }
    if (p.numbers.isNotEmpty()) {
        appendLine()
        appendLine("Phone numbers to release with the provider:")
        p.numbers.forEach { appendLine("- $it") }
    }
    if (p.messaging.isNotEmpty()) {
        appendLine()
        appendLine("Messaging identities to delete in their apps:")
        p.messaging.forEach { m ->
            appendLine("- ${m.app.label} ${m.shortHandle}${m.registeredWith.takeIf { it.isNotBlank() }?.let { " (registered with $it)" } ?: ""}")
        }
    }
}.trimEnd()
