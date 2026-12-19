package app.sudopersona.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.sudopersona.bitwarden.VaultItem
import app.sudopersona.core.AppJson
import app.sudopersona.core.UserError
import app.sudopersona.persona.FillData
import app.sudopersona.persona.MintedIdentity
import app.sudopersona.persona.Persona
import app.sudopersona.persona.Profile
import app.sudopersona.persona.accountForSite
import app.sudopersona.persona.accountNameForSite
import app.sudopersona.persona.loginEmail
import app.sudopersona.persona.siteFromText
import app.sudopersona.platform.Platform
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

/* ------------------------------------------------------------------ keyboard shortcut (computer) */

/** A keyboard shortcut that works anywhere on the computer and opens New Identity. */
interface HotkeyController {
    /** The keys, shown in Settings, like "Ctrl+Alt+M". */
    val label: String

    /** Why the shortcut couldn't be set up (like another app already using it). Empty if it worked. */
    val error: String?

    fun setEnabled(on: Boolean)
}

/** Filled in by the computer app when it starts. The setting only shows when there's a shortcut. */
object QuickMintHotkey {
    var controller: HotkeyController? = null

    /** Runs on the screen thread when the shortcut is pressed, with a website from the clipboard if there is one. */
    var onPress: ((site: String?) -> Unit)? = null
}

@Serializable
data class QuickMintPrefs(val hotkey: Boolean = true)

object QuickMintSettings {
    private const val FILE = "quick-mint.json"

    fun load(): QuickMintPrefs =
        Platform.readFile(FILE)?.let { runCatching { AppJson.decodeFromString(QuickMintPrefs.serializer(), it) }.getOrNull() } ?: QuickMintPrefs()

    fun save(p: QuickMintPrefs) = runCatching { Platform.writeFile(FILE, AppJson.encodeToString(QuickMintPrefs.serializer(), p)) }
}

/* ------------------------------------------------------------------ the form */

/**
 * Pick a website and a persona › profile, then press one button to make an alias and a password
 * and save the login. The New Identity window and phone autofill both use this.
 */
@Composable
internal fun MintForm(model: AppModel, initialSite: String, onMinted: (MintedIdentity) -> Unit) {
    model.revision // read personas again after a sync
    val scheme = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    var site by remember { mutableStateOf(initialSite) }
    val targets = model.personas.personas.flatMap { p -> p.profiles.map { p to it } }
    val host = siteFromText(site)
    var chosen by remember {
        val last = model.lastMintTarget()
        val start = targets.firstOrNull { (p, pr) -> last != null && p.id == last.personaId && pr.id == last.profileId }
            ?: host?.let { h -> targets.firstOrNull { (_, pr) -> accountForSite(pr, h) != null } }
            ?: targets.firstOrNull()
        mutableStateOf(start?.let { (p, pr) -> p.id to pr.id })
    }
    var working by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var coverUsername by remember { mutableStateOf(true) }

    if (targets.isEmpty()) {
        Text("Make a persona with a profile first: the new login goes inside one.", fontSize = 14.sp, color = scheme.onSurfaceVariant)
        return
    }
    val target: Pair<Persona, Profile> = targets.firstOrNull { (p, pr) -> p.id to pr.id == chosen } ?: targets.first()
    val (persona, profile) = target
    val relay = host?.let { model.personas.mintRelay(persona, profile, it) }
    val account = host?.let { accountForSite(profile, it) }
    val cover = remember(persona.id, model.revision) { model.personas.bios(persona).cover }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        VaultInput("Website", site, { site = it; error = null }, placeholder = "example.com or https://example.com/signup", keyboard = androidx.compose.ui.text.input.KeyboardType.Uri)
        VaultSelect("Persona › Profile", targets, target, { (p, pr) -> "${p.name} › ${pr.name}" }) { (p, pr) ->
            chosen = p.id to pr.id
            error = null
        }
        val info = when {
            host == null -> if (site.isBlank()) "Type the site you're signing up at." else "\"${site.trim()}\" doesn't look like a website."
            relay == null -> "${persona.name} › ${profile.name} has no email relay that can make aliases. Pick one in its settings, or use New Login there to type an address."
            account != null -> "A new ${relay.name} alias and password, saved as a login in ${account.name}."
            else -> "A new ${relay.name} alias and password, saved in a new account \"${accountNameForSite(profile, host)}\"."
        }
        Text(info, fontSize = 13.sp, color = if (host != null && relay == null) scheme.error else scheme.onSurfaceVariant)
        if (cover != null) {
            VaultCheck(coverUsername, "Also make a username in ${persona.name}'s style") { coverUsername = it }
            Text(
                "${persona.name}'s cover name${if (cover.birthDate.isNotBlank()) " and birthday" else ""} will be ready to copy" +
                    " (Android autofill fills the name boxes too).",
                fontSize = 12.sp,
                color = scheme.onSurfaceVariant,
            )
        }
        remember(persona.id) { model.signupTimingWarning(persona) }?.let { Text(it, fontSize = 13.sp, color = scheme.error) }
        error?.let { Text(it, fontSize = 13.sp, color = scheme.error) }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            DialogPrimary(if (working) "Minting…" else "Mint Alias & Password", enabled = !working && host != null && relay != null) {
                working = true
                error = null
                scope.launch {
                    try {
                        onMinted(model.mintIdentity(persona, profile, site, coverUsername = cover != null && coverUsername))
                    } catch (e: UserError) {
                        error = e.message
                    } catch (e: Exception) {
                        error = "Something went wrong: ${e.message ?: e::class.simpleName}"
                    } finally {
                        working = false
                    }
                }
            }
        }
    }
}

/** The new email and password with copy buttons. The email is already copied. */
@Composable
private fun MintedSummary(model: AppModel, r: MintedIdentity) {
    val scheme = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            "Saved in ${r.persona.name} › ${r.profile.name} › ${r.account.name}. The email is on the clipboard: paste it at the site, then copy the password.",
            fontSize = 14.sp,
            color = scheme.onSurfaceVariant,
        )
        CopyRow("Email", r.email) { Platform.copyPlain(r.email); model.message = "Email copied." }
        r.username?.let { u -> CopyRow("Username", u) { Platform.copyPlain(u); model.message = "Username copied." } }
        CopyRow("Password", "•".repeat(12)) {
            Platform.copySecret(r.password, model.clipboardClearSeconds)
            model.message = "Password copied. Clears in ${model.clipboardClearSeconds} seconds."
        }
        r.cover?.let { c ->
            Text("${r.persona.name}'s cover identity, if the site asks:", fontSize = 13.sp, color = scheme.onSurfaceVariant)
            if (c.lastName.isNotBlank()) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.weight(1f)) { CopyRow("First Name", c.firstName) { Platform.copyPlain(c.firstName); model.message = "First name copied." } }
                    Box(Modifier.weight(1f)) { CopyRow("Last Name", c.lastName) { Platform.copyPlain(c.lastName); model.message = "Last name copied." } }
                }
            } else {
                CopyRow("Name", c.firstName) { Platform.copyPlain(c.firstName); model.message = "Name copied." }
            }
            if (c.birthDate.isNotBlank()) CopyRow("Birthday", c.birthDate) { Platform.copyPlain(c.birthDate); model.message = "Birthday copied." }
        }
    }
}

@Composable
private fun CopyRow(label: String, value: String, onCopy: () -> Unit) {
    Panel(Modifier.fillMaxWidth(), padding = 12.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(label, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(value, fontSize = 14.sp, fontFamily = FontFamily.Monospace, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            SmallIcon(Icons.Outlined.ContentCopy, "Copy $label", onClick = onCopy)
        }
    }
}

/** The New Identity window. The keyboard shortcut or the button on the Personas page opens it. */
@Composable
internal fun QuickMintDialog(model: AppModel) {
    val request = model.mintRequest ?: return
    var done by remember(request) { mutableStateOf<MintedIdentity?>(null) }
    val close = { model.mintRequest = null }
    VaultDialog(
        title = if (done == null) "New Identity for a Site" else "Identity Ready",
        onDismiss = close,
        actions = { DialogGhost(if (done == null) "Cancel" else "Done", onClick = close) },
    ) {
        val r = done
        if (r == null) {
            MintForm(model, request) {
                done = it
                Platform.copyPlain(it.email)
            }
        } else {
            MintedSummary(model, r)
        }
    }
}

/** The New Identity shortcut setting (computer only). */
@Composable
internal fun QuickMintSection() {
    val hotkey = QuickMintHotkey.controller ?: return
    var prefs by remember { mutableStateOf(QuickMintSettings.load()) }
    SettingsSection(
        "Mint at Signup",
        note = "Press ${hotkey.label} anywhere (for example on a site's sign-up page) to open New Identity. If the clipboard holds the site's address, " +
            "it's filled in. The new alias is copied, ready to paste. Stored on this device only.",
    )
    Panel(Modifier.fillMaxWidth(), padding = 16.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("${hotkey.label} opens New Identity", fontSize = 14.sp)
                hotkey.error?.takeIf { prefs.hotkey }?.let { Text(it, fontSize = 12.sp, color = MaterialTheme.colorScheme.error) }
            }
            Switch(checked = prefs.hotkey, onCheckedChange = {
                prefs = prefs.copy(hotkey = it)
                QuickMintSettings.save(prefs)
                hotkey.setEnabled(it)
            })
        }
    }
}

/* ------------------------------------------------------------------ autofill (phone) */

/** What the autofill is for: a web page's site, or an app (its id, and its name if known). */
data class AutofillTarget(val host: String?, val appPackage: String?, val appLabel: String? = null) {
    val shown: String get() = host ?: appLabel ?: appPackage ?: "this form"
}

/**
 * The screen autofill opens: unlock if needed, then fill a saved login for the site, or make a new
 * identity there. [onFill] gets what to put in the form (a new identity adds the cover name too).
 */
@Composable
fun AutofillPicker(model: AppModel, target: AutofillTarget, onFill: (FillData) -> Unit, onCancel: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("SudoVault", fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                Text("Fill ${target.shown}", fontSize = 13.sp, color = scheme.onSurfaceVariant)
            }
            TextButton(onClick = onCancel) { Text("Cancel") }
        }
        ProfileSwitcher(model)
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when (model.stage) {
                Stage.Unlocked -> androidx.compose.runtime.key(model.active) { AutofillChoices(model, target, onFill) }
                Stage.Locked -> UnlockScreen(model)
                else -> Text(
                    "${model.active.label} isn't signed in. Sign in from the SudoVault app first, or pick another profile above.",
                    fontSize = 14.sp,
                    color = scheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 16.dp),
                )
            }
        }
        // There's no pop-up message bar here, so the app's messages (wrong password, errors) are shown right here.
        model.message?.let { Text(it, fontSize = 13.sp, color = scheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp).clickable { model.message = null }) }
    }
}

@Composable
private fun AutofillChoices(model: AppModel, target: AutofillTarget, onFill: (FillData) -> Unit) {
    model.revision
    val scheme = MaterialTheme.colorScheme
    val saved = model.personas.savedLoginsFor(target.host, target.appPackage)
    var askPassword by remember { mutableStateOf<VaultItem?>(null) }
    val fill = { item: VaultItem -> onFill(FillData(item.loginEmail() ?: item.username?.takeIf { '@' in it }, item.username, item.password)) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (saved.isNotEmpty()) {
            Text("Saved Logins", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            saved.forEach { item ->
                Panel(Modifier.fillMaxWidth().clickable { if (item.reprompt) askPassword = item else fill(item) }, padding = 12.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        SiteTile(item.name, site = target.host)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(item.name, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                listOfNotNull(item.username, model.personas.locationOf(item)).joinToString(" · "),
                                fontSize = 12.sp,
                                color = scheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
            HorizontalDivider(Modifier.padding(vertical = 6.dp))
        }
        Text("New Identity", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
        MintForm(model, target.host.orEmpty()) { r -> onFill(FillData(r.email, r.username, r.password, r.cover?.firstName, r.cover?.lastName?.ifBlank { null })) }
    }
    askPassword?.let { item ->
        RepromptDialog(model, onDismiss = { askPassword = null }) {
            askPassword = null
            fill(item)
        }
    }
}
