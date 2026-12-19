package app.sudopersona.bitwarden

import app.sudopersona.core.AppJson
import app.sudopersona.core.UserError
import app.sudopersona.core.newId
import app.sudopersona.core.str
import app.sudopersona.platform.Platform
import app.sudopersona.platform.SecretBox
import app.sudopersona.platform.isSealed
import app.sudopersona.platform.SealedFiles
import app.sudopersona.platform.TlsPins
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource

/**
 * The signed-in account, saved on this device. Everything here is either public (server, email)
 * or already locked by the vault (the wrapped account keys). The refresh token (which gets new
 * sign-in passes) is kept in a file only this app uses.
 *
 * API-key sign-ins get no refresh token from the server, so the key is kept instead and new
 * sign-in passes come from it. Like the refresh token, it can reach the server but can't unlock
 * anything without the master password.
 */
@Serializable
data class StoredAccount(
    val server: ServerConfig,
    val material: UnlockMaterial,
    val refreshToken: String = "",
    val apiKey: StoredApiKey? = null,
)

@Serializable
data class StoredApiKey(val clientId: String, val clientSecret: String)

@Serializable
private data class DeviceIdentity(val id: String)

data class VaultSnapshot(
    /** each folder id -> its unlocked name */
    val folders: Map<String, String>,
    val items: List<VaultItem>,
    /** Items the vault library couldn't unlock (like unknown key formats). They're counted, never shown. */
    val undecryptable: Int,
    /** Folders any item uses: normal, in the trash (restoring puts it back), not unlockable, or shared from a team. */
    val foldersInUse: Set<String> = emptySet(),
    /** Items in the trash (never part of [items]). */
    val trash: List<VaultItem> = emptyList(),
) {
    fun folderId(name: String): String? = folders.entries.firstOrNull { it.value == name }?.key

    /** Every folder with exactly this name (the vault allows more than one with the same name). */
    fun folderIds(name: String): List<String> = folders.entries.filter { it.value == name }.map { it.key }
}

sealed interface SignInOutcome {
    data object Done : SignInOutcome
    data class NeedTwoFactor(val providers: List<Int>, val emailHint: String?) : SignInOutcome
    data object NeedNewDeviceCode : SignInOutcome
    data class Failed(val message: String) : SignInOutcome
}

/**
 * Sign-in, unlock, sync and save. Talking to the server goes through [BitwardenApi]; all locking and
 * unlocking goes through [VaultCore] (the vault library). No unlocked secrets are saved on disk.
 */
class VaultService(
    private val core: VaultCore,
    /** Names this account's files (one per risk profile), like "alias" -> account-alias.json. */
    storageKey: String,
    private val apiFactory: (BitwardenApi.DeviceInfo) -> BitwardenApi,
) {
    private val accountFile = "account-$storageKey.json"
    private val deviceFile = "device-id-$storageKey.json"

    // Each account gets its own device id, so the server can't link accounts by device.
    private val device = BitwardenApi.DeviceInfo(Platform.deviceKind, deviceId())
    private val api = apiFactory(device)

    var account: StoredAccount? = loadAccount()
        private set

    init {
        account?.server?.let(::pinIfSelfHosted)
    }

    /** For servers you run yourself, their certificate is remembered the first time and checked after that ([TlsPins]). */
    private fun pinIfSelfHosted(server: ServerConfig) {
        if (server.kind == ServerConfig.Kind.SELF_HOSTED) TlsPins.watch(TlsPins.hostOf(server.baseUrl))
    }

    private var accessToken: String? = null
    private var tokenExpires: TimeMark? = null

    var snapshot: VaultSnapshot? = null
        private set

    val isSignedIn get() = account != null
    val isUnlocked get() = core.isUnlocked && snapshot != null

    /* ---------------------------------------------------------------- sign in */

    suspend fun signIn(
        server: ServerConfig,
        email: String,
        password: String,
        twoFactor: TwoFactorAnswer? = null,
        newDeviceOtp: String? = null,
    ): SignInOutcome {
        val e = email.trim()
        if (!Regex("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$").matches(e)) return SignInOutcome.Failed("Enter the email address of your account.")
        if (password.isEmpty()) return SignInOutcome.Failed("Enter your master password.")
        pinIfSelfHosted(server)
        val pre = api.preloginWithSalt(server, e)
        val kdf = pre.kdf
        val hash = core.hashPassword(pre.salt, password, kdf)
        return when (val r = api.tokenWithPassword(server, e, hash, twoFactor, newDeviceOtp)) {
            is TokenResult.Success -> {
                val material = BitwardenApi.unlockMaterial(r.body, e, kdf)
                    ?: return SignInOutcome.Failed("This account has no master password (SSO-only accounts aren't supported).")
                finishSignIn(server, material, r, password)
                SignInOutcome.Done
            }
            is TokenResult.TwoFactorRequired -> SignInOutcome.NeedTwoFactor(r.providers, r.emailHint)
            TokenResult.NewDeviceVerificationRequired -> SignInOutcome.NeedNewDeviceCode
            TokenResult.CaptchaRequired -> SignInOutcome.Failed("The server wants a captcha for this sign-in, which apps can't show. Sign in with an API key instead.")
            is TokenResult.Failed -> SignInOutcome.Failed(if (r.badCredentials) "Email or master password is incorrect." else r.message)
        }
    }

    /** Sign-in with an API key (found in the vault website's security settings). The master password is still needed to unlock. */
    suspend fun signInWithApiKey(server: ServerConfig, clientId: String, clientSecret: String, password: String): SignInOutcome {
        if (!Regex("^user\\.[0-9a-fA-F-]{36}$").matches(clientId.trim())) return SignInOutcome.Failed("The client_id looks like user.xxxxxxxx-xxxx-xxxx-xxxx-xxxxxxxxxxxx")
        if (password.isEmpty()) return SignInOutcome.Failed("Enter your master password to unlock.")
        pinIfSelfHosted(server)
        return when (val r = api.tokenWithApiKey(server, clientId, clientSecret)) {
            is TokenResult.Success -> {
                val profile = BitwardenApi.profile(api.sync(server, r.accessToken))
                val email = profile?.str("email") ?: return SignInOutcome.Failed("The server didn't return the account email.")
                val kdf = api.prelogin(server, email)
                val material = BitwardenApi.unlockMaterial(r.body, email, kdf)
                    ?: return SignInOutcome.Failed("This account has no master password (SSO-only accounts aren't supported).")
                finishSignIn(server, material, r, password, StoredApiKey(clientId.trim(), clientSecret.trim()))
                SignInOutcome.Done
            }
            is TokenResult.Failed -> SignInOutcome.Failed(r.message)
            else -> SignInOutcome.Failed("Unexpected response to API key sign-in.")
        }
    }

    suspend fun sendEmailCode(server: ServerConfig, email: String, password: String) {
        val pre = api.preloginWithSalt(server, email)
        api.sendEmailLoginCode(server, email, core.hashPassword(pre.salt, password, pre.kdf))
    }

    private suspend fun finishSignIn(
        server: ServerConfig,
        materialIn: UnlockMaterial,
        token: TokenResult.Success,
        password: String,
        apiKey: StoredApiKey? = null,
    ) {
        // The vault library notes which user new items are locked for: the user id inside the sign-in pass.
        val material = materialIn.copy(userId = materialIn.userId ?: jwtSubject(token.accessToken))
        core.unlock(password, material) // checks the master password before anything is saved
        val refresh = token.refreshToken.orEmpty()
        if (refresh.isEmpty() && apiKey == null) throw UserError("The server sent no refresh token.")
        val acct = StoredAccount(server, material, refresh, apiKey)
        account = acct
        saveAccount(acct)
        setToken(token)
        sync()
    }

    /* ---------------------------------------------------------------- unlock / lock */

    suspend fun unlock(password: String) {
        val acct = account ?: throw UserError("Sign in first.")
        try {
            core.unlock(password, acct.material)
        } catch (e: Exception) {
            core.lock()
            throw UserError("That master password didn't unlock the vault.", cause = e)
        }
        refreshToken()
        sync()
    }

    fun lock() {
        core.lock()
        accessToken = null
        tokenExpires = null
        snapshot = null
    }

    fun signOut() {
        lock()
        account = null
        Platform.deleteFile(accountFile)
    }

    /* ---------------------------------------------------------------- vault */

    suspend fun sync(): VaultSnapshot {
        val acct = account ?: throw UserError("Sign in first.")
        val sync = authed { api.sync(acct.server, it) }
        val folders = BitwardenApi.folders(sync).mapNotNull { f ->
            val id = f.str("id") ?: return@mapNotNull null
            id to runCatching { core.decryptFolderName(f) }.getOrElse { return@mapNotNull null }
        }.toMap()
        var failed = 0
        val personal = BitwardenApi.ciphers(sync).filter { it.str("organizationId") == null } // personal vault only (shared team vaults aren't supported yet)
        val (trash, items) = personal
            .mapNotNull { c ->
                runCatching { core.decryptItem(c)?.copy(raw = c) }.getOrElse {
                    failed++
                    null
                }
            }
            .partition { it.deleted }
        // Taken from the raw sync (folder ids aren't locked), so items in the trash, not unlockable or shared from a team count too.
        val inUse = BitwardenApi.ciphers(sync).mapNotNull { it.str("folderId") }.toSet()
        return VaultSnapshot(folders, items, failed, inUse, trash).also { snapshot = it }
    }

    /* ---------------------------------------------------------------- trash */

    /** Moves [item] to the trash. Works for read-only items too, because nothing is locked again. */
    @OptIn(kotlin.time.ExperimentalTime::class)
    suspend fun trash(item: VaultItem) {
        val acct = account ?: throw UserError("Sign in first.")
        val id = item.id ?: throw UserError("Unknown item.")
        authed { api.softDeleteCipher(acct.server, it, id) }
        val trashed = item.copy(deleted = true, deletedDate = item.deletedDate ?: kotlin.time.Clock.System.now().toString())
        snapshot = snapshot?.let { s -> s.copy(items = s.items.filterNot { it.id == id }, trash = s.trash.filterNot { it.id == id } + trashed) }
    }

    /** Takes [item] out of the trash and back into its folder. */
    suspend fun restore(item: VaultItem): VaultItem {
        val acct = account ?: throw UserError("Sign in first.")
        val id = item.id ?: throw UserError("Unknown item.")
        return remember(authed { api.restoreCipher(acct.server, it, id) })
    }

    /** Deletes an item in the trash for good. Items that aren't in the trash are refused. */
    suspend fun purge(item: VaultItem) {
        val acct = account ?: throw UserError("Sign in first.")
        val id = item.id ?: throw UserError("Unknown item.")
        if (snapshot?.trash?.none { it.id == id } == true) throw UserError("Move \"${item.name}\" to the trash first.")
        authed { api.deleteCipher(acct.server, it, id) }
        snapshot = snapshot?.let { s -> s.copy(trash = s.trash.filterNot { it.id == id }) }
    }

    /** Renames folder [id] to [newName] (items stay in it). */
    suspend fun renameFolder(id: String, newName: String) {
        val acct = account ?: throw UserError("Sign in first.")
        authed { api.updateFolder(acct.server, it, id, core.encryptFolderName(newName)) }
        snapshot = snapshot?.let { it.copy(folders = it.folders + (id to newName)) }
    }

    /**
     * Deletes the folder called [name] if it's really empty. It syncs first (another device may have
     * put something there), then deletes only when just one folder has that name, nothing is in it
     * (counting the trash and items that can't be unlocked) and no other folder sits inside it. Says whether it was deleted.
     */
    suspend fun deleteFolderIfEmpty(name: String): Boolean {
        val acct = account ?: throw UserError("Sign in first.")
        val snap = sync()
        val id = snap.folderIds(name).singleOrNull() ?: return false
        if (id in snap.foldersInUse || snap.items.any { it.folderId == id }) return false
        if (snap.folders.values.any { it.startsWith("$name/") }) return false
        authed { api.deleteFolder(acct.server, it, id) }
        snapshot = snap.copy(folders = snap.folders - id)
        return true
    }

    /** The folder id for [name]. Makes the folder if it isn't there yet. */
    suspend fun ensureFolder(name: String): String {
        val acct = account ?: throw UserError("Sign in first.")
        snapshot?.folderId(name)?.let { return it }
        val created = authed { api.createFolder(acct.server, it, core.encryptFolderName(name)) }
        val id = created.str("id") ?: throw UserError("The server didn't return the new folder.")
        snapshot = snapshot?.let { it.copy(folders = it.folders + (id to name)) }
        return id
    }

    /** Makes or updates an item, and gives it back as saved (unlocked from the server's answer). */
    suspend fun save(item: VaultItem): VaultItem {
        val acct = account ?: throw UserError("Sign in first.")
        item.readOnlyReason?.let { throw UserError("SudoVault won't modify \"${item.name}\": $it Edit it in a Bitwarden app.", code = "READ_ONLY") }
        val body = core.encryptItem(item)
        val response = authed { token ->
            if (item.id == null) api.createCipher(acct.server, token, body) else api.updateCipher(acct.server, token, item.id, body)
        }
        // Read back what the server saved and unlock it, to prove every app can read the item.
        return remember(response)
    }

    /**
     * Moves [item] to folder [folderId] without locking it again (works for passkey and shared team
     * items too, which [save] refuses or shouldn't touch).
     */
    suspend fun moveToFolder(item: VaultItem, folderId: String?): VaultItem {
        val acct = account ?: throw UserError("Sign in first.")
        val id = item.id ?: throw UserError("Unknown item.")
        authed { api.moveCipher(acct.server, it, id, folderId, item.favorite) }
        val moved = item.copy(folderId = folderId)
        snapshot = snapshot?.let { s -> s.copy(items = s.items.map { if (it.id == id) moved else it }) }
        return moved
    }

    /** Unlocks an item the server sent back and adds it to the current copy of the vault. */
    private suspend fun remember(cipherJson: JsonObject): VaultItem {
        val saved = core.decryptItem(cipherJson)?.copy(raw = cipherJson) ?: throw UserError("The server stored the item in an unexpected form.")
        snapshot = snapshot?.let { s -> s.copy(items = s.items.filterNot { it.id == saved.id } + saved, trash = s.trash.filterNot { it.id == saved.id }) }
        return saved
    }

    /* ---------------------------------------------------------------- attachments */

    /** Locks [bytes] with the vault library and attaches them to [item]. Some servers need a paid plan for attachments. */
    suspend fun addAttachment(item: VaultItem, fileName: String, bytes: ByteArray): VaultItem {
        val acct = account ?: throw UserError("Sign in first.")
        val id = item.id ?: throw UserError("Save the item before adding files.")
        if (bytes.size > MAX_ATTACHMENT_BYTES) throw UserError("Files up to ${MAX_ATTACHMENT_BYTES / (1024 * 1024)} MB can be attached.")
        val raw = item.raw ?: authed { api.getCipher(acct.server, it, id) }
        val enc = core.encryptAttachment(raw, fileName, bytes)
        val updated = authed { api.uploadAttachment(acct.server, it, id, enc) }
        return remember(updated)
    }

    /** Downloads and unlocks an attachment. */
    suspend fun readAttachment(item: VaultItem, attachmentId: String): ByteArray {
        val acct = account ?: throw UserError("Sign in first.")
        val id = item.id ?: throw UserError("Unknown item.")
        val raw = item.raw ?: authed { api.getCipher(acct.server, it, id) }
        val encrypted = authed { api.downloadAttachment(acct.server, it, id, attachmentId) }
        return core.decryptAttachment(raw, attachmentId, encrypted)
    }

    suspend fun removeAttachment(item: VaultItem, attachmentId: String): VaultItem {
        val acct = account ?: throw UserError("Sign in first.")
        val id = item.id ?: throw UserError("Unknown item.")
        authed { api.deleteAttachment(acct.server, it, id, attachmentId) }
        return remember(authed { api.getCipher(acct.server, it, id) })
    }

    /* ---------------------------------------------------------------- tokens */

    private suspend fun <T> authed(block: suspend (String) -> T): T {
        val expired = tokenExpires?.hasPassedNow() ?: true
        if (accessToken == null || expired) refreshToken()
        return try {
            block(accessToken!!)
        } catch (e: UserError) {
            if (e.code != "UNAUTHORIZED") throw e
            refreshToken()
            block(accessToken!!)
        }
    }

    private suspend fun refreshToken() {
        val acct = account ?: throw UserError("Sign in first.")
        val key = acct.apiKey
        if (acct.refreshToken.isEmpty() && key != null) {
            when (val r = api.tokenWithApiKey(acct.server, key.clientId, key.clientSecret)) {
                is TokenResult.Success -> setToken(r)
                else -> throw UserError("The server no longer accepts this account's API key. Sign in again.", code = "SIGNED_OUT")
            }
            return
        }
        when (val r = api.refresh(acct.server, acct.refreshToken)) {
            is TokenResult.Success -> {
                setToken(r)
                r.refreshToken?.takeIf { it != acct.refreshToken }?.let { rotated ->
                    val updated = acct.copy(refreshToken = rotated)
                    account = updated
                    saveAccount(updated)
                }
            }
            else -> throw UserError("Your session on the server ended. Sign in again.", code = "SIGNED_OUT")
        }
    }

    private fun setToken(r: TokenResult.Success) {
        accessToken = r.accessToken
        tokenExpires = TimeSource.Monotonic.markNow() + (r.expiresInSeconds - 60).coerceAtLeast(30).seconds
    }

    /* ---------------------------------------------------------------- persistence */

    /**
     * The refresh token is locked on disk with a key the device keeps ([SecretBox]). A file that
     * can't be opened here (copied from another computer or user) counts as signed out. Unlocked
     * tokens from older versions get locked the first time they're loaded.
     */
    private fun loadAccount(): StoredAccount? {
        val stored = SealedFiles.read(accountFile)
            ?.let { runCatching { AppJson.decodeFromString(StoredAccount.serializer(), it) }.getOrNull() }
            ?: return null
        if (isSealed(stored.refreshToken)) {
            val token = SecretBox.open(stored.refreshToken) ?: return null
            return stored.copy(refreshToken = token)
        }
        if (SecretBox.seal(stored.refreshToken) != null) saveAccount(stored)
        return stored
    }

    private fun saveAccount(acct: StoredAccount) {
        val onDisk = acct.copy(refreshToken = SecretBox.seal(acct.refreshToken) ?: acct.refreshToken)
        // The whole file is locked too (email, server, key settings). The token ends up locked twice, which does no harm.
        SealedFiles.write(accountFile, AppJson.encodeToString(StoredAccount.serializer(), onDisk))
    }

    /** A device id for this account on this install that never changes (the vault shows it in its list of devices). */
    private fun deviceId(): String {
        SealedFiles.read(deviceFile)?.let { text ->
            runCatching { AppJson.decodeFromString(DeviceIdentity.serializer(), text).id }.getOrNull()?.let { return it }
        }
        val id = newId()
        SealedFiles.write(deviceFile, AppJson.encodeToString(DeviceIdentity.serializer(), DeviceIdentity(id)))
        return id
    }

    companion object {
        const val MAX_ATTACHMENT_BYTES = 100 * 1024 * 1024

        /**
         * Older versions kept one account in account.json / device-id.json. This moves them to [toKey]'s
         * files (keeping the device id, so there's no new-device check), unless those files exist already.
         */
        fun migrateLegacyFiles(toKey: String) {
            for ((old, new) in listOf("account.json" to "account-$toKey.json", "device-id.json" to "device-id-$toKey.json")) {
                val text = Platform.readFile(old) ?: continue
                if (Platform.readFile(new) == null) Platform.writeFile(new, text)
                Platform.deleteFile(old)
            }
        }

        /** The user id inside a sign-in pass, or nothing. It only reads the contents; the secure connection is what makes it trusted. */
        @OptIn(kotlin.io.encoding.ExperimentalEncodingApi::class)
        internal fun jwtSubject(token: String): String? = runCatching {
            val payload = token.split('.')[1]
            val json = kotlin.io.encoding.Base64.UrlSafe.withPadding(kotlin.io.encoding.Base64.PaddingOption.ABSENT_OPTIONAL).decode(payload).decodeToString()
            AppJson.parseToJsonElement(json).let { it as JsonObject }.str("sub")
        }.getOrNull()
    }
}
