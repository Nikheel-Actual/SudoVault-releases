package app.sudopersona.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.LinkOff
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.TravelExplore
import app.sudopersona.platform.LockSettings
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.SystemUpdateAlt
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import app.sudopersona.bitwarden.ServerConfig
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.MailOutline
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.VpnKey
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.VerticalDivider
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.sudopersona.core.newId
import app.sudopersona.persona.KillMode
import app.sudopersona.persona.DeviceSettings
import app.sudopersona.browser.BrowserChoice
import app.sudopersona.browser.BrowserPlatform
import app.sudopersona.persona.KillReport
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import app.sudopersona.persona.Severity
import app.sudopersona.platform.Platform
import app.sudopersona.relay.RelayConfig
import app.sudopersona.relay.RelayKind
import app.sudopersona.relay.providerFor
import app.sudopersona.relay.validateRelay

private val tabLabels: Map<Tab, Pair<ImageVector, String>> = mapOf(
    Tab.PERSONAS to (Icons.Outlined.Home to "Personas"),
    Tab.GENERATOR to (Icons.Outlined.VpnKey to "Generator"),
    Tab.RELAYS to (Icons.Outlined.MailOutline to "Relays"),
    Tab.AUDIT to (Icons.Outlined.Shield to "Audit"),
    Tab.TRASH to (Icons.Outlined.Delete to "Trash"),
    Tab.SETTINGS to (Icons.Outlined.Settings to "Settings"),
)

@Composable
fun MainScreen(model: AppModel) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth > 720.dp
        if (wide) {
            Column(Modifier.fillMaxSize()) {
                TopBar(model)
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Row(Modifier.fillMaxSize()) {
                    SideRail(model)
                    VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Box(Modifier.weight(1f).fillMaxSize()) { TabContent(model) }
                }
            }
        } else {
            Column(Modifier.fillMaxSize()) {
                ProfileSwitcher(model)
                Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) { SearchBox(model) }
                Box(Modifier.weight(1f).fillMaxWidth()) { TabContent(model) }
                NavigationBar {
                    Tab.entries.filter { it != Tab.RELAYS }.forEach { t ->
                        val (icon, label) = tabLabels.getValue(t)
                        NavigationBarItem(
                            selected = model.tab == t,
                            onClick = {
                                model.searchQuery = ""
                                if (t == Tab.PERSONAS) model.openPersona(null) else model.tab = t
                            },
                            icon = { Icon(icon, label) },
                            label = { Text(label) },
                        )
                    }
                }
            }
        }
    }
    if (model.creatingPersona) PersonaDialog(model, null) { model.creatingPersona = false }
}

/** The top bar: logo and risk-profile buttons on the left, search in the middle, vault buttons on the right. */
@Composable
private fun TopBar(model: AppModel) {
    Row(
        Modifier.fillMaxWidth().height(52.dp).background(MaterialTheme.colorScheme.surfaceContainerLowest).padding(start = 18.dp, end = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Both sides take the same space, so the search box stays in the middle.
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
            BrandMark()
            Spacer(Modifier.width(10.dp))
            Text("SudoVault", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.width(16.dp))
            ProfilePills(model)
        }
        Spacer(Modifier.width(16.dp))
        Box(Modifier.widthIn(max = 420.dp).fillMaxWidth()) { SearchBox(model) }
        Spacer(Modifier.width(16.dp))
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) { TopBarActions(model) }
    }
}

@Composable
private fun TopBarActions(model: AppModel) {
        AddAccountButton(model)
        ManageProfilesButton(model)
        Tip("Sync Vault") {
            IconButton(onClick = { model.sync() }) { Icon(Icons.Outlined.Sync, "Sync Vault", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        Tip("Lock") {
            IconButton(onClick = { model.lock() }) { Icon(Icons.Outlined.Lock, "Lock", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        val signOutLabel = "Sign Out of ${model.active.label}"
        var confirmSignOut by remember { mutableStateOf(false) }
        Tip(signOutLabel) {
            IconButton(onClick = { confirmSignOut = true }) { Icon(Icons.AutoMirrored.Outlined.Logout, signOutLabel, tint = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        if (confirmSignOut) ConfirmDialog(
            "$signOutLabel?",
            "Only this profile is signed out; the others stay as they are. You'll need its email and master password to sign in again." +
                if (model.active.tier) "" else " ${model.active.label} is also removed from SudoVault; add it again to use it.",
            confirm = "Sign Out",
            onDismiss = { confirmSignOut = false },
        ) {
            confirmSignOut = false
            model.signOut()
        }
}

/** The thin side bar: Home, one picture per persona, and New Persona, with tools at the bottom. */
@Composable
private fun SideRail(model: AppModel) {
    val scheme = MaterialTheme.colorScheme
    val onPersonas = model.tab == Tab.PERSONAS
    Column(
        Modifier.width(68.dp).fillMaxHeight().background(scheme.surfaceContainerLowest).padding(vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            RailButton("Home", onPersonas && model.personaId == null, scheme.primary, onClick = { model.openPersona(null) }) {
                RailIcon(Icons.Outlined.Home, onPersonas && model.personaId == null)
            }
            HorizontalDivider(Modifier.width(28.dp).padding(vertical = 2.dp), color = scheme.outlineVariant)
            // Drag a picture to change the order of personas (press and hold first on phones). The order syncs like the Home list.
            ReorderableColumn(
                items = model.personas.personas,
                key = { it.id },
                onReorder = { list -> model.run { model.personas.reorderPersonas(list.map { it.id }); model.changed() } },
                spacing = 8.dp,
                dragFrom = DragFrom.ROW,
            ) { p, _ ->
                val active = onPersonas && model.personaId == p.id
                RailButton(p.name, active, personaColor(p), onClick = { model.openPersona(p.id) }) { RailAvatar(p, active) }
            }
            RailButton("New Persona", false, scheme.primary, onClick = { model.creatingPersona = true }) {
                RailIcon(Icons.Outlined.Add, false)
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(Tab.AUDIT, Tab.GENERATOR, Tab.TRASH, Tab.SETTINGS).forEach { t ->
                val (icon, label) = tabLabels.getValue(t)
                RailButton(label, model.tab == t, scheme.primary, onClick = { model.searchQuery = ""; model.tab = t }) { RailIcon(icon, model.tab == t) }
            }
        }
    }
}

@Composable
private fun RailIcon(icon: ImageVector, active: Boolean) {
    val scheme = MaterialTheme.colorScheme
    Icon(icon, null, Modifier.size(20.dp), tint = if (active) scheme.onSurface else scheme.onSurfaceVariant)
}

@Composable
private fun TabContent(model: AppModel) {
    // A short fade between tabs (and in and out of search). Opening a persona happens straight away.
    val target: Tab? = if (model.searchQuery.isNotBlank()) null else model.tab
    androidx.compose.animation.Crossfade(target, animationSpec = androidx.compose.animation.core.tween(150), label = "tab") { tab ->
        key(model.revision) {
            when (tab) {
                null -> SearchResults(model)
                Tab.PERSONAS -> PersonasTab(model)
                Tab.GENERATOR -> GeneratorTab(model)
                Tab.RELAYS -> SettingsTab(model)
                Tab.AUDIT -> AuditTab(model)
                Tab.TRASH -> TrashTab(model)
                Tab.SETTINGS -> SettingsTab(model)
            }
        }
    }
}

@Composable
internal fun Page(title: String, subtitle: String? = null, actions: @Composable () -> Unit = {}, content: @Composable () -> Unit) {
    // The content sits in a middle column (up to 980dp wide), so on wide windows it isn't stuck to the left edge.
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 32.dp, vertical = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(Modifier.widthIn(max = 980.dp).fillMaxWidth()) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
                    if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
                }
                Spacer(Modifier.width(16.dp))
                actions()
            }
            Spacer(Modifier.height(20.dp))
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) { content() }
        }
    }
}

private enum class SettingsPage(val label: String) { GENERAL("General"), RELAYS("Email Relays"), REAL_INFO("Real Info"), BROWSER("Browser Profiles"), ABOUT("About") }

/** The row of underlined tabs for the Settings pages. */
@Composable
private fun SettingsTabs(current: SettingsPage, onPick: (SettingsPage) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth()) {
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            SettingsPage.entries.forEach { p ->
                val on = p == current
                Column(
                    Modifier.width(IntrinsicSize.Max).clip(RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp)).clickable { onPick(p) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        p.label,
                        fontSize = 14.sp,
                        fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium,
                        color = if (on) scheme.onSurface else scheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    )
                    Box(Modifier.height(2.dp).fillMaxWidth().background(if (on) scheme.primary else Color.Transparent))
                }
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(scheme.outlineVariant))
    }
}

/* ------------------------------------------------------------------ shared dialogs */

/** A red button at the bottom of a window, for actions that delete or can't be undone. */
@Composable
internal fun DialogDanger(text: String, enabled: Boolean = true, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(8.dp),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        colors = ButtonDefaults.buttonColors(containerColor = scheme.error, contentColor = scheme.onError),
    ) { Text(text, fontWeight = FontWeight.SemiBold, fontSize = 14.sp) }
}

@Composable
internal fun KillDialog(title: String, detail: String, onDismiss: () -> Unit, onConfirm: (KillMode) -> Unit) {
    var mode by remember { mutableStateOf(KillMode.DEACTIVATE) }
    val scheme = MaterialTheme.colorScheme
    VaultDialog(title, onDismiss, actions = { DialogDanger("Continue") { onConfirm(mode) } }) {
        Text(detail, fontSize = 14.sp, color = scheme.onSurfaceVariant)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            KillMode.entries.forEach { m ->
                val on = m == mode
                val shape = RoundedCornerShape(8.dp)
                Row(
                    Modifier.fillMaxWidth().clip(shape)
                        .border(1.dp, if (on) scheme.error else scheme.outlineVariant, shape)
                        .background(if (on) scheme.error.copy(alpha = 0.08f) else Color.Transparent)
                        .clickable { mode = m }
                        .padding(end = 12.dp, top = 4.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    RadioButton(on, { mode = m }, colors = RadioButtonDefaults.colors(selectedColor = scheme.error))
                    Column(Modifier.padding(top = 10.dp)) {
                        Text(m.label, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                        Text(killDescription(m), fontSize = 12.sp, color = scheme.onSurfaceVariant)
                    }
                }
            }
        }
        Text(
            "Relays without an API (catch-all, subaddress, manual, SDK forwarders) only get the status recorded; turn the address off in that service or your mail server.",
            fontSize = 12.sp,
            color = scheme.onSurfaceVariant,
        )
    }
}

internal fun killDescription(mode: KillMode): String = when (mode) {
    KillMode.DEACTIVATE -> "Stop forwarding. Mail is silently discarded. Reversible."
    KillMode.DELETE -> "Mail is rejected. Restorable on Addy.io; permanent on SimpleLogin."
    KillMode.FORGET -> "Remove the alias from your relay account entirely. Irreversible. The login stays in your vault. (SimpleLogin: same as Delete.)"
}

internal fun killSummary(r: KillReport, mode: KillMode): String {
    if (r.total == 0 && r.failed.isEmpty()) return "No aliases to ${mode.label.lowercase()}."
    val sb = StringBuilder("${r.total} alias(es) ${mode.verb}")
    if (r.markedOnly > 0) sb.append(" (${r.markedOnly} only recorded: their relay has no API, so turn them off there)")
    sb.append('.')
    if (r.failed.isNotEmpty()) sb.append(" ${r.failed.size} failed: ${r.failed.joinToString()}")
    return sb.toString()
}

/** A yes-or-no question. The yes button is red when [danger] is set. */
@Composable
internal fun ConfirmDialog(title: String, text: String, confirm: String, danger: Boolean = true, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    VaultDialog(
        title,
        onDismiss,
        actions = {
            DialogGhost("Cancel", onClick = onDismiss)
            if (danger) DialogDanger(confirm, onClick = onConfirm) else DialogPrimary(confirm, onClick = onConfirm)
        },
    ) {
        Text(text, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
internal fun RepromptDialog(model: AppModel, onDismiss: () -> Unit, onOk: () -> Unit) {
    var pw by remember { mutableStateOf("") }
    val submit = {
        model.run { if (model.core.verifyPassword(pw)) onOk() else model.message = "Incorrect master password." }
    }
    VaultDialog("Master Password Required", onDismiss, actions = { DialogPrimary("Continue", enabled = !model.busy, onClick = submit) }) {
        Text("This persona asks for your master password before showing or copying secrets.", fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        VaultInput(null, pw, { pw = it }, placeholder = "Master Password", secret = true, onSubmit = submit)
    }
}

/* ------------------------------------------------------------------ relays */

/** A heading in Settings: a capital-letters title, an optional grey note, and an optional button on the right. */
@Composable
internal fun SettingsSection(title: String, note: String? = null, action: (@Composable () -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.Bottom) {
        Column(Modifier.weight(1f)) {
            SectionLabel(title, Modifier.padding(start = 2.dp))
            if (note != null) Text(note, fontSize = 12.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 2.dp, top = 4.dp))
        }
        action?.invoke()
    }
}

/** Everything the app does, in groups, for the About page. The README has the same list. */
private val Features: List<Pair<String, List<String>>> = listOf(
    "Personas, Profiles & Accounts" to listOf(
        "Four tiers: personas (a person like John Smith, or a category like Gaming) hold categories or profiles (e.g. Gaming, or the handle XboxShooter69), which hold accounts (e.g. Xbox, Discord), accounts hold logins, cards, identities and notes",
        "Four-pane view: persona, its profiles, the profile's accounts, and the account's items (one level at a time on phones)",
        "Older vaults move automatically: each persona gets a profile named after it holding its accounts, and the folders are renamed in Bitwarden",
        "Built-in starting points for personas and profiles: Burner, Financial, Gaming, Medical, Relationship, Shopping, Travel, Work",
        "SudoVault's own icons, an emoji, letters or initials (e.g. JD) on any persona or profile, each with its own colour",
        "Move a profile, with its accounts and items, to another persona",
        "Import from Bitwarden: each existing folder becomes a profile in a persona, and each website in it an account",
        "New Identity: a fresh alias and password for a site in one step (Ctrl+Alt+M on Windows; SudoVault autofill on Android)",
        "Export a persona: a summary of its accounts, aliases and linked real info, with no passwords or other secrets",
        "Master-password re-prompt per persona or per profile",
        "Drag to reorder personas, profiles, accounts and items",
        "Stored as normal Bitwarden folders and items, editable in any Bitwarden app",
        "Personas, profiles, accounts, their order and relay settings sync to all your devices, encrypted in your vault",
        "Website icons from your vault server's icon service (only the hostname is sent)",
        "Search across personas, profiles, accounts and items (on-device)",
        "Trash: deleted items can be restored, like in any Bitwarden app",
    ),
    "Email Aliases" to listOf(
        "One alias per site from the relay of your choice",
        "An email relay per persona, optionally overridden per profile or account; every account still gets its own alias",
        "Addy.io, SimpleLogin, DuckDuckGo, Firefox Relay, Fastmail, Forward Email",
        "Catch-all domain on your own mail server, +subaddressing, or manual",
        "Hosted or self-hosted Addy.io and SimpleLogin",
        "Kill switch per login, account, profile or persona: deactivate, delete or forget aliases",
        "Delete the account at the site too: its deletion page from JustDeleteMe (built in), tracked as Requested then Confirmed before the login goes to the trash",
        "Alias status from Addy.io and SimpleLogin every 6 hours (profile on screen only): aliases turned off or deleted at the relay are flagged in the Audit",
        "Leak detection: an alias that gets mail from anyone but its own site is flagged, with one-tap Kill & Replace (SimpleLogin shows every sender; Addy.io only bounced or quarantined mail)",
        "Blast radius: which inbox can reset which accounts (through each relay), whether that inbox has two-step login, and two-step keys kept in this same vault",
        "Profiles that forward into the same inbox, or into an inbox kept in another profile, are flagged (checked by fingerprint, so locked profiles count too)",
        "Tell the relay less: new aliases can skip the site name, and existing ones can have it removed",
        "Canary aliases: used nowhere, so any mail to one means your relay account or list was exposed",
        "Timing warning: signing up as two personas within 30 minutes links them (skipped in Tor Browser)",
    ),
    "Generators" to listOf(
        "Passwords: length, character sets and minimum counts",
        "Word passphrases",
        "Usernames and aliases: random word, subaddress, catch-all or forwarded",
    ),
    "Browsers" to listOf(
        "A different browser or browser profile per persona, per device, optionally overridden per profile or account",
        "Chromium family (Brave, Chrome, Edge, Vivaldi, Chromium) and Firefox family (Firefox, LibreWolf) profiles",
        "Mullvad Browser, Tor Browser, or any custom command on desktop",
        "A separate browser profile per persona (or profile, or account) that SudoVault creates and keeps, with its own cookies, logins and history (desktop)",
        "Any installed browser app on Android; default browser or a browser's URL scheme on iOS",
    ),
    "Vault & Sign-in" to listOf(
        "Each risk profile keeps its own device identifier, connection and website-icon server, and syncs only when on screen; the Audit flags relays shared between profiles",
        "Refresh tokens sealed with an OS-held key (DPAPI, Keychain, Secret Service, Android Keystore)",
        "Bitwarden cloud (US/EU) or a self-hosted Bitwarden/Vaultwarden server",
        "Email + master password, two-step login (authenticator, email, YubiKey OTP), new-device codes",
        "Sign in with a personal API key",
        "Live 2FA codes for logins that store an authenticator key",
        "Encrypted file attachments on any item",
    ),
    "Security" to listOf(
        "Vault crypto runs on-device in Bitwarden's own Rust SDK; the master password never leaves the device",
        "Nothing decrypted is written to disk",
        "Copied secrets are cleared from the clipboard after 30 seconds (marked sensitive on Android, local-only on iOS)",
        "Optional master-password re-prompt per persona",
        "Auto-lock after inactivity, or when the app is minimized",
        "Password history for every login",
        "Audit: shared aliases, weak or reused passwords, http:// sites, logins the kill switch can't reach, real info that links personas",
        "Real Info: record which accounts hold your real phone, a family member's card, your address and so on (name and short hint only), see where each one is, and keep a history of what you removed",
        "On-demand online checks: breached passwords (Have I Been Pwned, only a 5-character hash prefix is sent), sites offering 2FA you haven't set up (2fa.directory) and sites where a passkey could replace your password (passkeys.2fa.directory)",
        "Password strength by zxcvbn: recognises common passwords, words, names (the persona's own too), keyboard patterns, repeats and dates",
        "Site matching by Mozilla's Public Suffix List, so lookalike pages on shared endings (github.io, myshopify.com…) never match your logins",
        "Clean a Photo: removes GPS location, camera model and serial, dates and other hidden data before you post (JPEG, PNG, WebP)",
        "Tor for any profile (recommended for Pseudonym): Bitwarden, relays, online checks and icons through Arti, Tor Browser, the Tor service or Orbot; never falls back to a direct connection",
        "Messaging identities per persona: Signal usernames, SimpleX addresses and Matrix IDs, with audit checks for ones that link personas",
        "Screenshots blocked on Android",
        "Signed app updates",
    ),
)

@Composable
private fun FeaturesSection() {
    val scheme = MaterialTheme.colorScheme
    SettingsSection("Features")
    Panel(Modifier.fillMaxWidth(), padding = 16.dp) {
        Features.forEachIndexed { i, (group, items) ->
            Text(group, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, modifier = Modifier.padding(top = if (i == 0) 0.dp else 10.dp))
            items.forEach { item ->
                Row(Modifier.padding(start = 4.dp)) {
                    Text("•", fontSize = 13.sp, color = scheme.primary, modifier = Modifier.width(14.dp))
                    Text(item, fontSize = 13.sp, color = scheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

/** Light, dark, or follow the device. Saved on this device only. */
@Composable
private fun AppearanceSection(model: AppModel) {
    SettingsSection("Appearance", note = "Stored on this device only.")
    Panel(Modifier.fillMaxWidth(), padding = 16.dp) {
        VaultSelect("Theme", app.sudopersona.platform.ThemeMode.entries, model.theme, { it.label }) { model.changeTheme(it) }
    }
}

/** The idle lock time and lock-when-leaving settings. Saved on this device only. */
@Composable
private fun AutoLockSection(model: AppModel) {
    val prefs = model.lockPrefs
    val desktop = Platform.deviceKind.clientId == "desktop"
    val key = model.active.key
    val own = prefs.perProfile[key]
    SettingsSection(
        "Auto-Lock",
        note = "Locks a vault (decrypted data is dropped from memory) when you're away. Each profile counts only the time it's been on screen, " +
            "so a profile you left a while ago locks on its own timeout. Everything locks when this device sleeps or its screen locks. Stored on this device only.",
    )
    Panel(Modifier.fillMaxWidth(), padding = 16.dp) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            VaultSelect("Lock When Idle (Default)", LockSettings.idleChoices, prefs.idleMinutes, { LockSettings.label(it) }) {
                model.updateLockPrefs(prefs.copy(idleMinutes = it))
            }
            // In this menu only, -1 means "use the default".
            VaultSelect(
                "Lock ${model.active.label} When Idle",
                listOf(-1) + LockSettings.idleChoices,
                own ?: -1,
                { if (it < 0) "Same as Default (${LockSettings.label(prefs.idleMinutes)})" else LockSettings.label(it) },
            ) {
                model.updateLockPrefs(prefs.copy(perProfile = if (it < 0) prefs.perProfile - key else prefs.perProfile + (key to it)))
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (desktop) "Lock when the window is minimized" else "Lock when leaving the app", fontSize = 14.sp, modifier = Modifier.weight(1f))
                Switch(checked = prefs.lockOnBackground, onCheckedChange = { model.updateLockPrefs(prefs.copy(lockOnBackground = it)) })
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Unlock one profile at a time", fontSize = 14.sp)
                    Text(
                        "Unlocking a profile locks the others, so only one vault is ever decrypted. Malware or someone at your screen then gets one profile, not all.",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.width(12.dp))
                Switch(checked = prefs.oneUnlocked, onCheckedChange = { model.updateLockPrefs(prefs.copy(oneUnlocked = it)) })
            }
        }
    }
}

/** "Show website icons", with exactly what it sends and where. */
@Composable
private fun WebsiteIconsSection(model: AppModel) {
    val server = model.vault.account?.server
    val where = when (server?.kind) {
        ServerConfig.Kind.SELF_HOSTED -> "your server (${server.iconsUrl.removePrefix("https://")})"
        null -> "your vault server's icon service"
        else -> "Bitwarden's icon service (${server.iconsUrl.removePrefix("https://")})"
    }
    SettingsSection(
        "Website Icons",
        note = "Shows each account's site logo, fetched from $where like Bitwarden's apps do. Only the site's hostname is sent: no account, token, cookies or other item data. Redirects to other services are refused, and icons are kept in memory only, cleared when you lock. The icon service still sees which sites this profile has, from your IP, so this is set per profile and off by default for Pseudonym. Stored on this device only.",
    )
    Panel(Modifier.fillMaxWidth(), padding = 16.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Show website icons", fontSize = 14.sp, modifier = Modifier.weight(1f))
            Switch(checked = model.icons.enabled, onCheckedChange = { model.setIconsShown(it) })
        }
    }
}

/** This device's main browser: the one personas use unless they pick their own. */
@Composable
private fun PrimaryBrowserSection(model: AppModel) {
    val start = remember { DeviceSettings.primaryBrowser() }
    var preset by remember { mutableStateOf(start.preset) }
    var path by remember { mutableStateOf(start.path) }
    var args by remember { mutableStateOf(start.args) }
    val scheme = MaterialTheme.colorScheme
    val p = BrowserPlatform.presets.firstOrNull { it.id == preset }
    val following = model.personas.personas.count { (DeviceSettings.ownBrowserFor(it.id)?.preset ?: DeviceSettings.USE_PRIMARY) == DeviceSettings.USE_PRIMARY }
    fun save(newPreset: String = preset) {
        DeviceSettings.setPrimaryBrowser(BrowserChoice(newPreset, "", path.trim(), args.ifBlank { "{url}" }))
        model.message = "Primary browser: ${BrowserPlatform.presets.firstOrNull { it.id == newPreset }?.label ?: newPreset}."
    }

    SettingsSection(
        "Primary Browser",
        note = "Personas open sites in this browser unless they choose their own. Stored on this device only; set it separately on your phone and computer.",
    )
    Panel(Modifier.fillMaxWidth(), padding = 16.dp) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            VaultSelect(null, BrowserPlatform.presets.map { it.id }, preset, { id -> BrowserPlatform.presets.firstOrNull { it.id == id }?.label ?: id }, placeholder = "Select Primary Browser") {
                preset = it
                if (it != "custom") save(it)
            }
            if (p?.hint?.isNotBlank() == true) Text(p.hint, fontSize = 12.sp, color = scheme.onSurfaceVariant)
            if (preset == "custom" || (preset != "system" && Platform.deviceKind.clientId == "desktop")) {
                VaultInput(if (preset == "custom") "Program Path" else "Program Path (optional)", path, { path = it }, placeholder = "Leave empty to find it automatically", mono = true)
                if (preset == "custom") VaultInput("Arguments", args, { args = it }, placeholder = "--profile {profile} {url}", mono = true)
                Row { DialogGhost("Save Browser") { save() } }
            }
            Text(
                if (following == 1) "1 persona uses the primary browser." else "$following personas use the primary browser.",
                fontSize = 12.sp,
                color = scheme.onSurfaceVariant,
            )
        }
    }
}

/** The email relays page in Settings. */
@Composable
private fun RelaysSection(model: AppModel) {
    var editing by remember { mutableStateOf<RelayConfig?>(null) }
    val scheme = MaterialTheme.colorScheme
    SettingsSection(
        "Email Relays",
        note = "Use any relay, hosted or self-hosted. Settings and API tokens are stored encrypted in your vault, so they sync to all your devices.",
    ) {
        ActionButton(Icons.Outlined.Add, "Add Email Relay") { editing = RelayConfig(id = newId(), kind = RelayKind.ADDY, name = "") }
    }
    Panel(Modifier.fillMaxWidth(), padding = 16.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("One relay account per persona", fontSize = 14.sp)
                Text(
                    "A persona can't use a relay account (API token or domain) another persona uses, since that account links them at the relay provider. " +
                        "Shared ones show in Audit. On by default for Pseudonym. This profile, this device.",
                    fontSize = 12.sp,
                    color = scheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.width(12.dp))
            Switch(checked = model.session.separateRelays, onCheckedChange = { model.setSeparateRelays(it) })
        }
    }
    run {
        if (model.personas.relays.isEmpty()) {
            Text("No relays yet. Add Addy.io, SimpleLogin, a catch-all domain or another service so new logins get their own alias.", color = scheme.onSurfaceVariant)
        }
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            model.personas.relays.forEach { r ->
                val users = model.personas.personas.filter { it.relayId == r.id }
                Surface(
                    onClick = { editing = r },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    color = scheme.surface,
                    border = BorderStroke(1.dp, scheme.outlineVariant),
                ) {
                    Row(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.MailOutline, null, Modifier.size(22.dp), tint = scheme.onSurfaceVariant)
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(r.name, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                            Text(
                                listOfNotNull(r.kind.label, r.baseUrl.ifBlank { null }, r.domain.ifBlank { null }).joinToString(" · "),
                                fontSize = 12.5.sp,
                                fontFamily = FontFamily.Monospace,
                                color = scheme.onSurfaceVariant,
                            )
                        }
                        if (users.isNotEmpty()) {
                            Badge(if (users.size == 1) users.first().name else "${users.size} personas", BadgeTone.NEUTRAL)
                            Spacer(Modifier.width(8.dp))
                        }
                        Icon(Icons.Outlined.ChevronRight, null, Modifier.size(18.dp), tint = scheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
    editing?.let { r -> RelayDialog(model, r, isNew = model.personas.relays.none { it.id == r.id }) { editing = null } }
}

@Composable
private fun RelayDialog(model: AppModel, start: RelayConfig, isNew: Boolean, onClose: () -> Unit) {
    var kind by remember { mutableStateOf<RelayKind?>(if (isNew) null else start.kind) }
    var name by remember { mutableStateOf(start.name) }
    var baseUrl by remember { mutableStateOf(start.baseUrl) }
    var token by remember { mutableStateOf(start.token) }
    var domain by remember { mutableStateOf(start.domain) }
    var format by remember { mutableStateOf(start.format) }
    var hideSite by remember { mutableStateOf(start.hideSite) }
    var forwardsTo by remember { mutableStateOf(start.forwardsTo.joinToString(", ")) }
    val scheme = MaterialTheme.colorScheme
    fun current() = start.copy(
        kind = kind ?: RelayKind.MANUAL, name = name, baseUrl = baseUrl, token = token, domain = domain, format = format,
        hideSite = hideSite, forwardsTo = forwardsTo.split(Regex("[,;\\s]+")).filter { it.isNotBlank() },
    )
    val save = {
        model.run {
            if (kind == null) throw app.sudopersona.core.UserError("Select a relay service.")
            model.requireRelayNotShared(current())
            model.personas.saveRelay(current())
            model.changed()
            onClose()
        }
    }

    @Composable
    fun note(text: String) = Text(text, fontSize = 12.sp, color = scheme.onSurfaceVariant)

    VaultDialog(
        title = if (isNew) "Add Email Relay" else "Edit ${start.name}",
        onDismiss = onClose,
        actions = {
            if (!isNew) {
                DialogGhost("Delete Relay", danger = true) {
                    model.run {
                        model.personas.deleteRelay(start)
                        model.changed()
                        onClose()
                    }
                }
                Spacer(Modifier.weight(1f))
            }
            if (kind == RelayKind.ADDY || kind == RelayKind.SIMPLELOGIN) DialogGhost("Test Connection") {
                model.run { model.message = "Connected: ${providerFor(validateRelay(current()), model.session.http, model.core.generators).test()}" }
            }
            DialogPrimary(if (isNew) "Add Relay" else "Save", enabled = !model.busy, onClick = save)
        },
    ) {
        VaultSelect("Relay Service", RelayKind.entries.toList(), kind, { it.label }, placeholder = "Select Relay Service") {
            kind = it
            baseUrl = it.defaultBaseUrl
        }
        val k = kind
        if (k != null) {
            VaultInput("Name", name, { name = it }, placeholder = "e.g. ${k.label}")
            when (k) {
                RelayKind.ADDY, RelayKind.SIMPLELOGIN -> {
                    VaultInput("Server", baseUrl, { baseUrl = it }, placeholder = k.defaultBaseUrl, keyboard = KeyboardType.Uri, mono = true)
                    note("Self-hosting? Put your own ${k.label} address here.")
                    VaultInput("API Token", token, { token = it }, secret = true, mono = true)
                    if (k == RelayKind.ADDY) {
                        VaultInput("Alias Domain", domain, { domain = it }, placeholder = "anonaddy.me")
                        note("A shared domain (anonaddy.me) is unlinkable; your username or custom domain lets sites correlate personas.")
                        VaultSelect("Alias Format", listOf("random_characters", "uuid", "random_words"), format.ifBlank { "random_characters" }, { formatLabel(it) }) { format = it }
                    } else {
                        VaultSelect("Alias Format", listOf("uuid", "word"), format.ifBlank { "uuid" }, { formatLabel(it) }) { format = it }
                    }
                }
                RelayKind.CATCH_ALL -> {
                    VaultInput("Domain", domain, { domain = it }, placeholder = "mail.example.com")
                    VaultSelect("Address Style", listOf("random", "website"), format.ifBlank { "random" }, { if (it == "website") "Website name" else "Random" }) { format = it }
                    note("Your mail server must accept mail for any address on this domain.")
                }
                RelayKind.SUBADDRESS -> {
                    VaultInput("Your Email", domain, { domain = it }, placeholder = "you@example.com", keyboard = KeyboardType.Email)
                    VaultSelect("Tag Style", listOf("random", "website"), format.ifBlank { "random" }, { if (it == "website") "Website name" else "Random" }) { format = it }
                    note("Creates you+tag@example.com. Your provider must support +addressing. The base address is visible, so sites can link these.")
                }
                RelayKind.DUCKDUCKGO, RelayKind.FIREFOX_RELAY, RelayKind.FASTMAIL -> {
                    VaultInput("API Token", token, { token = it }, secret = true, mono = true)
                    note("Aliases are created through Bitwarden's SDK forwarders. Disable them in ${k.label} itself.")
                }
                RelayKind.FORWARD_EMAIL -> {
                    VaultInput("API Token", token, { token = it }, secret = true, mono = true)
                    VaultInput("Domain", domain, { domain = it }, placeholder = "example.com")
                }
                RelayKind.MANUAL -> note("You type the alias for each login yourself (any provider).")
            }
            if (k != RelayKind.MANUAL) {
                Column {
                    VaultCheck(hideSite, "Don't tell ${k.label} which site each new alias is for") { hideSite = it }
                    note(
                        when {
                            (k == RelayKind.CATCH_ALL || k == RelayKind.SUBADDRESS) && format == "website" -> "The address style above puts the site's name in the address itself. Pick Random to keep it out."
                            else -> "If ${k.label} is breached, its aliases can't be matched to sites: which alias is for which site stays only in your encrypted vault. ${k.label}'s own dashboard won't say either."
                        },
                    )
                }
                if (!isNew && (k == RelayKind.ADDY || k == RelayKind.SIMPLELOGIN)) {
                    Row { ActionButton(Icons.Outlined.LinkOff, "Remove Site Names from Existing Aliases") {
                        model.run {
                            val r = model.personas.forgetSitesAtRelay(start)
                            model.message = "Cleared the site from ${r.atRelay} alias note${if (r.atRelay == 1) "" else "s"} at ${start.name}." +
                                (if (k == RelayKind.SIMPLELOGIN) " SimpleLogin also keeps where each alias was used; its API can't remove that." else "") +
                                (if (r.failed.isNotEmpty()) " ${r.failed.size} failed: ${r.failed.joinToString()}" else "")
                        }
                    } }
                }
                if (k != RelayKind.ADDY && k != RelayKind.SIMPLELOGIN) {
                    VaultInput("Forwards To", forwardsTo, { forwardsTo = it }, placeholder = "Optional: the inbox(es) it delivers to, e.g. you@proton.me", keyboard = KeyboardType.Email)
                    note("Lets the Audit show what that inbox can reset. Addy.io and SimpleLogin are asked instead.")
                }
            }
        }
    }
}

private fun formatLabel(f: String): String = when (f) {
    "random_characters" -> "Random characters"
    "uuid" -> "UUID"
    "random_words" -> "Random words"
    "word" -> "Word"
    else -> f
}

/* ------------------------------------------------------------------ audit & settings */

@Composable
private fun AuditTab(model: AppModel) {
    val exposure = model.exposure
    model.revision // read again after a relay check or a vault change
    val findings = model.personas.audit(
        exposure ?: app.sudopersona.persona.ExposureResult(),
        pseudonym = model.active.rules == app.sudopersona.persona.RiskProfile.PSEUDONYM,
    ) + model.crossProfileFindings()
    val scheme = MaterialTheme.colorScheme
    val dark = isDark()
    Page(
        "Audit",
        subtitle = "Checks every persona for shared aliases, weak, reused or breached passwords, insecure sites, and logins the kill switch can't reach.",
        actions = { ActionButton(Icons.Outlined.TravelExplore, if (exposure == null) "Check Online" else "Check Again") { model.checkExposure() } },
    ) {
        Text(
            if (exposure == null) "Check Online looks up breached passwords with Have I Been Pwned (only the first 5 characters of each password's SHA-1 hash are sent), and downloads Have I Been Pwned's public list of breached sites 2fa.directory's public list of sites offering authenticator 2FA, and the passkeys directory's list of sites supporting passkeys, all matched on this device. Nothing else leaves the device, and results are forgotten when you lock."
            else "Online checks done: ${exposure.pwned.size} breached password(s); your sites checked against ${exposure.breaches?.size?.let { "$it known breaches" } ?: "no breach list (it didn't load)"}; 2FA checked against ${exposure.totpDomains?.size ?: 0} sites; passkeys against ${exposure.passkeySites?.size?.let { "$it sites" } ?: "no list (it didn't load)"}. Results are forgotten when you lock.",
            fontSize = 12.5.sp,
            color = scheme.onSurfaceVariant,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            listOf(Severity.HIGH, Severity.MEDIUM, Severity.LOW, Severity.INFO).forEach { sev ->
                val n = findings.count { it.severity == sev }
                Panel(Modifier.weight(1f), padding = 16.dp) {
                    Text(
                        "$n",
                        fontSize = 28.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = when {
                            n == 0 -> scheme.onSurface
                            sev == Severity.HIGH -> scheme.error
                            sev == Severity.MEDIUM -> if (dark) Color(0xFFF0C060) else Color(0xFF8F6400)
                            else -> scheme.onSurface
                        },
                    )
                    Text(sev.name.lowercase().replaceFirstChar { it.uppercase() }, fontSize = 12.sp, color = scheme.onSurfaceVariant)
                }
            }
        }
        RelayStatusPanel(model)
        LeakPanel(model)
        CanaryPanel(model)
        BlastRadiusPanel(model)
        if (findings.isEmpty()) {
            Panel(Modifier.fillMaxWidth(), padding = 16.dp) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Shield, null, Modifier.size(20.dp), tint = if (dark) Color(0xFF5FD99A) else Color(0xFF157A4A))
                    Spacer(Modifier.width(12.dp))
                    Text("No findings. Aliases are unique, passwords are strong and every login is reachable by the kill switch.", fontSize = 14.sp)
                }
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            findings.forEach { f ->
                Panel(Modifier.fillMaxWidth(), padding = 14.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Badge(
                            when (f.severity) {
                                Severity.HIGH -> "High"
                                Severity.MEDIUM -> "Medium"
                                Severity.LOW -> "Low"
                                Severity.INFO -> "Info"
                            },
                            when (f.severity) {
                                Severity.HIGH -> BadgeTone.DANGER
                                Severity.MEDIUM -> BadgeTone.WARN
                                else -> BadgeTone.NEUTRAL
                            },
                            width = 72.dp,
                        )
                        Spacer(Modifier.width(12.dp))
                        Text(f.message, fontSize = 14.sp, modifier = Modifier.weight(1f))
                        if (f.action == app.sudopersona.persona.FindingAction.REVIEW_BREACH) f.itemId?.let { id ->
                            TextButton(onClick = { model.markBreachReviewed(id) }) { Text("Mark Reviewed") }
                        }
                        f.personaId?.let { pid ->
                            SmallIcon(Icons.Outlined.ChevronRight, "Open Persona") { model.openPersona(pid) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsTab(model: AppModel) {
    val acct = model.vault.account
    val snap = model.vault.snapshot
    var page by remember { mutableStateOf(SettingsPage.GENERAL) }
    val pinHost = acct?.server?.takeIf { it.kind == ServerConfig.Kind.SELF_HOSTED }?.let { app.sudopersona.platform.TlsPins.hostOf(it.baseUrl) }
    var pin by remember(pinHost) { mutableStateOf(pinHost?.let { app.sudopersona.platform.TlsPins.pinOf(it) }) }
    Page("Settings", subtitle = "Your vault account, email relays, browser profiles and this app.") {
        SettingsTabs(page) { page = it }
        when (page) {
        SettingsPage.GENERAL -> {
        SettingsSection("Account", note = "Each risk profile is its own Bitwarden account. Lock locks every profile; Sign Out only this one.")
        DetailCard {
            row { FieldRow("Risk Profile", { ProfileLine(model.active) }) }
            row { FieldRow("Email", { Text(acct?.material?.email.orEmpty(), fontSize = 13.sp, fontFamily = FontFamily.Monospace) }) }
            row { FieldRow("Server", { Text(acct?.server?.label.orEmpty(), fontSize = 13.sp) }) }
            pinHost?.let { host ->
                row {
                    FieldRow("Certificate", {
                        Text(
                            pin?.let { "Pinned since ${it.since.take(10)}: only this key or its CA (${it.anchor.substringAfter("CN=").substringBefore(',')}) is accepted." }
                                ?: "Pinned on the next connection.",
                            fontSize = 13.sp,
                        )
                    }) {
                        if (pin != null) TextButton(onClick = {
                            app.sudopersona.platform.TlsPins.forget(host)
                            pin = null
                            model.message = "The next connection to $host will be trusted and pinned. Only do this if you changed its certificate authority yourself."
                        }) { Text("Trust New Certificate") }
                    }
                }
            }
            if ((snap?.undecryptable ?: 0) > 0) row {
                FieldRow("Hidden Items", { Text("${snap!!.undecryptable} item(s) couldn't be decrypted and are hidden. They are untouched in your vault.", fontSize = 13.sp) })
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ActionButton(Icons.Outlined.Sync, "Sync Now") { model.sync() }
            ActionButton(Icons.Outlined.Lock, "Lock") { model.lock() }
            ActionButton(Icons.AutoMirrored.Outlined.Logout, "Sign Out", danger = true) { model.signOut() }
        }
        if (!model.active.tier) Hint("Signing out also removes ${model.active.label} from SudoVault. Add it again to use it.")
        AppearanceSection(model)
        AutoLockSection(model)
        QuickMintSection()
        WebsiteIconsSection(model)
        TorSection(model)
        }
        SettingsPage.RELAYS -> RelaysSection(model)
        SettingsPage.REAL_INFO -> RealInfoSection(model)
        SettingsPage.BROWSER -> PrimaryBrowserSection(model)
        SettingsPage.ABOUT -> {
        SettingsSection("About")
        Panel(Modifier.fillMaxWidth(), padding = 16.dp) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BrandMark(36.dp)
                Spacer(Modifier.width(12.dp))
                Column {
                    Text("SudoVault", fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                    Text("Free software · GPL-3.0", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Text(
                "Vault encryption, generators and 2FA codes use Bitwarden's open-source SDK (sdk-internal, GPL-3.0 build). Not affiliated with Bitwarden, Inc.; works with Bitwarden and Vaultwarden servers. File attachments need Bitwarden Premium on bitwarden.com; Vaultwarden allows them.",
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 6.dp),
            )
            val sdk = app.sudopersona.AppBuild.SDK_COMMIT.take(7)
            Text(
                "Version ${app.sudopersona.AppBuild.VERSION}" + if (sdk.isNotEmpty()) " · Bitwarden SDK $sdk" else "",
                fontSize = 12.sp,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp),
            )
            if (model.updatesSupported) {
                Row(Modifier.padding(top = 10.dp)) {
                    val label = model.updateAvailable?.let { "Update App (version $it available)" } ?: "Update App"
                    ActionButton(Icons.Outlined.SystemUpdateAlt, label) { model.updateApp() }
                }
            }
        }
        FeaturesSection()
        }
        }
    }
}
