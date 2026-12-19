package app.sudopersona.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material3.Icon
import androidx.compose.ui.draw.clip
import app.sudopersona.persona.RiskProfile
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Card
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp

private val Lavender = Color(0xFFB9A7FF)
private val Violet = Color(0xFF6B52E0)

/*
 * The app's colours. background is the page, surface is cards, the surfaceContainer ones are
 * lighter or darker layers (Lowest is sunken boxes), outline is borders, onSurfaceVariant is grey text.
 */
private val Dark: ColorScheme = darkColorScheme(
    primary = Lavender,
    onPrimary = Color(0xFF1B1430),
    secondary = Color(0xFF6FD6C0),
    background = Color(0xFF121216),
    onBackground = Color(0xFFECECF1),
    surface = Color(0xFF1B1B21),
    onSurface = Color(0xFFECECF1),
    surfaceVariant = Color(0xFF22222A),
    onSurfaceVariant = Color(0xFF9A9AA8),
    surfaceContainerLowest = Color(0xFF0D0D10),
    surfaceContainerLow = Color(0xFF17171C),
    surfaceContainer = Color(0xFF1B1B21),
    surfaceContainerHigh = Color(0xFF22222A),
    surfaceContainerHighest = Color(0xFF2A2A33),
    outline = Color(0xFF3A3A46),
    outlineVariant = Color(0xFF2E2E38),
    error = Color(0xFFFF7A85),
    errorContainer = Color(0xFF3B1D24),
)

private val Light: ColorScheme = lightColorScheme(
    primary = Violet,
    onPrimary = Color.White,
    secondary = Color(0xFF138A71),
    background = Color(0xFFF3F3F7),
    onBackground = Color(0xFF1A1A22),
    surface = Color.White,
    onSurface = Color(0xFF1A1A22),
    surfaceVariant = Color(0xFFF6F6FA),
    onSurfaceVariant = Color(0xFF5F5F6E),
    surfaceContainerLowest = Color(0xFFE9E9F0),
    surfaceContainerLow = Color(0xFFF6F6FA),
    surfaceContainer = Color.White,
    surfaceContainerHigh = Color(0xFFF6F6FA),
    surfaceContainerHighest = Color(0xFFECECF3),
    outline = Color(0xFFC9C9D6),
    outlineVariant = Color(0xFFDCDCE6),
    error = Color(0xFFC8323F),
    errorContainer = Color(0xFFFBE6E8),
)

/** The app's colours (and site icons) for screens shown outside [App], like the phone's autofill screen. */
@Composable
fun SudoVaultTheme(model: AppModel, content: @Composable () -> Unit) {
    val dark = when (model.theme) {
        app.sudopersona.platform.ThemeMode.SYSTEM -> isSystemInDarkTheme()
        app.sudopersona.platform.ThemeMode.LIGHT -> false
        app.sudopersona.platform.ThemeMode.DARK -> true
    }
    MaterialTheme(colorScheme = if (dark) Dark else Light) {
        CompositionLocalProvider(LocalSiteIcons provides model.icons) {
            Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background, content = content)
        }
    }
}

/**
 * Where every screen of the app starts, on every device. Phones pass in their one [shared] app state,
 * so the autofill screen and the app see the same open (or locked) vaults.
 */
@Composable
fun App(shared: AppModel? = null) {
    val scope = rememberCoroutineScope()
    val model = remember { shared ?: AppModel(scope) }
    val dark = when (model.theme) {
        app.sudopersona.platform.ThemeMode.SYSTEM -> isSystemInDarkTheme()
        app.sudopersona.platform.ThemeMode.LIGHT -> false
        app.sudopersona.platform.ThemeMode.DARK -> true
    }
    MaterialTheme(colorScheme = if (dark) Dark else Light) {
        val snackbar = remember { SnackbarHostState() }
        LaunchedEffect(Unit) {
            model.checkForUpdateQuietly()
            model.startRelayChecks()
        }
        // The computer's keyboard shortcut opens New Identity (it shows once the profile on screen is unlocked).
        androidx.compose.runtime.DisposableEffect(model) {
            QuickMintHotkey.onPress = { site -> model.openMint(site) }
            onDispose { QuickMintHotkey.onPress = null }
        }
        // Auto-lock: every few seconds, while any profile is open, check if it's been idle too long.
        LaunchedEffect(model.anyUnlocked) {
            while (model.anyUnlocked) {
                kotlinx.coroutines.delay(5_000)
                model.lockIfIdle()
            }
        }
        LaunchedEffect(model.message) {
            model.message?.let {
                // An Undo button only shows with the message it belongs to.
                val undo = model.undo
                model.undo = null
                val result = if (undo == null) snackbar.showSnackbar(it)
                else snackbar.showSnackbar(it, actionLabel = "Undo", duration = androidx.compose.material3.SnackbarDuration.Long)
                if (model.message == it) model.message = null
                if (result == androidx.compose.material3.SnackbarResult.ActionPerformed) undo?.invoke()
            }
        }
        CompositionLocalProvider(LocalSiteIcons provides model.icons) {
        Scaffold(snackbarHost = { SnackbarHost(snackbar) }) { padding ->
            Surface(
                Modifier.fillMaxSize().padding(padding)
                    // Any click, tap or key press counts as activity for auto-lock. It's only watched, never blocked.
                    .pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) {
                                awaitPointerEvent(PointerEventPass.Initial)
                                model.touch()
                            }
                        }
                    }
                    .onPreviewKeyEvent { model.touch(); false },
                color = MaterialTheme.colorScheme.background,
            ) {
                Box(Modifier.fillMaxSize()) {
                    Column(Modifier.fillMaxSize()) {
                        // Once unlocked, the main screen shows the profile buttons in its top bar (or their own row on narrow windows).
                        if (model.stage != Stage.Unlocked) ProfileSwitcher(model)
                        Box(Modifier.weight(1f).fillMaxWidth()) {
                            // Each profile gets fresh screens, so typed text and scroll position don't carry over between accounts.
                            androidx.compose.runtime.key(model.active) {
                                when (val s = model.stage) {
                                    Stage.Connect -> ConnectScreen(model)
                                    is Stage.SignIn -> SignInScreen(model, s)
                                    is Stage.TwoFactor -> TwoFactorScreen(model, s)
                                    is Stage.NewDevice -> NewDeviceScreen(model, s)
                                    is Stage.ApiKey -> ApiKeyScreen(model, s)
                                    Stage.Locked -> UnlockScreen(model)
                                    Stage.Unlocked -> MainScreen(model)
                                }
                            }
                        }
                    }
                    // Settings can't be opened before sign-in, so the update is offered here.
                    if (model.updatesSupported && model.stage != Stage.Unlocked && (model.updateRequired || model.updateAvailable != null)) {
                        UpdateBanner(model, Modifier.align(Alignment.BottomCenter).padding(16.dp))
                    }
                    if (model.managingProfiles) ManageProfilesDialog(model)
                    if (model.stage == Stage.Unlocked) QuickMintDialog(model)
                    if (model.busy) LinearProgressIndicator(Modifier.fillMaxWidth().height(2.dp).align(Alignment.TopCenter))
                }
            }
        }
        }
    }
}

@Composable
private fun UpdateBanner(model: AppModel, modifier: Modifier) {
    androidx.compose.material3.Card(modifier.widthIn(max = 460.dp).fillMaxWidth()) {
        androidx.compose.foundation.layout.Row(
            Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            androidx.compose.material3.Text(
                if (model.updateRequired) "Bitwarden needs a newer version of this app." else "Version ${model.updateAvailable} is available.",
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            androidx.compose.material3.TextButton(onClick = { model.updateApp() }) { androidx.compose.material3.Text("Update App") }
        }
    }
}

/* ------------------------------------------------------------------ risk profiles */

internal val RiskProfile.dot: Color get() = Color(color)

/** What a profile is doing right now, for the profile buttons. */
private fun ProfileSession.stateLabel(): String = when {
    isUnlocked -> "Unlocked"
    vault.isSignedIn -> "Locked"
    else -> "Not set up"
}

/** One button for each risk profile (each its own vault account), in a bar of its own above screens with no top bar. */
@Composable
internal fun ProfileSwitcher(model: AppModel) {
    Row(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerLowest).padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ProfilePills(model)
        Spacer(Modifier.weight(1f))
        AddAccountButton(model)
        ManageProfilesButton(model)
    }
}

/**
 * Just the profile buttons, for their own bar or inside the main top bar: the three tiers, then one
 * drop-down button with every extra account plus "Add Account".
 */
@Composable
internal fun ProfilePills(model: AppModel, modifier: Modifier = Modifier) {
    Row(
        modifier,
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        model.profiles.filter { it.tier }.forEach { p ->
            val s = model.sessions.getValue(p)
            Tip("${p.label}: ${p.description}, e.g. ${p.examples.lowercase()}. ${s.stateLabel()}.") {
                ProfilePill(p.label, p.dot, p == model.active, enabled = !model.busy, onClick = { model.switchProfile(p) }) { StateIcon(s) }
            }
        }
        ExtraAccountsPill(model)
    }
}

/** A rounded button: a dot, a name, then [trailing] (a status or drop-down icon). */
@Composable
private fun ProfilePill(label: String, dot: Color?, selected: Boolean, enabled: Boolean, onClick: () -> Unit, trailing: @Composable () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(50)
    Row(
        Modifier
            .clip(shape)
            .background(if (selected) scheme.surfaceContainerHighest else Color.Transparent)
            .border(1.dp, if (selected && dot != null) dot.copy(alpha = 0.7f) else scheme.outlineVariant, shape)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (dot != null) {
            Box(Modifier.size(8.dp).clip(androidx.compose.foundation.shape.CircleShape).background(dot))
            Spacer(Modifier.width(8.dp))
        }
        Text(label, style = MaterialTheme.typography.labelLarge, color = if (selected) scheme.onSurface else scheme.onSurfaceVariant, maxLines = 1)
        Spacer(Modifier.width(6.dp))
        trailing()
    }
}

/** Unlocked, locked or not set up, shown as a small icon. */
@Composable
private fun StateIcon(s: ProfileSession) = Icon(
    when {
        s.isUnlocked -> Icons.Outlined.LockOpen
        s.vault.isSignedIn -> Icons.Outlined.Lock
        else -> Icons.Outlined.Add
    },
    s.stateLabel(),
    Modifier.size(14.dp),
    tint = MaterialTheme.colorScheme.onSurfaceVariant,
)

/** One small row in a drop-down list: a 16 dp space at the start, the name, and an optional grey note on the right. */
@Composable
private fun MenuRow(
    leading: @Composable () -> Unit,
    text: String,
    selected: Boolean = false,
    trailing: String? = null,
    color: Color = Color.Unspecified,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 6.dp)
            .clip(androidx.compose.foundation.shape.RoundedCornerShape(6.dp))
            .background(if (selected) scheme.surfaceContainerHighest else Color.Transparent)
            .clickable(onClick = onClick)
            .heightIn(min = 36.dp)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(16.dp), contentAlignment = Alignment.Center) { leading() }
        Spacer(Modifier.width(10.dp))
        Text(
            text,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (selected) androidx.compose.ui.text.font.FontWeight.SemiBold else androidx.compose.ui.text.font.FontWeight.Medium,
            color = if (color != Color.Unspecified) color else scheme.onSurface,
            maxLines = 1,
            modifier = Modifier.weight(1f),
        )
        if (trailing != null) {
            Spacer(Modifier.width(12.dp))
            Text(trailing, style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant, maxLines = 1)
        }
    }
}

/**
 * The extra accounts, in one drop-down button. It shows the open extra account's name while one is
 * in use, or else "Other" (or "Add Account" before there are any).
 */
@Composable
private fun ExtraAccountsPill(model: AppModel) {
    val scheme = MaterialTheme.colorScheme
    val extras = model.profiles.filterNot { it.tier }
    if (extras.isEmpty()) return
    val current = model.active.takeIf { !it.tier }
    var open by remember { mutableStateOf(false) }
    Box {
        Tip("Accounts outside the three risk tiers") {
            ProfilePill(
                label = current?.label ?: "Other (${extras.size})",
                dot = current?.dot,
                selected = current != null,
                enabled = !model.busy,
                onClick = { open = true },
            ) {
                Icon(Icons.Outlined.ExpandMore, null, Modifier.size(16.dp), tint = scheme.onSurfaceVariant)
            }
        }
        DropdownMenu(
            expanded = open,
            onDismissRequest = { open = false },
            modifier = Modifier.widthIn(min = 220.dp),
            shape = androidx.compose.foundation.shape.RoundedCornerShape(10.dp),
        ) {
            extras.forEach { p ->
                val s = model.sessions.getValue(p)
                val selected = p == model.active
                MenuRow(
                    leading = { Box(Modifier.size(8.dp).clip(androidx.compose.foundation.shape.CircleShape).background(p.dot)) },
                    text = p.label,
                    selected = selected,
                    trailing = s.stateLabel(),
                ) { open = false; model.switchProfile(p) }
            }
        }
    }
}

/** A "+" button that adds another vault account outside the three tiers (it opens under "Other"). */
@Composable
internal fun AddAccountButton(model: AppModel) {
    Tip("Add Account") {
        androidx.compose.material3.IconButton(onClick = { model.addProfile() }, enabled = !model.busy) {
            Icon(Icons.Outlined.Add, "Add Account", tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** A gear button that opens "Manage Accounts". It only shows once there's an extra account. */
@Composable
internal fun ManageProfilesButton(model: AppModel) {
    if (model.profiles.all { it.tier }) return
    Tip("Manage Added Accounts") {
        androidx.compose.material3.IconButton(onClick = { model.managingProfiles = true }) {
            Icon(Icons.Outlined.Settings, "Manage Added Accounts", tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Rename the extra (Other) accounts, set their audit rules, or remove them. The three risk tiers can't be changed here. */
@Composable
internal fun ManageProfilesDialog(model: AppModel) {
    val extras = model.profiles.filterNot { it.tier }
    val names = remember { androidx.compose.runtime.mutableStateMapOf<String, String>().apply { extras.forEach { put(it.key, it.label) } } }
    // each account's key -> the key of the tier whose rules it follows ("" means none)
    val rules = remember { androidx.compose.runtime.mutableStateMapOf<String, String>().apply { extras.forEach { put(it.key, it.treatAs?.key.orEmpty()) } } }
    var removing by remember { mutableStateOf<RiskProfile?>(null) }
    val close = { model.managingProfiles = false }
    val save = {
        model.run {
            model.profiles.filterNot { it.tier }.forEach { p ->
                names[p.key]?.let { if (it.trim() != p.label) model.renameProfile(p, it) }
                rules[p.key]?.let { k -> if (k != p.treatAs?.key.orEmpty()) model.setTreatAs(p, RiskProfile.entries.firstOrNull { it.key == k }) }
            }
            close()
        }
    }
    VaultDialog(
        "Manage Added Accounts",
        close,
        dirty = extras.any { names[it.key]?.trim() != it.label || rules[it.key] != it.treatAs?.key.orEmpty() },
        actions = {
            DialogGhost("Cancel", onClick = close)
            DialogPrimary("Save", enabled = !model.busy) { save() }
        },
    ) {
        Text(
            "Accounts you added beyond Verified, Verified Alias and Pseudonym. Each is its own Bitwarden account. " +
                "Treat Like gives one the same audit checks as a tier, e.g. Pseudonym flags any real info in it. " +
                "Removing one signs it out of this device; the Bitwarden account itself isn't touched.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (extras.isEmpty()) Text("No added accounts left.", style = MaterialTheme.typography.bodyMedium)
        extras.forEach { p ->
            val s = model.sessions[p]
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(8.dp).clip(androidx.compose.foundation.shape.CircleShape).background(p.dot))
                Spacer(Modifier.width(10.dp))
                Box(Modifier.weight(1f)) {
                    VaultInput(null, names[p.key] ?: p.label, { names[p.key] = it }, placeholder = "Account name", onSubmit = { save() })
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    s?.vault?.account?.material?.email ?: s?.stateLabel().orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 160.dp),
                )
                Tip("Remove ${p.label}") {
                    androidx.compose.material3.IconButton(onClick = { removing = p }, enabled = !model.busy) {
                        Icon(androidx.compose.material.icons.Icons.Outlined.Delete, "Remove ${p.label}", tint = MaterialTheme.colorScheme.error)
                    }
                }
            }
            Box(Modifier.padding(start = 18.dp, end = 48.dp)) {
                VaultSelect(
                    "Treat Like",
                    listOf("") + RiskProfile.entries.map { it.key },
                    rules[p.key].orEmpty(),
                    { k -> RiskProfile.entries.firstOrNull { it.key == k }?.label ?: "None" },
                ) { rules[p.key] = it }
            }
        }
    }
    removing?.let { p ->
        ConfirmDialog(
            "Remove ${p.label}?",
            "Signs ${p.label} out of this device and removes its pill. Its Bitwarden account and vault stay as they are; add it again any time with +.",
            confirm = "Remove",
            onDismiss = { removing = null },
        ) {
            removing = null
            names.remove(p.key)
            model.removeProfile(p)
        }
    }
}

/** Shows which risk profile this screen is for: a small label with the profile's dot and name. Hover to see what it's for. */
@Composable
internal fun ProfileBadge(p: RiskProfile) {
    val scheme = MaterialTheme.colorScheme
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(50)
    Tip("${p.description}. For example: ${p.examples}.") {
        Row(
            Modifier.clip(shape).background(p.dot.copy(alpha = 0.12f)).border(1.dp, p.dot.copy(alpha = 0.45f), shape)
                .padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(7.dp).clip(androidx.compose.foundation.shape.CircleShape).background(p.dot))
            Spacer(Modifier.width(7.dp))
            Text("${p.label} Profile", style = MaterialTheme.typography.labelMedium, color = scheme.onSurface)
        }
    }
}

/** The profile's name and what belongs in it, for Settings. */
@Composable
internal fun ProfileLine(p: RiskProfile) {
    Column(verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(4.dp)) {
        ProfileBadge(p)
        val rules = when {
            p.tier -> ""
            p.treatAs != null -> " Audited like ${p.treatAs.label}."
            else -> " No tier's audit rules (set one with Treat Like in Manage Added Accounts)."
        }
        Text("${p.description}, e.g. ${p.examples.lowercase()}.$rules", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/* ------------------------------------------------------------------ shared bits */


@Composable
internal fun Field(label: String, value: String, onChange: (String) -> Unit, secret: Boolean = false, placeholder: String = "", keyboard: KeyboardType = KeyboardType.Text) {
    Box(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
        VaultInput(label, value, onChange, placeholder = placeholder, secret = secret, keyboard = keyboard)
    }
}

/** A drop-down list with a label saying what it picks (like "Browser"). The box shows the current choice. */
@Composable
internal fun <T> Picker(label: String, options: List<T>, selected: T, text: (T) -> String, onPick: (T) -> Unit) {
    Box(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
        VaultSelect(label, options, selected, text, placeholder = "Select $label", onPick = onPick)
    }
}

@Composable
internal fun Hint(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 4.dp))
}

@Composable
internal fun RowGap(content: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) { content() }
}
