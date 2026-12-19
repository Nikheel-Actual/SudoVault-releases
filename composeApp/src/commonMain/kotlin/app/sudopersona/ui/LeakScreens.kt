package app.sudopersona.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Autorenew
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Done
import androidx.compose.material.icons.outlined.MarkEmailUnread
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.sudopersona.bitwarden.VaultItem
import app.sudopersona.browser.BrowserChoice
import app.sudopersona.browser.BrowserPlatform
import app.sudopersona.core.UserError
import app.sudopersona.persona.AliasLeak
import app.sudopersona.persona.emailChangePending
import app.sudopersona.persona.loginEmail
import app.sudopersona.platform.Platform

/*
 * Leak spotting: each alias belongs to one site, so mail to it from anyone else means the site
 * leaked or sold it. Leaks show in the Audit tab (all of them) and on the login itself, each with
 * one-tap Kill & Replace and Not a Leak buttons.
 */

/** In the Audit tab: every login whose alias got mail from unknown senders at the last relay check. */
@Composable
internal fun LeakPanel(model: AppModel) {
    val scheme = MaterialTheme.colorScheme
    val relays = model.personas.checkableRelays()
    val check = model.personas.relayCheck
    val leaks = model.personas.aliasLeaks()
    Panel(Modifier.fillMaxWidth(), padding = 16.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.MarkEmailUnread, null, Modifier.size(20.dp), tint = if (leaks.isEmpty()) scheme.onSurfaceVariant else scheme.error)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text("Leak Detection", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                Text(
                    when {
                        relays.isEmpty() -> "Needs an Addy.io or SimpleLogin relay with an API token: they're the ones that say who mails an alias."
                        check == null -> "Runs with the relay check above. Each alias is only for its site, so mail from anyone else means the site leaked or sold it."
                        leaks.isEmpty() -> "No alias has had mail from anyone but its own site."
                        else -> "${leaks.size} alias${if (leaks.size == 1) "" else "es"} got mail from senders that aren't the site. That site leaked, sold or lost your address."
                    },
                    fontSize = 12.5.sp,
                    color = scheme.onSurfaceVariant,
                )
            }
        }
        if (check != null && check.senders.values.any { !it.complete }) Text(
            "Addy.io doesn't list who mails an alias; SudoVault only sees senders of mail that bounced or was quarantined, so leaks there can be missed.",
            fontSize = 11.5.sp,
            color = scheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 6.dp),
        )
        Column(Modifier.padding(top = if (leaks.isEmpty()) 0.dp else 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            leaks.forEach { LeakCard(model, it, showPersona = true) }
        }
    }
}

/** On a login: its leak, if the last relay check found one. */
@Composable
internal fun LeakRecord(model: AppModel, item: VaultItem) {
    model.revision // read again after a relay check
    val leak = model.personas.aliasLeakFor(item) ?: return
    LeakCard(model, leak, showPersona = false)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LeakCard(model: AppModel, leak: AliasLeak, showPersona: Boolean) {
    val scheme = MaterialTheme.colorScheme
    val site = model.personas.accountOf(leak.item)?.name ?: leak.item.name
    var showAll by remember { mutableStateOf(false) }
    Panel(Modifier.fillMaxWidth(), padding = 14.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(leak.headline(site), fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = scheme.error)
                Text(
                    listOfNotNull(if (showPersona) leak.persona.name else null, leak.item.loginEmail(), leak.relayName).joinToString(" · "),
                    fontSize = 12.sp,
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (showPersona) SmallIcon(Icons.Outlined.ChevronRight, "Open Persona") { model.openPersona(leak.persona.id) }
        }
        val shown = if (showAll) leak.unknown else leak.unknown.take(5)
        Column(Modifier.padding(top = 6.dp)) {
            shown.forEach { s ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(s.address, fontFamily = FontFamily.Monospace, fontSize = 12.5.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (s.blocked) {
                        Badge("Blocked", BadgeTone.NEUTRAL)
                        Spacer(Modifier.width(6.dp))
                    }
                    s.firstSeen?.let { Text(it.take(10), fontSize = 12.sp, color = scheme.onSurfaceVariant) }
                    SmallIcon(Icons.Outlined.Check, "Not a Leak: ${s.address} Is Fine") { trustWithUndo(model, leak.item, listOf(s.address)) }
                }
            }
            if (leak.unknown.size > 5 && !showAll) {
                Row(Modifier.padding(top = 4.dp)) { ActionButton(Icons.Outlined.ChevronRight, "Show ${leak.unknown.size - 5} More") { showAll = true } }
            }
        }
        FlowRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            ActionButton(Icons.Outlined.Autorenew, "Kill & Replace", danger = true) { killAndReplaceWithUndo(model, leak.item) }
            ActionButton(Icons.Outlined.VerifiedUser, if (leak.unknown.size == 1) "Not a Leak" else "Not a Leak (All ${leak.unknown.size})") {
                trustWithUndo(model, leak.item, leak.unknown.map { it.address })
            }
        }
        Text(
            "Kill & Replace makes a new alias for this login and deactivates the leaked one (Undo brings it back). Then change your email at the site.",
            fontSize = 11.5.sp,
            color = scheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 6.dp),
        )
    }
}

/** On a login after Kill & Replace: a reminder that the site still has the old address until you change it there. */
@Composable
internal fun EmailChangeReminder(model: AppModel, item: VaultItem, browser: BrowserChoice) {
    val old = item.emailChangePending() ?: return
    val new = item.loginEmail() ?: return
    val scheme = MaterialTheme.colorScheme
    Panel(Modifier.fillMaxWidth(), padding = 14.dp) {
        Text("Change your email at the site", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
        Text(
            "This login now uses $new. The site still sends to $old, which is deactivated, so sign in there and change the account's email to the new alias.",
            fontSize = 12.5.sp,
            color = scheme.onSurfaceVariant,
        )
        @OptIn(ExperimentalLayoutApi::class)
        FlowRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            ActionButton(Icons.Outlined.ContentCopy, "Copy New Email") {
                Platform.copyPlain(new)
                model.message = "Copied $new."
            }
            item.uris.firstOrNull()?.let { uri ->
                ActionButton(Icons.AutoMirrored.Outlined.OpenInNew, "Open Site") {
                    runCatching { BrowserPlatform.open(uri, browser) }.onFailure { model.message = it.message }
                }
            }
            ActionButton(Icons.Outlined.Done, "Done, It's Changed") {
                model.run {
                    model.personas.confirmEmailChanged(item)
                    model.changed()
                    model.message = "${item.name} is all on $new now."
                }
            }
        }
    }
}

/** One tap gives the login a new alias, turns off the old one, and copies the new address. Undo puts it all back. */
internal fun killAndReplaceWithUndo(model: AppModel, item: VaultItem) = model.run {
    val session = model.session // Undo works on this profile, even if you've switched to another one by then
    val before = session.vault.snapshot?.items?.firstOrNull { it.id == item.id } ?: item
    val r = session.personas.replaceAlias(item)
    Platform.copyPlain(r.newEmail)
    model.changed()
    model.undo = {
        model.run {
            if (!session.isUnlocked) throw UserError("Unlock your ${session.profile.label} profile to undo this.")
            session.personas.undoReplaceAlias(before, r)
            model.changed()
            model.message = "${item.name} is back on ${r.oldEmail}" + if (r.oldKilledAtRelay) ", turned back on." else "."
        }
    }
    model.message = "${item.name} now uses ${r.newEmail} (copied). " +
        (if (r.oldKilledAtRelay) "${r.oldEmail} is deactivated. " else "Turn ${r.oldEmail} off at its relay yourself: it has no API for it. ") +
        "Change your email at the site next."
}

private fun trustWithUndo(model: AppModel, item: VaultItem, addresses: List<String>) = model.run {
    val session = model.session
    val before = session.vault.snapshot?.items?.firstOrNull { it.id == item.id } ?: item
    session.personas.trustSenders(item, addresses)
    model.changed()
    model.undo = {
        model.run {
            if (!session.isUnlocked) throw UserError("Unlock your ${session.profile.label} profile to undo this.")
            val latest = session.vault.snapshot?.items?.firstOrNull { it.id == item.id } ?: throw UserError("${item.name} is no longer in the vault.")
            session.vault.save(latest.withField(app.sudopersona.persona.Fields.TRUSTED_SENDERS, before.field(app.sudopersona.persona.Fields.TRUSTED_SENDERS)))
            model.changed()
            model.message = "Flagging ${if (addresses.size == 1) addresses.first() else "them"} again."
        }
    }
    model.message = if (addresses.size == 1) "${addresses.first()} won't be flagged for ${item.name} again." else "${addresses.size} senders won't be flagged for ${item.name} again."
}
