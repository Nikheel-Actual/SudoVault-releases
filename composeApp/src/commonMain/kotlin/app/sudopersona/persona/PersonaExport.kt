package app.sudopersona.persona

import app.sudopersona.bitwarden.ItemType
import app.sudopersona.bitwarden.VaultItem
import app.sudopersona.core.hostOf
import app.sudopersona.relay.RelayConfig

/*
 * Export a persona: an easy-to-read Markdown summary of one persona (profiles, accounts, logins,
 * aliases and the real info linked to them), to check over or hand to someone. It never holds
 * secrets: no passwords, two-step keys, card numbers, recovery codes, notes or attachments.
 */

/** What to put in the summary besides the accounts and aliases. */
data class ExportOptions(
    /** Usernames and login emails. Aliases are always listed. */
    val usernames: Boolean = true,
    val bios: Boolean = true,
    /** Chat app usernames and addresses. */
    val messaging: Boolean = true,
    val realInfo: Boolean = true,
)

/** Everything the summary needs, gathered by [PersonaService.exportInput]. */
data class ExportInput(
    val persona: Persona,
    /** Each account's items, by account id. */
    val accountItems: Map<String, List<VaultItem>>,
    /** Items sitting straight in the persona's folder. */
    val personaItems: List<VaultItem>,
    val relays: List<RelayConfig>,
    val bios: Bios,
    val messaging: MessagingBook = MessagingBook(),
    val realInfo: RealInfoBook,
    /** The risk profile the persona is in, like "Verified Alias". */
    val riskProfile: String,
    /** The day of the export, like 2026-12-18. */
    val date: String,
)

/** Writes the summary as Markdown: plain text that still reads well as it is. */
fun personaSummary(input: ExportInput, options: ExportOptions = ExportOptions()): String {
    val p = input.persona
    val relayName = { id: String? -> id?.let { r -> input.relays.firstOrNull { it.id == r }?.name } }
    val all = input.personaItems + input.accountItems.values.flatten()
    val logins = all.filter { it.type == ItemType.LOGIN }
    val aliased = logins.filter { it.field(Fields.ALIAS_ID) != null }
    val live = aliased.count { AliasStatus.of(it) == AliasStatus.ACTIVE }

    return buildString {
        appendLine("# ${p.name}: persona summary")
        appendLine()
        appendLine("Exported from SudoVault on ${input.date}, from the ${input.riskProfile} risk profile.")
        appendLine()
        appendLine("> This summary has no passwords, 2FA keys, card numbers, recovery codes, notes or attachments. To hand over the logins themselves, share them with a Bitwarden Organization or Send.")
        appendLine()

        appendLine("## Overview")
        appendLine()
        appendLine("- Vault folder: `${p.folder}`")
        appendLine("- Email relay: ${relayName(p.relayId) ?: "none (aliases typed by hand)"}")
        appendLine("- ${p.profiles.size} profile${s(p.profiles.size)}, ${p.accounts.size} account${s(p.accounts.size)}, ${logins.size} login${s(logins.size)}")
        appendLine("- Aliases: $live live of ${aliased.size} recorded")
        if (p.reprompt) appendLine("- Asks for the master password before showing secrets")
        if (options.bios && input.bios.persona.isNotBlank()) {
            appendLine()
            appendLine("### About ${p.name}")
            appendLine()
            appendLine(input.bios.persona.trim())
        }
        appendLine()

        for (pr in p.profiles) {
            appendLine("## Profile: ${pr.name}")
            appendLine()
            relayName(pr.relayId)?.let { appendLine("- Email relay: $it"); appendLine() }
            if (options.bios) input.bios.of(pr).takeIf { it.isNotBlank() }?.let { appendLine(it.trim()); appendLine() }
            if (pr.accounts.isEmpty()) {
                appendLine("No accounts yet.")
                appendLine()
            }
            for (a in pr.accounts) {
                appendLine("### ${a.name}${if (a.website.isNotBlank()) " (${a.website})" else ""}")
                appendLine()
                val items = input.accountItems[a.id].orEmpty()
                if (items.isEmpty()) appendLine("- No items")
                items.forEach { appendLine("- ${itemLine(it, options, relayName)}") }
                if (options.realInfo) {
                    val links = input.realInfo.linksOf(a.id)
                    if (links.isNotEmpty()) {
                        appendLine()
                        appendLine("Real info on this account:")
                        links.forEach { l ->
                            val e = input.realInfo.entry(l.infoId) ?: return@forEach
                            val note = if (l.note.isNotBlank()) ". ${l.note}" else ""
                            val removed = l.removedAt?.let { ", removed ${it.take(10)}" }.orEmpty()
                            appendLine("- ${e.display} (${e.kind.label}), added ${l.addedAt.take(10)}$removed$note")
                        }
                    }
                }
                appendLine()
            }
        }

        if (options.messaging && input.messaging.ids.isNotEmpty()) {
            appendLine("## Messaging")
            appendLine()
            appendLine("| App | Identity | Display name | Profile | Status |")
            appendLine("| --- | --- | --- | --- | --- |")
            for (m in input.messaging.sorted) {
                val profile = m.profileId?.let { id -> p.profiles.firstOrNull { it.id == id }?.name } ?: "Whole persona"
                val status = m.retiredAt?.let { "Retired ${it.take(10)}" } ?: "Active since ${m.addedAt.take(10)}"
                appendLine("| ${m.app.label} | ${cell(m.handle)} | ${cell(m.displayName)} | ${cell(profile)} | $status |")
            }
            appendLine()
        }

        if (input.personaItems.isNotEmpty()) {
            appendLine("## Items outside any account")
            appendLine()
            input.personaItems.forEach { appendLine("- ${itemLine(it, options, relayName)}") }
            appendLine()
        }

        if (aliased.isNotEmpty()) {
            appendLine("## Aliases")
            appendLine()
            appendLine("| Alias | Login | Relay | Status | Since |")
            appendLine("| --- | --- | --- | --- | --- |")
            for (item in aliased.sortedBy { (AliasStatus.of(it) != AliasStatus.ACTIVE).toString() + it.name.lowercase() }) {
                val alias = item.recordedAliasEmail() ?: item.loginEmail() ?: item.field(Fields.ALIAS_ID).orEmpty()
                val relay = relayName(item.field(Fields.RELAY)) ?: if (item.isManualAlias()) "Typed by hand" else "Unknown relay"
                val status = AliasStatus.label(AliasStatus.of(item).orEmpty())
                appendLine("| ${cell(alias)} | ${cell(item.name)} | ${cell(relay)} | $status | ${item.field(Fields.ALIAS_CHANGED)?.take(10).orEmpty()} |")
            }
            appendLine()
        }

        if (options.realInfo) {
            val linked = input.realInfo.entries.mapNotNull { e ->
                val holders = p.accounts.filter { a -> input.realInfo.links[a.id].orEmpty().any { it.infoId == e.id && it.active } }
                if (holders.isEmpty()) null else e to holders
            }
            appendLine("## Real info linked to ${p.name}")
            appendLine()
            if (linked.isEmpty()) appendLine("None recorded.")
            linked.forEach { (e, holders) -> appendLine("- ${e.display} (${e.kind.label}): ${holders.joinToString { it.name }}") }
            appendLine()
        }
    }.trimEnd() + "\n"
}

/** One item without its secrets, like "Login **Xbox**: alias xbox.x@relay (Active, My Relay) · 2FA: Authenticator App · xbox.com". */
private fun itemLine(item: VaultItem, options: ExportOptions, relayName: (String?) -> String?): String {
    val parts = mutableListOf<String>()
    when (item.type) {
        ItemType.LOGIN -> {
            val email = item.loginEmail()
            val status = AliasStatus.of(item)
            if (status != null) {
                val alias = item.recordedAliasEmail() ?: email ?: item.field(Fields.ALIAS_ID)
                val relay = relayName(item.field(Fields.RELAY)) ?: if (item.isManualAlias()) "typed by hand" else null
                parts += "alias $alias (${listOfNotNull(AliasStatus.label(status), relay).joinToString(", ")})"
                if (item.aliasMismatch() && options.usernames) parts += "email is now $email"
            } else if (options.usernames && email != null) {
                parts += "email $email (no alias recorded)"
            }
            if (options.usernames) item.loginUsername()?.let { parts += "username $it" }
            parts += "2FA: ${item.twoFactor()?.label ?: "none marked"}"
            item.uris.mapNotNull { hostOf(it) }.distinct().takeIf { it.isNotEmpty() }?.let { parts += it.joinToString(", ") }
        }
        ItemType.CARD -> item.card?.brand?.takeIf { it.isNotBlank() }?.let { parts += "$it card" }
        ItemType.IDENTITY, ItemType.SECURE_NOTE -> Unit
    }
    if (item.isRecoveryCodes()) parts += "${item.unusedRecoveryCodes().size} recovery codes unused"
    if (item.attachments.isNotEmpty()) parts += "${item.attachments.size} attachment${s(item.attachments.size)}"
    val head = "${item.type.label} **${item.name.replace("*", "\\*")}**"
    return if (parts.isEmpty()) head else "$head: ${parts.joinToString(" · ")}"
}

private fun cell(text: String) = text.replace("|", "\\|").replace("\n", " ")

private fun s(n: Int) = if (n == 1) "" else "s"

/** The file name for a persona's summary, like "John Smith - SudoVault summary.md". Characters not allowed in file names are removed. */
fun summaryFileName(persona: Persona): String =
    "${persona.name.replace(Regex("[\\\\/:*?\"<>|]"), "").trim().ifEmpty { "Persona" }} - SudoVault summary.md"
