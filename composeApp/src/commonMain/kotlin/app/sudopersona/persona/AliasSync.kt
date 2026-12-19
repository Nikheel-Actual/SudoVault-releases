package app.sudopersona.persona

import app.sudopersona.bitwarden.VaultItem
import app.sudopersona.platform.Platform
import app.sudopersona.relay.AliasState
import app.sudopersona.relay.RemoteAlias
import app.sudopersona.relay.SenderLog
import kotlinx.serialization.Serializable

/*
 * Alias status from the relay: what each relay says about each alias, compared with the status
 * saved in the vault. They stop matching when an alias is turned off or deleted on the relay's
 * own website or app. Kept in memory only and thrown away on lock.
 */

/**
 * One check of the relays. [remote]: relay id → alias id → the alias as the relay describes it, for
 * relays that answered. [failed]: relay name → why it couldn't be checked. [checkedAt] is a date and time.
 */
data class RelayCheck(
    val checkedAt: String,
    val remote: Map<String, Map<String, RemoteAlias>> = emptyMap(),
    val failed: Map<String, String> = emptyMap(),
    /** Relay id → who has sent mail to its aliases, for relays that can tell ([findAliasLeaks]). */
    val senders: Map<String, SenderLog> = emptyMap(),
    /** Relay id → the inboxes it sends mail on to, for relays that say ([recoveryChains]). */
    val inboxes: Map<String, List<String>> = emptyMap(),
)

/** A login whose saved alias status ([vaultStatus]) isn't what its relay says ([relayStatus]: active, disabled or deleted). */
data class AliasDrift(val persona: Persona, val item: VaultItem, val relayName: String, val vaultStatus: String, val relayStatus: String)

/**
 * Logins whose alias status doesn't match the relay's. Only relays in [check] that answered are
 * compared. Logins whose alias changed after the check (here or on another device) are skipped
 * until the next check, since the relay's answer may already be old for them.
 */
fun aliasDrift(logins: List<Pair<Persona, VaultItem>>, relayNames: Map<String, String>, check: RelayCheck): List<AliasDrift> =
    logins.mapNotNull { (persona, item) ->
        val relayId = item.field(Fields.RELAY) ?: return@mapNotNull null
        val known = check.remote[relayId] ?: return@mapNotNull null
        val aliasId = item.field(Fields.ALIAS_ID) ?: return@mapNotNull null
        val vault = AliasStatus.of(item) ?: return@mapNotNull null
        if (vault == "retired") return@mapNotNull null // older versions' "turned off by hand", so there's nothing to compare
        val changed = item.field(Fields.ALIAS_CHANGED)
        if (changed != null && changed > check.checkedAt) return@mapNotNull null
        val relay = relayStatusOf(known[aliasId])
        if (matches(vault, relay)) null else AliasDrift(persona, item, relayNames[relayId] ?: "the relay", vault, relay)
    }

/** Gives active, disabled or deleted. An alias the relay doesn't list any more counts as deleted. */
internal fun relayStatusOf(remote: RemoteAlias?): String = when (remote?.state) {
    AliasState.ACTIVE -> "active"
    AliasState.DISABLED -> "disabled"
    AliasState.DELETED, null -> "deleted"
}

/** Says yes if the vault's [vault] status matches the relay's [relay] status. */
private fun matches(vault: String, relay: String): Boolean = when (vault) {
    "active" -> relay == "active"
    "disabled" -> relay == "disabled"
    // Forgotten aliases vanish from the relay's list, just like deleted ones.
    "deleted", "forgotten" -> relay == "deleted"
    else -> true
}

/** The audit line for one alias that doesn't match. */
fun AliasDrift.message(): String =
    "${persona.name} / ${item.name}: the vault says its alias is ${AliasStatus.label(vaultStatus).lowercase()}, but $relayName says " +
        "${AliasStatus.label(relayStatus).lowercase()}. Use Update Vault to Match in the Relay Status panel, or open it to turn the alias back on."

/** A setting for this device: check alias status with the relays by itself while a profile is open. */
@Serializable
data class RelayCheckPrefs(val auto: Boolean = true)

object RelayCheckSettings {
    private const val FILE = "relay-check.json"

    /** How often the automatic check runs while a profile is open and on screen. */
    const val EVERY_HOURS = 6

    fun load(): RelayCheckPrefs =
        Platform.readFile(FILE)?.let { runCatching { app.sudopersona.core.AppJson.decodeFromString(RelayCheckPrefs.serializer(), it) }.getOrNull() } ?: RelayCheckPrefs()

    fun save(p: RelayCheckPrefs) = runCatching { Platform.writeFile(FILE, app.sudopersona.core.AppJson.encodeToString(RelayCheckPrefs.serializer(), p)) }
}
