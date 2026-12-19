package app.sudopersona.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.sudopersona.persona.BurnReport
import app.sudopersona.persona.KillMode
import app.sudopersona.persona.Persona
import app.sudopersona.persona.Profile
import app.sudopersona.persona.burnChecklist
import app.sudopersona.platform.Platform

private fun count(n: Int, one: String, many: String = one + "s") = "$n ${if (n == 1) one else many}"

/**
 * Burn Persona: shows what will happen and asks you to type the persona's name. Then it turns off
 * every alias, puts every account on the deletion to-do list, and lists what's left to do by hand.
 */
@Composable
internal fun BurnDialog(model: AppModel, p: Persona, profile: Profile? = null, onClose: () -> Unit) {
    /** The name you must type to confirm. When burning just one profile, it's the profile's name. */
    val name = profile?.name ?: p.name
    val scope = profile?.let { "${p.name} › ${it.name}" } ?: p.name
    val scheme = MaterialTheme.colorScheme
    var mode by remember { mutableStateOf(KillMode.DEACTIVATE) }
    var markDeletion by remember { mutableStateOf(true) }
    var typed by remember { mutableStateOf("") }
    var report by remember { mutableStateOf<BurnReport?>(null) }

    report?.let { r ->
        val text = remember(r) { burnChecklist(r) { model.personas.deletionSiteFor(it) } }
        VaultDialog(
            "Burned $scope",
            onClose,
            actions = {
                DialogGhost("Copy Checklist") {
                    Platform.copyPlain(text)
                    model.message = "Checklist copied."
                }
                DialogPrimary("Done", onClick = onClose)
            },
        ) {
            Text(
                "Keep this checklist: SudoVault can't cancel cards, phone numbers or messaging accounts for you. " +
                    "The accounts are on the deletion to-do list (each login shows Deletion To Do, and the audit reminds you).",
                fontSize = 13.sp,
                color = scheme.onSurfaceVariant,
            )
            Panel(Modifier.fillMaxWidth()) {
                SelectionContainer { Text(text, fontSize = 12.5.sp, fontFamily = FontFamily.Monospace, lineHeight = 18.sp) }
            }
        }
        return
    }

    val plan = remember(mode, model.personas.personas) { model.personas.burnPlan(p, mode, profile) }
    val ready = typed.trim() == name && !plan.isEmpty && !model.busy
    VaultDialog(
        "Burn $scope?",
        onClose,
        dirty = typed.isNotEmpty(),
        actions = {
            DialogGhost("Cancel", onClick = onClose)
            DialogDanger("Burn $name", enabled = ready) {
                model.run {
                    report = model.personas.burn(p, mode, markDeletion, profile)
                    model.changed()
                }
            }
        },
    ) {
        Text(
            (
                if (profile == null) "For when ${p.name} is compromised or done with. Everything in all of its profiles at once. "
                else "For when ${profile.name} is compromised or done with. Only its accounts and messaging identities; the rest of ${p.name} is untouched. "
                ) + "Vault items stay, so you can still sign in to delete the accounts.",
            fontSize = 14.sp,
            color = scheme.onSurfaceVariant,
        )
        VaultSelect("Aliases", KillMode.entries, mode, { it.label }) { mode = it }
        Text(killDescription(mode), fontSize = 12.sp, color = scheme.onSurfaceVariant)
        VaultCheck(markDeletion, "Put every account on the deletion to-do list") { markDeletion = it }

        Panel(Modifier.fillMaxWidth()) {
            SectionLabel("What Happens")
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                val line = @Composable { s: String -> Text("• $s", fontSize = 13.sp) }
                line("${count(plan.aliases.size, "alias", "aliases")} ${mode.verb} (at the relay where it has an API, otherwise only recorded)")
                if (markDeletion) {
                    line(
                        "${count(plan.toMark.size, "account")} put on the deletion to-do list" +
                            if (plan.alreadyDeleting > 0) " (${plan.alreadyDeleting} already being deleted, left as they are)" else "",
                    )
                }
                val manual = listOfNotNull(
                    plan.cards.size.takeIf { it > 0 }?.let { count(it, "card") },
                    plan.numbers.size.takeIf { it > 0 }?.let { count(it, "phone number") },
                    plan.messaging.size.takeIf { it > 0 }?.let { count(it, "messaging identity", "messaging identities") },
                )
                if (manual.isNotEmpty()) line("${manual.joinToString(", ")}: listed for you to cancel by hand")
            }
        }
        if (plan.isEmpty) {
            Text("Nothing left to burn: no live aliases, accounts, cards, numbers or messaging identities.", fontSize = 13.sp, color = scheme.onSurfaceVariant)
        } else {
            VaultInput("Type $name to confirm", typed, { typed = it }, placeholder = name)
            if (mode != KillMode.DEACTIVATE) {
                Text("${mode.label} can't be fully undone for every relay.", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = scheme.error)
            }
        }
    }
}
