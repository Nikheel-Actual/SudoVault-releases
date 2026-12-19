package app.sudopersona.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.sudopersona.core.AppJson
import app.sudopersona.core.UserError
import app.sudopersona.persona.RiskProfile
import app.sudopersona.platform.Platform
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * The private-network switch for the profile on screen, on this device. When it's on, the vault
 * server, relays, the Audit's online checks and website icons all go through a proxy running here,
 * so those services don't see your home internet address.
 */
@Composable
internal fun TorSection(model: AppModel) {
    val scheme = MaterialTheme.colorScheme
    val s = model.session
    val pseudonym = s.profile.rules == RiskProfile.PSEUDONYM
    SettingsSection(
        "Tor",
        note = "Sends ${s.profile.label}'s Bitwarden, email relay, online check and website icon traffic through Tor, so those services don't see your home address. " +
            (if (pseudonym) "Recommended for Pseudonym. " else "") + "This profile, this device.",
    )
    Panel(Modifier.fillMaxWidth(), padding = 16.dp) { TorSwitchRow(model) }
    Text(
        "SudoVault needs Tor running on this device: Arti (the Tor Project's own code, run as \"arti proxy\"), Tor Browser left open, or the Tor service. " +
            "On Android, install Orbot. Expect slower syncs, and Bitwarden may ask you to confirm a new device more often.",
        fontSize = 12.sp,
        color = scheme.onSurfaceVariant,
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (s.torOn) DialogGhost("Check Tor") { model.run { model.message = checkTor(model) } }
    }
}

/** Turns the private network on (finding the port its proxy listens on here) or off for the profile on screen. */
private suspend fun setTor(model: AppModel, on: Boolean) {
    val s = model.session
    if (!on) {
        s.updateState(s.state.copy(tor = false))
        model.message = "${s.profile.label} now connects directly."
        return
    }
    val port = withContext(Dispatchers.Default) { Platform.findTorPort() }
        ?: throw UserError(
            "Tor isn't running on this device. Start Arti (\"arti proxy\") or Tor Browser" +
                (if (Platform.deviceKind == app.sudopersona.bitwarden.DeviceKind.ANDROID) ", or open Orbot" else "") + ", then turn this on again.",
        )
    s.updateState(s.state.copy(tor = true, torPort = port))
    model.message = "${s.profile.label} now goes through Tor (port $port). Use Check Tor to confirm."
}

/** Asks a check page, using this profile's own connection, whether the connection really goes through the private network. */
private suspend fun checkTor(model: AppModel): String {
    val body = model.session.http.get("https://check.torproject.org/api/ip").bodyAsText()
    val obj = runCatching { AppJson.parseToJsonElement(body) as? JsonObject }.getOrNull() ?: throw UserError("The Tor check didn't answer properly. Try again.")
    val isTor = (obj["IsTor"] as? JsonPrimitive)?.content == "true"
    return if (isTor) "Working: ${model.session.profile.label}'s traffic arrives through Tor." else "Not through Tor: the check saw a direct connection. Turn Tor off and on again."
}

/** The on/off switch and what it means right now. It's on the Connect screen too, so even the first sign-in can use it. */
@Composable
internal fun TorSwitchRow(model: AppModel) {
    val scheme = MaterialTheme.colorScheme
    val s = model.session
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("Route Through Tor", fontSize = 14.sp)
            Text(
                if (s.torOn) "On: through Tor on this device (port ${s.state.torPort ?: app.sudopersona.platform.NetworkRoute.ARTI_PORT}). If Tor stops, ${s.profile.label} can't connect at all; it never falls back to a direct connection."
                else "Off: ${s.profile.label} connects directly. Needs Arti, Tor Browser or the Tor service running here (Orbot on Android).",
                fontSize = 12.sp,
                color = scheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = s.torOn, onCheckedChange = { on -> model.run { setTor(model, on) } })
    }
}
