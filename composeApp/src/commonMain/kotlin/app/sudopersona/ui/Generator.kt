package app.sudopersona.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.sudopersona.bitwarden.ForwarderService
import app.sudopersona.bitwarden.PassphraseOptions
import app.sudopersona.bitwarden.UsernameOptions
import app.sudopersona.core.hostOf
import app.sudopersona.platform.Platform
import app.sudopersona.relay.RelayConfig
import app.sudopersona.relay.RelayKind
import kotlinx.coroutines.launch

enum class GenMode(val label: String) { PASSWORD("Password"), PASSPHRASE("Passphrase"), USERNAME("Username") }

private enum class UserMode(val label: String) { WORD("Random word"), SUBADDRESS("Subaddress"), CATCH_ALL("Catch-all"), FORWARDED("Forwarded alias") }

/** The relay kinds the vault library can make forwarding aliases with. */
private fun forwarderFor(r: RelayConfig): ForwarderService? = when (r.kind) {
    RelayKind.ADDY -> ForwarderService.AddyIo(r.token, r.domain.ifBlank { "anonaddy.me" }, r.baseUrl)
    RelayKind.SIMPLELOGIN -> ForwarderService.SimpleLogin(r.token, r.baseUrl)
    RelayKind.DUCKDUCKGO -> ForwarderService.DuckDuckGo(r.token)
    RelayKind.FIREFOX_RELAY -> ForwarderService.FirefoxRelay(r.token)
    RelayKind.FASTMAIL -> ForwarderService.Fastmail(r.token)
    RelayKind.FORWARD_EMAIL -> ForwarderService.ForwardEmail(r.token, r.domain)
    else -> null
}

/**
 * The generator: passwords (with the kinds of character you pick and how many of each), word
 * passphrases, and usernames (a random word, +extra addresses, your own domain, or a forwarding alias).
 * With no [onUse], it's its own tab and can only copy. [modes] limits the tabs (a username box only
 * offers usernames; a password box offers passwords and passphrases).
 */
@Composable
fun GeneratorPanel(
    model: AppModel,
    startMode: GenMode = GenMode.PASSWORD,
    website: String? = null,
    modes: List<GenMode> = GenMode.entries,
    onUse: ((String) -> Unit)? = null,
) {
    var mode by remember { mutableStateOf(startMode) }
    var pw by remember { mutableStateOf(model.personas.passwordOptions) }
    var pp by remember { mutableStateOf(PassphraseOptions()) }
    var userMode by remember { mutableStateOf(UserMode.WORD) }
    var email by remember { mutableStateOf("") }
    var domain by remember { mutableStateOf("") }
    var useSite by remember { mutableStateOf(false) }
    var more by remember { mutableStateOf(onUse == null) }
    val forwarders = model.personas.relays.filter { forwarderFor(it) != null }
    var relayId by remember { mutableStateOf(forwarders.firstOrNull()?.id) }
    var value by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val site = website?.let { hostOf(it) ?: it.takeIf { s -> s.isNotBlank() } }
    val scheme = MaterialTheme.colorScheme
    val forwarded = mode == GenMode.USERNAME && userMode == UserMode.FORWARDED

    fun regenerate() {
        when (mode) {
            GenMode.PASSWORD -> value = runCatching { model.core.generators.password(pw) }.getOrElse { model.message = it.message; "" }
            GenMode.PASSPHRASE -> value = runCatching { model.core.generators.passphrase(pp) }.getOrElse { model.message = it.message; "" }
            GenMode.USERNAME -> {
                val opts = when (userMode) {
                    UserMode.WORD -> UsernameOptions.RandomWord(capitalize = false, includeNumber = true)
                    UserMode.SUBADDRESS -> if (email.contains('@')) UsernameOptions.Subaddress(email.trim(), useSite, site) else null
                    UserMode.CATCH_ALL -> if (domain.contains('.')) UsernameOptions.CatchAll(domain.trim(), useSite, site) else null
                    UserMode.FORWARDED -> forwarders.firstOrNull { it.id == relayId }?.let { forwarderFor(it) }?.let { UsernameOptions.Forwarded(it, site) }
                }
                if (opts == null) {
                    value = ""
                    return
                }
                scope.launch { value = runCatching { model.core.generators.username(opts) }.getOrElse { model.message = it.message; "" } }
            }
        }
    }
    // Forwarding aliases ask the relay to make one, so that only happens when you press the button, never on every change.
    LaunchedEffect(mode, pw, pp, userMode, email, domain, useSite) { if (!forwarded) regenerate() }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // the tabs for each kind
        if (modes.size > 1) {
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                    .background(scheme.surfaceContainerLowest)
                    .border(1.dp, scheme.outlineVariant, RoundedCornerShape(8.dp))
                    .padding(3.dp),
            ) {
                modes.forEach { m ->
                    val on = m == mode
                    Box(
                        Modifier.weight(1f).clip(RoundedCornerShape(6.dp))
                            .background(if (on) scheme.surfaceContainerHighest else Color.Transparent)
                            .clickable { mode = m }
                            .padding(vertical = 7.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(m.label, fontSize = 13.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium, color = if (on) scheme.onSurface else scheme.onSurfaceVariant)
                    }
                }
            }
        }

        // the result and its buttons
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                Modifier.weight(1f).heightIn(min = 44.dp).clip(RoundedCornerShape(8.dp))
                    .background(scheme.surfaceContainerLowest)
                    .border(1.dp, scheme.outlineVariant, RoundedCornerShape(8.dp))
                    .padding(start = 12.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SelectionContainer(Modifier.weight(1f).padding(vertical = 10.dp)) {
                    Text(
                        value.ifEmpty { if (forwarded) "Press create to make an alias" else "—" },
                        fontFamily = if (value.isEmpty()) null else FontFamily.Monospace,
                        fontSize = 14.sp,
                        color = if (value.isEmpty()) scheme.onSurfaceVariant else scheme.onSurface,
                    )
                }
                SmallIcon(if (forwarded) Icons.Outlined.Add else Icons.Outlined.Refresh, if (forwarded) "Create Alias at the Service" else "Regenerate") {
                    if (forwarded) value = ""
                    regenerate()
                }
                SmallIcon(Icons.Outlined.ContentCopy, "Copy") {
                    if (value.isNotEmpty()) {
                        if (mode == GenMode.USERNAME) Platform.copyPlain(value) else Platform.copySecret(value, model.clipboardClearSeconds)
                        model.message = "Copied."
                    }
                }
            }
            if (onUse != null) DialogPrimary("Use", enabled = value.isNotEmpty()) { onUse(value) }
        }
        if (mode == GenMode.PASSWORD || mode == GenMode.PASSPHRASE) StrengthBar(value)

        // the settings
        when (mode) {
            GenMode.PASSWORD -> {
                SliderRow("Length", pw.length, 8..128) { pw = pw.copy(length = it) }
                Row {
                    Column(Modifier.weight(1f)) {
                        VaultCheck(pw.uppercase, "A–Z") { pw = pw.copy(uppercase = it) }
                        VaultCheck(pw.lowercase, "a–z") { pw = pw.copy(lowercase = it) }
                    }
                    Column(Modifier.weight(1f)) {
                        VaultCheck(pw.numbers, "0–9") { pw = pw.copy(numbers = it) }
                        VaultCheck(pw.special, "!@#\$%^&*") { pw = pw.copy(special = it) }
                    }
                }
                MoreToggle(more) { more = it }
                if (more) {
                    VaultCheck(pw.avoidAmbiguous, "Avoid ambiguous characters") { pw = pw.copy(avoidAmbiguous = it) }
                    Counter("Minimum numbers", pw.minNumbers, pw.numbers) { pw = pw.copy(minNumbers = it) }
                    Counter("Minimum special", pw.minSpecial, pw.special) { pw = pw.copy(minSpecial = it) }
                    Counter("Minimum uppercase", pw.minUppercase, pw.uppercase) { pw = pw.copy(minUppercase = it) }
                    Counter("Minimum lowercase", pw.minLowercase, pw.lowercase) { pw = pw.copy(minLowercase = it) }
                    DialogGhost("Use These Settings for New Logins") {
                        model.personas.passwordOptions = pw
                        model.message = "New logins will use these password settings."
                    }
                }
            }
            GenMode.PASSPHRASE -> {
                SliderRow("Words", pp.words, 3..20) { pp = pp.copy(words = it) }
                Row {
                    Column(Modifier.weight(1f)) { VaultCheck(pp.capitalize, "Capitalize") { pp = pp.copy(capitalize = it) } }
                    Column(Modifier.weight(1f)) { VaultCheck(pp.includeNumber, "Include a number") { pp = pp.copy(includeNumber = it) } }
                }
                VaultInput("Separator", pp.separator, { pp = pp.copy(separator = it.take(1)) })
                Small("Words come from the EFF long word list built into Bitwarden's SDK.")
            }
            GenMode.USERNAME -> {
                VaultSelect("Username Type", UserMode.entries.toList(), userMode, { it.label }) { userMode = it; value = "" }
                when (userMode) {
                    UserMode.WORD -> Small("A random word-based username.")
                    UserMode.SUBADDRESS -> {
                        VaultInput("Your Email", email, { email = it }, placeholder = "you@example.com")
                        VaultCheck(useSite, "Use the website name instead of random") { useSite = it }
                        Small("Gives you+something@example.com. Your provider must support +addressing.")
                    }
                    UserMode.CATCH_ALL -> {
                        VaultInput("Catch-All Domain", domain, { domain = it }, placeholder = "mail.example.com")
                        VaultCheck(useSite, "Use the website name instead of random") { useSite = it }
                    }
                    UserMode.FORWARDED -> {
                        if (forwarders.isEmpty()) {
                            Small("Add a relay under Relays (Addy.io, SimpleLogin, DuckDuckGo, Firefox Relay, Fastmail or Forward Email) to create forwarded aliases here.")
                        } else {
                            VaultSelect("Alias Service", forwarders.map { it.id }, relayId, { id -> forwarders.first { it.id == id }.name }, placeholder = "Select Alias Service") { relayId = it; value = "" }
                        }
                        Small("Creates a real alias at the service when you press +.")
                    }
                }
            }
        }
    }
}

/**
 * The generator shown right under a box, instead of in a second window on top.
 * [onUse] fills the box and closes the panel.
 */
@Composable
internal fun InlineGenerator(
    model: AppModel,
    startMode: GenMode,
    modes: List<GenMode>,
    website: String?,
    onClose: () -> Unit,
    onUse: (String) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = scheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, scheme.outlineVariant),
    ) {
        Column(Modifier.padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("GENERATOR", fontSize = 11.sp, letterSpacing = 0.8.sp, fontWeight = FontWeight.SemiBold, color = scheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                SmallIcon(Icons.Outlined.Close, "Close Generator", onClick = onClose)
            }
            Box(Modifier.padding(end = 8.dp)) { GeneratorPanel(model, startMode, website, modes, onUse) }
        }
    }
}

@Composable
private fun SliderRow(label: String, value: Int, range: IntRange, onChange: (Int) -> Unit) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, fontSize = 13.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
            Text("$value", fontSize = 13.sp, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Slider(value.toFloat(), { onChange(it.toInt()) }, valueRange = range.first.toFloat()..range.last.toFloat())
    }
}

@Composable
private fun MoreToggle(open: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.clip(RoundedCornerShape(6.dp)).clickable { onChange(!open) }.padding(horizontal = 4.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(if (open) "Fewer Options" else "More Options", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.primary)
        Icon(if (open) Icons.Outlined.KeyboardArrowUp else Icons.Outlined.KeyboardArrowDown, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
    }
}

@Composable
private fun Counter(label: String, value: Int, enabled: Boolean, onChange: (Int) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, fontSize = 13.sp, modifier = Modifier.weight(1f), color = if (enabled) scheme.onSurface else scheme.onSurfaceVariant)
        SmallIcon(Icons.Outlined.Remove, "Fewer") { if (enabled) onChange((value - 1).coerceAtLeast(0)) }
        Text("$value", fontSize = 13.sp, fontFamily = FontFamily.Monospace, modifier = Modifier.width(20.dp), color = if (enabled) scheme.onSurface else scheme.onSurfaceVariant)
        SmallIcon(Icons.Outlined.Add, "More") { if (enabled) onChange((value + 1).coerceAtMost(9)) }
    }
}

@Composable
private fun Small(text: String) {
    Text(text, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
fun GeneratorTab(model: AppModel) {
    // The same centred column as Settings, Audit and Trash.
    Page("Generator", subtitle = "Passwords, passphrases and usernames from Bitwarden's SDK, and a photo cleaner for posting as a persona.") {
        Panel(Modifier.fillMaxWidth(), padding = 18.dp) { GeneratorPanel(model) }
        Panel(Modifier.fillMaxWidth(), padding = 18.dp) { PhotoCleanPanel(model) }
    }
}
