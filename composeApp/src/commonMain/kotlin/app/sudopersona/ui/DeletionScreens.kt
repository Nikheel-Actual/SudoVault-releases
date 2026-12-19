@file:OptIn(kotlin.time.ExperimentalTime::class)

package app.sudopersona.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.TaskAlt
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.sudopersona.bitwarden.VaultItem
import app.sudopersona.browser.BrowserChoice
import app.sudopersona.browser.BrowserPlatform
import app.sudopersona.core.UserError
import app.sudopersona.core.hostOf
import app.sudopersona.persona.AliasStatus
import app.sudopersona.persona.DeletionDifficulty
import app.sudopersona.persona.DeletionDirectory
import app.sudopersona.persona.DeletionStatus
import app.sudopersona.persona.daysSinceDeletionRequested
import app.sudopersona.persona.deletionOverdue
import app.sudopersona.persona.deletionRequestedAt
import app.sudopersona.persona.deletionStatus
import app.sudopersona.persona.withDeletionRequested
import app.sudopersona.persona.loginEmail
import app.sudopersona.platform.Platform
import kotlin.time.Clock

/*
 * Deleting the account at the site. The kill switch stops the mail; this closes the account.
 * Delete Account at Site links to the site's deletion page and marks that you asked.
 * Confirm Account Deleted writes it down and moves the login to the trash.
 */

internal fun DeletionDifficulty.tone(): BadgeTone = when (this) {
    DeletionDifficulty.EASY -> BadgeTone.OK
    DeletionDifficulty.MEDIUM, DeletionDifficulty.LIMITED -> BadgeTone.WARN
    DeletionDifficulty.HARD, DeletionDifficulty.IMPOSSIBLE -> BadgeTone.DANGER
}

internal fun DeletionStatus.tone(): BadgeTone = if (this == DeletionStatus.CONFIRMED) BadgeTone.NEUTRAL else BadgeTone.WARN

/** The site for [item]: its first web address, or else its account's website. */
private fun siteHost(model: AppModel, item: VaultItem): String? =
    item.uris.firstNotNullOfOrNull { hostOf(it) } ?: model.personas.accountOf(item)?.website?.let { hostOf(it) }

/** Shows where to delete the account at [item]'s site, and a button to mark that you asked. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DeleteAtSiteDialog(model: AppModel, item: VaultItem, browser: BrowserChoice, onClose: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val site = remember(item.id) { model.personas.deletionSiteFor(item) }
    val host = remember(item.id) { siteHost(model, item) }
    val alias = item.loginEmail()
    val readOnly = item.readOnlyReason
    fun open(url: String) = runCatching { BrowserPlatform.open(url, browser) }.onFailure { model.message = it.message }

    VaultDialog(
        "Delete Your Account at ${site?.name ?: host ?: item.name}",
        onClose,
        actions = {
            DialogGhost(if (readOnly == null) "Cancel" else "Close", onClick = onClose)
            if (readOnly == null) DialogPrimary("Mark Requested", enabled = !model.busy) {
                onClose()
                model.run {
                    model.personas.requestDeletion(item)
                    model.changed()
                    model.message = "Marked ${item.name}'s account deletion as requested. Once the site confirms, use Confirm Account Deleted."
                }
            }
        },
    ) {
        Text(
            "The kill switch stops this site's mail, but the account and what the site knows stay until you delete it there. " +
                "Delete it on the site, then mark it requested. When the site confirms it's gone, Confirm Account Deleted moves this login to the trash.",
            fontSize = 14.sp,
            color = scheme.onSurfaceVariant,
        )
        if (site != null) {
            site.level?.let { level ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Badge(level.label, level.tone())
                    Text(level.explanation, fontSize = 13.sp, modifier = Modifier.weight(1f))
                }
            }
            site.plainNotes?.let { Text(it, fontSize = 13.sp) }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                ActionButton(Icons.AutoMirrored.Outlined.OpenInNew, "Open Deletion Page") { open(site.url) }
                Text("Opens in ${browserLabel(browser)}, where this persona signs in.", fontSize = 12.sp, color = scheme.onSurfaceVariant)
            }
            val email = site.email?.takeIf { it.isNotBlank() }
            if (email != null) {
                Panel(Modifier.fillMaxWidth(), padding = 14.dp) {
                    Text("Deleted by email", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                    Text(email, fontFamily = FontFamily.Monospace, fontSize = 13.sp)
                    Text(
                        "Send it from ${alias ?: "the address this account uses"}, so they can find the account. Replace any XXXXXX with the details they ask for, and nothing more.",
                        fontSize = 12.sp,
                        color = scheme.onSurfaceVariant,
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        ActionButton(Icons.Outlined.ContentCopy, "Copy Address") {
                            Platform.copyPlain(email)
                            model.message = "Copied $email."
                        }
                        site.emailTemplate?.let { template ->
                            ActionButton(Icons.Outlined.ContentCopy, "Copy Message") {
                                Platform.copyPlain(template)
                                model.message = "Copied the deletion request."
                            }
                        }
                    }
                }
            }
        } else {
            Text(
                "${DeletionDirectory.SOURCE_NAME} has no entry for ${host ?: "this site"}. Look for “Delete account” or “Close account” in the site's settings, " +
                    "or ask its support. In the EU, the UK and California they must delete it when you ask.",
                fontSize = 13.sp,
            )
            if (host != null) ActionButton(Icons.AutoMirrored.Outlined.OpenInNew, "Open $host") { open(item.uris.firstOrNull { hostOf(it) == host } ?: "https://$host") }
        }
        if (readOnly != null) Hint("SudoVault can't record the request on this login ($readOnly). Delete the account at the site, then move the login to the trash.")
        Text("Deletion pages from ${DeletionDirectory.SOURCE_NAME} (justdeleteme.xyz).", fontSize = 11.5.sp, color = scheme.onSurfaceVariant)
    }
}

/** Shown under a login after you asked the site to delete the account: how long ago, and what to do next. */
@Composable
internal fun DeletionRecord(model: AppModel, item: VaultItem, browser: BrowserChoice, onConfirm: () -> Unit) {
    if (item.deletionStatus() != DeletionStatus.REQUESTED) return
    val scheme = MaterialTheme.colorScheme
    val now = Clock.System.now()
    val days = item.daysSinceDeletionRequested(now)
    val overdue = item.deletionOverdue(now)
    Panel(Modifier.fillMaxWidth(), padding = 14.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Account deletion requested", fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = if (overdue) scheme.error else scheme.onSurface)
                Text(
                    listOfNotNull(
                        item.deletionRequestedAt()?.take(10),
                        days?.let { if (it == 0) "today" else if (it == 1) "1 day ago" else "$it days ago" },
                    ).joinToString(" · ") +
                        if (overdue) ". No confirmation yet: try signing in to check it's gone, or chase the site." else ". Confirm once the site says it's gone.",
                    fontSize = 12.5.sp,
                    color = scheme.onSurfaceVariant,
                )
            }
            SmallIcon(Icons.Outlined.Close, "Withdraw Deletion Request") { withdrawDeletionWithUndo(model, item) }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            val site = remember(item.id) { model.personas.deletionSiteFor(item) }
            if (site != null) ActionButton(Icons.AutoMirrored.Outlined.OpenInNew, "Open Deletion Page") {
                runCatching { BrowserPlatform.open(site.url, browser) }.onFailure { model.message = it.message }
            }
            ActionButton(Icons.Outlined.TaskAlt, "Confirm Account Deleted", onClick = onConfirm)
        }
    }
}

/** Asks first, then marks the account deleted and moves the login to the trash. Undo brings it back. */
@Composable
internal fun ConfirmDeletionDialog(model: AppModel, item: VaultItem, relayName: String?, onClose: () -> Unit) {
    val aliasActive = AliasStatus.of(item) == AliasStatus.ACTIVE
    var deactivate by remember { mutableStateOf(aliasActive) }
    VaultDialog(
        "Has ${item.name}'s Account Been Deleted?",
        onClose,
        actions = {
            DialogGhost("Cancel", onClick = onClose)
            DialogDanger("Confirm & Move to Trash", enabled = !model.busy) {
                onClose()
                confirmDeletionWithUndo(model, item, relayName, deactivate && aliasActive)
            }
        },
    ) {
        Text(
            "Confirm only once the site has deleted it: it told you so by email or on screen, or you can no longer sign in. " +
                "SudoVault records the date on the login and moves it to the trash (restore it from Trash within 30 days).",
            fontSize = 14.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (aliasActive) VaultCheck(deactivate, "Deactivate its alias ${item.loginEmail().orEmpty()} too (nothing should mail it now)") { deactivate = it }
    }
}

private fun confirmDeletionWithUndo(model: AppModel, item: VaultItem, relayName: String?, deactivate: Boolean) = model.run {
    val session = model.session // Undo works on this profile, even if you've switched to another one by then
    val atRelay = session.personas.confirmDeletion(item, deactivate)
    model.changed()
    model.undo = {
        model.run {
            if (!session.isUnlocked) throw UserError("Unlock your ${session.profile.label} profile to restore ${item.name}; it's in its trash.")
            val back = session.personas.undoConfirmDeletion(item)
            if (deactivate) session.personas.revive(back)
            session.personas.load()
            model.changed()
            model.message = "Restored ${item.name}; its deletion is back to requested." + if (deactivate) " Alias turned back on." else ""
        }
    }
    model.message = "Recorded ${item.name}'s account as deleted and moved the login to the trash." + when {
        !deactivate -> ""
        atRelay -> " Alias deactivated at ${relayName ?: "the relay"}."
        else -> " Alias marked deactivated; ${relayName ?: "this relay"} has no API for it, so turn it off there yourself."
    }
}

internal fun withdrawDeletionWithUndo(model: AppModel, item: VaultItem) = model.run {
    val session = model.session
    val requestedAt = item.deletionRequestedAt()
    session.personas.withdrawDeletion(item)
    model.changed()
    model.undo = {
        model.run {
            if (!session.isUnlocked) throw UserError("Unlock your ${session.profile.label} profile to undo this.")
            val latest = session.vault.snapshot?.items?.firstOrNull { it.id == item.id } ?: throw UserError("${item.name} is no longer in the vault.")
            session.vault.save(latest.withDeletionRequested(requestedAt ?: Clock.System.now().toString()))
            model.changed()
            model.message = "${item.name}'s deletion request is back."
        }
    }
    model.message = "Withdrew ${item.name}'s deletion request."
}
