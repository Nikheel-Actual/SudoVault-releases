package app.sudopersona.sdk

import app.sudopersona.bitwarden.AttachmentInfo
import app.sudopersona.bitwarden.CardData
import app.sudopersona.bitwarden.EncryptedAttachment
import app.sudopersona.bitwarden.FieldType
import app.sudopersona.bitwarden.ForwarderService
import app.sudopersona.bitwarden.Generators
import app.sudopersona.bitwarden.IdentityData
import app.sudopersona.bitwarden.ItemField
import app.sudopersona.bitwarden.PassphraseOptions
import app.sudopersona.bitwarden.PasswordHistoryEntry
import app.sudopersona.bitwarden.PasswordOptions
import app.sudopersona.bitwarden.TotpCode
import app.sudopersona.bitwarden.UsernameOptions
import com.bitwarden.generators.AppendType
import com.bitwarden.generators.ForwarderServiceType
import com.bitwarden.generators.PassphraseGeneratorRequest
import com.bitwarden.generators.PasswordGeneratorRequest
import com.bitwarden.generators.UsernameGeneratorRequest
import com.bitwarden.vault.Attachment
import com.bitwarden.vault.AttachmentView
import com.bitwarden.vault.Card
import com.bitwarden.vault.CardView
import com.bitwarden.vault.Identity
import com.bitwarden.vault.IdentityView
import app.sudopersona.bitwarden.ItemType
import app.sudopersona.bitwarden.KdfConfig
import app.sudopersona.bitwarden.UnlockMaterial
import app.sudopersona.bitwarden.VaultCore
import app.sudopersona.bitwarden.VaultItem
import app.sudopersona.core.UserError
import app.sudopersona.core.arr
import app.sudopersona.core.bool
import app.sudopersona.core.ci
import app.sudopersona.core.int
import app.sudopersona.core.obj
import app.sudopersona.core.str
import com.bitwarden.core.ClientManagedTokens
import com.bitwarden.core.InitUserCryptoMethod
import com.bitwarden.core.InitUserCryptoRequest
import com.bitwarden.core.MasterPasswordUnlockData
import com.bitwarden.core.WrappedAccountCryptographicState
import com.bitwarden.crypto.HashPurpose
import com.bitwarden.crypto.Kdf
import com.bitwarden.sdk.Client
import com.bitwarden.sdk.ManagedSettingsBindingClient
import com.bitwarden.vault.Cipher
import com.bitwarden.vault.CipherRepromptType
import com.bitwarden.vault.CipherType
import com.bitwarden.vault.CipherView
import com.bitwarden.vault.EncryptionContext
import com.bitwarden.vault.Field
import com.bitwarden.vault.FieldView
import com.bitwarden.vault.Folder
import com.bitwarden.vault.FolderView
import com.bitwarden.vault.Login
import com.bitwarden.vault.LoginUri
import com.bitwarden.vault.LoginUriView
import com.bitwarden.vault.LoginView
import com.bitwarden.vault.PasswordHistory
import com.bitwarden.vault.SecureNote
import com.bitwarden.vault.SecureNoteType
import com.bitwarden.vault.SecureNoteView
import com.bitwarden.vault.UriMatchType
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.time.Instant
import com.bitwarden.vault.FieldType as SdkFieldType

/**
 * The vault engine, built on the vault library (GPL-3.0). Phones and computers both use this file,
 * each with its own copy of the library.
 *
 * All the locking and unlocking happens inside the library. This class only turns the server's
 * JSON into the library's records and back.
 */
class SdkVaultCore : VaultCore {
    private var client: Client = newClient()
    private var unlocked = false

    override val isUnlocked: Boolean get() = unlocked

    private fun newClient(): Client {
        // The app talks to the server itself, so the library never needs a sign-in token.
        val tokens = object : ClientManagedTokens {
            override suspend fun getAccessToken(): String? = null
        }
        return Client(tokens, null, ManagedSettingsBindingClient()).also {
            it.kmStateBridge().registerBridgeImpl(InMemoryStateBridge())
        }
    }

    override suspend fun hashPassword(email: String, password: String, kdf: KdfConfig): String =
        client.auth().hashPassword(email, password, kdf.toSdk(), HashPurpose.SERVER_AUTHORIZATION)

    override suspend fun unlock(password: String, material: UnlockMaterial) {
        lock()
        val kdf = material.kdf.toSdk()
        val state = if (material.isV2) {
            WrappedAccountCryptographicState.V2(
                privateKey = material.privateKey,
                signedPublicKey = material.signedPublicKey!!,
                signingKey = material.signingKey!!,
                securityState = material.securityState!!,
            )
        } else {
            WrappedAccountCryptographicState.V1(material.privateKey)
        }
        try {
            client.crypto().initializeUserCrypto(
                InitUserCryptoRequest(
                    userId = material.userId,
                    kdfParams = kdf,
                    email = material.email,
                    accountCryptographicState = state,
                    method = InitUserCryptoMethod.MasterPasswordUnlock(
                        password = password,
                        masterPasswordUnlock = MasterPasswordUnlockData(kdf = kdf, masterKeyWrappedUserKey = material.masterKeyWrappedUserKey, salt = material.salt),
                    ),
                    upgradeToken = null,
                ),
            )
            unlocked = true
            reprompt = Triple(material.salt, kdf, client.auth().hashPassword(material.salt, password, kdf, HashPurpose.LOCAL_AUTHORIZATION))
        } catch (e: Exception) {
            lock()
            throw UserError("That master password didn't unlock the vault.", cause = e)
        }
    }

    /** What's needed to check the master password again later. Kept in memory and thrown away on lock. */
    private var reprompt: Triple<String, Kdf, String>? = null

    override suspend fun verifyPassword(password: String): Boolean {
        val (salt, kdf, expected) = reprompt ?: return false
        val actual = client.auth().hashPassword(salt, password, kdf, HashPurpose.LOCAL_AUTHORIZATION)
        return java.security.MessageDigest.isEqual(actual.toByteArray(), expected.toByteArray())
    }

    override fun lock() {
        runCatching { client.close() }
        client = newClient()
        unlocked = false
        reprompt = null
    }

    /* ---------------------------------------------------------------- folders */

    override suspend fun decryptFolderName(folderJson: JsonObject): String =
        client.vault().folders().decrypt(
            Folder(id = folderJson.str("id"), name = folderJson.str("name") ?: "", revisionDate = instant(folderJson.str("revisionDate"))),
        ).name

    override suspend fun encryptFolderName(name: String): String =
        client.vault().folders().encrypt(FolderView(id = null, name = name, revisionDate = Instant.now())).name

    /* ---------------------------------------------------------------- ciphers */

    override suspend fun decryptItem(cipherJson: JsonObject): VaultItem? {
        val cipher = toSdkCipher(cipherJson) ?: return null
        val view = client.vault().ciphers().decrypt(cipher)
        val loginJson = cipherJson.obj("login")
        val readOnly = if ((loginJson?.ci("fido2Credentials") as? JsonArray)?.isNotEmpty() == true) "it has a passkey." else null
        return VaultItem(
            id = view.id,
            type = when (view.type) {
                CipherType.SECURE_NOTE -> ItemType.SECURE_NOTE
                CipherType.CARD -> ItemType.CARD
                CipherType.IDENTITY -> ItemType.IDENTITY
                else -> ItemType.LOGIN
            },
            card = view.card?.let { CardData(it.cardholderName, it.brand, it.number, it.expMonth, it.expYear, it.code) },
            identity = view.identity?.let {
                IdentityData(
                    it.title, it.firstName, it.middleName, it.lastName, it.address1, it.address2, it.address3, it.city, it.state,
                    it.postalCode, it.country, it.company, it.email, it.phone, it.ssn, it.username, it.passportNumber, it.licenseNumber,
                )
            },
            attachments = view.attachments.orEmpty().mapNotNull { a ->
                AttachmentInfo(a.id ?: return@mapNotNull null, a.fileName ?: "(unnamed)", a.sizeName, a.size?.toLongOrNull())
            },
            folderId = view.folderId,
            name = view.name,
            notes = view.notes,
            username = view.login?.username,
            password = view.login?.password,
            uris = view.login?.uris.orEmpty().mapNotNull { it.uri },
            totp = view.login?.totp,
            fields = view.fields.orEmpty().map { ItemField(it.name.orEmpty(), it.value, it.type.toApp()) },
            reprompt = view.reprompt == CipherRepromptType.PASSWORD,
            favorite = view.favorite,
            revisionDate = view.revisionDate.toString(),
            deleted = view.deletedDate != null,
            deletedDate = view.deletedDate?.toString(),
            passwordHistory = view.passwordHistory.orEmpty()
                .sortedByDescending { it.lastUsedDate }
                .map { PasswordHistoryEntry(it.password, it.lastUsedDate.toString()) },
            organizationId = view.organizationId,
            readOnlyReason = readOnly,
            handle = view,
        )
    }

    /** When a login's password changes, the old one goes to the front of the history. The last 5 are kept. */
    private fun updatedHistory(base: CipherView?, item: VaultItem, now: Instant): List<com.bitwarden.vault.PasswordHistoryView>? {
        val old = base?.passwordHistory
        val previous = base?.login?.password
        if (item.type != ItemType.LOGIN || previous.isNullOrEmpty() || previous == item.password) return old
        return (listOf(com.bitwarden.vault.PasswordHistoryView(previous, now)) + old.orEmpty()).take(5)
    }

    override suspend fun encryptItem(item: VaultItem): JsonObject {
        val base = item.handle as? CipherView
        val now = Instant.now()
        val loginBase = base?.login
        val existingMatches = loginBase?.uris.orEmpty().associate { it.uri to it.match }
        val view = CipherView(
            id = item.id,
            organizationId = base?.organizationId,
            folderId = item.folderId,
            collectionIds = base?.collectionIds ?: emptyList(),
            key = base?.key,
            name = item.name,
            notes = item.notes,
            type = when (item.type) {
                ItemType.SECURE_NOTE -> CipherType.SECURE_NOTE
                ItemType.CARD -> CipherType.CARD
                ItemType.IDENTITY -> CipherType.IDENTITY
                ItemType.LOGIN -> CipherType.LOGIN
            },
            login = if (item.type == ItemType.LOGIN) {
                LoginView(
                    username = item.username,
                    password = item.password,
                    passwordRevisionDate = if (loginBase != null && loginBase.password != item.password) now else loginBase?.passwordRevisionDate,
                    uris = item.uris.map { LoginUriView(it, existingMatches[it], null) },
                    totp = item.totp,
                    autofillOnPageLoad = loginBase?.autofillOnPageLoad,
                    httpAuthenticationEnabled = loginBase?.httpAuthenticationEnabled,
                    fido2Credentials = loginBase?.fido2Credentials,
                )
            } else {
                null
            },
            identity = item.identity?.takeIf { item.type == ItemType.IDENTITY }?.let {
                IdentityView(
                    it.title, it.firstName, it.middleName, it.lastName, it.address1, it.address2, it.address3, it.city, it.state,
                    it.postalCode, it.country, it.company, it.email, it.phone, it.ssn, it.username, it.passportNumber, it.licenseNumber,
                )
            },
            card = item.card?.takeIf { item.type == ItemType.CARD }?.let { CardView(it.cardholderName, it.expMonth, it.expYear, it.code, it.brand, it.number) },
            secureNote = if (item.type == ItemType.SECURE_NOTE) SecureNoteView(SecureNoteType.GENERIC) else null,
            sshKey = null,
            bankAccount = null,
            driversLicense = null,
            passport = null,
            favorite = item.favorite,
            reprompt = if (item.reprompt) CipherRepromptType.PASSWORD else CipherRepromptType.NONE,
            organizationUseTotp = base?.organizationUseTotp ?: false,
            edit = base?.edit ?: true,
            permissions = base?.permissions,
            viewPassword = base?.viewPassword ?: true,
            localData = base?.localData,
            attachments = base?.attachments,
            attachmentDecryptionFailures = base?.attachmentDecryptionFailures,
            fields = item.fields.map { FieldView(it.name, it.value, it.type.toSdk(), null) },
            passwordHistory = updatedHistory(base, item, now),
            creationDate = base?.creationDate ?: now,
            deletedDate = null,
            revisionDate = base?.revisionDate ?: now,
            archivedDate = base?.archivedDate,
            partial = false,
        )
        return toRequestJson(client.vault().ciphers().encrypt(view), isUpdate = item.id != null)
    }

    /* ---------------------------------------------------------------- attachments */

    override suspend fun encryptAttachment(cipherJson: JsonObject, fileName: String, bytes: ByteArray): EncryptedAttachment {
        val cipher = toSdkCipher(cipherJson) ?: throw UserError("Attachments aren't supported on this item type.")
        val result = client.vault().attachments().encryptBuffer(cipher, AttachmentView(null, null, null, null, fileName, null), bytes)
        return EncryptedAttachment(
            encryptedFileName = result.attachment.fileName ?: throw UserError("The SDK returned no file name."),
            encryptedKey = result.attachment.key ?: throw UserError("The SDK returned no attachment key."),
            contents = result.contents,
        )
    }

    override suspend fun decryptAttachment(cipherJson: JsonObject, attachmentId: String, encrypted: ByteArray): ByteArray {
        val cipher = toSdkCipher(cipherJson) ?: throw UserError("Unsupported item type.")
        val view = client.vault().ciphers().decrypt(cipher)
        val attachment = view.attachments.orEmpty().firstOrNull { it.id == attachmentId } ?: throw UserError("Attachment not found.")
        return client.vault().attachments().decryptBuffer(cipher, attachment, encrypted)
    }

    override fun totp(key: String): TotpCode? = runCatching {
        client.vault().generateTotp(key, null).let { TotpCode(it.code, it.period.toInt()) }
    }.getOrNull()

    /* ---------------------------------------------------------------- generators */

    override val generators: Generators = object : Generators {
        override fun password(options: PasswordOptions): String {
            fun min(enabled: Boolean, n: Int): UByte? = if (enabled) n.coerceIn(0, 9).toUByte() else null
            return client.generators().password(
                PasswordGeneratorRequest(
                    lowercase = options.lowercase,
                    uppercase = options.uppercase,
                    numbers = options.numbers,
                    special = options.special,
                    length = options.length.coerceIn(5, 128).toUByte(),
                    avoidAmbiguous = options.avoidAmbiguous,
                    minLowercase = min(options.lowercase, options.minLowercase),
                    minUppercase = min(options.uppercase, options.minUppercase),
                    minNumber = min(options.numbers, options.minNumbers),
                    minSpecial = min(options.special, options.minSpecial),
                ),
            )
        }

        override fun passphrase(options: PassphraseOptions): String = client.generators().passphrase(
            PassphraseGeneratorRequest(
                numWords = options.words.coerceIn(3, 20).toUByte(),
                wordSeparator = options.separator.take(1),
                capitalize = options.capitalize,
                includeNumber = options.includeNumber,
            ),
        )

        override suspend fun username(options: UsernameOptions): String {
            fun append(useWebsite: Boolean, site: String?) = if (useWebsite && !site.isNullOrBlank()) AppendType.WebsiteName(site) else AppendType.Random
            val request = when (options) {
                is UsernameOptions.RandomWord -> UsernameGeneratorRequest.Word(options.capitalize, options.includeNumber)
                is UsernameOptions.Subaddress -> UsernameGeneratorRequest.Subaddress(append(options.useWebsite, options.website), options.email)
                is UsernameOptions.CatchAll -> UsernameGeneratorRequest.Catchall(append(options.useWebsite, options.website), options.domain)
                is UsernameOptions.Forwarded -> UsernameGeneratorRequest.Forwarded(
                    when (val s = options.service) {
                        is ForwarderService.AddyIo -> ForwarderServiceType.AddyIo(s.token, s.domain, s.baseUrl)
                        is ForwarderService.SimpleLogin -> ForwarderServiceType.SimpleLogin(s.apiKey, s.baseUrl)
                        is ForwarderService.DuckDuckGo -> ForwarderServiceType.DuckDuckGo(s.token)
                        is ForwarderService.FirefoxRelay -> ForwarderServiceType.Firefox(s.token)
                        is ForwarderService.Fastmail -> ForwarderServiceType.Fastmail(s.token)
                        is ForwarderService.ForwardEmail -> ForwarderServiceType.ForwardEmail(s.token, s.domain)
                    },
                    options.website,
                )
            }
            return try {
                client.generators().username(request)
            } catch (e: Exception) {
                throw UserError("Couldn't generate the address: ${e.message}", cause = e)
            }
        }
    }

    /* ---------------------------------------------------------------- JSON <-> library records */

    /** Turns a server item into the library's record. Only logins and notes; other kinds give back nothing and are left alone. */
    private fun toSdkCipher(j: JsonObject): Cipher? {
        val type = when (j.int("type")) {
            1 -> CipherType.LOGIN
            2 -> CipherType.SECURE_NOTE
            3 -> CipherType.CARD
            4 -> CipherType.IDENTITY
            else -> return null
        }
        val card = j.obj("card")?.let { c -> Card(c.str("cardholderName"), c.str("expMonth"), c.str("expYear"), c.str("code"), c.str("brand"), c.str("number")) }
        val identity = j.obj("identity")?.let { i ->
            Identity(
                i.str("title"), i.str("firstName"), i.str("middleName"), i.str("lastName"), i.str("address1"), i.str("address2"), i.str("address3"),
                i.str("city"), i.str("state"), i.str("postalCode"), i.str("country"), i.str("company"), i.str("email"), i.str("phone"),
                i.str("ssn"), i.str("username"), i.str("passportNumber"), i.str("licenseNumber"),
            )
        }
        val attachments = j.arr("attachments").map { a ->
            Attachment(a.str("id"), a.str("url"), a.str("size"), a.str("sizeName"), a.str("fileName"), a.str("key"))
        }
        val login = j.obj("login")?.let { l ->
            Login(
                username = l.str("username"),
                password = l.str("password"),
                passwordRevisionDate = l.str("passwordRevisionDate")?.let(::instant),
                uris = l.arr("uris").map { u -> LoginUri(u.str("uri"), u.int("match")?.let(::matchType), u.str("uriChecksum")) },
                totp = l.str("totp"),
                autofillOnPageLoad = l.bool("autofillOnPageLoad"),
                fido2Credentials = null, // items with passkeys are marked read-only and never locked again by this app
            )
        }
        return Cipher(
            id = j.str("id"),
            organizationId = j.str("organizationId"),
            folderId = j.str("folderId"),
            collectionIds = (j.ci("collectionIds") as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.takeUnless { p -> p is JsonNull }?.content } ?: emptyList(),
            key = j.str("key"),
            name = j.str("name"),
            notes = j.str("notes"),
            type = type,
            login = login,
            identity = identity,
            card = card,
            secureNote = if (type == CipherType.SECURE_NOTE) SecureNote(SecureNoteType.GENERIC) else null,
            sshKey = null,
            bankAccount = null,
            driversLicense = null,
            passport = null,
            favorite = j.bool("favorite") ?: false,
            reprompt = if (j.int("reprompt") == 1) CipherRepromptType.PASSWORD else CipherRepromptType.NONE,
            organizationUseTotp = j.bool("organizationUseTotp") ?: false,
            edit = j.bool("edit") ?: true,
            permissions = null,
            viewPassword = j.bool("viewPassword") ?: true,
            localData = null,
            attachments = attachments,
            fields = j.arr("fields").map { f -> Field(f.str("name"), f.str("value"), sdkFieldType(f.int("type") ?: 0), f.int("linkedId")?.toUInt()) },
            passwordHistory = j.arr("passwordHistory").mapNotNull { h ->
                val pw = h.str("password") ?: return@mapNotNull null
                PasswordHistory(pw, instant(h.str("lastUsedDate")))
            },
            creationDate = instant(j.str("creationDate")),
            deletedDate = j.str("deletedDate")?.let(::instant),
            revisionDate = instant(j.str("revisionDate")),
            archivedDate = j.str("archivedDate")?.let(::instant),
            data = j.str("data"),
            partialData = j.str("partialData"),
        )
    }

    /** Turns the library's locked item into what's sent to the server (to make or change an item). */
    private fun toRequestJson(ctx: EncryptionContext, isUpdate: Boolean): JsonObject {
        val c = ctx.cipher
        return buildJsonObject {
            put("type", c.type.value.toInt())
            put("organizationId", c.organizationId)
            put("folderId", c.folderId)
            put("key", c.key)
            put("name", c.name)
            put("notes", c.notes)
            put("favorite", c.favorite)
            put("reprompt", c.reprompt.value.toInt())
            put("encryptedFor", ctx.encryptedFor)
            if (c.data != null) put("data", c.data)
            if (isUpdate) put("lastKnownRevisionDate", c.revisionDate.toString())
            c.login?.let { l ->
                put(
                    "login",
                    buildJsonObject {
                        put("username", l.username)
                        put("password", l.password)
                        put("passwordRevisionDate", l.passwordRevisionDate?.toString())
                        put("totp", l.totp)
                        put("autofillOnPageLoad", l.autofillOnPageLoad)
                        put(
                            "uris",
                            buildJsonArray {
                                l.uris.orEmpty().forEach { u ->
                                    add(
                                        buildJsonObject {
                                            put("uri", u.uri)
                                            put("match", u.match?.value?.toInt())
                                            put("uriChecksum", u.uriChecksum)
                                        },
                                    )
                                }
                            },
                        )
                    },
                )
            }
            c.secureNote?.let { put("secureNote", buildJsonObject { put("type", it.type.value.toInt()) }) }
            c.card?.let { k ->
                put(
                    "card",
                    buildJsonObject {
                        put("cardholderName", k.cardholderName)
                        put("brand", k.brand)
                        put("number", k.number)
                        put("expMonth", k.expMonth)
                        put("expYear", k.expYear)
                        put("code", k.code)
                    },
                )
            }
            c.identity?.let { i ->
                put(
                    "identity",
                    buildJsonObject {
                        put("title", i.title)
                        put("firstName", i.firstName)
                        put("middleName", i.middleName)
                        put("lastName", i.lastName)
                        put("address1", i.address1)
                        put("address2", i.address2)
                        put("address3", i.address3)
                        put("city", i.city)
                        put("state", i.state)
                        put("postalCode", i.postalCode)
                        put("country", i.country)
                        put("company", i.company)
                        put("email", i.email)
                        put("phone", i.phone)
                        put("ssn", i.ssn)
                        put("username", i.username)
                        put("passportNumber", i.passportNumber)
                        put("licenseNumber", i.licenseNumber)
                    },
                )
            }
            // Attachments already there keep their locked names and keys.
            if (isUpdate && !c.attachments.isNullOrEmpty()) {
                put(
                    "attachments2",
                    buildJsonObject {
                        c.attachments!!.forEach { a ->
                            val id = a.id ?: return@forEach
                            put(id, buildJsonObject {
                                put("fileName", a.fileName)
                                put("key", a.key)
                            })
                        }
                    },
                )
            }
            put(
                "fields",
                buildJsonArray {
                    c.fields.orEmpty().forEach { f ->
                        add(
                            buildJsonObject {
                                put("name", f.name)
                                put("value", f.value)
                                put("type", f.type.value.toInt())
                                put("linkedId", f.linkedId?.toInt())
                            },
                        )
                    }
                },
            )
            put(
                "passwordHistory",
                buildJsonArray {
                    c.passwordHistory.orEmpty().forEach { h ->
                        add(
                            buildJsonObject {
                                put("password", h.password)
                                put("lastUsedDate", h.lastUsedDate.toString())
                            },
                        )
                    }
                },
            )
        }
    }

    private fun instant(s: String?): Instant = s?.let { runCatching { Instant.parse(it) }.getOrNull() } ?: Instant.EPOCH

    private fun matchType(v: Int): UriMatchType? = UriMatchType.entries.firstOrNull { it.value.toInt() == v }

    private fun sdkFieldType(v: Int): SdkFieldType = SdkFieldType.entries.firstOrNull { it.value.toInt() == v } ?: SdkFieldType.TEXT

    private fun SdkFieldType.toApp(): FieldType = when (this) {
        SdkFieldType.HIDDEN -> FieldType.HIDDEN
        SdkFieldType.BOOLEAN -> FieldType.BOOLEAN
        else -> FieldType.TEXT
    }

    private fun FieldType.toSdk(): SdkFieldType = when (this) {
        FieldType.HIDDEN -> SdkFieldType.HIDDEN
        FieldType.BOOLEAN -> SdkFieldType.BOOLEAN
        FieldType.TEXT -> SdkFieldType.TEXT
    }

    private fun KdfConfig.toSdk(): Kdf = when (type) {
        0 -> Kdf.Pbkdf2(iterations.toUInt())
        else -> Kdf.Argon2id(iterations.toUInt(), (memoryMiB ?: 64).toUInt(), (parallelism ?: 4).toUInt())
    }

    @Suppress("unused")
    private fun JsonElement?.isNullish() = this == null || this is JsonNull
}
