package app.sudopersona.persona

import app.sudopersona.core.AppJson
import app.sudopersona.core.Sha1
import app.sudopersona.platform.Platform
import app.sudopersona.platform.SealedFiles
import app.sudopersona.relay.RelayConfig
import kotlinx.serialization.Serializable

/** One relay account a profile uses: its name, and a fingerprint of who it is. The fingerprint can't be turned back into the key. */
@Serializable
data class RelayPrint(val name: String, val id: String)

/**
 * What this device remembers about one profile while it's locked, in a locked file on this device only.
 * [relays] lets the "same relay in two profiles" check include profiles that are locked.
 */
@Serializable
data class ProfileState(
    val relays: List<RelayPrint> = emptyList(),
    /** "One relay account per persona". Empty means the default, which is on for Pseudonym rules. */
    val separateRelays: Boolean? = null,
    /** Send this profile's internet traffic through the private network on this device ([app.sudopersona.platform.NetworkRoute]). */
    val tor: Boolean = false,
    /** The private network proxy's port on this device. Empty means 9150. */
    val torPort: Int? = null,
    /** Fingerprints of the inboxes this profile's relays send mail on to ([app.sudopersona.persona.inboxPrint]). Never the addresses themselves. */
    val inboxes: List<String> = emptyList(),
    /** Fingerprints of the mailboxes whose logins are saved in this profile. */
    val heldInboxes: List<String> = emptyList(),
)

object ProfileStates {
    private fun file(key: String) = "profile-$key.json"

    fun load(key: String): ProfileState =
        SealedFiles.read(file(key))?.let { runCatching { AppJson.decodeFromString(ProfileState.serializer(), it) }.getOrNull() } ?: ProfileState()

    fun save(key: String, s: ProfileState) = SealedFiles.write(file(key), AppJson.encodeToString(ProfileState.serializer(), s))

    fun delete(key: String) = Platform.deleteFile(file(key))
}

/** Fingerprints of the [relays] that have an account behind them (a key or your own domain). */
fun relayPrints(relays: List<RelayConfig>): List<RelayPrint> =
    relays.mapNotNull { r -> relayIdentity(r)?.let { RelayPrint(r.name, Sha1.hex("sudovault-relay-v1|$it")) } }.distinctBy { it.id }

/**
 * Finds relay accounts used by more than one profile, using each profile's fingerprints ([prints]:
 * profile name -> fingerprints). Gives back each relay's name and the profiles that share it.
 */
fun sharedRelayPrints(prints: List<Pair<String, List<RelayPrint>>>): List<Pair<String, List<String>>> {
    val byId = linkedMapOf<String, Pair<String, MutableList<String>>>()
    for ((profile, list) in prints) for (r in list) byId.getOrPut(r.id) { r.name to mutableListOf() }.second += profile
    return byId.values.map { (name, profiles) -> name to profiles.distinct() }.filter { it.second.size > 1 }
}
