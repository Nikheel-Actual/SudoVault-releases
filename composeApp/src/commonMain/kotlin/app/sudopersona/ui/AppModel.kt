package app.sudopersona.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.sudopersona.bitwarden.BitwardenApi
import app.sudopersona.bitwarden.ServerConfig
import app.sudopersona.bitwarden.SignInOutcome
import app.sudopersona.bitwarden.TwoFactorAnswer
import app.sudopersona.bitwarden.VaultCore
import app.sudopersona.bitwarden.VaultService
import app.sudopersona.core.UserError
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import app.sudopersona.core.newId
import app.sudopersona.persona.ExposureResult
import app.sudopersona.persona.ExtraProfiles
import app.sudopersona.persona.breachHandled
import app.sudopersona.persona.PersonaService
import app.sudopersona.persona.RiskProfile
import app.sudopersona.persona.SearchHit
import app.sudopersona.persona.profileHoldingAccount
import app.sudopersona.platform.AppLifecycle
import app.sudopersona.platform.LockPrefs
import app.sudopersona.platform.LockSettings
import app.sudopersona.platform.isScreenLocked
import app.sudopersona.platform.Platform
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import app.sudopersona.update.UpdateCheck
import app.sudopersona.update.UpdateInstaller
import app.sudopersona.update.Updater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Makes the bridge to the vault library for each device (phone and desktop: Kotlin connector; iPhone: Swift bridge). */
expect fun createVaultCore(): VaultCore

/** Where the user is in the app. */
sealed interface Stage {
    data object Connect : Stage
    data class SignIn(val server: ServerConfig) : Stage
    data class TwoFactor(val server: ServerConfig, val email: String, val providers: List<Int>, val emailHint: String?) : Stage
    data class NewDevice(val server: ServerConfig, val email: String) : Stage
    data class ApiKey(val server: ServerConfig) : Stage
    data object Locked : Stage
    data object Unlocked : Stage
}

enum class Tab { PERSONAS, GENERATOR, RELAYS, AUDIT, TRASH, SETTINGS }

/** What the screens show and the things they can do. All work runs in [scope]; errors turn into [message]. */
class AppModel(private val scope: CoroutineScope) {
    private val http = HttpClients.api(null)

    /* ---------------------------------------------------------------- risk profiles */

    /** The order of the profile buttons: the three tiers, then extra accounts added on this device. */
    val profiles = mutableStateListOf<RiskProfile>().apply {
        VaultService.migrateLegacyFiles(RiskProfile.LEGACY.key)
        addAll(RiskProfile.entries + ExtraProfiles.load())
    }

    /** One vault account for each profile. Made after moving an account from an older version to [RiskProfile.LEGACY]. */
    private val sessionMap = mutableStateMapOf<RiskProfile, ProfileSession>().apply { profiles.forEach { put(it, ProfileSession(it)) } }
    val sessions: Map<RiskProfile, ProfileSession> get() = sessionMap

    /** The profile on screen. Everything below (vault, personas, stage, …) belongs to this profile. */
    var active by mutableStateOf(profiles.firstOrNull { sessionMap.getValue(it).vault.isSignedIn } ?: RiskProfile.LEGACY)
        private set

    /** Adds an extra vault account outside the three tiers and shows its Connect screen. */
    fun addProfile() {
        if (busy) return
        val p = RiskProfile.other("extra-${newId()}", RiskProfile.nextOtherLabel(profiles))
        sessionMap[p] = ProfileSession(p)
        profiles.add(p)
        ExtraProfiles.save(profiles)
        switchProfile(p)
    }

    /** Renames an extra profile (the three tiers keep their names). */
    fun renameProfile(p: RiskProfile, label: String) {
        val name = label.trim()
        if (p.tier || name.isEmpty()) return
        if (profiles.any { it != p && it.label.equals(name, ignoreCase = true) }) throw UserError("Another profile is already called \"$name\".")
        replaceProfile(p) { it.renamed(name) }
    }

    /** Makes an extra profile follow a tier's audit rules (empty [tier] means none). The three tiers keep their own. */
    fun setTreatAs(p: RiskProfile, tier: RiskProfile?) {
        if (p.tier) return
        replaceProfile(p) { it.treatedAs(tier) }
    }

    /** Swaps the saved copy of [p] (found by its key) for the changed one, everywhere it's kept, and saves. */
    private fun replaceProfile(p: RiskProfile, change: (RiskProfile) -> RiskProfile) {
        val i = profiles.indexOf(p).takeIf { it >= 0 } ?: return
        val updated = change(profiles[i])
        val s = sessionMap.remove(p) ?: return
        s.profile = updated
        sessionMap[updated] = s
        profiles[i] = updated
        if (active == p) active = updated
        ExtraProfiles.save(profiles)
    }

    /** The "Manage Accounts" window is open (the gear at the end of the profile bar). */
    var managingProfiles by mutableStateOf(false)

    /** Signs out of an extra profile and removes its button and files from this device. */
    fun removeProfile(p: RiskProfile) {
        if (p.tier || busy) return
        sessionMap.remove(p)?.signOut()
        Platform.deleteFile("device-id-${p.key}.json")
        Platform.deleteFile("site-icons-${p.key}.txt")
        app.sudopersona.persona.ProfileStates.delete(p.key)
        if (p.key in lockPrefs.perProfile) updateLockPrefs(lockPrefs.copy(perProfile = lockPrefs.perProfile - p.key))
        profiles.remove(p)
        ExtraProfiles.save(profiles)
        if (active == p) {
            pendingPassword = null
            openPersona(null)
            active = profiles.firstOrNull { sessionMap.getValue(it).vault.isSignedIn } ?: RiskProfile.LEGACY
        }
    }

    val session: ProfileSession get() = sessions.getValue(active)
    val core: VaultCore get() = session.core
    val vault: VaultService get() = session.vault
    val personas: PersonaService get() = session.personas
    internal val icons: SiteIconCache get() = session.icons
    var stage: Stage
        get() = session.stage
        set(value) { session.stage = value }

    val anyUnlocked: Boolean get() = sessions.values.any { it.isUnlocked }

    /** Shows another risk profile (with its own sign-in, lock and personas). */
    fun switchProfile(p: RiskProfile) {
        if (p == active || busy) return
        pendingPassword = null
        searchQuery = ""
        openPersona(null)
        creatingPersona = false
        active = p
        touch()
    }

    /** "Show website icons" for the profile on screen only (each profile's icon server only sees its own sites). */
    fun setIconsShown(on: Boolean) = session.icons.setShown(on)

    /** A profile's relay accounts: the real ones while unlocked, or else the scrambled forms remembered from its last unlock. */
    private fun relayPrintsOf(s: ProfileSession): List<app.sudopersona.persona.RelayPrint> =
        if (s.isUnlocked) app.sudopersona.persona.relayPrints(s.personas.relays) else s.state.relays

    /**
     * Audit warnings that need more than one profile: relay accounts used by more than one profile,
     * locked ones included (compared by scrambled form, so no key is kept while locked).
     */
    fun crossProfileFindings(): List<app.sudopersona.persona.Finding> =
        app.sudopersona.persona.sharedRelayPrints(profiles.mapNotNull { p -> sessions[p]?.let { p.label to relayPrintsOf(it) } }).map { (relay, shared) ->
            app.sudopersona.persona.Finding(
                app.sudopersona.persona.Severity.HIGH,
                "Your ${shared.joinToString(" and ")} profiles use the same relay (\"$relay\"): its provider can link their personas. Use a separate relay account in each.",
                null,
            )
        } + app.sudopersona.persona.sharedInboxFindings(
            forwards = profiles.mapNotNull { p -> sessions[p]?.let { s -> p.label to (if (s.isUnlocked) s.personas.forwardInboxPrints().ifEmpty { s.state.inboxes.toSet() } else s.state.inboxes.toSet()) } }.toMap(),
            held = profiles.mapNotNull { p -> sessions[p]?.let { s -> p.label to (if (s.isUnlocked) s.personas.heldInboxPrints() else s.state.heldInboxes.toSet()) } }.toMap(),
        )

    /* ---------------------------------------------------------------- sign-up timing */

    /** Sign-ups done since the app started, in every profile (kept in memory only, never saved). */
    private val recentSignups = mutableListOf<app.sudopersona.persona.SignupMoment>()

    /** Says yes if [persona] opens sites in the private-network browser on this device (a separate route for each site). */
    private fun viaTorBrowser(persona: app.sudopersona.persona.Persona, account: app.sudopersona.persona.Account?): Boolean {
        val choice = if (account != null) app.sudopersona.persona.DeviceSettings.browserFor(persona, account)
        else app.sudopersona.persona.DeviceSettings.browserFor(persona, null as app.sudopersona.persona.Profile?)
        return choice.preset == "tor-browser"
    }

    /** A warning if another persona signed up too recently to sign up as [persona] now ([app.sudopersona.persona.timingWarning]). */
    @OptIn(kotlin.time.ExperimentalTime::class)
    fun signupTimingWarning(persona: app.sudopersona.persona.Persona, account: app.sudopersona.persona.Account? = null): String? =
        app.sudopersona.persona.timingWarning(recentSignups, active.key, persona.id, kotlin.time.Clock.System.now(), viaTorBrowser(persona, account))

    @OptIn(kotlin.time.ExperimentalTime::class)
    fun recordSignup(persona: app.sudopersona.persona.Persona) {
        val now = kotlin.time.Clock.System.now()
        recentSignups.removeAll { now - it.at >= app.sudopersona.persona.SIGNUP_GAP }
        recentSignups += app.sudopersona.persona.SignupMoment(active.key, persona.id, persona.name, now)
    }

    /** Refuses a relay account another profile uses (locked or not), because one relay account would tie them together. */
    fun requireRelayNotShared(r: app.sudopersona.relay.RelayConfig) {
        val print = app.sudopersona.persona.relayPrints(listOf(r)).firstOrNull() ?: return
        val other = sessions.values.firstOrNull { s -> s.profile != active && relayPrintsOf(s).any { it.id == print.id } }
        if (other != null) throw UserError(
            "Your ${other.profile.label} profile already uses this relay account. Using it here too would let the relay provider link both profiles' personas. Use a separate relay account (its own API token or domain) in each profile.",
        )
    }

    /** The "one relay account per persona" setting for the profile on screen. */
    fun setSeparateRelays(on: Boolean) = session.updateState(session.state.copy(separateRelays = on))

    var tab by mutableStateOf(Tab.PERSONAS)

    /** The persona open in the Personas tab (empty means the overview), the profile open in it, and the account open in that. */
    var personaId by mutableStateOf<String?>(null)
    var profileId by mutableStateOf<String?>(null)
    var accountId by mutableStateOf<String?>(null)

    /** Opens the Connect screen at the "your own server" step (from "Use a Self-Hosted Server Instead"). */
    var connectSelfHost by mutableStateOf(false)

    /** The "New Persona" window was asked for (like from the side bar). */
    var creatingPersona by mutableStateOf(false)

    fun openPersona(id: String?) {
        tab = Tab.PERSONAS
        if (personaId != id) {
            profileId = null
            accountId = null
        }
        personaId = id
    }

    /* ---------------------------------------------------------------- search */

    /** The text in the search box. When it's not empty, results show instead of the current tab. */
    var searchQuery by mutableStateOf("")

    fun openHit(hit: SearchHit) {
        openPersona(hit.persona.id)
        profileId = hit.profile?.id
        accountId = hit.account?.id
        searchQuery = ""
    }

    /* ---------------------------------------------------------------- auto-lock */

    var lockPrefs by mutableStateOf(LockSettings.load())
        private set

    fun updateLockPrefs(p: LockPrefs) {
        LockSettings.save(p)
        lockPrefs = p
        touch()
    }

    /** The clock time of the last key press or click (clock time, so time asleep counts too). */
    @OptIn(kotlin.time.ExperimentalTime::class)
    private var lastActivity = kotlin.time.Clock.System.now()

    /** Runs on every key press, click or tap. It also marks the profile on screen as just used. */
    @OptIn(kotlin.time.ExperimentalTime::class)
    fun touch() {
        lastActivity = kotlin.time.Clock.System.now()
        session.lastUsed = lastActivity
    }

    /** The clock time of the last idle check. A big gap means the computer was asleep. */
    @OptIn(kotlin.time.ExperimentalTime::class)
    private var lastIdleCheck = kotlin.time.Clock.System.now()

    /**
     * Runs every few seconds while anything is unlocked. It locks everything after sleep or while the
     * device's lock screen is showing. Otherwise it locks each profile once it hasn't been used for its
     * own time limit (time spent on another profile doesn't count as using this one).
     */
    @OptIn(kotlin.time.ExperimentalTime::class)
    fun lockIfIdle() {
        val now = kotlin.time.Clock.System.now()
        val slept = now - lastIdleCheck > 2.minutes // checks run every 5 seconds, so a gap this big means the computer slept
        lastIdleCheck = now
        if (!anyUnlocked) return
        if (slept || isScreenLocked()) {
            lock()
            message = if (slept) "Locked: this device was asleep." else "Locked: your screen was locked."
            return
        }
        val locked = sessions.values.filter { s ->
            val minutes = lockPrefs.minutesFor(s.profile.key)
            s.isUnlocked && minutes > 0 && now - s.lastUsed >= minutes.minutes
        }
        if (locked.isEmpty()) return
        locked.forEach { it.lock() }
        if (!anyUnlocked) {
            pendingPassword = null
            searchQuery = ""
        }
        message = "Locked ${locked.joinToString(" and ") { it.profile.label }} after a while without use."
    }

    /** When [LockPrefs.oneUnlocked] is on: locks every profile except [keep]. */
    private fun lockOthers(keep: ProfileSession) {
        if (lockPrefs.oneUnlocked) sessions.values.filter { it !== keep && it.isUnlocked }.forEach { it.lock() }
    }

    init {
        AppLifecycle.onBackground = { if (lockPrefs.lockOnBackground && anyUnlocked) lock() }
    }

    /* ---------------------------------------------------------------- audit: online checks */

    /** The results of "Check Online" in the Audit tab for the profile on screen. Kept in memory only and cleared on lock. */
    val exposure: ExposureResult? get() = session.exposure

    /** Runs the online checks (leaked passwords, leaked sites, sites with two-step sign-in) on every login of the profile on screen. */
    fun checkExposure() = run {
        val s = session
        val audited = s.personas.auditedLogins()
        val logins = audited.map { it.second }
        val counts = s.exposureChecker.pwnedCounts(logins.mapNotNull { it.password })
        val pwned = logins.mapNotNull { item -> val n = counts[item.password]; if (item.id != null && n != null) item.id to n else null }.toMap()
        val domains = s.exposureChecker.totpDomains()
        // If the leaked-sites list fails, the other checks are still kept.
        val breachResult = runCatching { s.exposureChecker.breaches() }
        val breaches = breachResult.getOrNull()
        // The same for the passkey site list: without it, the audit just doesn't suggest passkeys.
        val passkeys = runCatching { s.exposureChecker.passkeySites() }.getOrNull()
        s.exposure = ExposureResult(pwned, domains, passkeySites = passkeys, breaches = breaches)
        val atBreached = breaches?.let { all ->
            audited.count { (_, item) ->
                app.sudopersona.persona.Breaches.forLogin(item, s.personas.accountOf(item)?.website, all).any { !item.breachHandled(it) }
            }
        }
        message = listOfNotNull(
            if (pwned.isEmpty()) "No password found in known breaches." else "${pwned.size} login(s) use a breached password.",
            when {
                atBreached == null -> "The breached-sites list didn't load (${breachResult.exceptionOrNull()?.message ?: "no answer"}); try Check Again."
                atBreached == 0 -> "None of your sites has an open breach."
                else -> "$atBreached login(s) at breached sites."
            },
        ).joinToString(" ")
    }

    /** Marks a leaked-site warning as reviewed. */
    fun markBreachReviewed(itemId: String) = run {
        personas.markBreachReviewed(itemId)
        changed()
        message = "Marked reviewed. Breaches published after today will still be flagged."
    }

    /* ---------------------------------------------------------------- mint at signup */

    /** The website for the New Identity window (opened by the keyboard shortcut). Empty (null) when it's closed, "" when no site is known. */
    var mintRequest by mutableStateOf<String?>(null)

    fun openMint(site: String?) {
        mintRequest = site.orEmpty()
    }

    /** The last persona › profile a new identity was made in, for each risk profile (since the app started), so the next one starts there. */
    private val lastMint = mutableMapOf<String, app.sudopersona.persona.MintTarget>()

    fun lastMintTarget(): app.sudopersona.persona.MintTarget? = lastMint[active.key]

    /** Makes a password and an alias and saves the login for [site]. Errors are passed back for the screen to show. */
    suspend fun mintIdentity(
        persona: app.sudopersona.persona.Persona,
        profile: app.sudopersona.persona.Profile,
        site: String,
        /** Also gives the login a username in the persona's style, when it has a cover identity. */
        coverUsername: Boolean = true,
    ): app.sudopersona.persona.MintedIdentity {
        touch()
        val password = core.generators.password(personas.passwordOptions)
        val r = personas.mintIdentity(persona, profile, site, password, coverUsername)
        recordSignup(persona)
        lastMint[active.key] = app.sudopersona.persona.MintTarget(persona.id, profile.id)
        changed()
        return r
    }

    /* ---------------------------------------------------------------- alias status from the relay */

    var relayCheckPrefs by mutableStateOf(app.sudopersona.persona.RelayCheckSettings.load())
        private set

    fun setRelayCheckAuto(on: Boolean) {
        relayCheckPrefs = relayCheckPrefs.copy(auto = on)
        app.sudopersona.persona.RelayCheckSettings.save(relayCheckPrefs)
    }

    /** A relay check is running in the background (shown in the Audit tab; other actions still work). */
    var checkingRelays by mutableStateOf(false)
        private set

    /** The "Check Relays Now" button in the Audit tab. */
    fun checkRelaysNow() = run {
        val check = personas.checkRelays()
        session.rememberRelays() // the inboxes may have changed, so update what locked profiles are compared against
        revision++
        val drifts = personas.aliasDrifts().size
        message = when {
            check.remote.isEmpty() && check.failed.isEmpty() -> "No Addy.io or SimpleLogin relay with an API token is used by a login here."
            check.failed.isNotEmpty() && check.remote.isEmpty() -> "Couldn't reach ${check.failed.keys.joinToString()}."
            drifts == 0 -> "Every alias matches its relay."
            else -> "$drifts alias${if (drifts == 1) "" else "es"} differ from the relay. See the Audit tab."
        }
    }

    /** Saves the relay's status on every login that no longer matches it. */
    fun acceptRelayStatus() = run {
        val r = personas.acceptRelayStatus(personas.aliasDrifts())
        changed()
        message = "Updated ${r.markedOnly} login${if (r.markedOnly == 1) "" else "s"} to match the relay." +
            if (r.failed.isNotEmpty()) " ${r.failed.size} couldn't be updated: ${r.failed.joinToString()}" else ""
    }

    private var relayLoopStarted = false

    /**
     * Every few minutes: if the profile on screen is unlocked and its last relay check is older than
     * [app.sudopersona.persona.RelayCheckSettings.EVERY_HOURS], it checks again quietly. Only the profile
     * on screen is checked, so the relays never see two profiles' checks come at the same time from this device.
     */
    @OptIn(kotlin.time.ExperimentalTime::class)
    fun startRelayChecks() {
        if (relayLoopStarted) return
        relayLoopStarted = true
        // A random extra wait for each profile (0-5 minutes, picked again after each check), so the checks
        // don't run on a fixed timetable that a relay could match up with another account's.
        val jitter = mutableMapOf<String, kotlin.time.Duration>()
        fun roll() = kotlin.time.Duration.Companion.run { kotlin.random.Random.nextLong(0, 5 * 60).seconds }
        scope.launch {
            while (true) {
                delay(1.minutes)
                val s = session
                val last = s.personas.relayCheck?.checkedAt?.let { runCatching { kotlin.time.Instant.parse(it) }.getOrNull() }
                val wait = app.sudopersona.persona.RelayCheckSettings.EVERY_HOURS.hours + jitter.getOrPut(s.profile.key) { roll() }
                val due = last == null || kotlin.time.Clock.System.now() - last >= wait
                // Locked profiles are never checked: only the one on screen, and only while it's unlocked.
                if (!relayCheckPrefs.auto || !s.isUnlocked || !due || busy || s.personas.checkableRelays().isEmpty()) continue
                checkingRelays = true
                runCatching { s.personas.checkRelays() }
                jitter[s.profile.key] = roll()
                checkingRelays = false
                if (s.isUnlocked) {
                    s.rememberRelays()
                    revision++
                } else {
                    s.personas.forgetRelayCheck() // it was locked in the meantime, so throw the result away
                }
            }
        }
    }

    /* ---------------------------------------------------------------- import & export */

    /** How far a running import has got ("Importing 12 of 80…"). Empty when none is running. */
    var importProgress by mutableStateOf<String?>(null)
        private set

    fun importFolders(plan: List<Pair<app.sudopersona.persona.ImportSource, app.sudopersona.persona.ImportTarget>>, onDone: () -> Unit) = run {
        try {
            val r = personas.importFolders(plan) { done, total -> importProgress = "Importing $done of $total…" }
            changed()
            onDone()
            message = "Imported ${r.items} item${if (r.items == 1) "" else "s"} into ${r.accounts} new account${if (r.accounts == 1) "" else "s"}" +
                " (${r.personas} new persona${if (r.personas == 1) "" else "s"}, ${r.profiles} new profile${if (r.profiles == 1) "" else "s"})." +
                if (r.failed.isNotEmpty()) " ${r.failed.size} couldn't be imported: ${r.failed.take(5).joinToString()}${if (r.failed.size > 5) "…" else ""}" else ""
        } finally {
            importProgress = null
        }
    }

    /** One persona's summary as formatted text ([app.sudopersona.persona.personaSummary]). */
    fun personaSummary(p: app.sudopersona.persona.Persona, options: app.sudopersona.persona.ExportOptions): String =
        app.sudopersona.persona.personaSummary(personas.exportInput(p, active.label), options)

    var busy by mutableStateOf(false)
    var message by mutableStateOf<String?>(null)

    /** An optional Undo for the next [message]. Set it just before the message; the pop-up offers it once. */
    var undo by mutableStateOf<(() -> Unit)?>(null)

    /** The light or dark mode picked on this device. */
    var theme by mutableStateOf(app.sudopersona.platform.AppearanceSettings.load().theme)
        private set

    fun changeTheme(mode: app.sudopersona.platform.ThemeMode) {
        theme = mode
        app.sudopersona.platform.AppearanceSettings.save(app.sudopersona.platform.AppearancePrefs(mode))
    }

    /** Goes up by one after every vault change, so the screens read [personas] and [vault] again. */
    var revision by mutableStateOf(0)
        private set

    /** The master password, kept only between sign-in steps (two-step or new-device code), then forgotten. */
    private var pendingPassword: String? = null

    val clipboardClearSeconds = 30

    fun run(action: suspend () -> Unit) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                action()
            } catch (e: UserError) {
                message = e.message
                if (e.code == BitwardenApi.UPDATE_REQUIRED) updateRequired = true
                if (e.code == "SIGNED_OUT") signOut()
            } catch (e: Exception) {
                // A remembered certificate that changed has its own clear message (it may be wrapped inside another error).
                val pinned = generateSequence<Throwable>(e) { it.cause }.mapNotNull { it.message }
                    .firstOrNull { it.startsWith(app.sudopersona.platform.TlsPins.MISMATCH_PREFIX) }
                message = pinned ?: "Something went wrong: ${e.message ?: e::class.simpleName}"
            } finally {
                busy = false
            }
        }
    }

    fun changed() {
        personas.load()
        session.rememberRelays() // the relays may have changed, so update what locked profiles are compared against
        revision++
    }

    /**
     * Loads the personas. The first time this version opens a vault with the older Persona › Account
     * layout, it moves it to Persona › Profile › Account (by renaming the account folders in the vault).
     */
    private suspend fun loadAndMigrate() {
        changed()
        if (personas.needsMigration) {
            val moved = personas.migrateToProfiles()
            changed()
            if (moved > 0) message = "Personas now have profiles: each one got a profile named after it, holding its accounts."
        }
    }

    /* ---------------------------------------------------------------- updates */

    private val updater = Updater(http)
    val updatesSupported = UpdateInstaller.assetKeys.isNotEmpty()

    /** A newer version found by the quiet check at start-up (shown on the Update App button). */
    var updateAvailable by mutableStateOf<String?>(null)
        private set

    /** The server refused this app version, so the update banner stays up until the app is updated. */
    var updateRequired by mutableStateOf(false)
        private set

    private var updateLoopStarted = false

    /**
     * At start-up and then every 6 hours: looks for a newer version, without bothering the user if
     * anything fails (like being offline, or the update source not being reachable).
     */
    fun checkForUpdateQuietly() {
        if (!updatesSupported || updateLoopStarted) return
        updateLoopStarted = true
        scope.launch {
            while (true) {
                runCatching { (updater.check() as? UpdateCheck.Available)?.let { updateAvailable = it.manifest.version } }
                delay(6.hours)
            }
        }
    }

    /** The Update App button: checks, then downloads, verifies and installs the newer version. */
    fun updateApp() = run {
        when (val c = updater.check()) {
            UpdateCheck.NotConfigured -> message = "Updates aren't set up for this build of the app."
            UpdateCheck.Unsupported -> message = "This device gets updates from its app store."
            is UpdateCheck.UpToDate -> {
                updateAvailable = null
                message = "You're on the latest version (${c.current})."
            }
            is UpdateCheck.NoBuildForPlatform -> message = "Version ${c.version} is out, but not for this device yet."
            is UpdateCheck.Available -> {
                message = "Downloading version ${c.manifest.version}…"
                val bytes = updater.download(c)
                UpdateInstaller.install(bytes, c.manifest.version, c.assetKey)?.let { message = it }
            }
        }
    }

    /* ---------------------------------------------------------------- auth */

    fun signIn(server: ServerConfig, email: String, password: String) = run {
        pendingPassword = password
        handle(server, email, vault.signIn(server, email, password))
    }

    fun answerTwoFactor(s: Stage.TwoFactor, provider: Int, code: String, remember: Boolean) = run {
        val pw = pendingPassword ?: throw UserError("Start again: enter your master password.")
        handle(s.server, s.email, vault.signIn(s.server, s.email, pw, twoFactor = TwoFactorAnswer(provider, code, remember)))
    }

    fun answerNewDevice(s: Stage.NewDevice, code: String) = run {
        val pw = pendingPassword ?: throw UserError("Start again: enter your master password.")
        handle(s.server, s.email, vault.signIn(s.server, s.email, pw, newDeviceOtp = code))
    }

    fun sendEmailCode(s: Stage.TwoFactor) = run {
        val pw = pendingPassword ?: throw UserError("Start again: enter your master password.")
        vault.sendEmailCode(s.server, s.email, pw)
        message = "If the server accepted it, a code is on its way to ${s.emailHint ?: "your email"}."
    }

    fun signInWithApiKey(server: ServerConfig, clientId: String, secret: String, password: String) = run {
        handle(server, "", vault.signInWithApiKey(server, clientId, secret, password), password)
    }

    // Switching profiles isn't allowed while busy, so [session] can't change during these actions.
    private suspend fun handle(server: ServerConfig, email: String, outcome: SignInOutcome, password: String? = pendingPassword) {
        val s = session
        when (outcome) {
            SignInOutcome.Done -> {
                pendingPassword = null
                val acct = s.vault.account?.material
                val others = sessions.filterKeys { it != s.profile }
                    .mapNotNull { (p, o) -> o.vault.account?.material?.let { p to (it.userId to it.email) } }.toMap()
                val holder = acct?.let { profileHoldingAccount(it.userId, it.email, others) }
                if (holder != null) {
                    s.signOut()
                    throw UserError("This Bitwarden account is already your ${holder.label} profile. Use a separate account (own email and master password) for each profile.")
                }
                opened(s, password)
            }
            is SignInOutcome.NeedTwoFactor -> s.stage = Stage.TwoFactor(server, email, outcome.providers, outcome.emailHint)
            SignInOutcome.NeedNewDeviceCode -> s.stage = Stage.NewDevice(server, email)
            is SignInOutcome.Failed -> message = outcome.message
        }
    }

    fun cancelSignIn() {
        pendingPassword = null
        stage = Stage.Connect
    }

    fun unlock(password: String) = run {
        val s = session
        s.vault.unlock(password)
        opened(s, password)
    }

    /** After [s] signs in or unlocks: shows it, applies "one profile at a time", remembers its relays and checks the password. */
    @OptIn(kotlin.time.ExperimentalTime::class)
    private suspend fun opened(s: ProfileSession, password: String?) {
        loadAndMigrate()
        touch()
        // Idle checks don't run while everything is locked. Without this, the first one would think
        // the time spent locked meant the device was asleep, and lock again straight away.
        lastIdleCheck = kotlin.time.Clock.System.now()
        s.stage = Stage.Unlocked
        lockOthers(s)
        s.rememberRelays()
        if (password != null) warnIfPasswordShared(s, password)
    }

    /**
     * Separate accounts only help if their master passwords are different. This tries [password] on every
     * other signed-in profile, offline (the same key making an unlock does, in a throwaway vault library
     * connection; nothing is sent or kept), in the background, and warns if any of them opens.
     */
    private fun warnIfPasswordShared(s: ProfileSession, password: String) {
        val others = profiles.mapNotNull { p -> sessions[p]?.takeIf { it !== s }?.vault?.account?.material?.let { p to it } }
        if (others.isEmpty()) return
        scope.launch {
            val shared = others.filter { (_, material) ->
                val probe = createVaultCore()
                try {
                    probe.unlock(password, material)
                    true
                } catch (_: Exception) {
                    false
                } finally {
                    probe.lock()
                }
            }.map { it.first.label }
            if (shared.isNotEmpty()) {
                message = "${s.profile.label} and ${shared.joinToString(" and ")} share a master password. If one leaks, the others open too: " +
                    "change it on all but one (in each account's Bitwarden web vault)."
            }
        }
    }

    /** Locks every risk profile (used by the Lock button, auto-lock and lock-on-minimise). */
    fun lock() {
        sessions.values.forEach { it.lock() }
        pendingPassword = null
        searchQuery = ""
    }

    /** Signs out of the profile on screen only; the others stay as they are. An extra profile is removed too. */
    fun signOut() {
        searchQuery = ""
        if (!active.tier) removeProfile(active) else session.signOut()
    }

    fun sync() = run {
        vault.sync()
        loadAndMigrate()
        message = "Vault synced."
    }
}
