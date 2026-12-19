@file:OptIn(kotlin.time.ExperimentalTime::class)

package app.sudopersona.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.sudopersona.persona.Broker
import app.sudopersona.persona.Brokers
import app.sudopersona.persona.DueReason
import app.sudopersona.persona.OptOutStatus
import app.sudopersona.persona.RealInfo
import app.sudopersona.persona.Region
import app.sudopersona.persona.due
import app.sudopersona.persona.nextDueDate
import app.sudopersona.platform.Platform
import kotlin.time.Clock

/**
 * A checklist of people-search sites to remove one piece of real info from. The app never contacts
 * these sites. Open takes you to the removal page, and you write down what happened. After
 * [Broker.recheckDays] a removal comes back to check again, because these sites often list people again.
 */
@Composable
internal fun BrokerChecklistDialog(model: AppModel, info: RealInfo, onClose: () -> Unit) {
    val book = model.personas.realInfo()
    val now = Clock.System.now()
    val scheme = MaterialTheme.colorScheme
    var adding by remember { mutableStateOf(false) }
    val region = book.region
    val shown = book.regionBrokers
    val records = shown.associateWith { book.optOut(info.id, it.id) }
    val done = records.values.count { it != null && it.status != OptOutStatus.REQUESTED }
    val due = records.count { (b, o) -> o?.due(b, now) != null }
    val builtInHere = shown.any { !it.custom }

    VaultDialog(
        title = "Data Brokers: ${info.label}",
        onDismiss = onClose,
        actions = {
            DialogGhost("Add Broker") { adding = true }
            Spacer(Modifier.weight(1f))
            DialogPrimary("Done", onClick = onClose)
        },
    ) {
        Text(
            "Data brokers and people-search sites sell profiles built from your name, address, phone and email. For each one: open its " +
                "opt-out page or send it an erasure request, then mark it here. SudoVault never contacts a broker for you. Removals come " +
                "back up for a check after ${Brokers.RECHECK_DAYS} days, because brokers often re-list people.",
            fontSize = 12.5.sp,
            color = scheme.onSurfaceVariant,
        )
        VaultSelect(
            "Where You Live",
            listOf<Region?>(null) + Region.entries,
            region,
            { it?.label ?: "Choose your country or region" },
        ) { r ->
            model.run {
                model.personas.setBrokerRegion(r)
                model.changed()
            }
        }
        // The letter works anywhere. It's the main way when there are no removal pages listed.
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                region?.law?.let { "Erasure request citing ${it.substringBefore(",")}." }
                    ?: "Erasure request: a plain letter asking a company to delete your data.",
                fontSize = 12.5.sp,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = {
                Platform.copyPlain(Brokers.erasureRequest(region))
                model.message = "Erasure request copied. Fill in the [brackets] and send it to the company's privacy email or form."
            }) { Text("Copy Letter") }
        }
        if (shown.isNotEmpty()) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Badge("$done of ${shown.size} done", if (done == shown.size) BadgeTone.OK else BadgeTone.NEUTRAL)
                if (due > 0) Badge("$due due", BadgeTone.WARN)
            }
            Column {
                shown.forEachIndexed { i, b ->
                    if (i > 0) HorizontalDivider(color = scheme.outlineVariant)
                    BrokerRow(model, info, b, now)
                }
            }
        }
        Text(
            when {
                region == null -> "The built-in list covers large US brokers. Choose where you live to see what applies to you."
                !builtInHere -> "SudoVault has no built-in brokers for ${region.label} yet. Add the ones you find with Add Broker, " +
                    "and send each an erasure request. Search for \"data broker\" or \"people search\" along with your country to find them."
                region == Region.US -> "In California, one request through the state's DROP portal reaches every registered broker. " +
                    "For many more US brokers, see the community opt-out list."
                else -> "Add any other broker you find with Add Broker."
            },
            fontSize = 12.sp,
            color = scheme.onSurfaceVariant,
        )
        if (region == null || region == Region.US) Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            TextButton(onClick = { Platform.openExternal(Brokers.CALIFORNIA_DROP_URL) }) { Text("California DROP") }
            TextButton(onClick = { Platform.openExternal(Brokers.MORE_BROKERS_URL) }) { Text("More US Brokers") }
        }
    }
    if (adding) AddBrokerDialog(model) { adding = false }
}

@Composable
private fun BrokerRow(model: AppModel, info: RealInfo, b: Broker, now: kotlin.time.Instant) {
    val scheme = MaterialTheme.colorScheme
    val o = model.personas.realInfo().optOut(info.id, b.id)
    val due = o?.due(b, now)
    var menu by remember { mutableStateOf(false) }
    var confirmRemove by remember { mutableStateOf(false) }
    fun mark(status: OptOutStatus?, message: String) = model.run {
        model.personas.setOptOut(info.id, b.id, status)
        model.changed()
        model.message = message
    }

    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(b.name, fontWeight = FontWeight.Medium, fontSize = 14.sp)
            val detail = when {
                o == null -> b.needs
                due == DueReason.FOLLOW_UP -> "Requested ${o.since.take(10)}. Check whether they acted on it."
                due == DueReason.RECHECK -> "Last checked ${o.checkedAt.take(10)}. Check again that you're not re-listed."
                o.status == OptOutStatus.REQUESTED -> "Requested ${o.since.take(10)}. Follow up from ${o.nextDueDate(b)}."
                else -> "Checked ${o.checkedAt.take(10)}. Next check ${o.nextDueDate(b)}."
            }
            if (detail.isNotBlank()) Text(detail, fontSize = 12.sp, color = scheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(8.dp))
        when {
            due != null -> Badge("Due", BadgeTone.WARN, width = 92.dp)
            o == null -> Badge("To Do", BadgeTone.NEUTRAL, width = 92.dp)
            o.status == OptOutStatus.REQUESTED -> Badge("Requested", BadgeTone.WARN, width = 92.dp)
            else -> Badge(o.status.label, BadgeTone.OK, width = 92.dp)
        }
        Spacer(Modifier.width(4.dp))
        SmallIcon(Icons.AutoMirrored.Outlined.OpenInNew, "Open ${b.name}'s opt-out page") { Platform.openExternal(b.url) }
        Box {
            SmallIcon(Icons.Outlined.MoreVert, "Mark ${b.name}") { menu = true }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                @Composable
                fun entry(text: String, action: () -> Unit) = DropdownMenuItem(text = { Text(text) }, onClick = { menu = false; action() })
                // Picking the same status again means "checked again today". The start date stays.
                entry(if (o?.status == OptOutStatus.REQUESTED) "Requested Again" else "Opt-Out Requested") {
                    mark(OptOutStatus.REQUESTED, "Marked ${b.name} as requested. You'll be reminded to follow up in ${Brokers.FOLLOW_UP_DAYS} days.")
                }
                entry(if (o?.status == OptOutStatus.REMOVED) "Checked: Still Removed" else "Removed") {
                    mark(OptOutStatus.REMOVED, "${b.name}: removed. You'll be reminded to check again in ${b.recheckDays} days.")
                }
                entry(if (o?.status == OptOutStatus.NOT_LISTED) "Checked: Still Not Listed" else "Not Listed") {
                    mark(OptOutStatus.NOT_LISTED, "${b.name}: not listed. You'll be reminded to check again in ${b.recheckDays} days.")
                }
                if (o != null) {
                    HorizontalDivider()
                    entry("Listed Again (Back to To Do)") { mark(null, "${b.name} is back on your to-do list.") }
                }
                if (b.custom) {
                    HorizontalDivider()
                    DropdownMenuItem(
                        text = { Text("Remove Broker", color = scheme.error) },
                        onClick = { menu = false; confirmRemove = true },
                    )
                }
            }
        }
    }
    if (confirmRemove) ConfirmDialog(
        "Remove ${b.name}?",
        "Takes it off the list, with what you recorded for it on every real-info entry.",
        confirm = "Remove",
        onDismiss = { confirmRemove = false },
    ) {
        confirmRemove = false
        model.run {
            model.personas.removeBroker(b.id)
            model.changed()
        }
    }
}

/** Add a people-search site that isn't on the built-in list: its name, removal page and what it asks for. */
@Composable
private fun AddBrokerDialog(model: AppModel, onClose: () -> Unit) {
    var name by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    var needs by remember { mutableStateOf("") }
    val save = {
        model.run {
            model.personas.addBroker(name, url, needs)
            model.changed()
            onClose()
        }
    }
    VaultDialog(
        title = "Add Broker",
        onDismiss = onClose,
        dirty = name.isNotBlank() || url.isNotBlank(),
        actions = {
            DialogGhost("Cancel", onClick = onClose)
            DialogPrimary("Add", enabled = !model.busy, onClick = save)
        },
    ) {
        VaultInput("Name", name, { name = it }, placeholder = "e.g. FastPeopleSearch")
        VaultInput("Opt-Out Page", url, { url = it }, placeholder = "https://example.com/optout", keyboard = androidx.compose.ui.text.input.KeyboardType.Uri)
        VaultInput("What It Asks For (Optional)", needs, { needs = it }, placeholder = "e.g. Listing URL and an email to confirm", onSubmit = save)
        Text("It's added to the checklist for every piece of real info in this vault.", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** How many removals are due for this real info, to show as a number next to it. */
internal fun AppModel.brokerDueCount(info: RealInfo): Int = personas.optOutsDue().count { it.info.id == info.id }
