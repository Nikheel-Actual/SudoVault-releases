package app.sudopersona.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.sudopersona.bitwarden.BitwardenApi
import app.sudopersona.bitwarden.VaultCore
import app.sudopersona.bitwarden.VaultService
import app.sudopersona.persona.ExposureChecker
import app.sudopersona.persona.ExposureResult
import app.sudopersona.persona.PersonaService
import app.sudopersona.persona.ProfileState
import app.sudopersona.persona.ProfileStates
import app.sudopersona.persona.RiskProfile
import app.sudopersona.persona.relayPrints
import app.sudopersona.platform.NetworkRoute
import app.sudopersona.relay.providerFor
import io.ktor.client.HttpClient

/**
 * One risk profile's vault account, with its own vault engine, sign-in, files, device id, personas
 * and web connections. Nothing is shared between profiles (no connections or cookies), so a
 * server can't tell the accounts are on the same device.
 */
class ProfileSession(profile: RiskProfile) {
    /** Swapped when the profile is renamed (same key, new name). The files and vault engine stay. */
    var profile by mutableStateOf(profile)
    /** Whether everything this profile sends (vault, relays, checks, icons) goes through the private network or straight out. See [torOn]. */
    val route = NetworkRoute()
    internal val http: HttpClient = HttpClients.api(route)
    val core: VaultCore = createVaultCore()
    val vault = VaultService(core, profile.key) { BitwardenApi(http, it) }
    val personas = PersonaService(vault, { providerFor(it, http, core.generators) })

    /** What this device remembers about this profile (relay fingerprints, the relay-per-persona setting). */
    var state by mutableStateOf(ProfileStates.load(profile.key))
        private set

    /** Says yes if the private network is turned on for this profile on this device. It's off unless you turn it on. */
    val torOn: Boolean get() = state.tor

    private fun torPortSetting(): Int? = if (state.tor) state.torPort ?: NetworkRoute.ARTI_PORT else null

    /** "One relay account per persona": what you set, or else on for Pseudonym rules. */
    val separateRelays: Boolean get() = state.separateRelays ?: (profile.rules == RiskProfile.PSEUDONYM)

    fun updateState(new: ProfileState) {
        if (new == state) return
        ProfileStates.save(profile.key, new)
        state = new
        route.torPort = torPortSetting()
    }

    /**
     * Remembers the relay accounts in use, plus fingerprints of the inboxes behind them and the
     * mailboxes saved here, so other profiles can compare with them while this one is locked.
     */
    fun rememberRelays() {
        if (!isUnlocked) return
        // Inboxes found by an earlier check stay remembered until a new check (or Forwards To) says something else.
        val forwards = personas.forwardInboxPrints().takeIf { personas.relayCheck != null || it.isNotEmpty() } ?: state.inboxes.toSet()
        updateState(state.copy(relays = relayPrints(personas.relays), inboxes = forwards.sorted(), heldInboxes = personas.heldInboxPrints().sorted()))
    }

    init {
        personas.separateRelaysRequired = { separateRelays }
        route.torPort = torPortSetting()
    }

    /** Website icons from this account's own server. Kept in memory only and thrown away on lock. */
    internal val icons = SiteIconCache(profile.key, defaultOn = profile.rules != RiskProfile.PSEUDONYM, route = route) {
        vault.account?.server?.takeIf { stage == Stage.Unlocked }
    }

    internal val exposureChecker = ExposureChecker(http)

    /** What "Check Online" in the Audit tab found. Kept in memory only and thrown away on lock. */
    var exposure by mutableStateOf<ExposureResult?>(null)

    var stage by mutableStateOf<Stage>(if (vault.isSignedIn) Stage.Locked else Stage.Connect)

    val isUnlocked get() = stage == Stage.Unlocked

    /** The last time you typed or clicked while this profile was on screen (for its own auto-lock time). */
    @OptIn(kotlin.time.ExperimentalTime::class)
    var lastUsed: kotlin.time.Instant = kotlin.time.Clock.System.now()

    /** Throws away everything taken from the open vault that's kept outside the vault engine. */
    fun forgetSession() {
        icons.clear()
        exposureChecker.clear()
        exposure = null
        personas.forgetRelayCheck()
    }

    fun lock() {
        if (!vault.isSignedIn) return
        vault.lock()
        forgetSession()
        stage = Stage.Locked
    }

    fun signOut() {
        vault.signOut()
        forgetSession()
        stage = Stage.Connect
    }
}
