package app.sudopersona.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.Search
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.sudopersona.bitwarden.VaultItem
import app.sudopersona.core.hostOf
import app.sudopersona.persona.AliasStatus
import app.sudopersona.persona.deletionConfirmedAt
import app.sudopersona.persona.searchVault

/* ------------------------------------------------------------------ search */

/** The search box, in the top bar on wide windows or above the content on narrow ones. Esc or ✕ clears it. */
@Composable
internal fun SearchBox(model: AppModel) {
    VaultInput(
        null,
        model.searchQuery,
        { model.searchQuery = it },
        placeholder = "Search personas, profiles, accounts and items",
        trailing = {
            if (model.searchQuery.isEmpty()) Icon(Icons.Outlined.Search, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            else SmallIcon(Icons.Outlined.Close, "Clear Search") { model.searchQuery = "" }
        },
    )
}

@Composable
internal fun SearchResults(model: AppModel) {
    val svc = model.personas
    val hits = remember(model.searchQuery, model.revision) {
        searchVault(svc.personas, svc::itemsFor, svc::personaLevelItems, model.searchQuery)
    }
    val scheme = MaterialTheme.colorScheme
    Page("Search", subtitle = if (hits.isEmpty()) "Nothing matches \"${model.searchQuery.trim()}\"." else "${hits.size} result${if (hits.size == 1) "" else "s"} for \"${model.searchQuery.trim()}\".") {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            hits.forEach { hit ->
                Panel(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { model.openHit(hit) }, padding = 12.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        when {
                            hit.item != null -> SiteTile(hit.item.name, 34.dp, site = hit.item.uris.firstOrNull()?.let { hostOf(it) })
                            hit.account != null -> SiteTile(hit.account.name, 34.dp, site = hit.account.website.ifBlank { null })
                            hit.profile != null -> ProfileAvatar(hit.persona, hit.profile, 34.dp)
                            else -> PersonaAvatar(hit.persona, 34.dp)
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(hit.title, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            val where = listOfNotNull(hit.persona.name.takeIf { hit.profile != null || hit.item != null }, hit.profile?.name.takeIf { hit.account != null }, hit.account?.name.takeIf { hit.item != null }).joinToString(" › ")
                            val detail = hit.item?.let { subtitleOf(it) }
                            val line = listOfNotNull(where.ifBlank { null }, detail).joinToString(" · ")
                            if (line.isNotBlank()) Text(line, fontSize = 12.sp, color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Badge(
                            when {
                                hit.item != null -> hit.item.type.label
                                hit.account != null -> "Account"
                                hit.profile != null -> "Profile"
                                else -> "Persona"
                            },
                            BadgeTone.NEUTRAL,
                        )
                        Icon(Icons.Outlined.ChevronRight, null, Modifier.size(18.dp), tint = scheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

private fun subtitleOf(i: VaultItem): String? =
    i.username?.takeIf { it.isNotBlank() } ?: i.uris.firstOrNull()?.let { hostOf(it) } ?: i.card?.brand

/* ------------------------------------------------------------------ password history */

/** A login's old passwords, folded away at first. Showing or copying one asks for the master password if needed. */
@Composable
internal fun PasswordHistoryField(model: AppModel, item: VaultItem, guard: (() -> Unit) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val scheme = MaterialTheme.colorScheme
    val n = item.passwordHistory.size
    FieldRow("History", {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(if (n == 1) "1 earlier password" else "$n earlier passwords", fontSize = 13.sp, color = scheme.onSurfaceVariant)
            if (open) item.passwordHistory.forEach { h ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(h.password, fontSize = 13.sp, fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace)
                        Text("Used until ${h.lastUsedDate.replace('T', ' ').take(16)}", fontSize = 11.sp, color = scheme.onSurfaceVariant)
                    }
                    SmallIcon(Icons.Outlined.ContentCopy, "Copy (auto-clears)") {
                        guard {
                            app.sudopersona.platform.Platform.copySecret(h.password, model.clipboardClearSeconds)
                            model.message = "Old password copied; clears in ${model.clipboardClearSeconds}s."
                        }
                    }
                }
            }
        }
    }) {
        SmallIcon(if (open) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility, if (open) "Hide History" else "Show History") {
            if (open) open = false else guard { open = true }
        }
    }
}

/* ------------------------------------------------------------------ trash */

/**
 * "Move to trash" for one item. It happens right away, with an Undo button (no "are you sure?",
 * since it can be brought back). A working alias is turned off at the same time. Undo brings
 * back the item and turns the alias on again.
 */
internal fun trashItemWithUndo(model: AppModel, item: VaultItem, relayName: String?) {
    val aliasActive = AliasStatus.of(item) == AliasStatus.ACTIVE
    model.run {
        val session = model.session // Undo works on this profile, even if you've switched to another one by then
        val atRelay = session.personas.trashItem(item, aliasActive)
        model.changed()
        model.undo = {
            model.run {
                if (!session.isUnlocked) throw app.sudopersona.core.UserError("Unlock your ${session.profile.label} profile to restore ${item.name}; it's in its trash.")
                session.vault.restore(item)
                session.personas.load()
                // Items the app can't change (like passkeys) never had their status changed, so there's nothing to turn back on.
                val revive = aliasActive && item.readOnlyReason == null
                if (revive) session.vault.snapshot?.items?.firstOrNull { it.id == item.id }?.let { session.personas.revive(it) }
                model.changed()
                model.message = "Restored ${item.name}." + if (revive) " Alias turned back on." else ""
            }
        }
        model.message = "Moved ${item.name} to the trash." + when {
            !aliasActive -> ""
            atRelay -> " Alias deactivated at ${relayName ?: "the relay"}."
            else -> " Alias marked deactivated; ${relayName ?: "this relay"} has no API for it, so turn it off there yourself."
        }
    }
}

@Composable
internal fun TrashTab(model: AppModel) {
    val items = model.personas.trashed()
    var purging by remember { mutableStateOf<VaultItem?>(null) }
    var emptying by remember { mutableStateOf(false) }
    val scheme = MaterialTheme.colorScheme
    Page(
        "Trash",
        subtitle = "Deleted items stay here until you delete them for good (Bitwarden cloud also empties the trash after 30 days). Restoring puts an item back where it was.",
        actions = { if (items.isNotEmpty()) ActionButton(Icons.Outlined.DeleteForever, "Empty Trash", danger = true) { emptying = true } },
    ) {
        if (items.isEmpty()) Hint("The trash is empty.")
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items.forEach { item ->
                Panel(Modifier.fillMaxWidth(), padding = 12.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        SiteTile(item.name, 34.dp, site = item.uris.firstOrNull()?.let { hostOf(it) })
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(item.name.ifBlank { item.type.label }, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            val deleted = item.deletedDate?.let { "deleted ${it.replace('T', ' ').take(16)}" }
                            Text(
                                listOfNotNull(model.personas.locationOf(item), deleted, item.deletionConfirmedAt()?.let { "account deleted at site ${it.take(10)}" }).joinToString(" · "),
                                fontSize = 12.sp,
                                color = scheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Badge(item.type.label, BadgeTone.NEUTRAL)
                        Spacer(Modifier.width(4.dp))
                        SmallIcon(Icons.Outlined.Restore, "Restore") {
                            model.run {
                                val restored = model.vault.restore(item)
                                model.changed()
                                val alias = AliasStatus.of(restored)
                                model.message = "Restored ${restored.name}." +
                                    if (alias != null && alias != AliasStatus.ACTIVE) " Its alias is still ${AliasStatus.label(alias).lowercase()}; reactivate it from the item if you need it." else ""
                            }
                        }
                        SmallIcon(Icons.Outlined.DeleteForever, "Delete Forever", tint = scheme.error) { purging = item }
                    }
                }
            }
        }
    }
    purging?.let { item ->
        ConfirmDialog(
            "Delete ${item.name} Forever?",
            "The item and its attachments are deleted from your vault on every device. This can't be undone." +
                if (AliasStatus.of(item) == AliasStatus.ACTIVE) "\n\nIts alias is still active at the relay; deleting the item doesn't change that." else "",
            confirm = "Delete Forever",
            onDismiss = { purging = null },
        ) {
            purging = null
            model.run {
                model.vault.purge(item)
                model.changed()
                model.message = "Deleted ${item.name} permanently."
            }
        }
    }
    if (emptying) ConfirmDialog(
        "Empty the Trash?",
        "Permanently deletes ${items.size} item(s) and their attachments on every device. This can't be undone.",
        confirm = "Empty Trash",
        onDismiss = { emptying = false },
    ) {
        emptying = false
        model.run {
            val failed = mutableListOf<String>()
            items.forEach { runCatching { model.vault.purge(it) }.onFailure { e -> failed += "${it.name}: ${e.message}" } }
            model.changed()
            model.message = if (failed.isEmpty()) "Trash emptied." else "Couldn't delete ${failed.size} item(s): ${failed.first()}"
        }
    }
}
