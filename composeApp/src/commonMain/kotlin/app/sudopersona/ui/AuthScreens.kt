package app.sudopersona.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.IconButton
import androidx.compose.foundation.layout.RowScope
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.sudopersona.bitwarden.ServerConfig
import app.sudopersona.core.UserError
import app.sudopersona.platform.Platform

/*
 * The start-up screens: a card in the middle with the logo, sunken text boxes, square-cornered
 * main buttons and small outlined buttons.
 */

/* ------------------------------------------------------------------ connect: where does the vault live? */

@Composable
fun ConnectScreen(model: AppModel) {
    val lastSelfHost = model.vault.account?.server?.takeIf { it.kind == ServerConfig.Kind.SELF_HOSTED }?.baseUrl
    var selfHost by remember { mutableStateOf(model.connectSelfHost) }
    var url by remember { mutableStateOf(lastSelfHost.orEmpty()) }

    if (!selfHost) {
        AuthCard(
            title = "Connect Your Vault",
            intro = "Choose where this profile's vault is stored. Everything is encrypted on this device with Bitwarden's open-source SDK.",
            profile = model.active,
        ) {
            Small("Give each profile its own Bitwarden account, with a different email and master password. If one is ever exposed, the others stay separate.")
            ConnectOption("Bitwarden Account", "Sign in with your bitwarden.com or bitwarden.eu account.") {
                model.stage = Stage.SignIn(ServerConfig(ServerConfig.Kind.CLOUD_US))
            }
            ConnectOption(
                "Self-Hosted Server",
                "Your own Vaultwarden or Bitwarden server, e.g. on your VPS. No bitwarden.com account needed.",
                chip = lastSelfHost?.let { "Last used: ${hostOf(it)}" },
            ) { selfHost = true }
            // Shown before the first sign-in, so even that never shows the server your home internet address.
            if (model.active.rules == app.sudopersona.persona.RiskProfile.PSEUDONYM || model.session.torOn) TorSwitchRow(model)
        }
    } else {
        val submit = {
            try {
                model.connectSelfHost = false
                model.stage = Stage.SignIn(ServerConfig.selfHosted(url))
            } catch (e: UserError) {
                model.message = e.message
            }
        }
        AuthCard(
            title = "Sign In to Your Server",
            intro = "Enter the address of your Vaultwarden or Bitwarden server.",
            profile = model.active,
        ) {
            VaultInput("Server Address", url, { url = it }, placeholder = "https://vault.example.com", keyboard = KeyboardType.Uri, onSubmit = submit)
            PrimaryButton("Continue", onClick = submit)
            Small("No account on your server yet? Open its web vault to create one (if your server allows sign-ups, or ask its admin for an invite).")
            GhostButton("Open My Server’s Web Vault") {
                runCatching { Platform.openExternal(ServerConfig.selfHosted(url).webVaultUrl) }.onFailure { model.message = "Enter your server address first (https://…)." }
            }
            Small("Don’t have a server? Vaultwarden is a lightweight, open-source Bitwarden-compatible server you can run on a small VPS.")
            GhostButton("How to Run Vaultwarden") { Platform.openExternal("https://github.com/dani-garcia/vaultwarden/wiki") }
            GhostButton("Back") {
                model.connectSelfHost = false
                selfHost = false
            }
        }
    }
}

private fun hostOf(url: String): String = url.substringAfter("://").substringBefore('/')

/* ------------------------------------------------------------------ credentials */

@Composable
fun SignInScreen(model: AppModel, s: Stage.SignIn) {
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    val selfHosted = s.server.kind == ServerConfig.Kind.SELF_HOSTED
    val submit = { if (!model.busy) model.signIn(s.server, email, password) }
    AuthCard(
        title = if (selfHosted) "Sign In to Your Server" else "Sign In to Bitwarden",
        intro = "Your master password never leaves this device.",
        profile = model.active,
    ) {
        if (selfHosted) {
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text("Self-Hosted Server", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(hostOf(s.server.baseUrl), fontFamily = FontFamily.Monospace, fontSize = 13.sp, maxLines = 1, modifier = Modifier.weight(1f))
                GhostButton("Change", wide = false) {
                    model.connectSelfHost = true
                    model.cancelSignIn()
                }
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                VaultSelect(
                    "Region",
                    listOf(ServerConfig.Kind.CLOUD_US, ServerConfig.Kind.CLOUD_EU),
                    s.server.kind,
                    { if (it == ServerConfig.Kind.CLOUD_EU) "Bitwarden.eu (EU)" else "Bitwarden.com (US)" },
                ) { model.stage = Stage.SignIn(ServerConfig(it)) }
                GhostButton("Use a Self-Hosted Server Instead", wide = false) {
                    model.connectSelfHost = true
                    model.cancelSignIn()
                }
            }
        }
        VaultInput("Email", email, { email = it }, placeholder = "you@example.com", keyboard = KeyboardType.Email, onSubmit = submit)
        VaultInput("Master Password", password, { password = it }, secret = true, onSubmit = submit)
        PrimaryButton(if (model.busy) "Signing In…" else "Sign In", enabled = !model.busy, onClick = submit)
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            GhostButton("Sign In with an API Key", wide = false) { model.stage = Stage.ApiKey(s.server) }
        }
    }
}

@Composable
fun TwoFactorScreen(model: AppModel, s: Stage.TwoFactor) {
    val names = mapOf(0 to "Authenticator app", 1 to "Email", 3 to "YubiKey (touch the key)", 2 to "Duo", 7 to "FIDO2 / passkey")
    val supported = s.providers.filter { it in listOf(0, 1, 3) }.ifEmpty { listOf(0) }
    var provider by remember { mutableStateOf(supported.first()) }
    var code by remember { mutableStateOf("") }
    var rememberDevice by remember { mutableStateOf(false) }
    val submit = { if (!model.busy) model.answerTwoFactor(s, provider, code, rememberDevice) }
    AuthCard("Two-Step Login", "Enter a code from your chosen method.") {
        VaultSelect("Method", supported, provider, { names[it] ?: "Method $it" }) { provider = it }
        if (s.providers.any { it !in listOf(0, 1, 3) }) Small("Duo and security-key (FIDO2) methods aren't supported here; use one of the listed methods or an API key.")
        if (provider == 1) GhostButton("Send the Code to ${s.emailHint ?: "my email"}", wide = false) { model.sendEmailCode(s) }
        VaultInput(null, code, { code = it }, placeholder = "Code", keyboard = KeyboardType.Number, onSubmit = submit)
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { rememberDevice = !rememberDevice }) {
            Checkbox(rememberDevice, { rememberDevice = it })
            Text("Remember This Device", fontSize = 13.sp)
        }
        PrimaryButton(if (model.busy) "Verifying…" else "Verify", enabled = !model.busy, onClick = submit)
        GhostButton("Back") { model.cancelSignIn() }
    }
}

@Composable
fun NewDeviceScreen(model: AppModel, s: Stage.NewDevice) {
    var code by remember { mutableStateOf("") }
    val submit = { if (!model.busy) model.answerNewDevice(s, code) }
    AuthCard("Verify This Device", "The server emailed a code to confirm this new device. Enter it here.") {
        VaultInput(null, code, { code = it }, placeholder = "Verification code", onSubmit = submit)
        PrimaryButton(if (model.busy) "Verifying…" else "Verify", enabled = !model.busy, onClick = submit)
        Small("If this keeps failing, sign in with an API key instead; it skips device verification.")
        GhostButton("Back") { model.cancelSignIn() }
    }
}

@Composable
fun ApiKeyScreen(model: AppModel, s: Stage.ApiKey) {
    var id by remember { mutableStateOf("") }
    var secret by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    val submit = { if (!model.busy) model.signInWithApiKey(s.server, id, secret, password) }
    AuthCard("Sign In with an API Key", "Find your key in the web vault under Settings → Security → Keys. Your master password is still needed to unlock.", profile = model.active) {
        VaultInput("client_id", id, { id = it }, placeholder = "user.xxxxxxxx-…", onSubmit = submit)
        VaultInput("client_secret", secret, { secret = it }, secret = true, onSubmit = submit)
        VaultInput("Master Password", password, { password = it }, secret = true, onSubmit = submit)
        PrimaryButton(if (model.busy) "Signing In…" else "Sign In", enabled = !model.busy, onClick = submit)
        GhostButton("Back") { model.stage = Stage.SignIn(s.server) }
    }
}

/* ------------------------------------------------------------------ lock screen */

@Composable
fun UnlockScreen(model: AppModel) {
    var password by remember { mutableStateOf("") }
    val submit = {
        if (!model.busy) {
            model.unlock(password)
            password = ""
        }
    }
    AuthCard("SudoVault", "Enter your master password to unlock.", centered = true, profile = model.active) {
        VaultInput(null, password, { password = it }, placeholder = "${model.active.label} Master Password", secret = true, onSubmit = submit)
        Spacer(Modifier.size(2.dp))
        PrimaryButton(if (model.busy) "Unlocking…" else "Unlock", enabled = !model.busy, onClick = submit)
        GhostButton("Sign Out") { model.signOut() }
        if (!model.active.tier) Hint("Signing out also removes this account from SudoVault.")
    }
}

/* ------------------------------------------------------------------ building blocks */

/** A card in the middle: logo, title, a grey intro, then the form. It scrolls when the window is short. */
@Composable
internal fun AuthCard(title: String, intro: String, centered: Boolean = false, profile: app.sudopersona.persona.RiskProfile? = null, content: @Composable ColumnScope.() -> Unit) {
    val scheme = MaterialTheme.colorScheme
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val viewport = maxHeight
        Box(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = viewport).padding(24.dp),
            contentAlignment = Alignment.Center,
        ) {
            Surface(
                Modifier.widthIn(max = 420.dp).fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = scheme.surface,
                border = BorderStroke(1.dp, scheme.outlineVariant),
            ) {
                Column(
                    Modifier.padding(32.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    BrandMark(52.dp)
                    Text(
                        title,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center,
                    )
                    if (profile != null) ProfileBadge(profile)
                    Text(
                        intro,
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                        color = scheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(top = 0.dp),
                    )
                    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp), content = content)
                }
            }
        }
    }
}

/** A big choice you can click. */
@Composable
private fun ConnectOption(title: String, desc: String, chip: String? = null, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val source = remember { MutableInteractionSource() }
    val hover by source.collectIsHoveredAsState()
    val ok = if (isDark()) Color(0xFF5FD99A) else Color(0xFF157A4A)
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = if (hover) lerp(scheme.surfaceContainerHigh, scheme.primary, 0.08f) else scheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, if (hover) scheme.primary else scheme.outlineVariant),
        interactionSource = source,
    ) {
        Column(
            Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Text(desc, fontSize = 12.5.sp, color = scheme.onSurfaceVariant)
            if (chip != null) {
                Text(
                    chip,
                    fontSize = 12.sp,
                    color = ok,
                    modifier = Modifier.padding(top = 6.dp)
                        .border(1.dp, ok.copy(alpha = 0.4f), RoundedCornerShape(50))
                        .padding(horizontal = 9.dp, vertical = 2.dp),
                )
            }
        }
    }
}

/** A text box with a label, on a sunken background. Pressing Enter sends it. */
@Composable
internal fun VaultInput(
    label: String?,
    value: String,
    onChange: (String) -> Unit,
    placeholder: String = "",
    secret: Boolean = false,
    keyboard: KeyboardType = KeyboardType.Text,
    onSubmit: (() -> Unit)? = null,
    mono: Boolean = false,
    minLines: Int = 1,
    trailing: (@Composable () -> Unit)? = null,
) {
    val scheme = MaterialTheme.colorScheme
    var focused by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (label != null) Text(label, fontSize = 13.sp, fontWeight = FontWeight.Medium)
        BasicTextField(
            value = value,
            onValueChange = onChange,
            singleLine = minLines <= 1,
            minLines = minLines,
            textStyle = TextStyle(color = scheme.onSurface, fontSize = 14.sp, fontFamily = if (mono) FontFamily.Monospace else null),
            cursorBrush = SolidColor(scheme.primary),
            visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
            keyboardOptions = KeyboardOptions(
                keyboardType = if (secret) KeyboardType.Password else keyboard,
                imeAction = if (onSubmit != null) ImeAction.Done else ImeAction.Next,
                autoCorrectEnabled = false,
            ),
            keyboardActions = KeyboardActions(onDone = { onSubmit?.invoke() }),
            modifier = Modifier.fillMaxWidth()
                .onFocusChanged { focused = it.isFocused }
                .onPreviewKeyEvent { e ->
                    if (onSubmit != null && e.type == KeyEventType.KeyDown && (e.key == Key.Enter || e.key == Key.NumPadEnter)) {
                        onSubmit()
                        true
                    } else false
                },
            decorationBox = { inner ->
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                        .background(scheme.surfaceContainerLowest)
                        .border(1.dp, if (focused) scheme.primary else scheme.outlineVariant, RoundedCornerShape(8.dp))
                        .padding(start = 12.dp, end = if (trailing != null) 4.dp else 12.dp),
                    verticalAlignment = if (minLines > 1) Alignment.Top else Alignment.CenterVertically,
                ) {
                    Box(Modifier.weight(1f).padding(vertical = 10.dp)) {
                        if (value.isEmpty() && placeholder.isNotEmpty()) Text(placeholder, fontSize = 14.sp, color = scheme.onSurfaceVariant)
                        inner()
                    }
                    if (trailing != null) Row(verticalAlignment = Alignment.CenterVertically) { trailing() }
                }
            },
        )
    }
}

/**
 * A drop-down list with a label saying what it picks. With nothing picked yet ([selected] empty)
 * it shows [placeholder] (like "Select browser") instead of the first choice. The list opens under
 * the box, just as wide, with the current choice ticked.
 */
@Composable
internal fun <T> VaultSelect(
    label: String?,
    options: List<T>,
    selected: T?,
    text: (T) -> String,
    placeholder: String = "Select…",
    onPick: (T) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val density = LocalDensity.current
    var open by remember { mutableStateOf(false) }
    var fieldWidth by remember { mutableStateOf(0.dp) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (label != null) Text(label, fontSize = 13.sp, fontWeight = FontWeight.Medium)
        Box {
            Row(
                Modifier.fillMaxWidth()
                    .onGloballyPositioned { fieldWidth = with(density) { it.size.width.toDp() } }
                    .clip(RoundedCornerShape(8.dp))
                    .background(scheme.surfaceContainerLowest)
                    .border(1.dp, if (open) scheme.primary else scheme.outlineVariant, RoundedCornerShape(8.dp))
                    .clickable { open = true }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    if (selected == null) placeholder else text(selected),
                    fontSize = 14.sp,
                    color = if (selected == null) scheme.onSurfaceVariant else scheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                Icon(Icons.Outlined.KeyboardArrowDown, null, Modifier.size(18.dp), tint = scheme.onSurfaceVariant)
            }
            DropdownMenu(
                expanded = open,
                onDismissRequest = { open = false },
                modifier = Modifier.width(fieldWidth).background(scheme.surfaceContainerHigh),
            ) {
                options.forEach { o ->
                    val on = o == selected
                    DropdownMenuItem(
                        text = { Text(text(o), fontSize = 14.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal) },
                        trailingIcon = if (on) ({ Icon(Icons.Outlined.Check, null, Modifier.size(16.dp), tint = scheme.primary) }) else null,
                        onClick = {
                            onPick(o)
                            open = false
                        },
                    )
                }
            }
        }
    }
}

/** A tick box with its label. Clicking anywhere on the row ticks it. */
@Composable
internal fun VaultCheck(checked: Boolean, label: String, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp)).clickable { onChange(!checked) },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked, onChange, modifier = Modifier.size(32.dp))
        Spacer(Modifier.width(6.dp))
        Text(label, fontSize = 13.sp)
    }
}

/**
 * A pop-up window: a bold title with a close ✕, a middle part that scrolls, and buttons at the
 * bottom right. With [dirty], closing with ✕, Esc or a click outside asks before throwing away your
 * changes (a Cancel button still closes right away).
 */
@Composable
internal fun VaultDialog(
    title: String,
    onDismiss: () -> Unit,
    dirty: Boolean = false,
    actions: @Composable RowScope.() -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    var confirmDiscard by remember { mutableStateOf(false) }
    val dismiss = { if (dirty) confirmDiscard = true else onDismiss() }
    Dialog(onDismissRequest = dismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            Modifier.padding(24.dp).widthIn(max = 560.dp).fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = scheme.surface,
            border = BorderStroke(1.dp, scheme.outline),
            shadowElevation = 24.dp,
        ) {
            Column {
                Row(Modifier.fillMaxWidth().padding(start = 22.dp, end = 12.dp, top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(title, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    IconButton(onClick = dismiss, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Outlined.Close, "Close", Modifier.size(18.dp), tint = scheme.onSurfaceVariant)
                    }
                }
                Column(
                    Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(start = 22.dp, end = 22.dp, top = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    content = content,
                )
                Row(
                    Modifier.fillMaxWidth().padding(start = 22.dp, end = 22.dp, top = 18.dp, bottom = 22.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                    verticalAlignment = Alignment.CenterVertically,
                    content = actions,
                )
            }
        }
    }
    // Drawn after the editor, so it shows on top of it.
    if (confirmDiscard) {
        VaultDialog(
            "Discard changes?",
            { confirmDiscard = false },
            actions = {
                DialogGhost("Keep Editing") { confirmDiscard = false }
                DialogDanger("Discard") {
                    confirmDiscard = false
                    onDismiss()
                }
            },
        ) { Text("Your edits haven't been saved.", fontSize = 14.sp, color = scheme.onSurfaceVariant) }
    }
}

/** A small coloured main button for the bottom of a pop-up window. */
@Composable
internal fun DialogPrimary(text: String, enabled: Boolean = true, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(8.dp),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
    ) { Text(text, fontWeight = FontWeight.SemiBold, fontSize = 14.sp) }
}

/** An outlined button for the bottom of a pop-up window. Red text when [danger] is set. */
@Composable
internal fun DialogGhost(text: String, danger: Boolean = false, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    OutlinedButton(
        onClick = onClick,
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, if (danger) lerp(scheme.error, scheme.outlineVariant, 0.6f) else scheme.outlineVariant),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = if (danger) scheme.error else scheme.onSurface),
    ) { Text(text, fontWeight = FontWeight.Medium, fontSize = 14.sp) }
}

/** A coloured main button as wide as the space. */
@Composable
internal fun PrimaryButton(text: String, enabled: Boolean = true, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.fillMaxWidth().heightIn(min = 38.dp),
        shape = RoundedCornerShape(8.dp),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            disabledContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.6f),
            disabledContentColor = MaterialTheme.colorScheme.onPrimary,
        ),
    ) { Text(text, fontWeight = FontWeight.SemiBold, fontSize = 14.sp) }
}

/** A small outlined button. It's as wide as the space unless [wide] is no. */
@Composable
private fun GhostButton(text: String, wide: Boolean = true, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    OutlinedButton(
        onClick = onClick,
        modifier = (if (wide) Modifier.fillMaxWidth() else Modifier).heightIn(min = 28.dp),
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, scheme.outlineVariant),
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = scheme.onSurface),
    ) { Text(text, fontSize = 12.sp, fontWeight = FontWeight.SemiBold) }
}

@Composable
private fun Small(text: String) {
    Text(text, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
