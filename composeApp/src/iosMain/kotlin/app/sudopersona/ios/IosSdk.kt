package app.sudopersona.ios

import app.sudopersona.bitwarden.EncryptedAttachment
import app.sudopersona.bitwarden.ItemJson
import app.sudopersona.bitwarden.Generators
import app.sudopersona.bitwarden.KdfConfig
import app.sudopersona.bitwarden.PassphraseOptions
import app.sudopersona.bitwarden.PasswordOptions
import app.sudopersona.bitwarden.TotpCode
import app.sudopersona.bitwarden.UnlockMaterial
import app.sudopersona.bitwarden.UsernameOptions
import app.sudopersona.bitwarden.VaultCore
import app.sudopersona.bitwarden.VaultItem
import app.sudopersona.core.AppJson
import app.sudopersona.core.UserError
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * The iPhone link to the vault library. On iPhone that library can only be used from Swift, so
 * the iPhone app fills in this interface in Swift and hands it to [IosSdkRegistry] before the
 * screens show (see iosApp/iosApp/SdkBridge.swift).
 *
 * Everything is passed as JSON text in the server's format, with the same shapes the Kotlin side
 * uses, so the Swift side copies composeApp/src/sdkJvm/.../SdkVaultCore.kt. Slow calls give their
 * answer later through `done(result, errorMessage)`.
 */
interface IosSdk {
    fun hashPassword(salt: String, password: String, kdfJson: String, done: (String?, String?) -> Unit)
    fun unlock(password: String, materialJson: String, done: (String?, String?) -> Unit)
    fun lock()
    fun verifyPassword(password: String, done: (String?, String?) -> Unit)
    fun decryptFolderName(folderJson: String, done: (String?, String?) -> Unit)
    fun encryptFolderName(name: String, done: (String?, String?) -> Unit)

    /** Gives back the unlocked item as JSON (see [ItemJson]), or "null" for kinds it can't handle. */
    fun decryptItem(cipherJson: String, done: (String?, String?) -> Unit)

    /** Takes an item as JSON (see [ItemJson]), plus the original locked item when editing, and gives back the locked item to send. */
    fun encryptItem(itemJson: String, originalCipherJson: String?, done: (String?, String?) -> Unit)
    fun encryptAttachment(cipherJson: String, fileName: String, base64: String, done: (String?, String?) -> Unit)
    fun decryptAttachment(cipherJson: String, attachmentId: String, base64: String, done: (String?, String?) -> Unit)
    fun password(optionsJson: String): String
    fun passphrase(optionsJson: String): String
    fun username(optionsJson: String, done: (String?, String?) -> Unit)
    fun totp(key: String): String?
}

object IosSdkRegistry {
    var sdk: IosSdk? = null
}

private suspend fun call(block: ((String?, String?) -> Unit) -> Unit): String = suspendCancellableCoroutine { c ->
    block { value, error ->
        if (error != null) c.resumeWithException(UserError(error)) else c.resume(value ?: "")
    }
}

/** The vault engine for iPhone, using the Swift link above. */
class IosVaultCore(private val sdk: IosSdk) : VaultCore {
    private var unlocked = false
    override val isUnlocked get() = unlocked

    override suspend fun hashPassword(email: String, password: String, kdf: KdfConfig): String =
        call { sdk.hashPassword(email, password, AppJson.encodeToString(KdfConfig.serializer(), kdf), it) }

    override suspend fun unlock(password: String, material: UnlockMaterial) {
        call { sdk.unlock(password, AppJson.encodeToString(UnlockMaterial.serializer(), material), it) }
        unlocked = true
    }

    override fun lock() {
        sdk.lock()
        unlocked = false
    }

    override suspend fun verifyPassword(password: String): Boolean = call { sdk.verifyPassword(password, it) } == "true"

    override suspend fun decryptFolderName(folderJson: JsonObject): String = call { sdk.decryptFolderName(folderJson.toString(), it) }

    override suspend fun encryptFolderName(name: String): String = call { sdk.encryptFolderName(name, it) }

    override suspend fun decryptItem(cipherJson: JsonObject): VaultItem? {
        val text = call { sdk.decryptItem(cipherJson.toString(), it) }
        return if (text == "null" || text.isBlank()) null else ItemJson.decode(text).copy(raw = cipherJson)
    }

    override suspend fun encryptItem(item: VaultItem): JsonObject =
        AppJson.parseToJsonElement(call { sdk.encryptItem(ItemJson.encode(item), item.raw?.toString(), it) }).jsonObject

    @OptIn(kotlin.io.encoding.ExperimentalEncodingApi::class)
    override suspend fun encryptAttachment(cipherJson: JsonObject, fileName: String, bytes: ByteArray): EncryptedAttachment {
        val out = AppJson.parseToJsonElement(call { sdk.encryptAttachment(cipherJson.toString(), fileName, kotlin.io.encoding.Base64.encode(bytes), it) }).jsonObject
        fun s(k: String) = (out[k] as? kotlinx.serialization.json.JsonPrimitive)?.content ?: throw UserError("Bridge returned no $k")
        return EncryptedAttachment(s("fileName"), s("key"), kotlin.io.encoding.Base64.decode(s("contents")))
    }

    @OptIn(kotlin.io.encoding.ExperimentalEncodingApi::class)
    override suspend fun decryptAttachment(cipherJson: JsonObject, attachmentId: String, encrypted: ByteArray): ByteArray =
        kotlin.io.encoding.Base64.decode(call { sdk.decryptAttachment(cipherJson.toString(), attachmentId, kotlin.io.encoding.Base64.encode(encrypted), it) })

    override val generators: Generators = object : Generators {
        override fun password(options: PasswordOptions) = sdk.password(ItemJson.passwordOptions(options))
        override fun passphrase(options: PassphraseOptions) = sdk.passphrase(ItemJson.passphraseOptions(options))
        override suspend fun username(options: UsernameOptions) = call { sdk.username(ItemJson.usernameOptions(options), it) }
    }

    override fun totp(key: String): TotpCode? = sdk.totp(key)?.split('|')?.let { (code, period) -> TotpCode(code, period.toInt()) }
}
