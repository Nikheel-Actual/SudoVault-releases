package app.sudopersona

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.OutgoingContent
import io.ktor.http.content.TextContent
import io.ktor.http.headersOf
import io.ktor.http.parseQueryString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import java.util.Base64
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * A pretend vault server and pretend relays that live in memory, for the offline screenshot test.
 * Every account uses [BitwardenTestAccount]'s keys, so the real vault library locks and unlocks as
 * usual. Items are kept exactly as the app sends them. Anything else (icons, update checks, breach
 * checks) gets "not found", so nothing goes out to the internet.
 */
class FakeBitwarden {
    private class Vault(val email: String, val userId: String) {
        val folders = ConcurrentHashMap<String, JsonObject>()
        val ciphers = ConcurrentHashMap<String, JsonObject>()
    }

    private val vaults = ConcurrentHashMap<String, Vault>() // looked up by sign-in token
    private val json = Json { ignoreUnknownKeys = true }
    private val material = BitwardenTestAccount.material
    private val now = "2026-12-18T12:00:00.000Z"

    fun client(): HttpClient = HttpClient(MockEngine { req -> handle(req) })

    private fun MockRequestHandleScope.ok(body: JsonObject): HttpResponseData =
        respond(body.toString(), HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))

    private fun MockRequestHandleScope.notFound(): HttpResponseData = respond("", HttpStatusCode.NotFound)

    private fun text(req: HttpRequestData): String = when (val b = req.body) {
        is TextContent -> b.text
        is OutgoingContent.ByteArrayContent -> b.bytes().decodeToString()
        else -> ""
    }

    private fun body(req: HttpRequestData): JsonObject = text(req).takeIf { it.isNotBlank() }?.let { json.parseToJsonElement(it).jsonObject } ?: JsonObject(emptyMap())

    private fun jwt(sub: String): String {
        val enc = Base64.getUrlEncoder().withoutPadding()
        val head = enc.encodeToString("""{"alg":"none","typ":"JWT"}""".toByteArray())
        val payload = enc.encodeToString("""{"sub":"$sub","exp":4102444800}""".toByteArray())
        return "$head.$payload.sig"
    }

    private fun MockRequestHandleScope.handle(req: HttpRequestData): HttpResponseData {
        val host = req.url.host
        val path = req.url.encodedPath
        return when {
            host == "app.addy.io" -> addy(req)
            host == "app.simplelogin.io" -> simpleLogin(req)
            host != HOST -> notFound()
            path == "/identity/accounts/prelogin" -> ok(buildJsonObject { put("kdf", 0); put("kdfIterations", 100_000); put("salt", material.salt) })
            path == "/identity/connect/token" -> token(req)
            else -> api(req, path.removePrefix("/api"))
        }
    }

    private fun MockRequestHandleScope.token(req: HttpRequestData): HttpResponseData {
        val form = parseQueryString(text(req))
        val email = (form["username"] ?: form["refresh_token"]?.substringAfter("refresh:") ?: "demo@example.com").lowercase()
        val vault = vaults.values.firstOrNull { it.email == email } ?: Vault(email, UUID.nameUUIDFromBytes(email.toByteArray()).toString())
        val access = jwt(vault.userId) + "." + UUID.randomUUID()
        vaults[access] = vault
        return ok(
            buildJsonObject {
                put("access_token", access)
                put("refresh_token", "refresh:$email")
                put("expires_in", 3600)
                put("Key", material.masterKeyWrappedUserKey)
                put("PrivateKey", material.privateKey)
                putJsonObject("UserDecryptionOptions") {
                    putJsonObject("MasterPasswordUnlock") {
                        put("Salt", material.salt)
                        put("MasterKeyWrappedUserKey", material.masterKeyWrappedUserKey)
                        putJsonObject("Kdf") { put("KdfType", 0); put("Iterations", 100_000) }
                    }
                }
            },
        )
    }

    private fun MockRequestHandleScope.api(req: HttpRequestData, path: String): HttpResponseData {
        val token = req.headers[HttpHeaders.Authorization]?.removePrefix("Bearer ")
        val v = token?.let { vaults[it] } ?: return respond("", HttpStatusCode.Unauthorized)
        val parts = path.trim('/').split('/')
        return when {
            path == "/sync" -> ok(
                buildJsonObject {
                    putJsonObject("profile") { put("id", v.userId); put("email", v.email) }
                    put("folders", JsonArray(v.folders.values.toList()))
                    put("ciphers", JsonArray(v.ciphers.values.toList()))
                },
            )
            parts[0] == "folders" && req.method == HttpMethod.Post -> folder(v, UUID.randomUUID().toString(), body(req)).let { ok(it) }
            parts[0] == "folders" && req.method == HttpMethod.Put -> folder(v, parts[1], body(req)).let { ok(it) }
            parts[0] == "folders" && req.method == HttpMethod.Delete -> { v.folders.remove(parts[1]); ok(JsonObject(emptyMap())) }
            parts[0] == "ciphers" && parts.size == 1 && req.method == HttpMethod.Post -> ok(cipher(v, UUID.randomUUID().toString(), body(req)))
            parts[0] == "ciphers" && parts.size == 2 && req.method == HttpMethod.Put -> ok(cipher(v, parts[1], body(req)))
            parts[0] == "ciphers" && parts.size == 2 && req.method == HttpMethod.Get -> v.ciphers[parts[1]]?.let { ok(it) } ?: notFound()
            parts[0] == "ciphers" && parts.size == 3 && parts[2] == "partial" -> {
                val b = body(req)
                v.ciphers.computeIfPresent(parts[1]) { _, c -> JsonObject(c + ("folderId" to (b["folderId"] ?: JsonNull)) + ("favorite" to (b["favorite"] ?: JsonPrimitive(false)))) }
                ok(JsonObject(emptyMap()))
            }
            parts[0] == "ciphers" && parts.size == 3 && parts[2] == "delete" -> {
                v.ciphers.computeIfPresent(parts[1]) { _, c -> JsonObject(c + ("deletedDate" to JsonPrimitive(now))) }
                ok(JsonObject(emptyMap()))
            }
            parts[0] == "ciphers" && parts.size == 3 && parts[2] == "restore" -> {
                v.ciphers.computeIfPresent(parts[1]) { _, c -> JsonObject(c + ("deletedDate" to JsonNull)) }
                ok(JsonObject(emptyMap()))
            }
            parts[0] == "ciphers" && req.method == HttpMethod.Delete -> { v.ciphers.remove(parts[1]); ok(JsonObject(emptyMap())) }
            else -> notFound()
        }
    }

    private fun folder(v: Vault, id: String, b: JsonObject): JsonObject =
        JsonObject(mapOf("id" to JsonPrimitive(id), "name" to (b["name"] ?: JsonNull), "revisionDate" to JsonPrimitive(now))).also { v.folders[id] = it }

    /** Keeps the item as sent, plus what a server adds (id, dates, permissions). */
    private fun cipher(v: Vault, id: String, b: JsonObject): JsonObject {
        val before = v.ciphers[id]
        return JsonObject(
            b + mapOf(
                "id" to JsonPrimitive(id),
                "organizationId" to JsonNull,
                "revisionDate" to JsonPrimitive(now),
                "creationDate" to (before?.get("creationDate") ?: JsonPrimitive(now)),
                "deletedDate" to (before?.get("deletedDate") ?: JsonNull),
                "edit" to JsonPrimitive(true),
                "viewPassword" to JsonPrimitive(true),
                "collectionIds" to JsonArray(emptyList()),
            ),
        ).also { v.ciphers[id] = it }
    }

    /* Relays: make aliases with made-up addresses. Everything else answers "no data". */

    private var aliasCounter = 0

    private fun MockRequestHandleScope.addy(req: HttpRequestData): HttpResponseData = when (req.url.encodedPath) {
        "/api/v1/aliases" -> if (req.method == HttpMethod.Post) {
            val id = UUID.randomUUID().toString()
            ok(buildJsonObject { putJsonObject("data") { put("id", id); put("email", nextAlias("anonaddy.me")) } })
        } else ok(buildJsonObject { put("data", JsonArray(emptyList())) })
        else -> ok(buildJsonObject { put("data", JsonArray(emptyList())) })
    }

    private fun MockRequestHandleScope.simpleLogin(req: HttpRequestData): HttpResponseData = when (req.url.encodedPath) {
        "/api/alias/random/new" -> ok(buildJsonObject { put("id", ++aliasCounter); put("email", nextAlias("simplelogin.com")) })
        else -> ok(buildJsonObject { put("aliases", JsonArray(emptyList())) })
    }

    /** Aliases look random, like real ones. */
    private val aliasWords = listOf("k7m2q9x4", "tide.ember42", "p3v8w1n6", "maple.orbit17", "r9c4h2d8", "quiet.heron55", "z2f6j8t3", "lunar.cedar09", "b5n1x7k2", "amber.pixel31", "w8d3m6q1", "comet.lynx72")

    private fun nextAlias(domain: String): String = synchronized(this) { "${aliasWords[aliasCounter++ % aliasWords.size]}@$domain" }

    companion object {
        /** The pretend server's address. Addresses ending in ".test" never exist, so nothing can reach a real server. */
        const val HOST = "vault.sudovault.test"
    }
}
