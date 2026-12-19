package app.sudopersona.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AssignmentInd
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.CreditCard
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Phone
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.sudopersona.persona.Account
import app.sudopersona.persona.InfoKind
import app.sudopersona.persona.Persona
import app.sudopersona.persona.RealInfo
import app.sudopersona.persona.RealInfoBook

internal fun InfoKind.icon(): ImageVector = when (this) {
    InfoKind.PHONE -> Icons.Outlined.Phone
    InfoKind.EMAIL -> Icons.Outlined.Email
    InfoKind.PAYMENT -> Icons.Outlined.CreditCard
    InfoKind.ADDRESS -> Icons.Outlined.Home
    InfoKind.NAME -> Icons.Outlined.Person
    InfoKind.ID_DOCUMENT -> Icons.Outlined.AssignmentInd
    InfoKind.OTHER -> Icons.Outlined.Info
}

/** Opens [account] in the Personas tab. */
private fun AppModel.openAccount(p: Persona, a: Account) {
    openPersona(p.id)
    profileId = p.profileOf(a)?.id
    accountId = a.id
}

/* ------------------------------------------------------------------ settings page */

/** Settings › Real Info: your real details, and which accounts have each one. */
@Composable
internal fun RealInfoSection(model: AppModel) {
    var editing by remember { mutableStateOf<RealInfo?>(null) }
    var open by remember { mutableStateOf<String?>(null) }
    var brokers by remember { mutableStateOf<RealInfo?>(null) }
    val scheme = MaterialTheme.colorScheme
    val book = model.personas.realInfo()
    SettingsSection(
        "Real Info",
        note = "Real details you've given to sites (your phone number, a family member's PayPal, your address), so you know where each one is. " +
            "Only a name and a short hint like ••42 are kept, never the full value. Stored encrypted in your vault.",
    ) {
        ActionButton(Icons.Outlined.Add, "Add Real Info") { editing = model.personas.newRealInfo("", InfoKind.PHONE, "") }
    }
    if (book.entries.isEmpty()) {
        Text("Nothing recorded yet. Add something like \"Real phone\", then link it from each account that has it.", color = scheme.onSurfaceVariant)
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        book.entries.forEach { e ->
            val holders = book.accountsWith(e.id, model.personas.personas)
            val personaCount = holders.map { it.first.id }.toSet().size
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                color = scheme.surface,
                border = BorderStroke(1.dp, scheme.outlineVariant),
            ) {
                Column {
                    Row(Modifier.padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(e.kind.icon(), null, Modifier.size(22.dp), tint = scheme.onSurfaceVariant)
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(e.label, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                            Text(listOfNotNull(e.kind.label, e.hint.ifBlank { null }).joinToString(" · "), fontSize = 12.5.sp, color = scheme.onSurfaceVariant)
                        }
                        when {
                            // Every row is the same width, so the buttons after it line up.
                            holders.isEmpty() -> Badge("Not linked", BadgeTone.NEUTRAL, width = 124.dp)
                            personaCount > 1 -> Badge("Links $personaCount personas", BadgeTone.DANGER, width = 124.dp)
                            else -> Badge(if (holders.size == 1) "1 account" else "${holders.size} accounts", BadgeTone.WARN, width = 124.dp)
                        }
                        Spacer(Modifier.width(4.dp))
                        // Each spot has a fixed width. The people-search spot stays empty for things those
                        // sites don't list (cards, IDs), so every row's label and buttons line up.
                        TextButton(onClick = { open = if (open == e.id) null else e.id }, modifier = Modifier.width(72.dp)) {
                            Text(if (open == e.id) "Hide" else "Where")
                        }
                        TextButton(onClick = { editing = e }, modifier = Modifier.width(64.dp)) { Text("Edit") }
                        Box(Modifier.width(104.dp), contentAlignment = Alignment.CenterStart) {
                            if (app.sudopersona.persona.Brokers.appliesTo(e.kind)) {
                                val due = model.brokerDueCount(e)
                                val tip = if (due > 0) "Data-broker opt-outs for ${e.label} · $due due" else "Data-broker opt-outs for ${e.label}"
                                Tip(tip) {
                                    TextButton(onClick = { brokers = e }) { Text(if (due > 0) "Brokers · $due" else "Brokers") }
                                }
                            }
                        }
                    }
                    if (open == e.id) {
                        HorizontalDivider(color = scheme.outlineVariant)
                        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                            if (holders.isEmpty()) Hint("No account has this right now.")
                            holders.forEach { (p, a) ->
                                Row(
                                    Modifier.fillMaxWidth().padding(vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        listOfNotNull(p.name, p.profileOf(a)?.name, a.name).joinToString(" › "),
                                        fontSize = 13.5.sp,
                                        modifier = Modifier.weight(1f),
                                    )
                                    TextButton(onClick = { model.openAccount(p, a) }) {
                                        Text("Open")
                                        Icon(Icons.Outlined.ChevronRight, null, Modifier.size(16.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    VaultAccountRealInfo(model)
    editing?.let { e -> RealInfoDialog(model, e, isNew = book.entry(e.id) == null, onClose = { editing = null }) }
    brokers?.let { e -> BrokerChecklistDialog(model, e) { brokers = null } }
}

/**
 * Real info on the vault account behind this profile (not on any persona's site account): its
 * email, recovery email, two-step phone, or the card that pays for it. Under Pseudonym rules each
 * one is a HIGH warning, because then the account itself leads back to you.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun VaultAccountRealInfo(model: AppModel) {
    val book = model.personas.realInfo()
    val links = book.vaultLinks
    val email = model.vault.account?.material?.email.orEmpty()
    var picking by remember { mutableStateOf(false) }
    val scheme = MaterialTheme.colorScheme
    SettingsSection(
        "This Vault's Bitwarden Account",
        note = "The account you sign in to for the ${model.active.label} profile${if (email.isNotBlank()) " ($email)" else ""} can lead back to you too. " +
            "Link any real detail it uses: its email, recovery email, 2FA phone, or the card paying for Premium." +
            if (model.active.rules == app.sudopersona.persona.RiskProfile.PSEUDONYM) " This profile follows Pseudonym rules, so each one shows as a high-risk finding in Audit." else "",
    ) {
        ActionButton(Icons.Outlined.Add, "Link Real Info") { picking = true }
    }
    if (links.isEmpty()) {
        Text("Nothing linked. If this account's email or phone is your real one, link it here.", color = scheme.onSurfaceVariant)
    } else {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            links.forEach { link ->
                val e = book.entry(link.infoId) ?: return@forEach
                var menu by remember(link) { mutableStateOf(false) }
                Box {
                    Surface(
                        onClick = { menu = true },
                        shape = RoundedCornerShape(16.dp),
                        color = if (link.active) scheme.surfaceContainerHigh else scheme.surface,
                        border = BorderStroke(1.dp, scheme.outlineVariant),
                    ) {
                        Row(Modifier.padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(e.kind.icon(), null, Modifier.size(16.dp), tint = scheme.onSurfaceVariant)
                            Spacer(Modifier.width(6.dp))
                            Text(
                                if (link.active) e.display else "${e.display} · removed ${prettyDate(link.removedAt.orEmpty())}",
                                fontSize = 13.sp,
                                color = if (link.active) scheme.onSurface else scheme.onSurfaceVariant,
                            )
                        }
                    }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text("Added ${prettyDate(link.addedAt)}", color = scheme.onSurfaceVariant, fontSize = 12.sp) }, onClick = {}, enabled = false)
                        if (link.active) DropdownMenuItem(text = { Text("Removed From Account") }, onClick = {
                            menu = false
                            model.run {
                                model.personas.markVaultInfoRemoved(e.id)
                                model.changed()
                            }
                        })
                        DropdownMenuItem(text = { Text("Unlink (No History)") }, onClick = {
                            menu = false
                            model.run {
                                model.personas.unlinkVaultInfo(e.id)
                                model.changed()
                            }
                        })
                    }
                }
            }
        }
    }
    if (picking) PickRealInfoDialog(
        model,
        title = "Link Real Info to This Vault",
        question = "Which of your real details does this vault's Bitwarden account use?",
        exclude = links.filter { it.active }.map { it.infoId }.toSet(),
        onClose = { picking = false },
        newKind = InfoKind.EMAIL,
    ) { e ->
        model.personas.linkVaultInfo(e.id)
        model.message = "Linked ${e.label} to this vault's Bitwarden account."
    }
}

/** Add or change one real-info entry. [onSaved] runs after it's saved (for example, to link it). */
@Composable
internal fun RealInfoDialog(model: AppModel, start: RealInfo, isNew: Boolean, onClose: () -> Unit, onSaved: suspend (RealInfo) -> Unit = {}) {
    var label by remember { mutableStateOf(start.label) }
    var kind by remember { mutableStateOf(start.kind) }
    var hint by remember { mutableStateOf(start.hint) }
    var confirmDelete by remember { mutableStateOf(false) }
    val scheme = MaterialTheme.colorScheme
    val save = {
        model.run {
            val e = RealInfoBook.validated(start.copy(label = label, kind = kind, hint = hint))
            model.personas.saveRealInfo(e)
            onSaved(e)
            model.changed()
            onClose()
        }
    }
    VaultDialog(
        title = if (isNew) "Add Real Info" else "Edit ${start.label}",
        onDismiss = onClose,
        actions = {
            if (!isNew) {
                DialogGhost("Delete", danger = true) { confirmDelete = true }
                Spacer(Modifier.weight(1f))
            }
            DialogPrimary(if (isNew) "Add" else "Save", enabled = !model.busy, onClick = save)
        },
    ) {
        VaultSelect("Type", InfoKind.entries.toList(), kind, { it.label }) { kind = it }
        VaultInput("Name", label, { label = it }, placeholder = "e.g. Real phone, Sister's PayPal")
        VaultInput("Hint (optional)", hint, { hint = it }, placeholder = "e.g. ••42 or s***@gmail", onSubmit = save)
        Text(
            "Just enough to recognise it, e.g. ••42 or moh***@hotmail.com. Never a full phone or card number.",
            fontSize = 12.sp,
            color = scheme.onSurfaceVariant,
        )
    }
    if (confirmDelete) ConfirmDialog(
        "Delete ${start.label}?",
        "Removes it and its links from every account, including their history.",
        confirm = "Delete",
        onDismiss = { confirmDelete = false },
    ) {
        confirmDelete = false
        model.run {
            model.personas.deleteRealInfo(start.id)
            model.changed()
            onClose()
        }
    }
}

/* ------------------------------------------------------------------ account section */

/**
 * "Real Info" on an account: the real details it has (tap one to mark it removed or unlink it),
 * and the history of removed ones. It's hidden when there's nothing to show. Details are added from
 * the account's New Item menu ([LinkRealInfoDialog]).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AccountRealInfo(model: AppModel, account: Account) {
    val book = model.personas.realInfo()
    val links = book.linksOf(account.id)
    val active = links.filter { it.active }
    val removed = links.filterNot { it.active }
    var showHistory by remember { mutableStateOf(false) }
    val scheme = MaterialTheme.colorScheme
    if (links.isEmpty()) return

    Column(Modifier.fillMaxWidth().padding(bottom = 18.dp)) {
        SectionLabel("Real Info", Modifier.padding(start = 2.dp, bottom = 8.dp))
        if (active.isEmpty()) {
            Hint("None now. Removed details are in the history below.")
        } else {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                active.forEach { link -> book.entry(link.infoId)?.let { e -> InfoChip(model, account, e, link.addedAt) } }
            }
        }
        if (removed.isNotEmpty()) {
            TextButton(onClick = { showHistory = !showHistory }) { Text(if (showHistory) "Hide History" else "History (${removed.size})") }
            if (showHistory) removed.forEach { link ->
                val e = book.entry(link.infoId) ?: return@forEach
                Text(
                    "${e.display}: added ${prettyDate(link.addedAt)}, removed ${prettyDate(link.removedAt.orEmpty())}",
                    fontSize = 12.5.sp,
                    color = scheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 4.dp, bottom = 2.dp),
                )
            }
        }
    }
}

/**
 * New Item › Real Info: link one of your saved real details to [account] with one tap, or save a
 * new one. A new one is linked right away and offered on other accounts after that.
 */
@Composable
internal fun LinkRealInfoDialog(model: AppModel, account: Account, onClose: () -> Unit) {
    val book = model.personas.realInfo()
    PickRealInfoDialog(
        model,
        title = "Add Real Info to ${account.name}",
        question = "Which of your real details does ${account.name} have?",
        exclude = book.linksOf(account.id).filter { it.active }.map { it.infoId }.toSet(),
        onClose = onClose,
    ) { e ->
        model.personas.linkInfo(account, e.id)
        model.message = "Linked ${e.label} to ${account.name}."
    }
}

/** Pick one saved real detail (or save a new one). [onPick] links it. */
@Composable
private fun PickRealInfoDialog(
    model: AppModel,
    title: String,
    question: String,
    exclude: Set<String>,
    onClose: () -> Unit,
    newKind: InfoKind = InfoKind.PHONE,
    onPick: suspend (RealInfo) -> Unit,
) {
    val book = model.personas.realInfo()
    val choices = book.entries.filter { it.id !in exclude }
    var creating by remember { mutableStateOf(choices.isEmpty()) }
    val scheme = MaterialTheme.colorScheme
    if (creating) {
        RealInfoDialog(model, remember { model.personas.newRealInfo("", newKind, "") }, isNew = true, onClose = onClose) { saved -> onPick(saved) }
        return
    }
    VaultDialog(
        title,
        onClose,
        actions = {
            DialogGhost("New Real Info…") { creating = true }
            Spacer(Modifier.weight(1f))
            DialogGhost("Cancel", onClick = onClose)
        },
    ) {
        Text(question, fontSize = 14.sp, color = scheme.onSurfaceVariant)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            choices.forEach { e ->
                Surface(
                    onClick = {
                        onClose()
                        model.run {
                            onPick(e)
                            model.changed()
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp),
                    color = scheme.surface,
                    border = BorderStroke(1.dp, scheme.outlineVariant),
                ) {
                    Row(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(e.kind.icon(), null, Modifier.size(20.dp), tint = scheme.onSurfaceVariant)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(e.label, fontWeight = FontWeight.Medium, fontSize = 14.sp)
                            Text(listOfNotNull(e.kind.label, e.hint.ifBlank { null }).joinToString(" · "), fontSize = 12.sp, color = scheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun InfoChip(model: AppModel, account: Account, e: RealInfo, addedAt: String) {
    var menu by remember { mutableStateOf(false) }
    val scheme = MaterialTheme.colorScheme
    Box {
        Surface(
            onClick = { menu = true },
            shape = RoundedCornerShape(16.dp),
            color = scheme.surfaceContainerHigh,
            border = BorderStroke(1.dp, scheme.outlineVariant),
        ) {
            Row(Modifier.padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(e.kind.icon(), null, Modifier.size(16.dp), tint = scheme.onSurfaceVariant)
                Spacer(Modifier.width(6.dp))
                Text(e.display, fontSize = 13.sp)
            }
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            DropdownMenuItem(text = { Text("Added ${prettyDate(addedAt)}", color = scheme.onSurfaceVariant, fontSize = 12.sp) }, onClick = {}, enabled = false)
            DropdownMenuItem(text = { Text("Removed From Site") }, onClick = {
                menu = false
                model.run {
                    model.personas.markInfoRemoved(account, e.id)
                    model.changed()
                    model.message = "Marked ${e.label} as removed from ${account.name}. It stays in this account's history."
                }
            })
            DropdownMenuItem(text = { Text("Unlink (No History)") }, onClick = {
                menu = false
                model.run {
                    model.personas.unlinkInfo(account, e.id)
                    model.changed()
                }
            })
        }
    }
}

private fun prettyDate(iso: String): String = iso.take(10).ifBlank { "?" }
