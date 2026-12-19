package app.sudopersona.persona

import app.sudopersona.bitwarden.ItemType
import app.sudopersona.bitwarden.PasswordOptions
import app.sudopersona.bitwarden.VaultItem
import app.sudopersona.bitwarden.VaultService
import app.sudopersona.bitwarden.VaultSnapshot
import app.sudopersona.browser.BrowserChoice
import app.sudopersona.core.AppJson
import app.sudopersona.core.UserError
import app.sudopersona.core.hostOf
import app.sudopersona.core.newId
import app.sudopersona.core.normalizeSite
import app.sudopersona.platform.Platform
import app.sudopersona.relay.AliasProvider
import app.sudopersona.relay.RelayConfig
import app.sudopersona.relay.RelayKind
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

/**
 * The third level: one site account inside a profile, like "Discord" in John Doe › Gaming.
 * Its items (logins, cards, identities, notes) live in "<persona folder>/<profile>/<account>".
 * (In older versions this was the second level and was called a profile; the ids are the same.)
 */
@Serializable
data class Account(
    val id: String,
    val name: String,
    /** The main website, like discord.com (used for new logins, "open in browser" and the icon). */
    val website: String = "",
    /** The relay for new aliases in this account (empty means its profile's, or else the persona's). */
    val relayId: String? = null,
    /** The order this account's items are shown in (drag to change it). Items not in the list come after, by kind and name. */
    val itemOrder: List<String> = emptyList(),
)

/**
 * The second level: one part of a persona's life, like "Gaming" or "Financial" in John Doe. It keeps
 * its accounts apart from the persona's other profiles, and can have its own icon, colour, password
 * re-prompt, relay and (on each device) browser.
 */
@Serializable
data class Profile(
    val id: String,
    val name: String,
    /** The relay for new aliases in this profile (empty means the persona's). Every account still gets its own alias. */
    val relayId: String? = null,
    val accounts: List<Account> = emptyList(),
    /** `svg:<id>` for one of the app's icons, an emoji or letters. Empty shows the profile's initials. */
    val icon: String = "",
    /** Its colour. Empty uses the persona's. */
    val color: Long? = null,
    /** Whether this is a category (like Gaming) or a single identity (like XboxShooter69). It only changes how it looks. */
    val kind: Kind = Kind.CATEGORY,
    /** Ask for the master password before showing or copying secrets in this profile. */
    val reprompt: Boolean = false,
)

/** The written bios of a persona and its profiles (who they are, their story, details to keep the same). */
@Serializable
data class Bios(
    val persona: String = "",
    val profiles: Map<String, String> = emptyMap(),
    /** The persona's made-up name, birthday, city and username style ([CoverIdentity]). */
    val cover: CoverIdentity? = null,
) {
    fun of(profile: Profile): String = profiles[profile.id].orEmpty()
}

/** The first level: who you appear as (a made-up person like John Doe, or an area like Gaming), with its own vault folder, relay and browser. */
@Serializable
data class Persona(
    val id: String,
    val name: String,
    /** `svg:<id>` for one of the app's icons, an emoji or letters. Empty shows the persona's initials. */
    val icon: String = "",
    val color: Long = 0xFF7C6CF2,
    /** The vault folder. Profiles are "<folder>/<profile>" and accounts are "<folder>/<profile>/<account>". */
    val folder: String = "SudoPersona/$name",
    /** The email relay used for new logins (empty means you type aliases yourself). A profile can pick its own. */
    val relayId: String? = null,
    /** Whether this is a person (like John Smith) or a category (like Gaming). It only changes how it looks. */
    val kind: Kind = Kind.PERSON,
    /** Ask for the master password before showing or copying this persona's secrets. */
    val reprompt: Boolean = false,
    /** Saved under a new name, so older app versions don't mistake it for their account list. */
    @SerialName("handles") val profiles: List<Profile> = emptyList(),
    /** Accounts saved by older versions (under the old "profiles" name). They're moved into a default profile when loaded. */
    @SerialName("profiles") val legacyAccounts: List<Account> = emptyList(),
) {
    fun profileFolder(p: Profile) = "$folder/${p.name}"

    /** Every account of every profile. */
    val accounts: List<Account> get() = profiles.flatMap { it.accounts }

    fun profileOf(a: Account): Profile? = profiles.firstOrNull { pr -> pr.accounts.any { it.id == a.id } }

    fun accountFolder(a: Account): String = profileOf(a)?.let { "${profileFolder(it)}/${a.name}" } ?: "$folder/${a.name}"

    /** Says yes if secrets in [profile] need the master password: on if the persona or the profile asks for it. */
    fun repromptFor(profile: Profile?): Boolean = reprompt || profile?.reprompt == true

    /** The relay for new logins in [profile]: its own, or else the persona's. */
    fun relayFor(profile: Profile?): String? = profile?.relayId ?: relayId

    /** The relay for new logins in [account]: its own, or else its profile's, or else the persona's. */
    fun relayFor(account: Account): String? = account.relayId ?: relayFor(profileOf(account))
}

/**
 * How a persona or profile looks: a single identity (a person or a username) shows its initials and
 * asks for a name like "John Smith"; a category (like Gaming) offers the built-in ones and icons.
 */
@Serializable
enum class Kind {
    @SerialName("person") PERSON,
    @SerialName("category") CATEGORY,
    @SerialName("profile") PROFILE,
}

/** The extra fields the app writes on login items (any vault app can read them). */
object Fields {
    const val PERSONA = "persona"
    /** The profile. On items saved by older versions, it holds the account id instead. */
    const val PROFILE = "profile"
    const val ACCOUNT = "account"
    const val RELAY = "email_relay"
    const val ALIAS_ID = "alias_id"
    const val ALIAS_STATUS = "alias_status" // active | disabled | deleted | retired
    const val ALIAS_CHANGED = "alias_changed_at"
    /** The alias's address when it was saved, so an email changed later (here or in another vault app) shows as not matching. */
    const val ALIAS_EMAIL = "alias_email"
    /** How two-step sign-in is set up at the site ([TwoFactor.id]), even when its key isn't saved here. */
    const val TWO_FACTOR = "two_factor"
    /** "elsewhere" means you sign in with a passkey kept outside the vault (phone, security key), so the audit doesn't ask for one. */
    const val PASSKEY = "passkey"
    /** A reminder of the password (never the password itself). It also lets a login be saved without a password. */
    const val PASSWORD_HINT = "password_hint"
    /** "off" means you chose not to track an alias for this login (like your real email, or the relay's own login). */
    const val ALIAS_TRACKING = "alias_tracking"
    /** The login's email address (alias), kept apart from the username when the site has both. */
    const val EMAIL = "email"
    /** How far deleting the account at the site has got ([DeletionStatus.id]): planned, requested or confirmed. */
    const val DELETION = "account_deletion"
    const val DELETION_PLANNED = "deletion_planned_at"
    const val DELETION_REQUESTED = "deletion_requested_at"
    const val DELETION_CONFIRMED = "deletion_confirmed_at"
    /** Sender addresses you marked as fine for this login's alias (split by commas), so they aren't shown as leaks. */
    const val TRUSTED_SENDERS = "trusted_senders"
    /** After Kill & Replace, the old alias, until you've changed the email on the site too. */
    const val EMAIL_CHANGE_PENDING = "email_change_pending"
    /** When you last reviewed this login's site leaks ([Breaches]). Leaks made public before then aren't shown again. */
    const val BREACH_REVIEWED = "breach_reviewed_at"
}

/** The account an item belongs to: its `account` field, or (on older items) its `profile` field. */
fun VaultItem.accountId(): String? = field(Fields.ACCOUNT) ?: field(Fields.PROFILE)

/** A login's email: the [Fields.EMAIL] field, or the username when that's an email address (older items). */
fun VaultItem.loginEmail(): String? =
    field(Fields.EMAIL)?.takeIf { it.isNotBlank() } ?: username?.takeIf { it.contains('@') }

/** Says yes if the alias was typed in by hand (no relay made it, so there's nothing to ask to turn it off). */
fun VaultItem.isManualAlias(): Boolean = field(Fields.ALIAS_ID) != null && (field(Fields.RELAY) ?: "manual") == "manual"

/**
 * The address of the saved alias: [Fields.ALIAS_EMAIL], or for a typed-in alias its id (which is the
 * address). Empty for relay aliases saved by older versions that didn't have [Fields.ALIAS_EMAIL].
 */
fun VaultItem.recordedAliasEmail(): String? =
    field(Fields.ALIAS_EMAIL)?.takeIf { it.isNotBlank() } ?: if (isManualAlias()) field(Fields.ALIAS_ID) else null

/**
 * Says yes if the login's email no longer matches its saved alias (changed here or in another vault
 * app), so the off switch would act on an address the login doesn't use any more.
 */
fun VaultItem.aliasMismatch(): Boolean {
    val recorded = recordedAliasEmail() ?: return false
    return !recorded.equals(loginEmail().orEmpty(), ignoreCase = true)
}

/** Says yes if you chose not to track an alias for this login, so it isn't shown as one the off switch can't reach. */
fun VaultItem.aliasTrackingOff(): Boolean = field(Fields.ALIAS_TRACKING) == "off"

/** A copy with its alias details removed and marked as not tracked on purpose. */
fun VaultItem.withoutAliasRecord(): VaultItem =
    listOf(Fields.RELAY, Fields.ALIAS_ID, Fields.ALIAS_EMAIL, Fields.ALIAS_STATUS, Fields.ALIAS_CHANGED)
        .fold(this) { acc, f -> acc.withField(f, null) }
        .withField(Fields.ALIAS_TRACKING, "off")

/** A copy that tracks [email] as a typed-in alias, working from [at]. */
fun VaultItem.trackingManualAlias(email: String, at: String): VaultItem =
    withField(Fields.ALIAS_TRACKING, null)
        .withField(Fields.RELAY, "manual")
        .withField(Fields.ALIAS_ID, email)
        .withField(Fields.ALIAS_EMAIL, email)
        .withField(Fields.ALIAS_STATUS, AliasStatus.ACTIVE)
        .withField(Fields.ALIAS_CHANGED, at)

/**
 * Two-step sign-in set up at a site. [strong] methods (an app or a security key) get a green mark.
 * Codes by text message or email are weaker (a phone number or inbox can be taken over) and get an amber one.
 */
enum class TwoFactor(val id: String, val label: String, val strong: Boolean) {
    AUTHENTICATOR("authenticator", "Authenticator App", true),
    SECURITY_KEY("security_key", "Security Key", true),
    SMS("sms", "Text Message", false),
    EMAIL("email", "Email", false),
    ;

    companion object {
        fun of(id: String?): TwoFactor? = entries.firstOrNull { it.id == id }

        /** The strongest method among [items]' logins, or nothing if none has two-step sign-in. */
        fun best(items: List<VaultItem>): TwoFactor? =
            items.filter { it.type == ItemType.LOGIN }.mapNotNull { it.twoFactor() }.minByOrNull { it.ordinal }
    }
}

/** The login's two-step method: the one you marked, or else an authenticator app if its key is saved here. */
fun VaultItem.twoFactor(): TwoFactor? =
    TwoFactor.of(field(Fields.TWO_FACTOR)) ?: if (!totp.isNullOrBlank()) TwoFactor.AUTHENTICATOR else null

/**
 * Says yes if the login has a passkey: one saved in the vault (those are the only items marked
 * read-only, see SdkVaultCore), or one you marked as kept somewhere else ([Fields.PASSKEY]).
 */
fun VaultItem.usesPasskey(): Boolean = field(Fields.PASSKEY) == "elsewhere" || readOnlyReason?.contains("passkey") == true

/** The tidied password hint, or nothing. A hint that gives the password away is refused. */
fun checkedPasswordHint(hint: String?, password: String?): String? {
    val h = hint?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    if (h.length > 200) throw UserError("Password hints can be up to 200 characters.")
    if (!password.isNullOrEmpty() && password.length >= 4 && h.contains(password, ignoreCase = true)) {
        throw UserError("The hint contains the password itself. Write something only you would understand instead.")
    }
    return h
}

/** The login's username when it's not the same as its email (nothing if the site only uses the email). */
fun VaultItem.loginUsername(): String? =
    username?.takeIf { it.isNotBlank() && !it.equals(loginEmail(), ignoreCase = true) }

/** The vault notes and folder where the app keeps its own (locked) settings. */
object VaultNotes {
    const val FOLDER = "SudoPersona/Settings"
    const val PERSONAS = "SudoPersona/Personas"
    const val RELAYS = "SudoPersona/Relays"
    /** Your real info and which accounts have it ([RealInfoBook]). */
    const val REAL_INFO = "SudoPersona/RealInfo"
    /** Trap aliases ([Canary]): made at a relay, saved only here, never given to any site. */
    const val CANARIES = "SudoPersona/Canaries"

    /** The vault allows at most 10,000 characters in a locked note, so the unlocked text must stay well under that. */
    const val MAX_PLAINTEXT = 7000

    /** One note for each persona holds its bio and its profiles' bios (kept out of [PERSONAS] so they don't use up its space). */
    fun bio(personaId: String) = "SudoPersona/Bio/$personaId"

    /** One note for each persona holds its chat app identities ([MessagingBook]). Some chat addresses are long, so they're not in [bio]. */
    fun messaging(personaId: String) = "SudoPersona/Messaging/$personaId"

    /** The longest a bio can be, so a persona's note stays well under [MAX_PLAINTEXT] even with a few profiles. */
    const val MAX_BIO = 1500
}

/** The off switch actions, gentlest first. [status] is what the login's alias_status changes to. */
enum class KillMode(val status: String, val label: String, val verb: String) {
    DEACTIVATE("disabled", "Deactivate", "deactivated"),
    DELETE("deleted", "Delete", "deleted"),
    FORGET("forgotten", "Unlink & Remove", "unlinked and removed"),
}

/** The alias_status values: active, disabled, deleted, forgotten, or retired (older versions, relay can't be asked). */
object AliasStatus {
    const val ACTIVE = "active"

    fun of(item: VaultItem): String? = if (item.field(Fields.ALIAS_ID) == null) null else item.field(Fields.ALIAS_STATUS) ?: ACTIVE

    fun label(status: String): String = when (status) {
        "active" -> "Active"
        "disabled" -> "Deactivated"
        "deleted" -> "Deleted"
        "forgotten" -> "Removed"
        "retired" -> "Retired"
        else -> status.replaceFirstChar { it.uppercase() }
    }

    /** Says yes if [mode] still makes sense for a login whose alias is in [status]. */
    fun allows(status: String?, mode: KillMode): Boolean = when (mode) {
        KillMode.DEACTIVATE -> status == "active"
        KillMode.DELETE -> status == "active" || status == "disabled" || status == "retired"
        KillMode.FORGET -> status != null && status != "forgotten"
    }
}

/** What the off switch did: [atRelay] were changed at the relay, [markedOnly] were only saved here (the relay can't be asked). */
data class KillReport(val atRelay: Int, val markedOnly: Int, val failed: List<String>) {
    val total get() = atRelay + markedOnly
}

data class Finding(
    val severity: Severity,
    val message: String,
    val personaId: String? = null,
    val itemId: String? = null,
    /** An extra button the Audit shows for this warning. */
    val action: FindingAction? = null,
)

enum class FindingAction {
    /** A leak of the login's site: Mark Reviewed ([PersonaService.markBreachReviewed]). */
    REVIEW_BREACH,
}

enum class Severity { HIGH, MEDIUM, LOW, INFO }

data class SignupResult(val item: VaultItem, val aliasEmail: String)

private val nameRule = Regex("^[^/\\\\]{1,60}$")

/** The persona name whose folder would be [VaultNotes.FOLDER], where relay API keys are kept, so it can't be used. */
internal val RESERVED_PERSONA_NAME = VaultNotes.FOLDER.substringAfterLast('/')

/** The vault folders the app puts things in: each persona's, its profiles' and accounts', and the settings folder. */
internal fun ownedFolderNames(personas: List<Persona>): List<String> =
    (
        personas.flatMap { p -> listOf(p.folder) + p.profiles.map { p.profileFolder(it) } + p.accounts.map { p.accountFolder(it) } } +
            VaultNotes.FOLDER
        ).distinct()

/** The id of the default profile that older accounts are moved into (it never changes, so every device agrees). */
internal fun defaultProfileId(persona: Persona) = "default-${persona.id}"

/** Up to two initials for a picture: "John Doe" → "JD", "Gaming" → "G" (empty → "?"). */
fun initialsOf(name: String): String =
    name.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }.take(2).joinToString("") { it.take(1).uppercase() }.ifEmpty { "?" }

/** [p] with its older accounts moved into one profile named after the persona (nothing changes if there are none). */
internal fun upgradeToProfiles(p: Persona): Persona =
    if (p.legacyAccounts.isEmpty()) p
    else p.copy(
        profiles = p.profiles + Profile(defaultProfileId(p), p.name, accounts = p.legacyAccounts),
        legacyAccounts = emptyList(),
    )

/**
 * Items that belong to a persona (by their `persona` field) but are outside every one of the app's
 * folders: moved in another vault app, or left in a copy of a folder. They're still shown, and never
 * moved without asking.
 */
internal fun strayItems(snap: VaultSnapshot, personas: List<Persona>): List<VaultItem> {
    val owned = ownedFolderNames(personas).mapNotNull { snap.folderId(it) }.toSet()
    val ids = personas.map { it.id }.toSet()
    return snap.items.filter { it.folderId !in owned && it.field(Fields.PERSONA) in ids }
}

/** The app's folder names that are in the vault more than once, with how many there are. */
internal fun duplicateFolders(snap: VaultSnapshot, personas: List<Persona>): Map<String, Int> =
    ownedFolderNames(personas).associateWith { snap.folderIds(it).size }.filterValues { it > 1 }

/**
 * Personas → profiles → items, relays, and the steps for sign-up, the off switch and the audit.
 * Everything that syncs lives in the vault (locked from end to end). Browser choices stay on each device.
 */
@OptIn(ExperimentalTime::class)
class PersonaService(
    private val vault: VaultService,
    private val providerFor: (RelayConfig) -> AliasProvider,
    private val now: () -> String = { Clock.System.now().toString() },
) {
    var personas: List<Persona> = emptyList()
        private set
    var relays: List<RelayConfig> = emptyList()
        private set

    /** Trap aliases ([Canary]), from the vault. */
    var canaries: List<Canary> = emptyList()
        private set

    /** Password settings for new logins (used by the vault library's password maker). */
    var passwordOptions = PasswordOptions()

    /** Personas whose accounts were just put into a default profile in memory. [migrateToProfiles] moves their folders. */
    private var pendingMigration: Map<String, List<Account>> = emptyMap()

    val needsMigration: Boolean get() = pendingMigration.isNotEmpty()

    fun load() {
        val items = vault.snapshot?.items.orEmpty()
        val stored = note(items, VaultNotes.PERSONAS)?.let { runCatching { AppJson.decodeFromString(ListSerializer(Persona.serializer()), it) }.getOrNull() }.orEmpty()
        pendingMigration = stored.filter { it.legacyAccounts.isNotEmpty() }.associate { it.id to it.legacyAccounts }
        personas = stored.map(::upgradeToProfiles)
        relays = note(items, VaultNotes.RELAYS)?.let { runCatching { AppJson.decodeFromString(ListSerializer(RelayConfig.serializer()), it) }.getOrNull() }.orEmpty()
        canaries = note(items, VaultNotes.CANARIES)?.let { runCatching { AppJson.decodeFromString(ListSerializer(Canary.serializer()), it) }.getOrNull() }.orEmpty()
    }

    /**
     * A one-time move to Persona → Profile → Account: each account folder "<persona>/<account>" is
     * renamed (where it is, and its items go with it) to "<persona>/<profile>/<account>", then the new
     * layout is saved. A folder that can't be moved (like one with a copy) is left alone, and its items
     * show as "moved" with Move Back. Gives back how many accounts were moved.
     */
    suspend fun migrateToProfiles(): Int {
        if (pendingMigration.isEmpty()) return 0
        var moved = 0
        for ((personaId, accounts) in pendingMigration) {
            val p = personas.firstOrNull { it.id == personaId } ?: continue
            for (a in accounts) {
                runCatching { renameFolder("${p.folder}/${a.name}", p.accountFolder(a)) }.onSuccess { moved++ }
            }
            p.profiles.forEach { vault.ensureFolder(p.profileFolder(it)) }
        }
        writePersonas(personas)
        pendingMigration = emptyMap()
        return moved
    }

    private fun note(items: List<VaultItem>, name: String): String? =
        items.firstOrNull { it.type == ItemType.SECURE_NOTE && it.name == name }?.notes

    /* ---------------------------------------------------------------- personas */

    /**
     * "One relay account per persona" (a setting for each profile, on at first for Pseudonym): a persona
     * can't pick a relay account another persona already uses, because that one account ties them
     * together at the relay. Set by the profile session.
     */
    var separateRelaysRequired: () -> Boolean = { false }

    /** The relay accounts [p] uses (each account -> relay name): its own, its profiles' and its accounts'. */
    private fun relayIdentitiesOf(p: Persona): Map<String, String> =
        (listOfNotNull(p.relayId) + p.profiles.mapNotNull { it.relayId } + p.accounts.mapNotNull { it.relayId }).distinct()
            .mapNotNull { id -> relays.firstOrNull { it.id == id } }
            .mapNotNull { r -> relayIdentity(r)?.let { it to r.name } }
            .toMap()

    /** Relay accounts used by more than one persona: the relay name with the personas using it. */
    fun sharedPersonaRelays(): List<Pair<String, List<Persona>>> {
        val uses = linkedMapOf<String, Pair<String, MutableList<Persona>>>()
        for (p in personas) for ((id, name) in relayIdentitiesOf(p)) uses.getOrPut(id) { name to mutableListOf() }.second += p
        return uses.values.filter { it.second.size > 1 }.map { (name, ps) -> name to ps.toList() }
    }

    /** When [separateRelaysRequired] is on: refuses a newly picked [relayId] for [personaId] if another persona uses that relay account. */
    private fun requireRelayFree(personaId: String, relayId: String?, previous: String?) {
        if (relayId == null || relayId == previous || !separateRelaysRequired()) return
        val r = relays.firstOrNull { it.id == relayId } ?: return
        val id = relayIdentity(r) ?: return // no account behind it (typed-in aliases), so nothing can be shared
        val other = personas.firstOrNull { it.id != personaId && id in relayIdentitiesOf(it) } ?: return
        throw UserError(
            "${other.name} already uses \"${r.name}\". With One Relay Account per Persona on, give this persona its own relay account " +
                "(its own API token or domain), so the relay provider can't link the two.",
        )
    }

    suspend fun savePersona(p: Persona): Persona {
        val name = p.name.trim()
        if (!nameRule.matches(name) || name.length > 40) throw UserError("Persona names: 1–40 characters, no slashes.")
        if (personas.any { it.id != p.id && it.name.equals(name, ignoreCase = true) }) throw UserError("There is already a persona called \"$name\".")
        if (p.relayId != null && relays.none { it.id == p.relayId }) throw UserError("Pick an email relay that exists.")
        requireRelayFree(p.id, p.relayId, personas.firstOrNull { it.id == p.id }?.relayId)
        val existing = personas.firstOrNull { it.id == p.id }
        if (name.equals(RESERVED_PERSONA_NAME, ignoreCase = true) && name != existing?.name) {
            throw UserError("\"$RESERVED_PERSONA_NAME\" is reserved: SudoVault keeps its settings and relay API tokens in the vault folder ${VaultNotes.FOLDER}. Pick another name.")
        }
        // The folder never changes once it's made (renaming a persona doesn't move its items).
        val saved = p.copy(name = name, folder = existing?.folder ?: "SudoPersona/$name", profiles = existing?.profiles ?: p.profiles, legacyAccounts = emptyList())
        vault.ensureFolder(saved.folder)
        writePersonas(personas.filterNot { it.id == saved.id } + saved)
        return saved
    }

    suspend fun deletePersona(p: Persona) {
        if (p.profiles.isNotEmpty() || itemsIn(p.folder).isNotEmpty() || personaLevelItems(p).isNotEmpty()) {
            throw UserError("${p.name} still has profiles or items. Remove them first.")
        }
        if (messaging(p).ids.any { it.active }) throw UserError("${p.name} still has messaging identities. Retire or delete them first.")
        writePersonas(personas.filterNot { it.id == p.id })
        runCatching { writeBios(p) { Bios() } } // its bio note goes to the trash
        runCatching { writeMessaging(p, MessagingBook()) } // so does its chat app note (it only holds retired history)
        // Remove the folder it no longer uses. If that fails or something is in it, leaving it does no harm.
        if (!p.folder.equals(VaultNotes.FOLDER, ignoreCase = true)) runCatching { vault.deleteFolderIfEmpty(p.folder) }
    }

    fun newPersona(name: String, icon: String, relayId: String?) = Persona(id = newId(), name = name, icon = icon, relayId = relayId)

    private suspend fun writePersonas(list: List<Persona>) {
        writeNote(VaultNotes.PERSONAS, AppJson.encodeToString(ListSerializer(Persona.serializer()), list))
        personas = list
    }

    /* ---------------------------------------------------------------- profiles */

    private fun current(persona: Persona): Persona = personas.firstOrNull { it.id == persona.id } ?: throw UserError("Unknown persona.")

    private suspend fun replace(updated: Persona) = writePersonas(personas.map { if (it.id == updated.id) updated else it })

    /** Makes or edits a profile. Renaming it renames its folder and every account folder inside it. */
    suspend fun saveProfile(persona: Persona, profile: Profile): Profile {
        val name = profile.name.trim()
        if (!nameRule.matches(name)) throw UserError("Profile names: 1–60 characters, no slashes.")
        val p = current(persona)
        if (p.profiles.any { it.id != profile.id && it.name.equals(name, ignoreCase = true) }) throw UserError("${p.name} already has a profile called \"$name\".")
        if (profile.relayId != null && relays.none { it.id == profile.relayId }) throw UserError("Pick an email relay that exists.")
        val existing = p.profiles.firstOrNull { it.id == profile.id }
        requireRelayFree(p.id, profile.relayId, existing?.relayId)
        val saved = profile.copy(name = name, accounts = existing?.accounts ?: profile.accounts)
        val updated = p.copy(profiles = p.profiles.map { if (it.id == saved.id) saved else it }.let { if (existing == null) it + saved else it })
        if (existing != null && existing.name != name) {
            // Accounts first, so "<old>/<acct>" never gets mixed up in the profile folder's rename.
            for (a in existing.accounts) renameFolder(p.accountFolder(a), "${updated.profileFolder(saved)}/${a.name}")
            renameFolder(p.profileFolder(existing), updated.profileFolder(saved))
        } else {
            vault.ensureFolder(updated.profileFolder(saved))
        }
        replace(updated)
        return saved
    }

    suspend fun deleteProfile(persona: Persona, profile: Profile) {
        val p = current(persona)
        val pr = p.profiles.firstOrNull { it.id == profile.id } ?: return
        if (pr.accounts.isNotEmpty()) throw UserError("${pr.name} still has accounts. Delete them first (use the kill switch for their aliases).")
        replace(p.copy(profiles = p.profiles.filterNot { it.id == pr.id }))
        runCatching { saveProfileBio(p, pr, "") }
        // Its chat app identities stay with the persona instead of disappearing with the profile.
        runCatching { messaging(p).let { if (it.ofProfile(pr.id).isNotEmpty()) writeMessaging(p, it.unscope(pr.id)) } }
        runCatching { vault.deleteFolderIfEmpty(p.profileFolder(pr)) }
    }

    /**
     * Moves [profile] (with its accounts and items) from persona [from] to persona [to]: renames its
     * folders in the vault and sets its items' `persona` field to [to]. Folders decide where items show,
     * so if it fails part of the way, everything can still be seen where it was moved.
     */
    suspend fun moveProfile(from: Persona, profile: Profile, to: Persona): Profile {
        val src = current(from)
        val dst = current(to)
        if (src.id == dst.id) return profile
        val pr = src.profiles.firstOrNull { it.id == profile.id } ?: throw UserError("Unknown profile.")
        if (dst.profiles.any { it.name.equals(pr.name, ignoreCase = true) }) {
            throw UserError("${dst.name} already has a profile called \"${pr.name}\". Rename one of them first.")
        }
        val items = profileItems(src, pr)
        vault.ensureFolder(dst.folder)
        // Accounts first: vault folders are just names, so renaming the parent doesn't move the ones inside.
        for (a in pr.accounts) renameFolder(src.accountFolder(a), "${dst.profileFolder(pr)}/${a.name}")
        renameFolder(src.profileFolder(pr), dst.profileFolder(pr))
        for (item in items) {
            if (item.field(Fields.PERSONA) != dst.id) vault.save(item.withField(Fields.PERSONA, dst.id))
        }
        writePersonas(
            personas.map {
                when (it.id) {
                    src.id -> it.copy(profiles = it.profiles.filterNot { p -> p.id == pr.id })
                    dst.id -> it.copy(profiles = it.profiles + pr)
                    else -> it
                }
            },
        )
        // The profile's bio goes with it (copied first, so a failure can't lose it).
        bios(src).of(pr).takeIf { it.isNotEmpty() }?.let { bio ->
            saveProfileBio(dst, pr, bio)
            runCatching { saveProfileBio(src, pr, "") }
        }
        // So do its chat app identities (also copied first).
        messaging(src).ofProfile(pr.id).takeIf { it.isNotEmpty() }?.let { moving ->
            val ids = moving.map { it.id }.toSet()
            writeMessaging(dst, MessagingBook(messaging(dst).ids.filterNot { it.id in ids } + moving))
            runCatching { writeMessaging(src, MessagingBook(messaging(src).ids.filterNot { it.id in ids })) }
        }
        return pr
    }

    fun newProfile(name: String, relayId: String?, icon: String = "", color: Long? = null, reprompt: Boolean = false) =
        Profile(id = newId(), name = name, relayId = relayId, icon = icon, color = color, reprompt = reprompt)

    /** Every item in a profile's accounts. */
    fun profileItems(persona: Persona, profile: Profile): List<VaultItem> = profile.accounts.flatMap { itemsFor(persona, it) }

    /* ---------------------------------------------------------------- accounts */

    /** Makes an account in [profile], or edits one (anywhere in the persona). Renaming it renames its folder. */
    suspend fun saveAccount(persona: Persona, profile: Profile?, account: Account): Account {
        val name = account.name.trim()
        if (!nameRule.matches(name)) throw UserError("Account names: 1–60 characters, no slashes.")
        val p = current(persona)
        val home = p.profileOf(account) ?: profile?.let { pr -> p.profiles.firstOrNull { it.id == pr.id } } ?: throw UserError("Pick a profile first.")
        if (home.accounts.any { it.id != account.id && it.name.equals(name, ignoreCase = true) }) throw UserError("${home.name} already has an account called \"$name\".")
        val website = account.website.trim().takeIf { it.isNotEmpty() }?.let { normalizeSite(it).host } ?: ""
        val existing = home.accounts.firstOrNull { it.id == account.id }
        if (account.relayId != null && relays.none { it.id == account.relayId }) throw UserError("Pick an email relay that exists.")
        requireRelayFree(p.id, account.relayId, existing?.relayId)
        val saved = account.copy(name = name, website = website)
        val newHome = home.copy(accounts = home.accounts.map { if (it.id == saved.id) saved else it }.let { if (existing == null) it + saved else it })
        val updated = p.copy(profiles = p.profiles.map { if (it.id == home.id) newHome else it })
        if (existing != null && existing.name != name) {
            renameFolder(p.accountFolder(existing), updated.accountFolder(saved))
        } else {
            vault.ensureFolder(updated.profileFolder(newHome)) // the parent first, so the vault shows it inside
            vault.ensureFolder(updated.accountFolder(saved))
        }
        replace(updated)
        return saved
    }

    /**
     * Renames a profile's folder where it is, so its items go with it on every device. It refuses when
     * that would be unclear: when there are several folders called [from], or another folder already has the name [to].
     */
    private suspend fun renameFolder(from: String, to: String) {
        val snap = vault.snapshot ?: throw UserError("Sync the vault first.")
        val old = snap.folderIds(from)
        when {
            old.isEmpty() -> vault.ensureFolder(to) // nothing to move (or a rename that only half finished before)
            old.size > 1 -> throw UserError("Bitwarden has ${old.size} folders called \"$from\". Merge them in a Bitwarden app first, then rename.")
            snap.folderIds(to).isNotEmpty() -> throw UserError("A folder called \"$to\" already exists in Bitwarden. Rename or remove it there first.")
            else -> vault.renameFolder(old.single(), to)
        }
    }

    /**
     * Removes an account. When [trashItems] is on, its items go to the trash first (they can be restored
     * like anything in the trash, and their folder is kept while they're there), and their working
     * aliases can be turned off. Gives back how many aliases were changed at the relay.
     */
    suspend fun deleteAccount(persona: Persona, account: Account, trashItems: Boolean = false, deactivateAliases: Boolean = false): Int {
        val items = itemsFor(persona, account)
        if (items.isNotEmpty() && !trashItems) throw UserError("${account.name} still has items. Move them to the trash first.")
        var atRelay = 0
        for (item in items) if (trashItem(item, deactivateAliases)) atRelay++
        val p = current(persona)
        val folder = p.accountFolder(account)
        replace(p.copy(profiles = p.profiles.map { pr -> pr.copy(accounts = pr.accounts.filterNot { it.id == account.id }) }))
        if (realInfo().links.containsKey(account.id)) runCatching { writeRealInfo(realInfo().forgetAccount(account.id)) }
        // Remove the folder it no longer uses. If that fails or something is in it, leaving it does no harm.
        runCatching { vault.deleteFolderIfEmpty(folder) }
        return atRelay
    }

    fun newAccount(name: String, website: String) = Account(id = newId(), name = name, website = website)

    /* ---------------------------------------------------------------- relays */

    suspend fun saveRelay(r: RelayConfig): RelayConfig {
        val v = app.sudopersona.relay.validateRelay(r)
        val list = relays.filterNot { it.id == v.id } + v
        writeNote(VaultNotes.RELAYS, AppJson.encodeToString(ListSerializer(RelayConfig.serializer()), list))
        relays = list
        return v
    }

    suspend fun deleteRelay(r: RelayConfig) {
        if (personas.any { it.relayId == r.id }) throw UserError("A persona still uses \"${r.name}\". Change it first.")
        personas.firstNotNullOfOrNull { p -> p.profiles.firstOrNull { it.relayId == r.id }?.let { p to it } }?.let { (p, pr) ->
            throw UserError("Profile ${p.name} › ${pr.name} still uses \"${r.name}\". Change it first.")
        }
        personas.firstNotNullOfOrNull { p -> p.accounts.firstOrNull { it.relayId == r.id }?.let { p to it } }?.let { (p, a) ->
            throw UserError("Account ${p.name} › ${p.profileOf(a)?.name} › ${a.name} still uses \"${r.name}\". Change it first.")
        }
        val list = relays.filterNot { it.id == r.id }
        writeNote(VaultNotes.RELAYS, AppJson.encodeToString(ListSerializer(RelayConfig.serializer()), list))
        relays = list
    }

    /* ---------------------------------------------------------------- bios */

    /** The bios of [persona] and its profiles (empty if none are written yet). */
    fun bios(persona: Persona): Bios =
        note(vault.snapshot?.items.orEmpty(), VaultNotes.bio(persona.id))
            ?.let { runCatching { AppJson.decodeFromString(Bios.serializer(), it) }.getOrNull() } ?: Bios()

    suspend fun savePersonaBio(persona: Persona, text: String) = writeBios(persona) { it.copy(persona = text.trim()) }

    suspend fun saveProfileBio(persona: Persona, profile: Profile, text: String) = writeBios(persona) { b ->
        val t = text.trim()
        b.copy(profiles = if (t.isEmpty()) b.profiles - profile.id else b.profiles + (profile.id to t))
    }

    /** Saves [persona]'s cover identity (or removes it, when empty). */
    suspend fun saveCoverIdentity(persona: Persona, cover: CoverIdentity?) {
        val c = cover?.validated()
        writeBios(persona) { it.copy(cover = c) }
    }

    /** The cover identities of every persona that has one, by persona id. */
    fun coverIdentities(): Map<String, CoverIdentity> =
        personas.mapNotNull { p -> bios(p).cover?.let { p.id to it } }.toMap()

    /** A new cover identity for [persona] that avoids the other personas' last names, cities and handles. */
    fun generateCover(persona: Persona, country: String? = null, style: UsernameStyle? = null): CoverIdentity =
        CoverGenerator.generate(persona, now().take(10), coverIdentities().filterKeys { it != persona.id }.values.toList(), country, style)

    private suspend fun writeBios(persona: Persona, change: (Bios) -> Bios) {
        val before = bios(persona)
        val after = change(before)
        if (after == before) return
        if ((listOf(after.persona) + after.profiles.values).any { it.length > VaultNotes.MAX_BIO }) {
            throw UserError("Bios can be up to ${VaultNotes.MAX_BIO} characters.")
        }
        val noteName = VaultNotes.bio(persona.id)
        val existing = vault.snapshot?.items?.firstOrNull { it.type == ItemType.SECURE_NOTE && it.name == noteName }
        // Nothing is left to keep, so put the note in the trash instead of leaving an empty one.
        if (after == Bios()) {
            if (existing != null) vault.trash(existing)
            return
        }
        val text = AppJson.encodeToString(Bios.serializer(), after)
        if (text.length > VaultNotes.MAX_PLAINTEXT) throw UserError("${persona.name}'s bios are too long together. Shorten some of them.")
        writeNote(noteName, text)
    }

    /* ---------------------------------------------------------------- chat app identities */

    /** [persona]'s chat app identities (empty if none are saved yet). */
    fun messaging(persona: Persona): MessagingBook =
        note(vault.snapshot?.items.orEmpty(), VaultNotes.messaging(persona.id))
            ?.let { runCatching { AppJson.decodeFromString(MessagingBook.serializer(), it) }.getOrNull() } ?: MessagingBook()

    fun newMessagingId(app: Messenger, profileId: String? = null) = MessagingId(id = newId(), app = app, handle = "", profileId = profileId)

    /** Adds or edits one of [persona]'s chat app identities. */
    suspend fun saveMessagingId(persona: Persona, m: MessagingId): MessagingId {
        val p = current(persona)
        if (m.profileId != null && p.profiles.none { it.id == m.profileId }) throw UserError("Pick a profile of ${p.name}.")
        // The real info was deleted after it was picked, so there's nothing left to point to.
        val info = m.realInfoId?.takeIf { realInfo().entry(it) != null }
        val saved = m.copy(realInfoId = info, addedAt = m.addedAt.ifBlank { now() })
        val next = messaging(p).save(saved)
        writeMessaging(p, next)
        return next.ids.first { it.id == saved.id }
    }

    /** Retires one identity (deleted in the chat app, or replaced), or brings it back when [retired] is false. */
    suspend fun retireMessagingId(persona: Persona, m: MessagingId, retired: Boolean = true) =
        saveMessagingId(persona, m.copy(retiredAt = if (retired) now() else null))

    suspend fun deleteMessagingId(persona: Persona, m: MessagingId) {
        val p = current(persona)
        writeMessaging(p, messaging(p).delete(m.id))
    }

    private suspend fun writeMessaging(persona: Persona, book: MessagingBook) {
        if (book == messaging(persona)) return
        val noteName = VaultNotes.messaging(persona.id)
        // Nothing is left to keep, so put the note in the trash instead of leaving an empty one.
        if (book.ids.isEmpty()) {
            vault.snapshot?.items?.firstOrNull { it.type == ItemType.SECURE_NOTE && it.name == noteName }?.let { vault.trash(it) }
            return
        }
        val text = AppJson.encodeToString(MessagingBook.serializer(), book)
        if (text.length > VaultNotes.MAX_PLAINTEXT) {
            throw UserError("${persona.name} has too many messaging identities for one vault note. Delete some retired ones.")
        }
        writeNote(noteName, text)
    }

    /* ---------------------------------------------------------------- real info */

    /** Your real info and which accounts have it (empty if none is saved yet). */
    fun realInfo(): RealInfoBook =
        note(vault.snapshot?.items.orEmpty(), VaultNotes.REAL_INFO)
            ?.let { runCatching { AppJson.decodeFromString(RealInfoBook.serializer(), it) }.getOrNull() } ?: RealInfoBook()

    fun newRealInfo(label: String, kind: InfoKind, hint: String) = RealInfo(newId(), label, kind, hint)

    suspend fun saveRealInfo(e: RealInfo) = writeRealInfo(realInfo().save(e))

    suspend fun deleteRealInfo(infoId: String) = writeRealInfo(realInfo().delete(infoId))

    suspend fun linkInfo(account: Account, infoId: String, note: String = "") = writeRealInfo(realInfo().link(account.id, infoId, now(), note))

    suspend fun markInfoRemoved(account: Account, infoId: String) = writeRealInfo(realInfo().markRemoved(account.id, infoId, now()))

    suspend fun unlinkInfo(account: Account, infoId: String) = writeRealInfo(realInfo().unlink(account.id, infoId))

    /** Real info on this vault's own login account ([RealInfoBook.vault]). */
    suspend fun linkVaultInfo(infoId: String, note: String = "") = writeRealInfo(realInfo().linkVault(infoId, now(), note))

    suspend fun markVaultInfoRemoved(infoId: String) = writeRealInfo(realInfo().markVaultRemoved(infoId, now()))

    suspend fun unlinkVaultInfo(infoId: String) = writeRealInfo(realInfo().unlinkVault(infoId))

    /** Where you live, for the people-search checklist. */
    suspend fun setBrokerRegion(region: Region?) = writeRealInfo(realInfo().withRegion(region))

    /** The people-search checklist ([RealInfoBook.setOptOut]). An empty status puts it back to to-do. */
    suspend fun setOptOut(infoId: String, brokerId: String, status: OptOutStatus?) = writeRealInfo(realInfo().setOptOut(infoId, brokerId, status, now()))

    suspend fun addBroker(name: String, url: String, needs: String) =
        writeRealInfo(realInfo().addBroker(Broker(id = "custom-${newId()}", name = name, url = url, needs = needs)))

    suspend fun removeBroker(brokerId: String) = writeRealInfo(realInfo().removeBroker(brokerId))

    /** Removals due now (to ask about again or check again). */
    fun optOutsDue(): List<OptOutDue> = realInfo().optOutsDue(kotlin.time.Instant.parse(now()))

    /** The accounts that have [infoId] right now. */
    fun accountsWith(infoId: String): List<Pair<Persona, Account>> = realInfo().accountsWith(infoId, personas)

    private suspend fun writeRealInfo(book: RealInfoBook) {
        if (book == realInfo()) return
        val text = AppJson.encodeToString(RealInfoBook.serializer(), book)
        if (text.length > VaultNotes.MAX_PLAINTEXT) throw UserError("Too much real info for one vault note. Remove old history or unused entries.")
        writeNote(VaultNotes.REAL_INFO, text)
    }

    private suspend fun writeNote(noteName: String, text: String) {
        if (text.length > VaultNotes.MAX_PLAINTEXT) throw UserError("Too much data for one vault note. Remove some entries.")
        val folderId = vault.ensureFolder(VaultNotes.FOLDER)
        val existing = vault.snapshot?.items?.firstOrNull { it.type == ItemType.SECURE_NOTE && it.name == noteName }
        vault.save(existing?.copy(notes = text) ?: VaultItem(type = ItemType.SECURE_NOTE, folderId = folderId, name = noteName, notes = text))
    }

    /* ---------------------------------------------------------------- items */

    private fun itemsIn(folder: String): List<VaultItem> {
        val snap = vault.snapshot ?: return emptyList()
        val folderId = snap.folderId(folder) ?: return emptyList()
        return snap.items.filter { it.folderId == folderId }.sortedWith(compareBy({ it.type.ordinal }, { it.name.lowercase() }))
    }

    private var strayKey: Pair<VaultSnapshot, List<Persona>>? = null
    private var strayCache: List<VaultItem> = emptyList()

    /** [strayItems] for the current copy of the vault (worked out again only when the vault or personas change). */
    private fun strays(): List<VaultItem> {
        val snap = vault.snapshot ?: return emptyList()
        val key = strayKey
        if (key == null || key.first !== snap || key.second !== personas) {
            strayCache = strayItems(snap, personas)
            strayKey = snap to personas
        }
        return strayCache
    }

    /** An account's items (all kinds), in the order you dragged them: its folder, plus its items moved out of it in another vault app. */
    fun itemsFor(persona: Persona, account: Account): List<VaultItem> {
        val rank = account.itemOrder.withIndex().associate { it.value to it.index }
        val moved = strays().filter { it.field(Fields.PERSONA) == persona.id && it.accountId() == account.id }
        return (itemsIn(persona.accountFolder(account)) + moved).sortedBy { rank[it.id] ?: Int.MAX_VALUE }
    }

    private fun homeFolder(persona: Persona, account: Account?): String = account?.let { persona.accountFolder(it) } ?: persona.folder

    /** The folder an item was moved to in another vault app ("No Folder" if none), or empty if it's where the app put it. */
    fun movedTo(persona: Persona, account: Account?, item: VaultItem): String? {
        val snap = vault.snapshot ?: return null
        val home = snap.folderId(homeFolder(persona, account))
        if (home != null && item.folderId == home) return null
        return item.folderId?.let { snap.folders[it] } ?: "No Folder"
    }

    /** Puts an item that was moved out in another vault app back into its account (or persona) folder. */
    suspend fun moveBack(persona: Persona, account: Account?, item: VaultItem): VaultItem {
        val folderId = vault.ensureFolder(homeFolder(persona, account))
        return vault.save(item.copy(folderId = folderId))
    }

    /* ---------------------------------------------------------------- trash */

    /** The items in the vault's trash (personal vault), newest first. */
    fun trashed(): List<VaultItem> = vault.snapshot?.trash.orEmpty().sortedByDescending { it.deletedDate.orEmpty() }

    /**
     * Moves an item to the trash. With [deactivateAlias], a login's working alias is turned off first
     * (mail to it stops, and restoring the item doesn't turn it back on). Says whether the alias was
     * changed at the relay.
     */
    suspend fun trashItem(item: VaultItem, deactivateAlias: Boolean): Boolean {
        var atRelay = false
        if (deactivateAlias && item.type == ItemType.LOGIN && AliasStatus.allows(AliasStatus.of(item), KillMode.DEACTIVATE)) {
            atRelay = kill(item, KillMode.DEACTIVATE)
        }
        val latest = vault.snapshot?.items?.firstOrNull { it.id == item.id } ?: item
        vault.trash(latest)
        return atRelay
    }

    /** Where an item in the trash used to be: "Persona › Profile › Account", or else its folder name, or else "No Folder". */
    fun locationOf(item: VaultItem): String {
        val p = personas.firstOrNull { it.id == item.field(Fields.PERSONA) }
        val a = p?.accounts?.firstOrNull { it.id == item.accountId() }
        val pr = a?.let { p.profileOf(it) }
        return when {
            p != null && a != null -> listOfNotNull(p.name, pr?.name, a.name).joinToString(" › ")
            p != null -> p.name
            else -> item.folderId?.let { vault.snapshot?.folders?.get(it) } ?: "No Folder"
        }
    }

    /* ---------------------------------------------------------------- drag to reorder (synced) */

    suspend fun reorderPersonas(ids: List<String>) {
        val byId = personas.associateBy { it.id }
        writePersonas(ids.mapNotNull { byId[it] } + personas.filterNot { it.id in ids })
    }

    suspend fun reorderProfiles(persona: Persona, ids: List<String>) {
        val p = personas.firstOrNull { it.id == persona.id } ?: return
        val byId = p.profiles.associateBy { it.id }
        replace(p.copy(profiles = ids.mapNotNull { byId[it] } + p.profiles.filterNot { it.id in ids }))
    }

    suspend fun reorderAccounts(persona: Persona, profile: Profile, ids: List<String>) {
        val p = personas.firstOrNull { it.id == persona.id } ?: return
        replace(
            p.copy(profiles = p.profiles.map { pr ->
                if (pr.id != profile.id) pr
                else pr.accounts.associateBy { it.id }.let { byId -> pr.copy(accounts = ids.mapNotNull { byId[it] } + pr.accounts.filterNot { it.id in ids }) }
            }),
        )
    }

    suspend fun reorderItems(persona: Persona, account: Account, itemIds: List<String>) {
        val p = personas.firstOrNull { it.id == persona.id } ?: return
        replace(p.copy(profiles = p.profiles.map { pr -> pr.copy(accounts = pr.accounts.map { if (it.id == account.id) it.copy(itemOrder = itemIds) else it }) }))
    }

    /** Items right in the persona folder (notes for the whole persona, older logins). */
    fun personaLevelItems(persona: Persona): List<VaultItem> {
        val accountIds = persona.accounts.map { it.id }.toSet()
        // Moved-out items with no account (or one deleted since) belong to the persona itself.
        val moved = strays().filter { it.field(Fields.PERSONA) == persona.id && it.accountId() !in accountIds }
        return itemsIn(persona.folder).filterNot { it.type == ItemType.SECURE_NOTE && it.name.startsWith("SudoPersona/") } + moved
    }

    /** Every item of a persona (the persona's own, plus all accounts of all profiles). */
    fun allItems(persona: Persona): List<VaultItem> = personaLevelItems(persona) + persona.accounts.flatMap { itemsFor(persona, it) }

    fun relayOf(item: VaultItem): RelayConfig? = relays.firstOrNull { it.id == item.field(Fields.RELAY) }

    /** The relay new logins in [profile] use: the profile's own, or else the persona's (empty means aliases are typed in by hand). */
    fun relayFor(persona: Persona, profile: Profile?): RelayConfig? = persona.relayFor(profile)?.let { id -> relays.firstOrNull { it.id == id } }

    /** The relay new logins in [account] use (its own, its profile's or the persona's). */
    fun relayFor(persona: Persona, account: Account): RelayConfig? = current(persona).relayFor(account)?.let { id -> relays.firstOrNull { it.id == id } }

    /** Saves a new or changed card, identity, note or login in an account (or right in the persona when [account] is empty). */
    suspend fun saveItem(persona: Persona, account: Account?, item: VaultItem): VaultItem {
        if (item.name.isBlank()) throw UserError("Give the item a name.")
        val p = current(persona)
        val folderId = vault.ensureFolder(homeFolder(p, account))
        var it = item.copy(folderId = item.folderId ?: folderId, reprompt = item.reprompt || p.repromptFor(account?.let { a -> p.profileOf(a) }))
        if (it.id == null) {
            it = it.withField(Fields.PERSONA, p.id)
            if (account != null) {
                p.profileOf(account)?.let { pr -> it = it.withField(Fields.PROFILE, pr.id) }
                it = it.withField(Fields.ACCOUNT, account.id)
            }
        }
        // A typed-in alias is just the login's email, so changing the email here changes the saved alias too.
        val email = it.loginEmail()
        if (it.isManualAlias() && it.aliasMismatch() && email != null) {
            it = it.withField(Fields.ALIAS_ID, email).withField(Fields.ALIAS_EMAIL, email).withField(Fields.ALIAS_CHANGED, now())
        }
        return vault.save(it)
    }

    /**
     * Signing up to a new site inside a profile: makes an alias with the persona's relay (or uses
     * [manualAlias]), makes a password with the vault library, and saves the login. If saving fails,
     * the new alias is turned off again so nothing is left behind.
     */
    suspend fun signup(
        persona: Persona,
        account: Account,
        site: String?,
        itemName: String?,
        password: String,
        force: Boolean = false,
        manualAlias: String? = null,
        username: String? = null,
        passwordHint: String? = null,
        twoFactor: TwoFactor? = null,
    ): SignupResult {
        val hint = checkedPasswordHint(passwordHint, password)
        val s = normalizeSite(site?.takeIf { it.isNotBlank() } ?: account.website.ifBlank { throw UserError("Enter the website.") })
        if (!force && itemsFor(persona, account).any { it.type == ItemType.LOGIN && hostOf(it.uris.firstOrNull()) == s.host }) {
            throw UserError("${account.name} already has a login for ${s.host}.", code = "DUPLICATE")
        }
        // Each account still gets its own alias; the profile only decides which relay makes it.
        val relay = relayFor(persona, account)
        val provider = relay?.let(providerFor)

        val (aliasId, aliasEmail) = when {
            !manualAlias.isNullOrBlank() -> {
                val m = manualAlias.trim()
                if (!Regex("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$").matches(m)) throw UserError("\"$m\" is not an email address.")
                m to m
            }
            provider == null || !provider.capabilities.create -> throw UserError("Type the email address to use for this login.", code = "MANUAL_ALIAS")
            else -> provider.create(s.host, s.host).let { it.id to it.email }
        }

        val item = VaultItem(
            type = ItemType.LOGIN,
            name = itemName?.trim().takeUnless { it.isNullOrEmpty() } ?: s.host,
            notes = "Created by SudoPersona.",
            // The vault has one username box: the site's username if it has one, or else the email (so autofill works).
            username = username?.trim()?.takeIf { it.isNotEmpty() } ?: aliasEmail,
            // A password is optional: some logins are only kept for the alias, a hint, or a passkey kept somewhere else.
            password = password.ifEmpty { null },
            uris = listOf(s.uri),
        )
            .withField(Fields.PASSWORD_HINT, hint)
            .withField(Fields.TWO_FACTOR, twoFactor?.id)
            .withField(Fields.EMAIL, aliasEmail)
            .withField(Fields.RELAY, relay?.id ?: "manual")
            .withField(Fields.ALIAS_ID, aliasId)
            .withField(Fields.ALIAS_EMAIL, aliasEmail)
            .withField(Fields.ALIAS_STATUS, "active")
            .withField(Fields.ALIAS_CHANGED, now())

        val saved = try {
            saveItem(persona, account, item)
        } catch (e: Exception) {
            if (provider != null && provider.capabilities.toggle && manualAlias.isNullOrBlank()) runCatching { provider.setActive(aliasId, false) }
            throw e
        }
        return SignupResult(saved, aliasEmail)
    }

    /* ---------------------------------------------------------------- new identity at sign-up (keyboard shortcut, autofill) */

    /** The relay that would make an alias for [host] in [profile], when it can make one by itself (the app can talk to it, or it has a maker). */
    fun mintRelay(persona: Persona, profile: Profile, host: String?): RelayConfig? {
        val p = personas.firstOrNull { it.id == persona.id } ?: return null
        val account = host?.let { accountForSite(profile, it) }
        val relay = account?.let { relayFor(p, it) } ?: relayFor(p, profile)
        return relay?.takeIf { runCatching { providerFor(it).capabilities.create }.getOrDefault(false) }
    }

    /**
     * A new identity for a site in one step: the profile's account for [site] (made if there isn't one,
     * named after the site), a new alias from its relay, and [password], saved as a login. A second
     * login on a site that already has one is allowed: that's a second identity there. If saving
     * fails, the alias is turned off again and an account made here is removed.
     */
    suspend fun mintIdentity(persona: Persona, profile: Profile, site: String, password: String, coverUsername: Boolean = true): MintedIdentity {
        val s = normalizeSite(site)
        val p = current(persona)
        val pr = p.profiles.firstOrNull { it.id == profile.id } ?: throw UserError("That profile no longer exists.")
        mintRelay(p, pr, s.host) ?: throw UserError(
            "${p.name} › ${pr.name} has no email relay that can make aliases. Pick one in the persona's or profile's settings, or use New Login there to type an address.",
            code = "NO_RELAY",
        )
        val cover = bios(p).cover
        val username = if (coverUsername) cover?.suggestUsername() else null
        val existing = accountForSite(pr, s.host)
        val account = existing ?: saveAccount(p, pr, newAccount(accountNameForSite(pr, s.host), s.host))
        val result = try {
            signup(current(p), account, s.uri, null, password, force = true, username = username)
        } catch (e: Exception) {
            if (existing == null) runCatching { deleteAccount(current(p), account) }
            throw e
        }
        val now = current(p)
        return MintedIdentity(result.item, result.aliasEmail, password, now, now.profiles.first { it.id == pr.id }, account, username = username, cover = cover, newAccount = existing == null)
    }

    /**
     * Saved logins for a web [host] (the same site, any part before it) or a phone app [appPackage], from
     * the whole vault (not only personas), for autofill. Logins with only a passkey or no password are
     * left out, since there's nothing to fill.
     */
    fun savedLoginsFor(host: String?, appPackage: String?): List<VaultItem> {
        val items = vault.snapshot?.items.orEmpty()
        return items.filter { item ->
            item.type == ItemType.LOGIN && !item.deleted && (item.password != null || item.username != null) &&
                ((host != null && item.matchesSite(host)) || (appPackage != null && item.matchesApp(appPackage)))
        }.sortedBy { it.name.lowercase() }
    }

    /* ---------------------------------------------------------------- off switch */

    /**
     * Turns off, deletes or forgets one login's alias at its relay, and saves the new status on the item.
     * Gives true when the relay itself was changed, or false when the app can't ask the relay to do it and
     * the status is only saved here (then you need to turn the address off at the relay yourself).
     */
    suspend fun kill(item: VaultItem, mode: KillMode): Boolean {
        val aliasId = item.field(Fields.ALIAS_ID) ?: throw UserError("This login has no alias recorded.")
        val status = AliasStatus.of(item)
        if (!AliasStatus.allows(status, mode)) throw UserError("${item.name}: alias is already ${AliasStatus.label(status ?: "").lowercase()}.")
        val provider = relayOf(item)?.let(providerFor)
        val c = provider?.capabilities
        val atRelay = when (mode) {
            KillMode.DEACTIVATE -> c?.toggle == true
            KillMode.DELETE -> c?.delete == true
            KillMode.FORGET -> c?.forget == true || c?.delete == true
        }
        if (atRelay) {
            when (mode) {
                KillMode.DEACTIVATE -> provider!!.setActive(aliasId, false)
                KillMode.DELETE -> provider!!.delete(aliasId)
                // Already deleted at a relay that has no "forget", so the relay can't do anything more.
                KillMode.FORGET -> if (c!!.forget) provider!!.forget(aliasId) else if (status != "deleted") provider!!.delete(aliasId)
            }
        }
        // An item with a passkey isn't saved again, but the alias itself was still dealt with.
        if (item.readOnlyReason == null) {
            vault.save(item.withField(Fields.ALIAS_STATUS, mode.status).withField(Fields.ALIAS_CHANGED, now()))
        }
        return atRelay
    }

    /* ---------------------------------------------------------------- deleting the account at the site */

    /** The deletion list's entry for [item]'s site: found by its websites, then by its account's. */
    fun deletionSiteFor(item: VaultItem): DeletionSite? = DeletionDirectory.bundled.forLogin(item, accountOf(item)?.website)

    /** The account [item] is in, if any. */
    fun accountOf(item: VaultItem): Account? {
        val id = item.accountId() ?: return null
        return personas.firstOrNull { it.id == item.field(Fields.PERSONA) }?.accounts?.firstOrNull { it.id == id }
            ?: personas.firstNotNullOfOrNull { p -> p.accounts.firstOrNull { it.id == id } }
    }

    private fun latest(item: VaultItem): VaultItem = vault.snapshot?.items?.firstOrNull { it.id == item.id } ?: item

    private fun requireDeletionTrackable(item: VaultItem) {
        if (item.type != ItemType.LOGIN) throw UserError("Only logins track deleting the account at the site.")
        item.readOnlyReason?.let { throw UserError("SudoVault can't record this on ${item.name} ($it). Delete the account at the site, then move the login to the trash.") }
    }

    /** Saves that you asked the site to delete [item]'s account. The login stays until [confirmDeletion]. */
    suspend fun requestDeletion(item: VaultItem): VaultItem {
        requireDeletionTrackable(item)
        val current = latest(item)
        if (current.deletionStatus().let { it != null && it != DeletionStatus.PLANNED }) {
            throw UserError("${item.name}: deletion is already ${current.deletionStatus()!!.label.lowercase()}.")
        }
        return vault.save(current.withDeletionRequested(now()))
    }

    /** Removes the deletion note (you took back the request, or marked it by mistake). */
    suspend fun withdrawDeletion(item: VaultItem): VaultItem {
        requireDeletionTrackable(item)
        return vault.save(latest(item).withoutDeletion())
    }

    /**
     * The site has deleted [item]'s account: saves that on the login, then moves the login to the trash
     * (it can be restored for 30 days). With [deactivateAlias], a working alias is turned off first. Only
     * after [requestDeletion]. Says whether the alias was changed at the relay.
     */
    suspend fun confirmDeletion(item: VaultItem, deactivateAlias: Boolean): Boolean {
        requireDeletionTrackable(item)
        val current = latest(item)
        if (current.deletionStatus() != DeletionStatus.REQUESTED) throw UserError("Mark ${item.name}'s deletion as requested first, then confirm it once the site has deleted the account.")
        val saved = vault.save(current.withDeletionConfirmed(now()))
        return trashItem(saved, deactivateAlias)
    }

    /** Undoes [confirmDeletion]: brings [item] back from the trash and sets it back to requested. */
    suspend fun undoConfirmDeletion(item: VaultItem): VaultItem {
        val back = vault.restore(item)
        return vault.save(back.withDeletionRequested(item.deletionRequestedAt() ?: back.deletionRequestedAt() ?: now()))
    }

    /* ---------------------------------------------------------------- tidying saved alias details */

    /**
     * Makes the login's current email its saved alias, as a typed-in alias. For a login whose email was
     * changed after a relay made its alias, [deactivateOld] first turns the old relay alias off (it no
     * longer gets this site's mail). Also used for logins that never had an alias.
     */
    suspend fun trackCurrentEmail(item: VaultItem, deactivateOld: Boolean = false): VaultItem {
        val email = item.loginEmail() ?: throw UserError("${item.name} has no email to track.")
        if (!Regex("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$").matches(email)) throw UserError("\"$email\" is not an email address.")
        if (deactivateOld && !item.isManualAlias() && AliasStatus.allows(AliasStatus.of(item), KillMode.DEACTIVATE)) kill(item, KillMode.DEACTIVATE)
        val latest = vault.snapshot?.items?.firstOrNull { it.id == item.id } ?: item
        return vault.save(latest.trackingManualAlias(email, now()))
    }

    /**
     * Stops tracking the login's alias: its alias details are removed and the audit doesn't warn about it.
     * With [deactivateFirst], a working relay alias is turned off at the relay first; otherwise it's left as it is there.
     */
    suspend fun stopTrackingAlias(item: VaultItem, deactivateFirst: Boolean = false): VaultItem {
        if (deactivateFirst && !item.isManualAlias() && AliasStatus.allows(AliasStatus.of(item), KillMode.DEACTIVATE)) kill(item, KillMode.DEACTIVATE)
        val latest = vault.snapshot?.items?.firstOrNull { it.id == item.id } ?: item
        return vault.save(latest.withoutAliasRecord())
    }

    /** Undoes [stopTrackingAlias]: puts [before]'s alias details back on the item as it is now. */
    suspend fun restoreAliasRecord(before: VaultItem): VaultItem {
        val latest = vault.snapshot?.items?.firstOrNull { it.id == before.id } ?: throw UserError("${before.name} is no longer in the vault.")
        val restored = listOf(Fields.RELAY, Fields.ALIAS_ID, Fields.ALIAS_EMAIL, Fields.ALIAS_STATUS, Fields.ALIAS_CHANGED, Fields.ALIAS_TRACKING)
            .fold(latest) { acc, f -> acc.withField(f, before.field(f)) }
        return vault.save(restored)
    }

    /** Puts the saved alias back as the login's email (and its username, if that was the email). */
    suspend fun restoreAliasEmail(item: VaultItem): VaultItem {
        val alias = item.recordedAliasEmail() ?: throw UserError("${item.name} has no recorded alias address.")
        val usernameWasEmail = item.username.equals(item.loginEmail(), ignoreCase = true)
        return vault.save(item.withField(Fields.EMAIL, alias).copy(username = if (usernameWasEmail || item.username.isNullOrBlank()) alias else item.username))
    }

    suspend fun revive(item: VaultItem): VaultItem {
        val aliasId = item.field(Fields.ALIAS_ID) ?: throw UserError("This login has no alias recorded.")
        val relay = relayOf(item)
        val provider = relay?.let(providerFor)
        when (AliasStatus.of(item)) {
            "forgotten" -> throw UserError("This alias was forgotten; it can't come back. Create a new login instead.")
            "deleted" -> {
                if (provider?.capabilities?.deleteIsPermanent == true) throw UserError("${relay.name} deletes aliases permanently; this one can't come back.")
                if (provider?.capabilities?.delete == true) provider.restore(aliasId)
            }
            else -> if (provider?.capabilities?.toggle == true) provider.setActive(aliasId, true)
        }
        return vault.save(item.withField(Fields.ALIAS_STATUS, AliasStatus.ACTIVE).withField(Fields.ALIAS_CHANGED, now()))
    }

    /** The off switch for a whole persona or one profile. It skips logins the action doesn't fit, and keeps going after failures. */
    suspend fun killMany(items: List<VaultItem>, mode: KillMode): KillReport {
        var atRelay = 0
        var marked = 0
        val failed = mutableListOf<String>()
        for (item in items.filter { it.type == ItemType.LOGIN && AliasStatus.allows(AliasStatus.of(it), mode) }) {
            runCatching { kill(item, mode) }
                .onSuccess { if (it) atRelay++ else marked++ }
                .onFailure { failed += "${item.name}: ${it.message}" }
        }
        return KillReport(atRelay, marked, failed)
    }

    /** What [burn] would do to [persona] (or only its [profile]) with [mode]; nothing changes. */
    fun burnPlan(persona: Persona, mode: KillMode, profile: Profile? = null): BurnPlan =
        burnPlan(persona, profile?.let { profileItems(persona, it) } ?: allItems(persona), messaging(persona), mode, profile)

    /**
     * Burns [persona]: every alias gets [mode] (at the relay, where the app can ask it), and with
     * [markDeletion] every login without a deletion note goes on the deletion to-do list. Vault items
     * stay. It keeps going after failures; the report lists them and what's left to do by hand.
     */
    suspend fun burn(persona: Persona, mode: KillMode, markDeletion: Boolean, profile: Profile? = null): BurnReport {
        val plan = burnPlan(persona, mode, profile)
        val kill = killMany(plan.aliases, mode)
        val at = now()
        var marked = 0
        val failed = mutableListOf<String>()
        if (markDeletion) {
            for (item in plan.toMark) {
                runCatching { vault.save(latest(item).withDeletionPlanned(at)) }
                    .onSuccess { marked++ }
                    .onFailure { failed += "${item.name}: ${it.message}" }
            }
        }
        return BurnReport(if (markDeletion) plan else plan.copy(toMark = emptyList()), kill, marked, failed, at)
    }

    /* ---------------------------------------------------------------- import from the vault */

    /** Folders with items the app doesn't look after yet ([importSources]). */
    fun importSources(): List<ImportSource> = vault.snapshot?.let { importSources(it, personas) }.orEmpty()

    /**
     * Puts each picked folder's items into its target persona › profile, one account for each site
     * ([planAccounts]). Personas, profiles and accounts with the target's names are reused. Items the
     * app may rewrite also get the persona, profile and account fields; passkey and shared team items are
     * only moved (never locked again). It keeps going after failures, then removes folders left empty.
     */
    suspend fun importFolders(plan: List<Pair<ImportSource, ImportTarget>>, onProgress: (done: Int, total: Int) -> Unit = { _, _ -> }): ImportReport {
        val chosen = plan.filter { it.second.include && it.first.items.isNotEmpty() }
        val total = chosen.sumOf { it.first.items.size }
        var done = 0
        var newPersonas = 0
        var newProfiles = 0
        var newAccounts = 0
        var moved = 0
        val failed = mutableListOf<String>()
        for ((source, target) in chosen) {
            try {
                val personaName = cleanName(target.persona, 40)
                val profileName = cleanName(target.profile, 60)
                var persona = personas.firstOrNull { it.name.equals(personaName, ignoreCase = true) }
                    ?: savePersona(newPersona(personaName, "", null).copy(kind = Kind.CATEGORY)).also { newPersonas++ }
                var profile = persona.profiles.firstOrNull { it.name.equals(profileName, ignoreCase = true) }
                    ?: saveProfile(persona, newProfile(profileName, null)).also { newProfiles++ }
                persona = current(persona)
                for (planned in planAccounts(source.items)) {
                    val account = try {
                        profile.accounts.firstOrNull { it.name.equals(planned.name, ignoreCase = true) }
                            ?: saveAccount(persona, profile, importedAccount(planned)).also { newAccounts++ }
                    } catch (e: Exception) {
                        failed += "${source.folderName} › ${planned.name}: ${e.message}"
                        done += planned.items.size
                        onProgress(done, total)
                        continue
                    }
                    persona = current(persona)
                    profile = persona.profiles.first { it.id == profile.id }
                    val folderId = vault.ensureFolder(persona.accountFolder(account))
                    for (item in planned.items) {
                        runCatching {
                            if (item.readOnlyReason != null || item.organizationId != null) {
                                vault.moveToFolder(item, folderId)
                            } else {
                                vault.save(
                                    item.copy(folderId = folderId)
                                        .withField(Fields.PERSONA, persona.id)
                                        .withField(Fields.PROFILE, profile.id)
                                        .withField(Fields.ACCOUNT, account.id),
                                )
                            }
                        }.onSuccess { moved++ }.onFailure { failed += "${item.name}: ${it.message}" }
                        onProgress(++done, total)
                    }
                }
            } catch (e: Exception) {
                failed += "${source.folderName}: ${e.message}"
                done += source.items.size
                onProgress(done, total)
            }
        }
        // Tidy up the folders the import emptied (the deepest first, so their parents can go too).
        chosen.mapNotNull { (s, _) -> s.folderId?.let { s.folderName } }.distinct().sortedByDescending { it.count { c -> c == '/' } }
            .forEach { runCatching { vault.deleteFolderIfEmpty(it) } }
        return ImportReport(newPersonas, newProfiles, newAccounts, moved, failed)
    }

    /** An account for [planned]. A website that isn't a public address is left out instead of refused. */
    private fun importedAccount(planned: PlannedAccount): Account {
        val site = planned.website.takeIf { runCatching { app.sudopersona.core.normalizeSite(it) }.isSuccess }.orEmpty()
        return newAccount(planned.name, site)
    }

    /* ---------------------------------------------------------------- alias status from the relay */

    /** The last relay check ([RelayCheck]). Kept in memory only, and cleared by [forgetRelayCheck]. */
    var relayCheck: RelayCheck? = null
        private set

    fun forgetRelayCheck() {
        relayCheck = null
        senderCache.clear()
    }

    /**
     * Who emailed each alias, from earlier checks: "relayId/aliasId" → (the alias's activity then, the senders).
     * A relay is only asked again about an alias whose activity changed. Kept in memory only, like [relayCheck].
     */
    private val senderCache = mutableMapOf<String, Pair<String, List<app.sudopersona.relay.AliasSender>>>()

    /** The alias ids of [relay] that are still on a login here (on or turned off): the ones worth checking for leaks. */
    private fun trackedAliasIds(relay: RelayConfig): Set<String> =
        auditedLogins().map { it.second }
            .filter { it.field(Fields.RELAY) == relay.id && AliasStatus.of(it) in setOf("active", "disabled") }
            .mapNotNull { it.field(Fields.ALIAS_ID) }.toSet() + canaries.filter { it.relayId == relay.id }.map { it.aliasId }

    /** Who emailed [relay]'s tracked aliases (reusing earlier answers where nothing changed), or nothing if the relay can't tell. */
    private suspend fun sendersOf(relay: RelayConfig, provider: AliasProvider, list: List<app.sudopersona.relay.RemoteAlias>, failed: MutableMap<String, String>): app.sudopersona.relay.SenderLog? {
        val tracked = trackedAliasIds(relay)
        val wanted = list.filter { it.id in tracked }
        val fresh = wanted.filter { a -> a.activity == null || senderCache["${relay.id}/${a.id}"]?.first != a.activity }
        val log = try {
            provider.senders(fresh)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            failed["${relay.name} (who mailed each alias)"] = e.message ?: "couldn't be reached"
            null
        }
        log?.error?.let { failed["${relay.name} (who mailed each alias)"] = it }
        log?.byAlias?.forEach { (id, senders) -> wanted.firstOrNull { it.id == id }?.activity?.let { senderCache["${relay.id}/$id"] = it to senders } }
        val byAlias = wanted.mapNotNull { a -> (log?.byAlias?.get(a.id) ?: senderCache["${relay.id}/${a.id}"]?.second)?.let { a.id to it } }.toMap()
        return if (log == null && byAlias.isEmpty()) null else app.sudopersona.relay.SenderLog(byAlias, complete = log?.complete ?: true)
    }

    /** Relays the app can ask about their aliases, that at least one login uses. */
    fun checkableRelays(): List<RelayConfig> {
        val used = auditedLogins().mapNotNull { it.second.field(Fields.RELAY) }.toSet() + canaries.map { it.relayId }
        return relays.filter { it.id in used && it.token.isNotBlank() && (it.kind == RelayKind.ADDY || it.kind == RelayKind.SIMPLELOGIN) }
    }

    /** Asks each of the [checkableRelays] how its aliases are. A relay that fails is reported, and the others still count. */
    suspend fun checkRelays(): RelayCheck {
        val at = now()
        val remote = mutableMapOf<String, Map<String, app.sudopersona.relay.RemoteAlias>>()
        val failed = mutableMapOf<String, String>()
        val senders = mutableMapOf<String, app.sudopersona.relay.SenderLog>()
        val inboxes = mutableMapOf<String, List<String>>()
        for (r in checkableRelays()) {
            val provider = providerFor(r)
            val list = runCatching { provider.listAliases() }
                .onFailure { failed[r.name] = it.message ?: "couldn't be reached" }
                .getOrNull() ?: continue
            remote[r.id] = list.associateBy { it.id }
            sendersOf(r, provider, list, failed)?.let { senders[r.id] = it }
            runCatching { provider.inboxes() }
                .onSuccess { if (it != null) inboxes[r.id] = it }
                .onFailure { failed["${r.name} (where it forwards)"] = it.message ?: "couldn't be reached" }
        }
        return RelayCheck(at, remote, failed, senders, inboxes).also { relayCheck = it }
    }

    /* ---------------------------------------------------------------- blast radius */

    /** Every login in this vault, in the app's folders or not (an inbox or relay login could be anywhere). */
    private fun vaultLogins(): List<VaultItem> = vault.snapshot?.items.orEmpty().filter { it.type == ItemType.LOGIN }

    private fun personaOf(item: VaultItem): Persona? = personas.firstOrNull { it.id == item.field(Fields.PERSONA) }

    /** Real info tied to [item]'s account (like a backup phone), current links only. */
    private fun recoveryOf(item: VaultItem): List<RealInfo> {
        val account = accountOf(item) ?: return emptyList()
        val book = realInfo()
        return book.linksOf(account.id).filter { it.active }.mapNotNull { book.entry(it.infoId) }
    }

    /** What can reset this vault's accounts ([recoveryChains]). Inboxes come from the last relay check and the relays' Forwards To. */
    fun recoveryChains(): List<RecoveryChain> =
        recoveryChains(auditedLogins(), relays, relayCheck?.inboxes.orEmpty(), vaultLogins(), ::recoveryOf)

    /** Says yes if [item] is in a profile for money (its name says so, like the built-in Financial). */
    private fun isFinancial(item: VaultItem): Boolean {
        val profile = accountOf(item)?.let { a -> personaOf(item)?.profileOf(a) } ?: return false
        return Regex("financ|bank|money|invest|tax", RegexOption.IGNORE_CASE).containsMatchIn(profile.name)
    }

    /** Weak steps in the recovery chains, two-step keys saved next to important passwords, and trap aliases that went off. */
    internal fun blastRadiusFindings(): List<Finding> {
        val chains = recoveryChains()
        val out = chainFindings(chains).toMutableList()
        val vaultHost = vault.account?.server?.webVaultUrl?.let { hostOf(it) }
        for (item in vaultLogins()) {
            if (item.totp.isNullOrBlank()) continue
            val reason = highValueReason(item, relays, vaultHost, isFinancial(item)) ?: continue
            val resets = chains.filter { c -> c.inboxLink?.login?.id == item.id || c.relayLinks.any { it.login?.id == item.id } }
                .flatMap { it.accounts }.distinctBy { it.second.id }.size.takeIf { it > 0 }
            out += keyStoredHereFinding(personaOf(item), item, reason, resets)
        }
        out += canaryAlerts(canaries, relays, relayCheck).map { it.finding() }
        return out
    }

    /** The scrambled forms of the inboxes this vault's relays forward to (as last checked, plus Forwards To). */
    fun forwardInboxPrints(): Set<String> =
        (relayCheck?.inboxes?.values?.flatten().orEmpty() + relays.flatMap { it.forwardsTo }).map { inboxPrint(it) }.toSet()

    /** The scrambled forms of the inboxes whose logins this vault has. */
    fun heldInboxPrints(): Set<String> = heldInboxes(vaultLogins()).map { inboxPrint(it) }.toSet()

    /** Makes a trap alias at [relay]: an alias that's never given to any site, so any mail to it means a leak. */
    suspend fun createCanary(relay: RelayConfig): Canary {
        val provider = providerFor(relay)
        if (!provider.capabilities.create || relay.kind !in setOf(RelayKind.ADDY, RelayKind.SIMPLELOGIN) || relay.token.isBlank()) {
            throw UserError("Canaries need an Addy.io or SimpleLogin relay with an API token: they're the ones SudoVault can ask about mail.")
        }
        // Nothing about it is sent to the relay: no site, no note.
        val minted = provider.create("", "")
        val c = Canary(app.sudopersona.core.newId(), relay.id, minted.id, minted.email, now())
        try {
            writeCanaries(canaries + c)
        } catch (e: Exception) {
            runCatching { provider.delete(minted.id) }
            throw e
        }
        return c
    }

    /** Deletes [c] at its relay (if that works) and from the vault. */
    suspend fun deleteCanary(c: Canary) {
        relays.firstOrNull { it.id == c.relayId }?.let(providerFor)?.takeIf { it.capabilities.delete }?.let { p -> runCatching { p.delete(c.aliasId) } }
        writeCanaries(canaries.filterNot { it.id == c.id })
    }

    private suspend fun writeCanaries(list: List<Canary>) {
        writeNote(VaultNotes.CANARIES, AppJson.encodeToString(ListSerializer(Canary.serializer()), list))
        canaries = list
    }

    /**
     * Removes the site from what [relay] keeps about its aliases (their notes). Gives back how many were
     * cleared, and lists the failures. Some relays also keep where an alias was used, and that can't be cleared from here.
     */
    suspend fun forgetSitesAtRelay(relay: RelayConfig): KillReport {
        val provider = providerFor(relay)
        var done = 0
        val failed = mutableListOf<String>()
        val logins = auditedLogins().map { it.second }.filter { it.field(Fields.RELAY) == relay.id && AliasStatus.of(it) in setOf("active", "disabled") }
        for (item in logins) {
            val id = item.field(Fields.ALIAS_ID) ?: continue
            runCatching { provider.forgetSite(id) }.onSuccess { done++ }.onFailure { failed += "${item.name}: ${it.message}" }
        }
        return KillReport(atRelay = done, markedOnly = 0, failed = failed)
    }

    /** Logins whose alias got mail from unknown senders, going by the last [relayCheck] ([findAliasLeaks]). */
    fun aliasLeaks(): List<AliasLeak> {
        val check = relayCheck ?: return emptyList()
        return findAliasLeaks(auditedLogins(), relays.associate { it.id to it.name }, check, { accountOf(it)?.website })
    }

    /** [item]'s leak from the last [relayCheck], if it has one (quick, because only this login is looked at). */
    fun aliasLeakFor(item: VaultItem): AliasLeak? {
        val check = relayCheck ?: return null
        val persona = personas.firstOrNull { it.id == item.field(Fields.PERSONA) } ?: return null
        return findAliasLeaks(listOf(persona to item), relays.associate { it.id to it.name }, check, { accountOf(it)?.website }).firstOrNull()
    }

    /** Marks [addresses] as fine for [item]'s alias: they're no longer counted as leaks. */
    suspend fun trustSenders(item: VaultItem, addresses: Collection<String>): VaultItem {
        if (item.readOnlyReason != null) throw UserError("SudoVault can't rewrite ${item.name} (${item.readOnlyReason}), so it can't remember trusted senders on it.")
        return vault.save(latest(item).withTrustedSenders(addresses))
    }

    /**
     * Kill & Replace for a leaked alias: makes a new alias (with the same relay when it can make one, or
     * else the account's), puts it on the login, then turns the old one off (this can be undone). The site
     * still has the old address, so the login is marked [Fields.EMAIL_CHANGE_PENDING] until you've changed
     * it there. If saving fails, the new alias is turned off again.
     */
    suspend fun replaceAlias(item: VaultItem): ReplaceResult {
        if (item.type != ItemType.LOGIN) throw UserError("Only logins have an alias to replace.")
        item.readOnlyReason?.let { throw UserError("SudoVault can't rewrite ${item.name} ($it). Change its email in a Bitwarden app.") }
        val current = latest(item)
        val oldId = current.field(Fields.ALIAS_ID) ?: throw UserError("${item.name} has no alias recorded.")
        val oldEmail = current.recordedAliasEmail() ?: current.loginEmail() ?: oldId
        val oldRelay = relayOf(current)
        val account = accountOf(current)
        val persona = personas.firstOrNull { it.id == current.field(Fields.PERSONA) }
        val relay = oldRelay?.takeIf { providerFor(it).capabilities.create }
            ?: (if (persona != null && account != null) relayFor(persona, account) else null)?.takeIf { providerFor(it).capabilities.create }
            ?: throw UserError("No relay here can make a new alias for ${item.name}. Pick an email relay for its account, or type a new email in Edit.")
        val host = current.uris.firstNotNullOfOrNull { hostOf(it) } ?: account?.website?.let { hostOf(it) }
            ?: throw UserError("${item.name} has no website to make the new alias for.")
        val provider = providerFor(relay)
        val minted = provider.create(host, host)
        val usernameWasEmail = current.username.isNullOrBlank() || current.username.equals(current.loginEmail(), ignoreCase = true)
        val replaced = current.copy(username = if (usernameWasEmail) minted.email else current.username)
            .withField(Fields.EMAIL, minted.email)
            .withField(Fields.RELAY, relay.id)
            .withField(Fields.ALIAS_ID, minted.id)
            .withField(Fields.ALIAS_EMAIL, minted.email)
            .withField(Fields.ALIAS_STATUS, AliasStatus.ACTIVE)
            .withField(Fields.ALIAS_CHANGED, now())
            .withField(Fields.ALIAS_TRACKING, null)
            .withField(Fields.EMAIL_CHANGE_PENDING, oldEmail)
        val saved = try {
            vault.save(replaced)
        } catch (e: Exception) {
            if (provider.capabilities.toggle) runCatching { provider.setActive(minted.id, false) }
            throw e
        }
        // The old alias is turned off now (this can be undone). From now on, mail to it is from the leak, not the site.
        val oldProvider = oldRelay?.let(providerFor)
        val killed = when {
            AliasStatus.of(current) != AliasStatus.ACTIVE -> true
            oldProvider?.capabilities?.toggle == true -> runCatching { oldProvider.setActive(oldId, false) }.isSuccess
            else -> false
        }
        return ReplaceResult(saved, oldEmail, minted.email, killed)
    }

    /** Undoes [replaceAlias]: [before]'s email and alias go back on the login, the old alias is turned back on, and the new one is removed. */
    suspend fun undoReplaceAlias(before: VaultItem, r: ReplaceResult): VaultItem {
        val fields = listOf(Fields.EMAIL, Fields.RELAY, Fields.ALIAS_ID, Fields.ALIAS_EMAIL, Fields.ALIAS_STATUS, Fields.ALIAS_CHANGED, Fields.ALIAS_TRACKING, Fields.EMAIL_CHANGE_PENDING)
        val restored = vault.save(fields.fold(latest(before).copy(username = before.username)) { acc, f -> acc.withField(f, before.field(f)) })
        if (AliasStatus.of(before) == AliasStatus.ACTIVE && r.oldKilledAtRelay) {
            relayOf(before)?.let(providerFor)?.takeIf { it.capabilities.toggle }?.let { p -> before.field(Fields.ALIAS_ID)?.let { runCatching { p.setActive(it, true) } } }
        }
        val newRelay = relays.firstOrNull { it.id == r.item.field(Fields.RELAY) }?.let(providerFor)
        r.item.field(Fields.ALIAS_ID)?.let { id ->
            when {
                newRelay?.capabilities?.delete == true -> runCatching { newRelay.delete(id) }
                newRelay?.capabilities?.toggle == true -> runCatching { newRelay.setActive(id, false) }
            }
        }
        return restored
    }

    /** You've changed the email on the site to the new alias, so this clears [Fields.EMAIL_CHANGE_PENDING]. */
    suspend fun confirmEmailChanged(item: VaultItem): VaultItem = vault.save(latest(item).withField(Fields.EMAIL_CHANGE_PENDING, null))

    /** Logins whose saved alias status isn't the same as the last [relayCheck] says ([aliasDrift]). */
    fun aliasDrifts(): List<AliasDrift> {
        val check = relayCheck ?: return emptyList()
        return aliasDrift(auditedLogins(), relays.associate { it.id to it.name }, check)
    }

    /** Saves the relay's status on each login that doesn't match it (nothing is changed at the relay). Gives back how many were updated. */
    suspend fun acceptRelayStatus(drifts: List<AliasDrift>): KillReport {
        var updated = 0
        val failed = mutableListOf<String>()
        for (d in drifts) {
            val latest = vault.snapshot?.items?.firstOrNull { it.id == d.item.id } ?: continue
            if (latest.readOnlyReason != null) {
                failed += "${latest.name}: has a passkey, so SudoVault doesn't rewrite it. Change its alias_status field in a Bitwarden app."
                continue
            }
            runCatching { vault.save(latest.withField(Fields.ALIAS_STATUS, d.relayStatus).withField(Fields.ALIAS_CHANGED, now())) }
                .onSuccess { updated++ }
                .onFailure { failed += "${latest.name}: ${it.message}" }
        }
        return KillReport(atRelay = 0, markedOnly = updated, failed = failed)
    }

    /** Marks [itemId]'s site leaks as reviewed now, so the audit stops warning about ones already made public. */
    suspend fun markBreachReviewed(itemId: String) {
        val latest = vault.snapshot?.items?.firstOrNull { it.id == itemId } ?: throw UserError("That login is no longer in the vault.")
        if (latest.readOnlyReason != null) {
            throw UserError("${latest.name} has a passkey, so SudoVault doesn't rewrite it. Change its password instead, or add the field ${Fields.BREACH_REVIEWED} in a Bitwarden app.")
        }
        vault.save(latest.withField(Fields.BREACH_REVIEWED, now()))
    }

    /* ---------------------------------------------------------------- export */

    /** What [personaSummary] needs for [persona], read from the vault right now. */
    fun exportInput(persona: Persona, riskProfile: String): ExportInput {
        val p = current(persona)
        return ExportInput(
            persona = p,
            accountItems = p.accounts.associate { it.id to itemsFor(p, it) },
            personaItems = personaLevelItems(p),
            relays = relays,
            bios = bios(p),
            messaging = messaging(p),
            realInfo = realInfo(),
            riskProfile = riskProfile,
            date = now().take(10),
        )
    }

    /* ---------------------------------------------------------------- recovery codes */

    /** Marks one recovery code as used (crossed out, but kept) or as not used again. */
    suspend fun setRecoveryCodeUsed(item: VaultItem, code: String, used: Boolean): VaultItem {
        val latest = vault.snapshot?.items?.firstOrNull { it.id == item.id } ?: item
        return vault.save(latest.withRecoveryCodeUsed(code, used))
    }

    /* ---------------------------------------------------------------- audit */

    /**
     * Deleting accounts on their sites: requests still not confirmed after [DeletionStatus.FOLLOW_UP_DAYS],
     * and logins whose alias the off switch deleted while the account itself is still there.
     */
    internal fun deletionFindings(at: kotlin.time.Instant): List<Finding> = auditedLogins().mapNotNull { (p, item) ->
        val status = item.deletionStatus()
        when {
            item.deletionOverdue(at) -> Finding(
                Severity.LOW,
                "${p.name} / ${item.name}: account deletion requested ${item.daysSinceDeletionRequested(at)} days ago and not confirmed. Check the account is gone (try signing in), then Confirm Account Deleted, or chase the site.",
                p.id,
                item.id,
            )
            status == DeletionStatus.PLANNED -> Finding(
                Severity.LOW,
                "${p.name} / ${item.name}: on your account-deletion to-do list. Open it and use Delete Account at Site… to ask the site.",
                p.id,
                item.id,
            )
            status == null && AliasStatus.of(item) in setOf("deleted", "forgotten") -> Finding(
                Severity.INFO,
                "${p.name} / ${item.name}: its alias is ${AliasStatus.label(AliasStatus.of(item)!!).lowercase()}, but the account at the site still exists. Use Delete Account at Site to close it there too.",
                p.id,
                item.id,
            )
            else -> null
        }
    }

    /** Every login of every persona (what the audit and the online checks look at). */
    fun auditedLogins(): List<Pair<Persona, VaultItem>> = personas.flatMap { p -> allItems(p).filter { it.type == ItemType.LOGIN }.map { p to it } }

    /**
     * Warnings for all personas. [exposure] adds the results of the online checks you run by hand.
     * [pseudonym] means this vault is a Pseudonym risk profile, so any real info in it is a warning.
     */
    fun audit(exposure: ExposureResult = ExposureResult(), pseudonym: Boolean = false): List<Finding> {
        val out = mutableListOf<Finding>()
        val byAlias = mutableMapOf<String, MutableList<Pair<Persona, VaultItem>>>()
        val byPassword = mutableMapOf<String, MutableList<Pair<Persona, VaultItem>>>()
        val personaWords = mutableMapOf<String, List<String>>()
        for (p in personas) {
            if (p.relayId == null && p.profiles.any { it.relayId == null }) out += Finding(Severity.INFO, "${p.name} has no email relay; aliases must be typed by hand.", p.id)
            for (item in allItems(p).filter { it.type == ItemType.LOGIN }) {
                if (item.field(Fields.ALIAS_ID) == null && !item.aliasTrackingOff()) out += Finding(Severity.MEDIUM, "${p.name} / ${item.name}: no alias recorded, so the kill switch can't reach it. Open it and use Track This Email.", p.id, item.id)
                if (item.aliasMismatch()) {
                    out += Finding(
                        Severity.MEDIUM,
                        "${p.name} / ${item.name}: its email (${item.loginEmail() ?: "none"}) isn't the alias on record (${item.recordedAliasEmail()}), so the kill switch would act on the old one. Open it to fix.",
                        p.id,
                        item.id,
                    )
                }
                val pw = item.password.orEmpty()
                if (pw.isNotEmpty() && pw.length < 14) out += Finding(Severity.LOW, "${p.name} / ${item.name}: password is only ${pw.length} characters.", p.id, item.id)
                // The strength check looks for common passwords, words, names (the persona's too), keyboard patterns, dates…
                if (pw.isNotEmpty()) {
                    val s = app.sudopersona.core.strength(pw, personaWords.getOrPut(p.id) { p.name.split(' ') + listOfNotNull(bios(p).cover?.lastName, bios(p).cover?.firstName) })
                    if (s.score <= 1) {
                        out += Finding(
                            Severity.MEDIUM,
                            "${p.name} / ${item.name}: password is easy to guess (${s.label.lowercase()})${s.warning.takeIf { it.isNotEmpty() }?.let { ": ${it.removeSuffix(".").replaceFirstChar { c -> c.lowercase() }}" }.orEmpty()}. Change it to a generated one.",
                            p.id,
                            item.id,
                        )
                    }
                }
                exposure.pwned[item.id]?.let { n ->
                    out += Finding(Severity.HIGH, "${p.name} / ${item.name}: password appears in ${formatCount(n)} known data breaches. Change it.", p.id, item.id)
                }
                exposure.breaches?.let { all ->
                    Breaches.forLogin(item, accountOf(item)?.website, all).filterNot { item.breachHandled(it) }
                        .forEach { out += breachFinding(p, item, it) }
                }
                if (item.uris.any { it.trim().startsWith("http://", ignoreCase = true) }) {
                    out += Finding(Severity.LOW, "${p.name} / ${item.name}: website uses http://, so autofill and sign-in aren't encrypted. Change it to https:// if the site supports it.", p.id, item.id)
                }
                val totpDomains = exposure.totpDomains
                if (totpDomains != null && item.twoFactor() == null) {
                    item.uris.mapNotNull { hostOf(it) }.firstOrNull { ExposureChecker.supportsTotp(it, totpDomains) }?.let { host ->
                        out += Finding(Severity.MEDIUM, "${p.name} / ${item.name}: $host offers authenticator-app 2FA, but this login has no two-step login marked. Turn it on (any authenticator app works), then set Two-Step Login on this login.", p.id, item.id)
                    }
                }
                val passkeySites = exposure.passkeySites
                if (passkeySites != null && !pw.isEmpty() && !item.usesPasskey()) {
                    item.uris.mapNotNull { hostOf(it) }.firstNotNullOfOrNull { h -> ExposureChecker.listedSite(h, passkeySites.keys)?.let { passkeySites.getValue(it) } }?.let { site ->
                        out += Finding(
                            Severity.LOW,
                            "${p.name} / ${item.name}: ${site.domain} supports passkeys${if (site.passwordless) " (sign in without a password)" else " (as a second step)"}, but this login still uses only a password. " +
                                "Add a passkey there (Bitwarden can store it). If it's on a phone or security key, tick Passkey Set Up Elsewhere on this login.",
                            p.id,
                            item.id,
                        )
                    }
                }
                item.loginEmail()?.lowercase()?.let { byAlias.getOrPut(it) { mutableListOf() } += p to item }
                if (pw.isNotEmpty()) byPassword.getOrPut(pw) { mutableListOf() } += p to item
            }
        }
        byAlias.filterValues { it.size > 1 }.forEach { (alias, list) ->
            val cross = list.map { it.first.id }.toSet().size > 1
            out += Finding(
                if (cross) Severity.HIGH else Severity.MEDIUM,
                "$alias is used by ${list.size} logins${if (cross) " in different personas (links them together)" else ""}: ${list.joinToString { "${it.first.name}/${it.second.name}" }}.",
            )
        }
        if (pseudonym || separateRelaysRequired()) {
            for ((relay, shared) in sharedPersonaRelays()) {
                out += Finding(
                    if (pseudonym) Severity.HIGH else Severity.MEDIUM,
                    "${shared.joinToString(" and ") { it.name }} use the same relay account (\"$relay\"): its provider can link these personas. " +
                        "Give each persona its own relay account (its own API token or domain).",
                    shared.first().id,
                )
            }
        }
        out += realInfo().findings(personas)
        if (pseudonym) out += realInfo().pseudonymFindings(personas)
        out += realInfo().vaultAccountFindings(pseudonym)
        out += coverFindings(personas.map { p -> CoverCheck(p, bios(p).cover, allItems(p)) }, pseudonym)
        out += messagingFindings(personas, personas.associate { it.id to messaging(it) }, realInfo(), pseudonym)
        out += realInfo().brokerFindings(kotlin.time.Instant.parse(now()))
        out += deletionFindings(kotlin.time.Instant.parse(now()))
        out += blastRadiusFindings()
        for ((p, item) in auditedLogins()) item.emailChangePending()?.let { old ->
            out += Finding(
                Severity.MEDIUM,
                "${p.name} / ${item.name}: its alias was replaced, but the site may still have the old one ($old). Change the email at the site to ${item.loginEmail() ?: "the new alias"}, then tick Done on the login.",
                p.id,
                item.id,
            )
        }
        for (p in personas) for (item in allItems(p).filter { it.isRecoveryCodes() }) {
            val left = item.unusedRecoveryCodes().size
            if (item.recoveryCodes().isNotEmpty() && left <= RecoveryCodes.LOW) {
                out += Finding(
                    if (left == 0) Severity.HIGH else Severity.MEDIUM,
                    "${p.name} / ${item.name}: ${if (left == 0) "no recovery codes left" else "only $left recovery code${if (left == 1) "" else "s"} left"}. Generate new ones at the site and replace them.",
                    p.id,
                    item.id,
                )
            }
        }
        byPassword.filterValues { it.size > 1 }.forEach { (_, list) ->
            out += Finding(Severity.HIGH, "Same password on ${list.joinToString { "${it.first.name}/${it.second.name}" }}.")
        }
        aliasDrifts().forEach { d -> out += Finding(Severity.MEDIUM, d.message(), d.persona.id, d.item.id) }
        relayCheck?.failed?.forEach { (relay, why) ->
            out += Finding(Severity.LOW, "Couldn't check alias status with \"$relay\": $why")
        }
        relays.filter { it.kind == RelayKind.ADDY || it.kind == RelayKind.SIMPLELOGIN }.filter { it.token.isBlank() }.forEach {
            out += Finding(Severity.MEDIUM, "Relay \"${it.name}\" has no API token.")
        }
        personas.filter { it.folder.equals(VaultNotes.FOLDER, ignoreCase = true) }.forEach { p ->
            out += Finding(
                Severity.HIGH,
                "${p.name} shares the vault folder ${VaultNotes.FOLDER} with SudoVault's settings and relay API tokens. Create a new persona, move ${p.name}'s items to it in a Bitwarden app, then delete ${p.name}.",
                p.id,
            )
        }
        vault.snapshot?.let { snap ->
            duplicateFolders(snap, personas).forEach { (name, n) ->
                val owner = personas.firstOrNull { name == it.folder || name.startsWith(it.folder + "/") }
                out += Finding(
                    Severity.MEDIUM,
                    "Bitwarden has $n folders named \"$name\". SudoVault files into one of them; items in the others show as moved. Merge them in a Bitwarden app.",
                    owner?.id,
                )
            }
        }
        strays().groupBy { it.field(Fields.PERSONA) }.forEach { (pid, list) ->
            val p = personas.firstOrNull { it.id == pid } ?: return@forEach
            out += Finding(
                Severity.INFO,
                "${p.name}: ${if (list.size == 1) "1 item was" else "${list.size} items were"} moved out of SudoVault's folders in a Bitwarden app. They still show in their account; use Move Back to refile them.",
                p.id,
            )
        }
        return out.sortedBy { it.severity.ordinal }
    }

    private fun formatCount(n: Int): String = n.toString().reversed().chunked(3).joinToString(",").reversed()
}

/** Layout choices kept on this device: the personas whose Profiles column is folded into a narrow bar. */
object LayoutPrefs {
    private const val FILE = "layout.json"
    private val serializer = ListSerializer(String.serializer())

    private fun collapsed(): Set<String> =
        Platform.readFile(FILE)?.let { runCatching { AppJson.decodeFromString(serializer, it) }.getOrNull() }.orEmpty().toSet()

    fun profilesCollapsed(personaId: String): Boolean = personaId in collapsed()

    fun setProfilesCollapsed(personaId: String, value: Boolean) {
        val next = if (value) collapsed() + personaId else collapsed() - personaId
        runCatching { Platform.writeFile(FILE, AppJson.encodeToString(serializer, next.toList())) }
    }
}

object DeviceSettings {
    private const val FILE = "device-settings.json"
    private val serializer = MapSerializer(String.serializer(), BrowserChoice.serializer())

    fun browserChoices(): Map<String, BrowserChoice> =
        Platform.readFile(FILE)?.let { runCatching { AppJson.decodeFromString(serializer, it) }.getOrNull() }.orEmpty()

    /** The key for this device's main browser (set in Settings). */
    private const val PRIMARY_KEY = "__primary__"

    /** The preset id a persona uses to follow the main browser (while keeping its own browser profile name). */
    const val USE_PRIMARY = "primary"

    /** This device's main browser. Personas use it unless they pick their own. */
    fun primaryBrowser(): BrowserChoice = browserChoices()[PRIMARY_KEY] ?: BrowserChoice()

    fun setPrimaryBrowser(choice: BrowserChoice) = setBrowser(PRIMARY_KEY, choice)

    /** What the persona picked on this device (empty means never set, so it uses the main browser). */
    fun ownBrowserFor(personaId: String): BrowserChoice? = browserChoices()[personaId]

    /** The browser to really open for a persona: its own choice, or the main browser with its browser profile. */
    fun browserFor(personaId: String): BrowserChoice {
        val own = ownBrowserFor(personaId)
        val c = if (own == null || own.preset == USE_PRIMARY) primaryBrowser().copy(profile = own?.profile.orEmpty(), isolated = own?.isolated ?: false) else own
        return c.copy(isolationKey = "persona-$personaId")
    }

    fun setBrowser(personaId: String, choice: BrowserChoice) {
        Platform.writeFile(FILE, AppJson.encodeToString(serializer, browserChoices() + (personaId to choice)))
    }

    /* Profiles can use a different browser from their persona on this device (saved by profile id). */

    /** The profile's own browser on this device, or empty when it uses its persona's. */
    fun ownProfileBrowser(profileId: String): BrowserChoice? = browserChoices()["profile:$profileId"]

    /** Gives [profileId] its own browser, or (when empty) goes back to the persona's. */
    fun setProfileBrowser(profileId: String, choice: BrowserChoice?) {
        val key = "profile:$profileId"
        val next = if (choice == null) browserChoices() - key else browserChoices() + (key to choice)
        Platform.writeFile(FILE, AppJson.encodeToString(serializer, next))
    }

    /** The browser to open for [profile]: its own choice on this device, or else its persona's. */
    fun browserFor(persona: Persona, profile: Profile?): BrowserChoice {
        val own = profile?.let { ownProfileBrowser(it.id) } ?: return browserFor(persona.id)
        return resolved(own, "profile-${profile?.id}")
    }

    /* Accounts can use a different browser from their profile in the same way (saved by account id). */

    /** The account's own browser on this device, or empty when it uses its profile's. */
    fun ownAccountBrowser(accountId: String): BrowserChoice? = browserChoices()["account:$accountId"]

    /** Gives [accountId] its own browser, or (when empty) goes back to its profile's. */
    fun setAccountBrowser(accountId: String, choice: BrowserChoice?) {
        val key = "account:$accountId"
        val next = if (choice == null) browserChoices() - key else browserChoices() + (key to choice)
        Platform.writeFile(FILE, AppJson.encodeToString(serializer, next))
    }

    /** The browser to open for [account]: its own choice on this device, or else its profile's, or else its persona's. */
    fun browserFor(persona: Persona, account: Account): BrowserChoice {
        val own = ownAccountBrowser(account.id) ?: return browserFor(persona, persona.profileOf(account))
        return resolved(own, "account-${account.id}")
    }

    /** [own] with the main browser filled in when it follows it, and which separate browser profile it is. */
    private fun resolved(own: BrowserChoice, key: String): BrowserChoice =
        (if (own.preset == USE_PRIMARY) primaryBrowser().copy(profile = own.profile, isolated = own.isolated) else own).copy(isolationKey = key)
}

/** What makes two relays "the same relay account": the same service and API key, or the same catch-all web address. */
internal fun relayIdentity(r: RelayConfig): String? = when {
    r.token.isNotBlank() -> "${r.kind}|${r.baseUrl.trim().trimEnd('/').lowercase()}|${r.token.trim()}"
    r.domain.isNotBlank() -> "${r.kind}|domain|${r.domain.trim().lowercase()}"
    else -> null
}

/**
 * Relays used by more than one vault account (the same service and API key, or the same catch-all web
 * address): that relay could tie the accounts' personas together. Compared in memory only; nothing is kept.
 * [accounts] is each account's name with its relays. Gives back the relay name with the accounts using it.
 */
internal fun sharedRelays(accounts: List<Pair<String, List<RelayConfig>>>): List<Pair<String, List<String>>> {
    val byIdentity = linkedMapOf<String, MutableList<Pair<String, RelayConfig>>>()
    for ((account, relays) in accounts) for (r in relays) relayIdentity(r)?.let { byIdentity.getOrPut(it) { mutableListOf() } += account to r }
    return byIdentity.values
        .map { uses -> uses.first().second.name to uses.map { it.first }.distinct() }
        .filter { it.second.size > 1 }
}
