package app.sudopersona.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Edit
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.sudopersona.persona.InfoKind
import app.sudopersona.persona.Messenger
import app.sudopersona.persona.MessagingId
import app.sudopersona.persona.Persona
import app.sudopersona.persona.Profile
import app.sudopersona.persona.RealInfo
import app.sudopersona.platform.Platform

/**
 * "Messaging" in the persona panel: the persona's chat app usernames and addresses, each with a
 * copy button. Retired ones are kept as history, hidden until you ask to see them.
 */
@Composable
internal fun MessagingSection(model: AppModel, p: Persona) {
    val scheme = MaterialTheme.colorScheme
    val book = model.personas.messaging(p)
    var editing by remember { mutableStateOf<MessagingId?>(null) }
    var showRetired by remember { mutableStateOf(false) }
    editing?.let { start -> MessagingDialog(model, p, start, isNew = book.ids.none { it.id == start.id }) { editing = null } }
    val active = book.sorted.filter { it.active }
    val retired = book.sorted.filterNot { it.active }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SectionLabel("Messaging", Modifier.weight(1f).padding(start = 2.dp))
            SmallIcon(Icons.Outlined.Add, "Add Messaging Identity") { editing = model.personas.newMessagingId(Messenger.SIGNAL) }
        }
        if (active.isEmpty()) {
            Text(
                "No messaging identities yet. Record ${p.name}'s Signal username, SimpleX address or Matrix ID so you always hand out the right one.",
                fontSize = 12.5.sp,
                color = scheme.onSurfaceVariant,
            )
        }
        active.forEach { m -> MessagingRow(model, p, m) { editing = m } }
        if (retired.isNotEmpty()) {
            TextButton(onClick = { showRetired = !showRetired }, modifier = Modifier.padding(start = 0.dp)) {
                Text(if (showRetired) "Hide Retired" else "${retired.size} Retired", fontSize = 12.sp)
            }
            if (showRetired) retired.forEach { m -> MessagingRow(model, p, m) { editing = m } }
        }
    }
}

@Composable
private fun MessagingRow(model: AppModel, p: Persona, m: MessagingId, onEdit: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val profile = m.profileId?.let { id -> p.profiles.firstOrNull { it.id == id } }
    val dim = if (m.active) scheme.onSurface else scheme.onSurfaceVariant
    Row(verticalAlignment = Alignment.CenterVertically) {
        // Every app's label is the same width, so the names line up.
        Badge(m.app.label, if (m.active) BadgeTone.NEUTRAL else BadgeTone.WARN, width = 72.dp)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(m.shortHandle, fontSize = 13.sp, fontFamily = FontFamily.Monospace, color = dim, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val sub = listOfNotNull(
                m.displayName.ifBlank { null },
                profile?.name,
                m.retiredAt?.let { "Retired ${it.take(10)}" },
            ).joinToString(" · ")
            if (sub.isNotEmpty()) Text(sub, fontSize = 11.5.sp, color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (m.active) SmallIcon(Icons.Outlined.ContentCopy, "Copy ${m.app.handleLabel}") {
            Platform.copyPlain(m.handle)
            model.message = "${m.app.label} ${m.app.handleLabel.lowercase()} copied."
        }
        SmallIcon(Icons.Outlined.Edit, "Edit") { onEdit() }
    }
}

/** Add or change one chat identity: the app, the name, who it belongs to, and what it was signed up with. */
@Composable
private fun MessagingDialog(model: AppModel, p: Persona, start: MessagingId, isNew: Boolean, onClose: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    var m by remember { mutableStateOf(start) }
    var confirmDelete by remember { mutableStateOf(false) }
    // Real info it could be signed up with, like a phone number or an email.
    val infoChoices: List<RealInfo?> = listOf<RealInfo?>(null) + model.personas.realInfo().entries.filter {
        when (m.app) {
            Messenger.SIGNAL -> it.kind == InfoKind.PHONE
            Messenger.MATRIX -> it.kind == InfoKind.PHONE || it.kind == InfoKind.EMAIL
            Messenger.SIMPLEX -> false
        }
    }
    val profileChoices: List<Profile?> = listOf<Profile?>(null) + p.profiles
    val save: (MessagingId, String) -> Unit = { next, done ->
        model.run {
            model.personas.saveMessagingId(p, next)
            model.changed()
            onClose()
            model.message = done
        }
    }
    VaultDialog(
        title = if (isNew) "Messaging Identity for ${p.name}" else "Edit ${start.app.label} Identity",
        onDismiss = onClose,
        dirty = m != start,
        actions = {
            if (!isNew) {
                DialogGhost("Delete", danger = true) { confirmDelete = true }
                if (start.active) {
                    DialogGhost("Retire") {
                        model.run {
                            model.personas.retireMessagingId(p, m)
                            model.changed()
                            onClose()
                            model.message = "${m.app.label} ${m.shortHandle} retired."
                        }
                    }
                } else {
                    DialogGhost("Restore") { save(m.copy(retiredAt = null), "${m.app.label} ${m.shortHandle} restored.") }
                }
            }
            DialogPrimary("Save", enabled = !model.busy && m.handle.isNotBlank()) { save(m, "${m.app.label} identity saved.") }
        },
    ) {
        if (isNew) {
            VaultSelect("App", Messenger.entries, m.app, { it.label }) { app ->
                m = m.copy(app = app, realInfoId = null, numberHidden = false)
            }
        }
        Text(m.app.help, fontSize = 12.5.sp, color = scheme.onSurfaceVariant)
        VaultInput(
            m.app.handleLabel,
            m.handle,
            { m = m.copy(handle = it) },
            placeholder = m.app.placeholder,
            mono = true,
            minLines = if (m.app == Messenger.SIMPLEX) 3 else 1,
        )
        VaultInput("Display Name", m.displayName, { if (it.length <= 60) m = m.copy(displayName = it) }, placeholder = "What contacts see, e.g. ${p.name}")
        if (p.profiles.isNotEmpty()) {
            VaultSelect("Used For", profileChoices, profileChoices.firstOrNull { it?.id == m.profileId }, { it?.name ?: "All of ${p.name}" }) {
                m = m.copy(profileId = it?.id)
            }
        }
        if (m.app != Messenger.SIMPLEX) {
            if (infoChoices.size > 1) {
                VaultSelect(
                    if (m.app == Messenger.SIGNAL) "Registered With (Real Number)" else "Registered With (Real Info)",
                    infoChoices,
                    infoChoices.firstOrNull { it?.id == m.realInfoId },
                    { it?.display ?: "None of my real info" },
                ) { m = m.copy(realInfoId = it?.id) }
            }
            if (m.realInfoId == null) {
                VaultInput(
                    "Registered With",
                    m.registeredWith,
                    { if (it.length <= 80) m = m.copy(registeredWith = it) },
                    placeholder = if (m.app == Messenger.SIGNAL) "e.g. Persona VoIP ••17" else "e.g. the persona's alias",
                )
            }
        }
        if (m.app == Messenger.SIGNAL) {
            VaultCheck(m.numberHidden, "Phone number set to Nobody (can't be seen or used to find me)") { m = m.copy(numberHidden = it) }
        }
        VaultInput("Note", m.note, { if (it.length <= 300) m = m.copy(note = it) }, placeholder = "Who has it, which device it's on…", minLines = 2)
        Text("Saved encrypted in your vault. The audit flags an identity shared by two personas, or real info behind one.", fontSize = 12.sp, color = scheme.onSurfaceVariant)
    }
    if (confirmDelete) ConfirmDialog(
        "Delete ${start.app.label} ${start.shortHandle}?",
        "Removes it from SudoVault, history included. To keep a record of an identity you stopped using, Retire it instead. Nothing changes in ${start.app.label}.",
        confirm = "Delete",
        onDismiss = { confirmDelete = false },
    ) {
        confirmDelete = false
        model.run {
            model.personas.deleteMessagingId(p, start)
            model.changed()
            onClose()
            model.message = "${start.app.label} identity deleted."
        }
    }
}
