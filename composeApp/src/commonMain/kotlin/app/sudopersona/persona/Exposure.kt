package app.sudopersona.persona

import app.sudopersona.core.AppJson
import app.sudopersona.core.Sha1
import app.sudopersona.core.UserError
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.http.isSuccess
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** What the online checks found when you asked for them. Used by [PersonaService.audit]. */
data class ExposureResult(
    /** Item id -> how many times its password shows up in known leaks (only items that were found). */
    val pwned: Map<String, Int> = emptyMap(),
    /** Sites that offer two-step codes from an authenticator app. Empty means not checked. */
    val totpDomains: Set<String>? = null,
    /** Sites that support passkeys, by web address. Empty means not checked. */
    val passkeySites: Map<String, PasskeySite>? = null,
    /** The public list of sites that were broken into ([Breaches]). Empty means not checked. */
    val breaches: List<Breach>? = null,
)

/**
 * The audit's online checks. They only run when you ask:
 * - Leaked passwords: only the first 5 characters of each password's fingerprint leave the device,
 *   and the matching happens here. Answers are padded so their size gives nothing away.
 * - The public list of sites with authenticator-app codes, downloaded in full and matched here.
 * - The public list of sites that were broken into, downloaded in full and matched here ([Breaches]).
 * - The public list of sites with passkeys (CC BY 4.0 licence), downloaded in full and matched here.
 * The results stay in memory only and are thrown away on lock.
 */
class ExposureChecker(private val http: HttpClient) {
    private val rangeCache = mutableMapOf<String, String>()
    private var directory: Set<String>? = null
    private var breachList: List<Breach>? = null
    private var passkeyList: Map<String, PasskeySite>? = null

    /** How many leaks each password was found in (looked up by the password itself, in memory only). */
    suspend fun pwnedCounts(passwords: Collection<String>): Map<String, Int> {
        val out = mutableMapOf<String, Int>()
        for (pw in passwords.toSet()) {
            if (pw.isEmpty()) continue
            val hash = Sha1.hex(pw)
            val prefix = hash.take(5)
            val body = rangeCache.getOrPut(prefix) {
                val res = http.get("https://api.pwnedpasswords.com/range/$prefix") { header("Add-Padding", "true") }
                if (!res.status.isSuccess()) throw UserError("Have I Been Pwned didn't answer (HTTP ${res.status.value}).")
                res.bodyAsText()
            }
            val n = rangeCount(body, hash.drop(5))
            if (n > 0) out[pw] = n
        }
        return out
    }

    suspend fun totpDomains(): Set<String> {
        directory?.let { return it }
        val res = http.get("https://api.2fa.directory/v3/totp.json")
        if (!res.status.isSuccess()) throw UserError("2fa.directory didn't answer (HTTP ${res.status.value}).")
        return parseTotpDirectory(res.bodyAsText()).also { directory = it }
    }

    /** Sites that support passkeys, from the public list (CC BY 4.0 licence). Downloaded in full and matched here. */
    suspend fun passkeySites(): Map<String, PasskeySite> {
        passkeyList?.let { return it }
        val res = http.get(PASSKEYS_URL)
        if (!res.status.isSuccess()) throw UserError("The passkeys directory didn't answer (HTTP ${res.status.value}).")
        return parsePasskeyDirectory(res.bodyAsText()).also { passkeyList = it }
    }

    /** The sites that were broken into. The list needs the request to say what's asking; it only says the app's name. */
    suspend fun breaches(): List<Breach> {
        breachList?.let { return it }
        val res = http.get(Breaches.URL) { header("User-Agent", "SudoVault") }
        if (!res.status.isSuccess()) throw UserError("Have I Been Pwned's breach list didn't load (HTTP ${res.status.value}).")
        return Breaches.parse(res.bodyAsText()).also { breachList = it }
    }

    fun clear() {
        rangeCache.clear()
        directory = null
        breachList = null
        passkeyList = null
    }

    companion object {
        const val PASSKEYS_URL = "https://passkeys-api.2fa.directory/v1/supported.json"

        /** Reads the passkey list, which looks like `{"example.com": {"passwordless": "allowed", "mfa": "allowed", …}, …}`. */
        fun parsePasskeyDirectory(json: String): Map<String, PasskeySite> {
            val root = runCatching { AppJson.parseToJsonElement(json) as? JsonObject }.getOrNull() ?: return emptyMap()
            return root.mapNotNull { (domain, v) ->
                val o = v as? JsonObject ?: return@mapNotNull null
                val d = domain.trim().lowercase().removePrefix("www.").takeIf { '.' in it } ?: return@mapNotNull null
                val flag = { k: String -> (o[k] as? JsonPrimitive)?.content == "allowed" }
                if (!flag("passwordless") && !flag("mfa")) null else d to PasskeySite(d, passwordless = flag("passwordless"), mfa = flag("mfa"))
            }.toMap()
        }

        /** The count for [suffix] (the rest of the fingerprint) in the answer, which has "REST:COUNT" lines. Filler lines have a count of 0. */
        fun rangeCount(body: String, suffix: String): Int = body.lineSequence()
            .map { it.trim() }
            .firstOrNull { it.substringBefore(':').equals(suffix, ignoreCase = true) }
            ?.substringAfter(':')?.trim()?.toIntOrNull() ?: 0

        /** Reads the authenticator-app list, which looks like `[["Name", {"domain": "...", "additional-domains": [...]}], ...]`. */
        fun parseTotpDirectory(json: String): Set<String> {
            val root = runCatching { AppJson.parseToJsonElement(json) as? JsonArray }.getOrNull() ?: return emptySet()
            val out = mutableSetOf<String>()
            for (entry in root) {
                val obj = (entry as? JsonArray)?.getOrNull(1) as? JsonObject ?: continue
                (obj["domain"] as? JsonPrimitive)?.content?.let { out += it.lowercase().removePrefix("www.") }
                (obj["additional-domains"] as? JsonArray)?.forEach { d -> (d as? JsonPrimitive)?.content?.let { out += it.lowercase().removePrefix("www.") } }
            }
            return out
        }

        /** Says yes if [host], or a shorter name above it, is in [domains] (login.example.com matches example.com). */
        fun supportsTotp(host: String, domains: Set<String>): Boolean = listedSite(host, domains) != null

        /** [host], or the shorter name above it that is in [domains], going no further than its main web address. */
        fun listedSite(host: String, domains: Set<String>): String? =
            host.takeIf { '.' in it }?.let { app.sudopersona.core.PublicSuffix.hostAndParents(it).firstOrNull { d -> d in domains } }
    }
}

/** A site on the passkey list. [passwordless] means you can sign in with only a passkey; [mfa] means a passkey can be the second step. */
data class PasskeySite(val domain: String, val passwordless: Boolean, val mfa: Boolean)
