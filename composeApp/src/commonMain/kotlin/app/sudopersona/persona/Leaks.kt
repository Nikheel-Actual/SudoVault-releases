package app.sudopersona.persona

import app.sudopersona.bitwarden.VaultItem
import app.sudopersona.core.hostOf
import app.sudopersona.relay.AliasSender

/*
 * Leak spotting. Every alias belongs to just one site, so mail to it from anyone else means that site
 * leaked or sold the address (or was broken into). The relay says who has mailed each alias (some
 * relays tell about everyone, some only about mail they held back). Anyone who isn't the site, someone
 * you trusted, or someone you wrote to from the alias is an unknown sender.
 */

/** A login whose alias got mail from [unknown] senders. [complete] is no when the relay only shows some of the mail. */
data class AliasLeak(
    val persona: Persona,
    val item: VaultItem,
    val relayName: String,
    val unknown: List<AliasSender>,
    val complete: Boolean,
) {
    /** Like "Discord's alias got mail from 3 unknown senders". */
    fun headline(siteName: String): String =
        "$siteName's alias got mail from ${unknown.size} unknown sender${if (unknown.size == 1) "" else "s"}"
}

/**
 * The web addresses the login's site may send mail from: its websites, its account's [website], and
 * other known addresses of the same site (like its country versions), each as its main web address.
 */
fun expectedSenderDomains(item: VaultItem, website: String?, directory: DeletionDirectory = DeletionDirectory.bundled): Set<String> {
    val hosts = (item.uris + listOfNotNull(website)).mapNotNull { hostOf(it) }
    val listed = hosts.mapNotNull { directory.find(it) }.flatMap { it.domains }
    return (hosts + listed).map { registrableDomain(it.trim().trimEnd('.')) }.filter { it.contains('.') }.toSet()
}

/** The sender addresses you marked as fine for this login ([Fields.TRUSTED_SENDERS], split by commas). */
fun VaultItem.trustedSenders(): Set<String> =
    field(Fields.TRUSTED_SENDERS)?.split(',')?.map { it.trim().lowercase() }?.filter { it.isNotEmpty() }?.toSet().orEmpty()

/** The same login, now also trusting [addresses]. */
fun VaultItem.withTrustedSenders(addresses: Collection<String>): VaultItem =
    withField(Fields.TRUSTED_SENDERS, (trustedSenders() + addresses.map { it.trim().lowercase() }).sorted().joinToString(",").ifEmpty { null })

/** Says yes if mail from [address] is from the site itself, or from someone you trusted. */
fun isExpectedSender(address: String, domains: Set<String>, trusted: Set<String>): Boolean {
    val a = address.trim().lowercase()
    if (a in trusted) return true
    val host = a.substringAfterLast('@', "")
    if (host.isEmpty()) return false
    return registrableDomain(host) in domains
}

/** Senders that aren't the site, aren't trusted, and that you haven't written to from the alias. */
fun unknownSenders(senders: List<AliasSender>, domains: Set<String>, trusted: Set<String>): List<AliasSender> =
    senders.filter { !it.writtenTo && !isExpectedSender(it.address, domains, trusted) }.distinctBy { it.address }

/**
 * Logins whose alias got mail from unknown senders, from the last [check]. Only aliases that still
 * exist (on or turned off) are looked at. [websiteOf] gives a login's account website.
 */
fun findAliasLeaks(
    logins: List<Pair<Persona, VaultItem>>,
    relayNames: Map<String, String>,
    check: RelayCheck,
    websiteOf: (VaultItem) -> String?,
    directory: DeletionDirectory = DeletionDirectory.bundled,
): List<AliasLeak> = logins.mapNotNull { (persona, item) ->
    val relayId = item.field(Fields.RELAY) ?: return@mapNotNull null
    val log = check.senders[relayId] ?: return@mapNotNull null
    val aliasId = item.field(Fields.ALIAS_ID) ?: return@mapNotNull null
    if (AliasStatus.of(item) !in setOf("active", "disabled")) return@mapNotNull null
    val senders = log.byAlias[aliasId] ?: return@mapNotNull null
    val unknown = unknownSenders(senders, expectedSenderDomains(item, websiteOf(item), directory), item.trustedSenders())
    if (unknown.isEmpty()) null else AliasLeak(persona, item, relayNames[relayId] ?: "the relay", unknown.sortedBy { it.firstSeen ?: "" }, log.complete)
}

/** After Kill & Replace: the old alias, kept until you've changed the email at the site too. */
fun VaultItem.emailChangePending(): String? = field(Fields.EMAIL_CHANGE_PENDING)?.takeIf { it.isNotBlank() }

/** What Kill & Replace did. [newEmail] is on the login now. If [oldKilledAtRelay] is no, you need to turn [oldEmail] off yourself. */
data class ReplaceResult(val item: VaultItem, val oldEmail: String, val newEmail: String, val oldKilledAtRelay: Boolean)
