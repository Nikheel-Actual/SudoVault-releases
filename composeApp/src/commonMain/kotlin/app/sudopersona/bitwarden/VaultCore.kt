package app.sudopersona.bitwarden

import kotlinx.serialization.json.JsonObject

/** The kinds of vault items a profile can hold. Other kinds (SSH key, bank account, …) are left alone. */
enum class ItemType(val code: Int, val label: String) {
    LOGIN(1, "Login"),
    SECURE_NOTE(2, "Note"),
    CARD(3, "Card"),
    IDENTITY(4, "Identity"),
}

/** The kinds of extra fields an item can have. */
enum class FieldType(val code: Int) { TEXT(0), HIDDEN(1), BOOLEAN(2) }

data class ItemField(val name: String, val value: String?, val type: FieldType = FieldType.TEXT)

data class CardData(
    val cardholderName: String? = null,
    val brand: String? = null,
    val number: String? = null,
    val expMonth: String? = null,
    val expYear: String? = null,
    val code: String? = null,
)

data class IdentityData(
    val title: String? = null,
    val firstName: String? = null,
    val middleName: String? = null,
    val lastName: String? = null,
    val address1: String? = null,
    val address2: String? = null,
    val address3: String? = null,
    val city: String? = null,
    val state: String? = null,
    val postalCode: String? = null,
    val country: String? = null,
    val company: String? = null,
    val email: String? = null,
    val phone: String? = null,
    val ssn: String? = null,
    val username: String? = null,
    val passportNumber: String? = null,
    val licenseNumber: String? = null,
)

/** A password a login used before. [lastUsedDate] is written like 2026-12-18T10:00:00Z. */
data class PasswordHistoryEntry(val password: String, val lastUsedDate: String)

/** A locked file attached to an item (it's downloaded and unlocked only when needed). */
data class AttachmentInfo(val id: String, val fileName: String, val sizeName: String?, val size: Long?)

/* ------------------------------------------------------------------ generators */

data class PasswordOptions(
    val length: Int = 24,
    val lowercase: Boolean = true,
    val uppercase: Boolean = true,
    val numbers: Boolean = true,
    val special: Boolean = true,
    val avoidAmbiguous: Boolean = false,
    val minLowercase: Int = 1,
    val minUppercase: Int = 1,
    val minNumbers: Int = 1,
    val minSpecial: Int = 1,
)

data class PassphraseOptions(val words: Int = 5, val separator: String = "-", val capitalize: Boolean = true, val includeNumber: Boolean = true)

/** Ways to make usernames and aliases (done by the vault library). */
sealed interface UsernameOptions {
    data class RandomWord(val capitalize: Boolean = false, val includeNumber: Boolean = true) : UsernameOptions

    /** you+<random or site>@example.com */
    data class Subaddress(val email: String, val useWebsite: Boolean, val website: String?) : UsernameOptions

    /** <random or site>@yourdomain.com */
    data class CatchAll(val domain: String, val useWebsite: Boolean, val website: String?) : UsernameOptions

    /** An alias that forwards to you, made through an email forwarding service by the vault library. */
    data class Forwarded(val service: ForwarderService, val website: String?) : UsernameOptions
}

sealed interface ForwarderService {
    data class AddyIo(val token: String, val domain: String, val baseUrl: String) : ForwarderService
    data class SimpleLogin(val apiKey: String, val baseUrl: String) : ForwarderService
    data class DuckDuckGo(val token: String) : ForwarderService
    data class FirefoxRelay(val token: String) : ForwarderService
    data class Fastmail(val token: String) : ForwarderService
    data class ForwardEmail(val token: String, val domain: String) : ForwarderService
}

/** Password and username makers from the vault library (no unlock needed). */
interface Generators {
    fun password(options: PasswordOptions): String

    fun passphrase(options: PassphraseOptions): String

    suspend fun username(options: UsernameOptions): String
}

/**
 * An unlocked vault item, as the app sees it.
 *
 * [handle] is the vault library's own unlocked copy (like a `CipherView`). When an item is
 * edited, the bridge starts from that copy, so everything the app doesn't use itself
 * (password history, attachments, the item's own key, passkeys, …) is kept exactly.
 */
data class VaultItem(
    val id: String? = null,
    val type: ItemType = ItemType.LOGIN,
    val folderId: String? = null,
    val name: String,
    val notes: String? = null,
    val username: String? = null,
    val password: String? = null,
    val uris: List<String> = emptyList(),
    val totp: String? = null,
    val card: CardData? = null,
    val identity: IdentityData? = null,
    val attachments: List<AttachmentInfo> = emptyList(),
    val fields: List<ItemField> = emptyList(),
    val reprompt: Boolean = false,
    val favorite: Boolean = false,
    val revisionDate: String? = null,
    val deleted: Boolean = false,
    /** When the item was moved to the trash (like 2026-12-18T10:00:00Z). Empty if it isn't in the trash. */
    val deletedDate: String? = null,
    /** A login's old passwords, newest first (the vault keeps one each time the password changes). */
    val passwordHistory: List<PasswordHistoryEntry> = emptyList(),
    val organizationId: String? = null,
    /**
     * Set when the item holds data the app doesn't handle (passkeys). The app never locks these
     * items up again itself, so nothing can be lost. They can still be edited in the vault's own apps.
     */
    val readOnlyReason: String? = null,
    val handle: Any? = null,
    /** The locked item exactly as the server last sent it (needed for attachments). */
    val raw: JsonObject? = null,
) {
    fun field(name: String): String? = fields.firstOrNull { it.name == name }?.value

    fun withField(name: String, value: String?, type: FieldType = FieldType.TEXT): VaultItem {
        val rest = fields.filterNot { it.name == name }
        return copy(fields = if (value == null) rest else rest + ItemField(name, value, type))
    }
}

/**
 * Everything the vault library needs to unlock with the master password. Every value is still
 * locked, exactly as the server sent it, so it's safe to keep on disk.
 *
 * Older accounts only have [privateKey]. Newer accounts (newer key format) also have a signing
 * key pair and a signed security state.
 */
@kotlinx.serialization.Serializable
data class UnlockMaterial(
    val userId: String? = null,
    val email: String,
    /** The extra value mixed into the master password. It's usually the email, but the server may send a different one. */
    val salt: String,
    val kdf: KdfConfig,
    val masterKeyWrappedUserKey: String,
    val privateKey: String,
    val signedPublicKey: String? = null,
    val signingKey: String? = null,
    val securityState: String? = null,
) {
    val isV2: Boolean get() = signingKey != null && signedPublicKey != null && securityState != null
}

/**
 * Where the app talks to the vault library (written in Rust, GPL licence) through its connector code.
 * All key making and vault locking happen inside the library; the app's own code never touches
 * keys. Versions: phone + desktop (Kotlin connector), iPhone (Swift connector, passed in from the
 * iPhone app), and a pretend one in memory for tests.
 *
 * Item JSON going in and out is in the vault server's own format (items from a sync, and request bodies).
 */
interface VaultCore {
    /** A scrambled form of the master password that the server checks at sign-in (the password itself never leaves the device). */
    suspend fun hashPassword(email: String, password: String, kdf: KdfConfig): String

    /** Makes keys from the master password and unlocks the account key. Stops with an error on a wrong password. */
    suspend fun unlock(password: String, material: UnlockMaterial)

    /** Forgets all keys (starts a fresh vault library connection). */
    fun lock()

    /** Asks again: does [password] match the master password used to unlock? (checked on the device, in memory only) */
    suspend fun verifyPassword(password: String): Boolean

    val isUnlocked: Boolean

    suspend fun decryptFolderName(folderJson: JsonObject): String

    /** A locked folder name, for making or renaming a folder. */
    suspend fun encryptFolderName(name: String): String

    /** Unlocks an item from a sync. Gives nothing for kinds the app doesn't handle. */
    suspend fun decryptItem(cipherJson: JsonObject): VaultItem?

    /** Locks an item into a request body (makes a new one when id is empty, or else updates it). */
    suspend fun encryptItem(item: VaultItem): JsonObject

    /**
     * Locks a file for [cipherJson] (the item as the server last sent it). Gives back the fields
     * for the server ("fileName", "key") and the locked bytes to upload.
     */
    suspend fun encryptAttachment(cipherJson: JsonObject, fileName: String, bytes: ByteArray): EncryptedAttachment

    suspend fun decryptAttachment(cipherJson: JsonObject, attachmentId: String, encrypted: ByteArray): ByteArray

    val generators: Generators

    /** The current one-time sign-in code for an authenticator key or link, or nothing if it's not valid. */
    fun totp(key: String): TotpCode?
}

data class TotpCode(val code: String, val periodSeconds: Int)

class EncryptedAttachment(val encryptedFileName: String, val encryptedKey: String, val contents: ByteArray)
