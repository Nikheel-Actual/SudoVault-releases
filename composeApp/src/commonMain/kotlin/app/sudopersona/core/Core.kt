package app.sudopersona.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

/** An error with a message that's safe and helpful to show on screen exactly as it is. */
class UserError(message: String, val code: String? = null, cause: Throwable? = null) : Exception(message, cause)

val AppJson = Json {
    ignoreUnknownKeys = true
    explicitNulls = false
    encodeDefaults = true
}

@OptIn(ExperimentalUuidApi::class)
fun newId(): String = Uuid.random().toString()

/*
 * Different servers write the same names with different capital letters, so all server
 * answers are read with these helpers, which ignore capital letters.
 */
fun JsonObject.ci(key: String): JsonElement? = this[key] ?: entries.firstOrNull { it.key.equals(key, ignoreCase = true) }?.value

fun JsonObject.str(key: String): String? = (ci(key) as? JsonPrimitive)?.takeUnless { it is JsonNull }?.content

fun JsonObject.int(key: String): Int? = (ci(key) as? JsonPrimitive)?.takeUnless { it is JsonNull }?.intOrNull

fun JsonObject.bool(key: String): Boolean? = (ci(key) as? JsonPrimitive)?.takeUnless { it is JsonNull }?.booleanOrNull

fun JsonObject.obj(key: String): JsonObject? = ci(key) as? JsonObject

fun JsonObject.arr(key: String): List<JsonObject> = (ci(key) as? JsonArray)?.mapNotNull { it as? JsonObject } ?: emptyList()

/** A tidied-up website for a login: the site name without "www.", and the start of the address to save. */
data class Site(val host: String, val uri: String)

fun normalizeSite(input: String): Site {
    val raw = input.trim()
    if (raw.isEmpty()) throw UserError("A site (domain or URL) is required.")
    val withScheme = if (Regex("^[a-zA-Z][a-zA-Z0-9+.-]*://").containsMatchIn(raw)) raw else "https://$raw"
    val m = Regex("^(https?)://([^/?#:]+)(:\\d+)?", RegexOption.IGNORE_CASE).find(withScheme)
        ?: throw UserError("\"$raw\" is not a valid web address.")
    val scheme = m.groupValues[1].lowercase()
    val hostFull = m.groupValues[2].lowercase()
    val port = m.groupValues[3]
    if (!hostFull.contains('.') || !Regex("^[a-z0-9.-]+$").matches(hostFull)) throw UserError("\"$raw\" does not look like a public site.")
    return Site(host = hostFull.removePrefix("www."), uri = "$scheme://$hostFull$port")
}

/** The site name in a saved address, or nothing if it isn't one. */
fun hostOf(uri: String?): String? = runCatching { normalizeSite(uri ?: return null).host }.getOrNull()
