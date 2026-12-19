package app.sudopersona.bitwarden

import app.sudopersona.core.AppJson
import app.sudopersona.core.UserError
import app.sudopersona.core.arr
import app.sudopersona.core.ci
import app.sudopersona.core.int
import app.sudopersona.core.obj
import app.sudopersona.core.str
import io.ktor.client.HttpClient
import io.ktor.client.request.delete
import io.ktor.client.request.forms.submitForm
import io.ktor.client.statement.readRawBytes
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.Parameters
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/** What came back from asking the server for a sign-in pass. */
sealed interface TokenResult {
    data class Success(
        val accessToken: String,
        val refreshToken: String?,
        val expiresInSeconds: Int,
        /** The server's full answer. The unlock details are taken from it (see [BitwardenApi.unlockMaterial]). */
        val body: JsonObject,
    ) : TokenResult

    /** A two-step sign-in is needed. [providers] are the server's method numbers (0 authenticator app, 1 email, 3 security key, …). */
    data class TwoFactorRequired(val providers: List<Int>, val emailHint: String?) : TokenResult

    /** The server emailed a one-time code to confirm this new device. */
    data object NewDeviceVerificationRequired : TokenResult

    data object CaptchaRequired : TokenResult

    data class Failed(val message: String, val badCredentials: Boolean = false) : TokenResult
}

data class TwoFactorAnswer(val provider: Int, val code: String, val remember: Boolean = false)

/**
 * Talks to the vault server over a secure connection (works with the hosted server and servers you run yourself).
 * It only sends and receives: it has no keys and never sees unlocked vault data.
 */
class BitwardenApi(private val http: HttpClient, private val device: DeviceInfo) {

    data class DeviceInfo(val kind: DeviceKind, val identifier: String, val name: String = "SudoVault")

    /** The key settings and the extra value mixed into the master password for [email], sent by the server before a password sign-in. */
    data class Prelogin(val kdf: KdfConfig, val salt: String)

    suspend fun prelogin(server: ServerConfig, email: String): KdfConfig = preloginWithSalt(server, email).kdf

    /**
     * Each account has its own extra value (salt) on the server. It's usually the email in small
     * letters, but not always, and using the wrong one makes the server say "Username or password is
     * incorrect". Older servers don't send it, and then it's the email.
     */
    suspend fun preloginWithSalt(server: ServerConfig, email: String): Prelogin {
        val res = http.post("${server.identityUrl}/accounts/prelogin") {
            preloginHeaders()
            contentType(ContentType.Application.Json)
            setBody(buildJsonObject { put("email", email.trim()) }.toString())
        }
        val body = parse(res)
        if (!res.status.isSuccess()) {
            failIfOutdated(body)
            throw UserError(errorMessage(body) ?: "The server refused the request (HTTP ${res.status.value}).")
        }
        val kdf = kdfFrom(body) ?: KdfConfig(type = 0, iterations = 600_000)
        val serverSalt = (body.str("salt") ?: body.str("Salt"))?.takeIf { it.isNotBlank() }
        return Prelogin(kdf, serverSalt ?: email.trim().lowercase())
    }

    /** Sign-in with a password (and, if asked, a two-step code or a new-device code). */
    suspend fun tokenWithPassword(
        server: ServerConfig,
        email: String,
        masterPasswordHash: String,
        twoFactor: TwoFactorAnswer? = null,
        newDeviceOtp: String? = null,
    ): TokenResult {
        val e = email.trim()
        val params = Parameters.build {
            append("grant_type", "password")
            append("username", e)
            append("password", masterPasswordHash)
            append("scope", "api offline_access")
            append("client_id", device.kind.clientId)
            appendDevice()
            if (twoFactor != null) {
                append("twoFactorToken", twoFactor.code.filterNot { it.isWhitespace() })
                append("twoFactorProvider", twoFactor.provider.toString())
                append("twoFactorRemember", if (twoFactor.remember) "1" else "0")
            }
            if (!newDeviceOtp.isNullOrBlank()) append("newDeviceOtp", newDeviceOtp.filterNot { it.isWhitespace() })
        }
        return tokenRequest(server, params, authEmail = e)
    }

    /** Sign-in with a personal API key (client_id "user.…"). It skips two-step and new-device checks. */
    suspend fun tokenWithApiKey(server: ServerConfig, clientId: String, clientSecret: String): TokenResult {
        val params = Parameters.build {
            append("grant_type", "client_credentials")
            append("scope", "api")
            append("client_id", clientId.trim())
            append("client_secret", clientSecret.trim())
            appendDevice()
        }
        return tokenRequest(server, params, authEmail = null)
    }

    suspend fun refresh(server: ServerConfig, refreshToken: String): TokenResult {
        val params = Parameters.build {
            append("grant_type", "refresh_token")
            append("client_id", device.kind.clientId)
            append("refresh_token", refreshToken)
        }
        return tokenRequest(server, params, authEmail = null)
    }

    /** Asks the server to email a two-step sign-in code. */
    suspend fun sendEmailLoginCode(server: ServerConfig, email: String, masterPasswordHash: String) {
        val res = http.post("${server.apiUrl}/two-factor/send-email-login") {
            clientHeaders()
            contentType(ContentType.Application.Json)
            setBody(
                buildJsonObject {
                    put("email", email.trim())
                    put("masterPasswordHash", masterPasswordHash)
                    put("deviceIdentifier", device.identifier)
                }.toString(),
            )
        }
        if (!res.status.isSuccess()) {
            val body = parse(res)
            failIfOutdated(body)
            throw UserError(errorMessage(body) ?: "Couldn't send the email code (HTTP ${res.status.value}).")
        }
    }

    suspend fun sync(server: ServerConfig, accessToken: String): JsonObject {
        val res = http.get("${server.apiUrl}/sync?excludeDomains=true") { auth(accessToken) }
        return okBody(res, "sync the vault")
    }

    suspend fun createFolder(server: ServerConfig, accessToken: String, encryptedName: String): JsonObject {
        val res = http.post("${server.apiUrl}/folders") {
            auth(accessToken)
            contentType(ContentType.Application.Json)
            setBody(buildJsonObject { put("name", encryptedName) }.toString())
        }
        return okBody(res, "create a folder")
    }

    /** Renames a folder where it is. Its items stay in it, on every device. */
    suspend fun updateFolder(server: ServerConfig, accessToken: String, id: String, encryptedName: String): JsonObject {
        val res = http.put("${server.apiUrl}/folders/$id") {
            auth(accessToken)
            contentType(ContentType.Application.Json)
            setBody(buildJsonObject { put("name", encryptedName) }.toString())
        }
        return okBody(res, "rename a folder")
    }

    /** Deletes a folder. The server takes any items still in it out of the folder (it never deletes them); the app only deletes empty ones. */
    suspend fun deleteFolder(server: ServerConfig, accessToken: String, id: String) {
        val res = http.delete("${server.apiUrl}/folders/$id") { auth(accessToken) }
        if (res.status.value == 404) return
        okBody(res, "delete a folder")
    }

    suspend fun createCipher(server: ServerConfig, accessToken: String, body: JsonObject): JsonObject {
        val res = http.post("${server.apiUrl}/ciphers") {
            auth(accessToken)
            contentType(ContentType.Application.Json)
            setBody(body.toString())
        }
        return okBody(res, "save the item")
    }

    suspend fun updateCipher(server: ServerConfig, accessToken: String, id: String, body: JsonObject): JsonObject {
        val res = http.put("${server.apiUrl}/ciphers/$id") {
            auth(accessToken)
            contentType(ContentType.Application.Json)
            setBody(body.toString())
        }
        return okBody(res, "update the item")
    }

    /**
     * Changes only an item's folder (and favourite mark). Nothing is locked again, so it's safe for
     * items the app can't rewrite (passkeys, items shared from a team).
     */
    suspend fun moveCipher(server: ServerConfig, accessToken: String, id: String, folderId: String?, favorite: Boolean) {
        val res = http.put("${server.apiUrl}/ciphers/$id/partial") {
            auth(accessToken)
            contentType(ContentType.Application.Json)
            setBody(buildJsonObject { put("folderId", folderId); put("favorite", favorite) }.toString())
        }
        okBody(res, "move the item")
    }

    /* ---------------------------------------------------------------- trash */

    /** Moves an item to the trash (the server keeps it for 30 days, and any app can restore it). */
    suspend fun softDeleteCipher(server: ServerConfig, accessToken: String, id: String) {
        okBody(http.put("${server.apiUrl}/ciphers/$id/delete") { auth(accessToken) }, "move the item to the trash")
    }

    /** Takes an item out of the trash, and gives back the item as it's now saved. */
    suspend fun restoreCipher(server: ServerConfig, accessToken: String, id: String): JsonObject {
        okBody(http.put("${server.apiUrl}/ciphers/$id/restore") { auth(accessToken) }, "restore the item")
        // Some servers send back part of the item and some the whole item, so load it again to be sure.
        return getCipher(server, accessToken, id)
    }

    /** Deletes an item for good (it must already be in the trash; the app never skips that step). */
    suspend fun deleteCipher(server: ServerConfig, accessToken: String, id: String) {
        val res = http.delete("${server.apiUrl}/ciphers/$id") { auth(accessToken) }
        if (res.status.value == 404) return
        okBody(res, "delete the item")
    }

    /* ---------------------------------------------------------------- attachments */

    /**
     * Uploads an attachment that's already locked, in two steps:
     * 1) tell the server about it, 2) upload the bytes to the server or to the storage address it gives back.
     * Gives back the updated item.
     */
    suspend fun uploadAttachment(server: ServerConfig, accessToken: String, cipherId: String, enc: EncryptedAttachment): JsonObject {
        val res = http.post("${server.apiUrl}/ciphers/$cipherId/attachment/v2") {
            auth(accessToken)
            contentType(ContentType.Application.Json)
            setBody(
                buildJsonObject {
                    put("key", enc.encryptedKey)
                    put("fileName", enc.encryptedFileName)
                    put("fileSize", enc.contents.size.toLong())
                    put("adminRequest", false)
                }.toString(),
            )
        }
        val meta = okBody(res, "add the attachment")
        val attachmentId = meta.str("attachmentId") ?: throw UserError("The server didn't accept the attachment.")
        val uploadType = meta.int("fileUploadType") ?: 0
        val upload: HttpResponse = if (uploadType == 1) {
            val url = meta.str("url") ?: throw UserError("The server gave no upload address.")
            http.put(url) {
                header("x-ms-version", "2020-04-08")
                header("x-ms-blob-type", "BlockBlob")
                setBody(enc.contents)
            }
        } else {
            http.post("${server.apiUrl}/ciphers/$cipherId/attachment/$attachmentId") {
                auth(accessToken)
                setBody(
                    io.ktor.client.request.forms.MultiPartFormDataContent(
                        io.ktor.client.request.forms.formData {
                            append(
                                "data",
                                enc.contents,
                                io.ktor.http.Headers.build {
                                    append(io.ktor.http.HttpHeaders.ContentType, "application/octet-stream")
                                    append(io.ktor.http.HttpHeaders.ContentDisposition, "filename=\"${enc.encryptedFileName}\"")
                                },
                            )
                        },
                    ),
                )
            }
        }
        if (!upload.status.isSuccess()) throw UserError("Uploading the attachment failed (HTTP ${upload.status.value}).")
        return (meta.obj("cipherResponse") ?: meta.obj("CipherResponse")) ?: okBody(http.get("${server.apiUrl}/ciphers/$cipherId") { auth(accessToken) }, "reload the item")
    }

    /** Downloads an attachment's locked bytes (the vault library unlocks them afterwards). */
    suspend fun downloadAttachment(server: ServerConfig, accessToken: String, cipherId: String, attachmentId: String): ByteArray {
        val meta = okBody(http.get("${server.apiUrl}/ciphers/$cipherId/attachment/$attachmentId") { auth(accessToken) }, "find the attachment")
        val url = meta.str("url") ?: throw UserError("The server gave no download address.")
        val res = http.get(url)
        if (!res.status.isSuccess()) throw UserError("Downloading the attachment failed (HTTP ${res.status.value}).")
        return res.readRawBytes()
    }

    suspend fun deleteAttachment(server: ServerConfig, accessToken: String, cipherId: String, attachmentId: String) {
        val res = http.delete("${server.apiUrl}/ciphers/$cipherId/attachment/$attachmentId") { auth(accessToken) }
        if (!res.status.isSuccess() && res.status.value != 404) throw UserError("Couldn't delete the attachment (HTTP ${res.status.value}).")
    }

    suspend fun getCipher(server: ServerConfig, accessToken: String, cipherId: String): JsonObject =
        okBody(http.get("${server.apiUrl}/ciphers/$cipherId") { auth(accessToken) }, "load the item")

    /* ---------------------------------------------------------------- internals */

    private fun io.ktor.http.ParametersBuilder.appendDevice() {
        append("deviceType", device.kind.deviceType.toString())
        append("deviceIdentifier", device.identifier)
        append("deviceName", device.name)
    }

    @OptIn(ExperimentalEncodingApi::class)
    private suspend fun tokenRequest(server: ServerConfig, params: Parameters, authEmail: String?): TokenResult {
        val res = http.submitForm("${server.identityUrl}/connect/token", params) {
            clientHeaders()
            if (authEmail != null) header("Auth-Email", Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT).encode(authEmail.encodeToByteArray()))
        }
        val body = parse(res)
        if (res.status.isSuccess()) {
            val access = body.str("access_token") ?: return TokenResult.Failed("The server sent no access token.")
            return TokenResult.Success(
                accessToken = access,
                refreshToken = body.str("refresh_token"),
                expiresInSeconds = body.int("expires_in") ?: 3600,
                body = body,
            )
        }
        failIfOutdated(body)
        return classifyTokenError(body, res.status.value)
    }

    internal fun classifyTokenError(body: JsonObject, status: Int): TokenResult {
        val description = body.str("error_description").orEmpty()
        val message = errorMessage(body).orEmpty()
        val text = "$description $message".lowercase()
        val providers2 = body.obj("TwoFactorProviders2")
        if (providers2 != null || text.contains("two factor") || text.contains("two-step")) {
            val providers = providers2?.keys?.mapNotNull { it.toIntOrNull() }
                ?: (body.ci("TwoFactorProviders") as? kotlinx.serialization.json.JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.content?.toIntOrNull() }
                ?: emptyList()
            val hint = providers2?.obj("1")?.str("Email")
            return TokenResult.TwoFactorRequired(providers.sorted(), hint)
        }
        if (text.contains("new device") || text.contains("device verification")) return TokenResult.NewDeviceVerificationRequired
        if (body.ci("HCaptcha_SiteKey") != null || text.contains("captcha")) return TokenResult.CaptchaRequired
        val bad = text.contains("username or password is incorrect") || text.contains("invalid_grant") && message.isNotBlank()
        if (body.str("error") == "invalid_client") {
            return TokenResult.Failed("This server doesn't recognise that API key. Check client_id and client_secret, and that you picked the server your account is on (US or EU).")
        }
        val shown = message.ifBlank { description }.ifBlank { "Sign-in failed (HTTP $status)." }
        return TokenResult.Failed(shown, badCredentials = bad)
    }

    private suspend fun okBody(res: HttpResponse, what: String): JsonObject {
        val body = parse(res)
        if (!res.status.isSuccess()) failIfOutdated(body)
        if (res.status.value == 401) throw UserError("Your session expired. Unlock again.", code = "UNAUTHORIZED")
        if (!res.status.isSuccess()) throw UserError("Couldn't $what: ${errorMessage(body) ?: "HTTP ${res.status.value}"}")
        return body
    }

    private suspend fun parse(res: HttpResponse): JsonObject {
        val text = res.bodyAsText()
        if (text.isBlank()) return JsonObject(emptyMap())
        return runCatching { AppJson.parseToJsonElement(text).jsonObject }.getOrElse { JsonObject(mapOf("message" to JsonPrimitive(text.take(300)))) }
    }

    private fun errorMessage(body: JsonObject): String? =
        body.obj("ErrorModel")?.str("Message")
            ?: body.str("message")
            ?: body.obj("validationErrors")?.let { v -> v.values.firstOrNull()?.toString()?.trim('[', ']', '"') }
            ?: body.str("error_description")

    /**
     * If the server refuses this app for being too old (because of the version it reports), this
     * turns it into one clear error that tells the user to use Update App.
     */
    private fun failIfOutdated(body: JsonObject) {
        val text = listOfNotNull(errorMessage(body), body.str("error"), body.str("error_description"), body.str("message")).joinToString(" ")
        if (isOutdatedClientError(text)) throw UserError(UPDATE_REQUIRED_MESSAGE, code = UPDATE_REQUIRED)
    }

    private fun kdfFrom(body: JsonObject): KdfConfig? {
        val type = body.int("kdf") ?: body.int("Kdf") ?: return null
        val iterations = body.int("kdfIterations") ?: return null
        return KdfConfig(type, iterations, body.int("kdfMemory"), body.int("kdfParallelism"))
    }

    private fun io.ktor.client.request.HttpRequestBuilder.auth(token: String) {
        header("Authorization", "Bearer $token")
        clientHeaders()
    }

    /**
     * Extra details sent with every server request. The server refuses some saves (like items)
     * without the app's version, because it only turns on some locking features for newer apps.
     */
    private fun io.ktor.client.request.HttpRequestBuilder.clientHeaders() {
        header("Device-Type", device.kind.deviceType.toString())
        header("Bitwarden-Client-Name", device.kind.clientId)
        header("Bitwarden-Client-Version", CLIENT_VERSION)
    }

    /**
     * Extra details for the first step of sign-in. The hosted server only sends the account's own
     * key settings to a desktop app that describes itself like a browser; otherwise it sends general
     * settings (PBKDF2 600000), the password comes out wrong for Argon2id accounts, and sign-in fails
     * with "Username or password is incorrect". Desktop builds send that description here; phones don't need it.
     */
    private fun io.ktor.client.request.HttpRequestBuilder.preloginHeaders() {
        clientHeaders()
        val platform = when (device.kind) {
            DeviceKind.WINDOWS -> "Windows NT 10.0; Win64; x64"
            DeviceKind.MAC -> "Macintosh; Intel Mac OS X 10_15_7"
            DeviceKind.LINUX -> "X11; Linux x86_64"
            else -> return
        }
        header(
            "User-Agent",
            "Mozilla/5.0 ($platform) AppleWebKit/537.36 (KHTML, like Gecko) Bitwarden/$CLIENT_VERSION Chrome/140.0.0.0 Electron/38.0.0 Safari/537.36",
        )
    }

    companion object {
        /**
         * The version sent to the server. It must be at least the lowest version the server's features
         * need; accounts with the newer locking format are refused below a set desktop version.
         * It's the server's desktop app version at the time the built-in vault library was made
         * (scripts/build-sdk.sh writes it), so updating the library moves it up. It's never taken from
         * the server while running: the lowest version is there to keep old locking code away from newer
         * vaults, so the number must match how new the library really is.
         */
        const val CLIENT_VERSION = app.sudopersona.AppBuild.BITWARDEN_CLIENT_VERSION

        /** The [UserError.code] used when the server refuses this app version. */
        const val UPDATE_REQUIRED = "UPDATE_REQUIRED"
        const val UPDATE_REQUIRED_MESSAGE = "Bitwarden needs a newer version of this app. Press Update App to get it."

        /** Says yes if the server's message means "this app is too old" or "this app didn't send its version". */
        fun isOutdatedClientError(text: String): Boolean {
            val t = text.lowercase()
            return "client version" in t || "client-version" in t || "invalid_client_version" in t ||
                "update your app to continue" in t ||
                (("update" in t || "upgrade" in t) && ("client" in t || "app" in t) && ("outdated" in t || "minimum" in t || "no longer supported" in t))
        }

        /**
         * Takes the unlock details from a sign-in answer (or a sync profile). It uses the master
         * password unlock details (salt, key settings and wrapped account key) and the newer account
         * keys when the server sends them, or else the older "Key"/"PrivateKey" fields. Gives nothing
         * when the account has no master password (company sign-in only), which the app doesn't support.
         */
        fun unlockMaterial(body: JsonObject, email: String, fallbackKdf: KdfConfig?): UnlockMaterial? {
            val mpu = body.obj("UserDecryptionOptions")?.obj("MasterPasswordUnlock")
            val kdfObj = mpu?.obj("Kdf")
            val kdf = kdfObj?.let { k ->
                val type = k.int("KdfType") ?: k.int("Type") ?: return@let null
                KdfConfig(type, k.int("Iterations") ?: return@let null, k.int("Memory"), k.int("Parallelism"))
            } ?: body.int("Kdf")?.let { t -> body.int("KdfIterations")?.let { KdfConfig(t, it, body.int("KdfMemory"), body.int("KdfParallelism")) } }
                ?: fallbackKdf ?: return null

            val wrappedUserKey = mpu?.str("MasterKeyWrappedUserKey") ?: mpu?.str("MasterKeyEncryptedUserKey") ?: body.str("Key") ?: return null

            val accountKeys = body.obj("AccountKeys") ?: body.obj("accountKeys")
            val pair = accountKeys?.obj("publicKeyEncryptionKeyPair")
            val privateKey = pair?.str("wrappedPrivateKey") ?: body.str("PrivateKey") ?: return null
            val signing = accountKeys?.obj("signatureKeyPair")
            val security = accountKeys?.obj("securityState")

            return UnlockMaterial(
                email = email.trim(),
                salt = mpu?.str("Salt") ?: email.trim().lowercase(),
                kdf = kdf,
                masterKeyWrappedUserKey = wrappedUserKey,
                privateKey = privateKey,
                signedPublicKey = pair?.str("signedPublicKey"),
                signingKey = signing?.str("wrappedSigningKey"),
                securityState = security?.str("securityState"),
            )
        }

        /** The folders in a sync answer. */
        fun folders(sync: JsonObject): List<JsonObject> = sync.arr("folders")

        fun ciphers(sync: JsonObject): List<JsonObject> = sync.arr("ciphers")

        fun profile(sync: JsonObject): JsonObject? = sync.obj("profile")
    }
}
