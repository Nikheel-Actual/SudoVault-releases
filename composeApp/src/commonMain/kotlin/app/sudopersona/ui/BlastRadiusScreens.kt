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
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.NotificationsActive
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
import app.sudopersona.persona.Canary
import app.sudopersona.persona.ChainLink
import app.sudopersona.persona.RecoveryChain
import app.sudopersona.persona.canaryAlerts
import app.sudopersona.persona.twoFactor

/*
 * Two parts of the Audit tab. Blast Radius shows what can reset your accounts and how well each
 * link is protected. Canaries are aliases saved only here, so any mail to them means a break-in.
 */

/** Shows what each inbox can reset, with the relay accounts and the inbox's own login in between. */
@Composable
internal fun BlastRadiusPanel(model: AppModel) {
    model.revision // read again after a relay check or a vault change
    val scheme = MaterialTheme.colorScheme
    val chains = remember(model.revision) { model.personas.recoveryChains() }
    var showAll by remember { mutableStateOf(false) }
    Panel(Modifier.fillMaxWidth(), padding = 16.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.Hub, null, Modifier.size(20.dp), tint = scheme.onSurfaceVariant)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text("Blast Radius", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                Text(
                    if (chains.isEmpty()) "No logins with an email yet."
                    else "Every account can be reset by email. Whoever gets into one of these inboxes, or the relay account in front of it, can reset every account under it.",
                    fontSize = 12.5.sp,
                    color = scheme.onSurfaceVariant,
                )
            }
        }
        Column(Modifier.padding(top = if (chains.isEmpty()) 0.dp else 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            (if (showAll) chains else chains.take(5)).forEach { ChainCard(model, it) }
            if (chains.size > 5 && !showAll) Row { ActionButton(Icons.Outlined.ExpandMore, "Show ${chains.size - 5} More") { showAll = true } }
        }
    }
}

@Composable
private fun ChainCard(model: AppModel, c: RecoveryChain) {
    val scheme = MaterialTheme.colorScheme
    var open by remember { mutableStateOf(false) }
    val weak = (c.relayLinks + listOfNotNull(c.inboxLink)).any { it.login != null && (it.keyStoredHere || it.noTwoStep) }
    Panel(Modifier.fillMaxWidth(), padding = 12.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(c.headline(), fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp, color = if (weak) scheme.error else scheme.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(c.personas.joinToString(" · ") { (p, n) -> "${p.name} $n" }, fontSize = 12.sp, color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            SmallIcon(if (open) Icons.Outlined.ExpandMore else Icons.Outlined.ChevronRight, if (open) "Hide Chain" else "Show Chain") { open = !open }
        }
        if (open) Column(Modifier.padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            c.relayLinks.forEach { LinkRow(it, missing = "Its login isn't in this vault, so SudoVault can't see how it's protected.") }
            c.inboxLink?.let { LinkRow(it, missing = "Its login isn't in this vault (it may be in another profile, or nowhere).") }
            if (c.recovery.isNotEmpty()) Text(
                "Inbox recovered by: ${c.recovery.joinToString { it.display }}",
                fontSize = 12.5.sp,
            )
            if (c.inbox == null) Text(
                "Check Relays Now in the Audit tab asks Addy.io and SimpleLogin where they forward. For other relays, add the inbox under Settings › Relays › Forwards To.",
                fontSize = 12.sp,
                color = scheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun LinkRow(link: ChainLink, missing: String) {
    val scheme = MaterialTheme.colorScheme
    val login = link.login
    val (text, tone) = when {
        login == null -> missing to BadgeTone.NEUTRAL
        link.noTwoStep -> "${login.name}: no two-step login. Turn one on there." to BadgeTone.DANGER
        link.keyStoredHere -> "${login.name}: its two-step key is stored in this vault, next to its password." to BadgeTone.WARN
        else -> "${login.name}: ${login.twoFactor()?.label ?: "two-step login"}, key kept elsewhere." to BadgeTone.OK
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Badge(link.label, tone, width = 120.dp)
        Spacer(Modifier.width(8.dp))
        Text(text, fontSize = 12.5.sp, color = if (tone == BadgeTone.NEUTRAL) scheme.onSurfaceVariant else scheme.onSurface)
    }
}

/** Canary aliases are never given to any site, so any mail to one means someone read the vault or the relay account. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CanaryPanel(model: AppModel) {
    model.revision
    val scheme = MaterialTheme.colorScheme
    val svc = model.personas
    val canaries = svc.canaries
    val relays = svc.relays.filter { it.token.isNotBlank() && (it.kind == app.sudopersona.relay.RelayKind.ADDY || it.kind == app.sudopersona.relay.RelayKind.SIMPLELOGIN) }
    val alerts = canaryAlerts(canaries, svc.relays, svc.relayCheck).associateBy { it.canary.id }
    var deleting by remember { mutableStateOf<Canary?>(null) }
    Panel(Modifier.fillMaxWidth(), padding = 16.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.NotificationsActive, null, Modifier.size(20.dp), tint = if (alerts.values.any { !it.gone }) scheme.error else scheme.onSurfaceVariant)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text("Canaries", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                Text(
                    when {
                        relays.isEmpty() -> "Needs an Addy.io or SimpleLogin relay with an API token."
                        canaries.isEmpty() -> "A canary is an alias you never give to any site. It exists only in this vault and at the relay, so any mail to it means someone has read one of them."
                        alerts.values.any { !it.gone } -> "A canary got mail. See the High findings below."
                        svc.relayCheck == null -> "${canaries.size} canar${if (canaries.size == 1) "y" else "ies"}. They're checked with the relays above."
                        else -> "${canaries.size} canar${if (canaries.size == 1) "y" else "ies"}, all quiet."
                    },
                    fontSize = 12.5.sp,
                    color = scheme.onSurfaceVariant,
                )
            }
        }
        canaries.forEach { c ->
            val alert = alerts[c.id]
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(c.email, fontFamily = FontFamily.Monospace, fontSize = 12.5.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(svc.relays.firstOrNull { it.id == c.relayId }?.name ?: "Relay removed", fontSize = 12.sp, color = scheme.onSurfaceVariant)
                Spacer(Modifier.width(8.dp))
                when {
                    alert == null -> Badge(if (svc.relayCheck == null) "Not Checked" else "Quiet", if (svc.relayCheck == null) BadgeTone.NEUTRAL else BadgeTone.OK)
                    alert.gone -> Badge("Gone", BadgeTone.WARN)
                    else -> Badge("Got Mail", BadgeTone.DANGER)
                }
                SmallIcon(Icons.Outlined.Delete, "Delete Canary", tint = scheme.error) { deleting = c }
            }
        }
        if (relays.isNotEmpty()) FlowRow(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            relays.forEach { r ->
                ActionButton(Icons.Outlined.Add, if (relays.size == 1) "Add Canary" else "Add Canary at ${r.name}") {
                    model.run {
                        val c = model.personas.createCanary(r)
                        model.changed()
                        model.message = "Canary ${c.email} made at ${r.name}. Never use it anywhere."
                    }
                }
            }
        }
        if (canaries.isNotEmpty()) Text(
            "One canary per relay account is enough. Don't copy it anywhere: it only works while nobody but you has seen it.",
            fontSize = 11.5.sp,
            color = scheme.onSurfaceVariant,
        )
    }
    deleting?.let { c ->
        ConfirmDialog(
            "Delete Canary?",
            "${c.email}\n\nIt's deleted at its relay too, and stops watching for breaches.",
            confirm = "Delete Canary",
            onDismiss = { deleting = null },
        ) {
            deleting = null
            model.run {
                model.personas.deleteCanary(c)
                model.changed()
                model.message = "Deleted canary ${c.email}."
            }
        }
    }
}
