package app.sudopersona.relay

import app.sudopersona.bitwarden.ForwarderService
import app.sudopersona.bitwarden.Generators
import app.sudopersona.bitwarden.UsernameOptions
import app.sudopersona.core.AppJson
import app.sudopersona.core.UserError
import app.sudopersona.core.arr
import app.sudopersona.core.bool
import app.sudopersona.core.int
import app.sudopersona.core.obj
import app.sudopersona.core.str
import io.ktor.client.HttpClient
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.patch
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put

/**
 * An email relay (a service that makes aliases and forwards their mail to you). The app works with
 * many kinds: each persona picks a relay, hosted or run yourself. Relay settings (including API keys)
 * are saved locked in the user's vault, never in plain files.
 */
@Serializable
enum class RelayKind(val label: String, val defaultBaseUrl: String) {
    ADDY("Addy.io", "https://app.addy.io"),
    SIMPLELOGIN("SimpleLogin", "https://app.simplelogin.io"),
    CATCH_ALL("Catch-all domain (own mail server)", ""),
    SUBADDRESS("Subaddress (you+tag@your-email)", ""),
    DUCKDUCKGO("DuckDuckGo Email Protection", ""),
    FIREFOX_RELAY("Firefox Relay", ""),
    FASTMAIL("Fastmail masked email", ""),
    FORWARD_EMAIL("Forward Email", ""),
    MANUAL("Manual (type the alias yourself)", ""),
    ;

    /** Relays whose aliases are made by the vault library's forwarders (the app can't turn these aliases off). */
    val viaSdk: Boolean get() = this in setOf(DUCKDUCKGO, FIREFOX_RELAY, FASTMAIL, FORWARD_EMAIL, SUBADDRESS)
}

@Serializable
data class RelayConfig(
    val id: String,
    val kind: RelayKind,
    val name: String,
    /** The relay's web address. Change it to use a relay you run yourself. */
    val baseUrl: String = kind.defaultBaseUrl,
    val token: String = "",
    /** For [RelayKind.ADDY], the alias web address. For a catch-all, your own web address. */
    val domain: String = "",
    /** How aliases look. [RelayKind.ADDY]: random_characters, uuid or random_words. [RelayKind.SIMPLELOGIN]: uuid or word. */
    val format: String = "",
    /**
     * Don't tell the relay which site a new alias is for (no note, no site name). Then a leak of the
     * relay account doesn't show which alias is for which site; that's only kept in the locked vault.
     */
    val hideSite: Boolean = false,
    /**
     * The inboxes this relay forwards to, typed in by hand, for relays the app can't ask (like a
     * catch-all on your own server). Relays that can answer are asked instead ([AliasProvider.inboxes]).
     */
    val forwardsTo: List<String> = emptyList(),
)

data class MintedAlias(val id: String, val email: String)

enum class AliasState { ACTIVE, DISABLED, DELETED }

/**
 * An alias as the relay itself describes it (to compare with what the vault saved). [activity]
 * changes whenever mail reaches the alias (like its forwarded, blocked and reply counts), so the app
 * only asks again who mailed it when it changed. Empty when the relay doesn't say.
 */
data class RemoteAlias(
    val id: String,
    val email: String,
    val state: AliasState,
    val activity: String? = null,
    /** How many emails reached the alias (forwarded, blocked or replied to), when the relay says. */
    val mailCount: Int? = null,
)

/**
 * Someone who has emailed an alias. [firstSeen] is when they first did, if known (in the relay's own date
 * format). [blocked] means the relay already blocks them; [writtenTo] means you've emailed them from the alias.
 */
data class AliasSender(val address: String, val firstSeen: String? = null, val blocked: Boolean = false, val writtenTo: Boolean = false)

/**
 * Who has emailed the given aliases, for each alias id. [complete] is false when the relay only shows
 * some mail (like only mail that bounced or was held back). [error] means the relay stopped answering
 * part of the way through; [byAlias] has what came back before that.
 */
data class SenderLog(val byAlias: Map<String, List<AliasSender>>, val complete: Boolean, val error: String? = null)

/** The email address in "Name <a@b.c>" or "a@b.c", in small letters. Nothing if there isn't one. */
internal fun emailIn(raw: String?): String? {
    val s = raw?.trim()?.let { Regex("<([^>]+)>").find(it)?.groupValues?.get(1) ?: it }?.trim()?.lowercase() ?: return null
    return s.takeIf { Regex("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$").matches(it) }
}

/** Stop after this many pages whatever the relay says, so a mistake on its side can't make this go on forever. */
private const val MAX_PAGES = 500

/** What a relay can do. Relays the app can't talk to (catch-all, manual) can only be tracked on this device. */
data class RelayCapabilities(
    val create: Boolean,
    val toggle: Boolean,
    val delete: Boolean,
    val deleteIsPermanent: Boolean,
    /** The relay can unlink an alias from your account for good ("forget"). */
    val forget: Boolean = false,
)

interface AliasProvider {
    val config: RelayConfig
    val capabilities: RelayCapabilities

    /** Makes a new alias for [host]. [note] is a short description saved at the relay (only the site, never the persona). */
    suspend fun create(host: String, note: String): MintedAlias

    suspend fun setActive(aliasId: String, active: Boolean)

    suspend fun delete(aliasId: String)

    /** Unlinks the alias from your account for good (only when [RelayCapabilities.forget]). */
    suspend fun forget(aliasId: String): Unit = delete(aliasId)

    /** Brings a deleted alias back (when deleting isn't for good). */
    suspend fun restore(aliasId: String): Unit = setActive(aliasId, true)

    /** Checks the key and web address, and gives back a short account name. */
    suspend fun test(): String

    /**
     * Every alias in the relay account with how it is now, or nothing when the relay can't be asked.
     * An alias the relay no longer lists was deleted for good (or forgotten).
     */
    suspend fun listAliases(): List<RemoteAlias>? = null

    /** Who has emailed [aliases] (from [listAliases]), or nothing when the relay can't tell. */
    suspend fun senders(aliases: List<RemoteAlias>): SenderLog? = null

    /** The inboxes the relay account forwards to (confirmed ones), or nothing when the relay can't tell. */
    suspend fun inboxes(): List<String>? = null

    /** Removes what the relay was told about the alias's site (its note), where the relay allows it. */
    suspend fun forgetSite(aliasId: String): Unit = throw UserError("${config.kind.label} can't change that.", code = "NO_RELAY_API")
}

fun providerFor(config: RelayConfig, http: HttpClient, generators: Generators): AliasProvider = when (config.kind) {
    RelayKind.ADDY -> AddyRelay(config, http)
    RelayKind.SIMPLELOGIN -> SimpleLoginRelay(config, http)
    RelayKind.CATCH_ALL -> CatchAllRelay(config, generators)
    RelayKind.MANUAL -> ManualRelay(config)
    RelayKind.SUBADDRESS, RelayKind.DUCKDUCKGO, RelayKind.FIREFOX_RELAY, RelayKind.FASTMAIL, RelayKind.FORWARD_EMAIL -> SdkGeneratorRelay(config, generators)
}

/** Checks a relay's settings before saving them. */
fun validateRelay(config: RelayConfig): RelayConfig {
    val name = config.name.trim().ifBlank { config.kind.label }
    val forwardsTo = config.forwardsTo.map { it.trim().lowercase() }.filter { it.isNotEmpty() }.distinct()
    forwardsTo.firstOrNull { emailIn(it) == null }?.let { throw UserError("\"$it\" isn't an email address. List the inboxes this relay forwards to, one per line.") }
    val base = config.baseUrl.trim().trimEnd('/')
    when (config.kind) {
        RelayKind.ADDY, RelayKind.SIMPLELOGIN -> {
            if (!Regex("^https://[A-Za-z0-9.-]+(:\\d+)?(/.*)?$").matches(base) && !Regex("^http://(localhost|127\\.0\\.0\\.1)(:\\d+)?(/.*)?$").matches(base)) {
                throw UserError("The ${config.kind.label} address must start with https://")
            }
            if (config.token.isBlank()) throw UserError("Paste the ${config.kind.label} API token.")
        }
        RelayKind.CATCH_ALL -> if (!Regex("^[a-z0-9-]+(\\.[a-z0-9-]+)+$").matches(config.domain.trim().lowercase())) {
            throw UserError("Enter the domain your mail server accepts catch-all mail for, e.g. mail.example.com")
        }
        RelayKind.SUBADDRESS -> if (!Regex("^[^\\s@+]+@[^\\s@]+\\.[^\\s@]+$").matches(config.domain.trim())) {
            throw UserError("Enter the email address to add +tags to, e.g. you@example.com")
        }
        RelayKind.DUCKDUCKGO, RelayKind.FIREFOX_RELAY, RelayKind.FASTMAIL -> if (config.token.isBlank()) throw UserError("Paste the ${config.kind.label} API token.")
        RelayKind.FORWARD_EMAIL -> {
            if (config.token.isBlank()) throw UserError("Paste the Forward Email API token.")
            if (config.domain.isBlank()) throw UserError("Enter your Forward Email domain.")
        }
        RelayKind.MANUAL -> Unit
    }
    return config.copy(name = name, baseUrl = base, token = config.token.trim(), domain = config.domain.trim().lowercase(), forwardsTo = forwardsTo)
}

/* ------------------------------------------------------------------ web request helpers */

private suspend fun HttpResponse.json(): JsonObject {
    val text = bodyAsText()
    if (text.isBlank()) return JsonObject(emptyMap())
    return runCatching { AppJson.parseToJsonElement(text).jsonObject }.getOrElse { JsonObject(mapOf("message" to JsonPrimitive(text.take(200)))) }
}

private suspend fun HttpResponse.ensureOk(service: String): JsonObject {
    val body = json()
    if (status.value == 401 || status.value == 403) throw UserError("$service rejected the API token. Check it in Relays.", code = "RELAY_AUTH")
    if (!status.isSuccess()) throw UserError("$service: ${body.str("message") ?: body.str("error") ?: "HTTP ${status.value}"}")
    return body
}

/* ------------------------------------------------------------------ AddyRelay */

/** A relay with a full API ([RelayKind.ADDY]), hosted or run yourself. */
class AddyRelay(override val config: RelayConfig, private val http: HttpClient) : AliasProvider {
    override val capabilities = RelayCapabilities(create = true, toggle = true, delete = true, deleteIsPermanent = false, forget = true)
    private val base get() = config.baseUrl.trimEnd('/')

    private fun HttpRequestBuilder.headers() {
        header("Authorization", "Bearer ${config.token}")
        header("Accept", "application/json")
        header("X-Requested-With", "XMLHttpRequest")
    }

    override suspend fun create(host: String, note: String): MintedAlias {
        val body = http.post("$base/api/v1/aliases") {
            headers()
            contentType(ContentType.Application.Json)
            setBody(
                buildJsonObject {
                    put("domain", config.domain.ifBlank { "anonaddy.me" })
                    if (!config.hideSite && note.isNotBlank()) put("description", note)
                    put("format", config.format.ifBlank { "random_characters" })
                }.toString(),
            )
        }.ensureOk("Addy.io")
        val data = body.obj("data") ?: body
        return MintedAlias(data.str("id") ?: throw UserError("Addy.io returned no alias id."), data.str("email") ?: throw UserError("Addy.io returned no alias."))
    }

    override suspend fun setActive(aliasId: String, active: Boolean) {
        if (active) {
            http.post("$base/api/v1/active-aliases") {
                headers()
                contentType(ContentType.Application.Json)
                setBody(buildJsonObject { put("id", aliasId) }.toString())
            }.ensureOk("Addy.io")
        } else {
            http.delete("$base/api/v1/active-aliases/$aliasId") { headers() }.ensureOk("Addy.io")
        }
    }

    override suspend fun delete(aliasId: String) {
        http.delete("$base/api/v1/aliases/$aliasId") { headers() }.ensureOk("Addy.io")
    }

    override suspend fun forget(aliasId: String) {
        http.delete("$base/api/v1/aliases/$aliasId/forget") { headers() }.ensureOk("Addy.io")
    }

    override suspend fun restore(aliasId: String) {
        http.patch("$base/api/v1/aliases/$aliasId/restore") { headers() }.ensureOk("Addy.io")
    }

    override suspend fun test(): String {
        val body = http.get("$base/api/v1/account-details") { headers() }.ensureOk("Addy.io")
        return (body.obj("data") ?: body).str("username") ?: "connected"
    }

    /** Goes through /aliases page by page, deleted ones included (this relay lets you bring them back). */
    override suspend fun listAliases(): List<RemoteAlias> {
        val out = mutableListOf<RemoteAlias>()
        var page = 1
        while (page <= MAX_PAGES) {
            val body = http.get("$base/api/v1/aliases") {
                headers()
                parameter("filter[deleted]", "with")
                parameter("page[size]", 100)
                parameter("page[number]", page)
            }.ensureOk("Addy.io")
            val data = body.arr("data")
            for (a in data) {
                val id = a.str("id") ?: continue
                val state = when {
                    a.str("deleted_at") != null -> AliasState.DELETED
                    a.bool("active") == false -> AliasState.DISABLED
                    else -> AliasState.ACTIVE
                }
                val mail = listOf("emails_forwarded", "emails_blocked", "emails_replied").sumOf { a.int(it) ?: 0 }
                out += RemoteAlias(id, a.str("email").orEmpty(), state, mailCount = mail)
            }
            val last = body.obj("meta")?.int("last_page") ?: page
            if (data.isEmpty() || page >= last) break
            page++
        }
        return out
    }

    override suspend fun inboxes(): List<String> =
        http.get("$base/api/v1/recipients") {
            headers()
            parameter("filter[verified]", "true")
            parameter("filter[alias_count]", "false")
        }.ensureOk("Addy.io").arr("data").mapNotNull { emailIn(it.str("email")) }.distinct()

    override suspend fun forgetSite(aliasId: String) {
        http.patch("$base/api/v1/aliases/$aliasId") {
            headers()
            contentType(ContentType.Application.Json)
            setBody(buildJsonObject { put("description", "") }.toString())
        }.ensureOk("Addy.io")
    }

    /**
     * This relay doesn't list who emails an alias. The only senders it shows are from mail that didn't
     * get through (it bounced or was held back). So the answer is only part of it ([SenderLog.complete] is false).
     */
    override suspend fun senders(aliases: List<RemoteAlias>): SenderLog {
        val ids = aliases.map { it.id }.toSet()
        val out = mutableMapOf<String, MutableMap<String, AliasSender>>()
        for (type in listOf("inbound", "inbound_quarantined")) {
            var page = 1
            while (page <= MAX_PAGES) {
                val body = http.get("$base/api/v1/failed-deliveries") {
                    headers()
                    parameter("filter[email_type]", type)
                    parameter("page[size]", 100)
                    parameter("page[number]", page)
                }.ensureOk("Addy.io")
                val data = body.arr("data")
                for (d in data) {
                    val alias = d.str("alias_id")?.takeIf { it in ids } ?: continue
                    val address = emailIn(d.str("sender")) ?: continue
                    val at = (d.str("attempted_at") ?: d.str("created_at"))?.replace(' ', 'T')
                    val seen = out.getOrPut(alias) { linkedMapOf() }
                    val before = seen[address]?.firstSeen
                    if (address !in seen || (at != null && (before == null || at < before))) seen[address] = AliasSender(address, at)
                }
                val last = body.obj("meta")?.int("last_page") ?: page
                if (data.isEmpty() || page >= last) break
                page++
            }
        }
        return SenderLog(ids.associateWith { out[it]?.values?.toList().orEmpty() }, complete = false)
    }
}

/* ------------------------------------------------------------------ SimpleLoginRelay */

/** A relay with a full API ([RelayKind.SIMPLELOGIN]), hosted or run yourself. Deleting an alias here is for good. */
class SimpleLoginRelay(override val config: RelayConfig, private val http: HttpClient) : AliasProvider {
    override val capabilities = RelayCapabilities(create = true, toggle = true, delete = true, deleteIsPermanent = true)
    private val base get() = config.baseUrl.trimEnd('/')

    private fun HttpRequestBuilder.headers() {
        header("Authentication", config.token)
        header("Accept", "application/json")
    }

    override suspend fun create(host: String, note: String): MintedAlias {
        val tell = !config.hideSite
        val body = http.post("$base/api/alias/random/new") {
            headers()
            if (tell && host.isNotBlank()) parameter("hostname", host)
            parameter("mode", config.format.ifBlank { "uuid" })
            contentType(ContentType.Application.Json)
            setBody(buildJsonObject { if (tell && note.isNotBlank()) put("note", note) }.toString())
        }.ensureOk("SimpleLogin")
        return MintedAlias(body.str("id") ?: throw UserError("SimpleLogin returned no alias id."), body.str("email") ?: throw UserError("SimpleLogin returned no alias."))
    }

    override suspend fun setActive(aliasId: String, active: Boolean) {
        // This relay can only flip an alias on or off, so read how it is first; then doing this twice gives the same result.
        val current = http.get("$base/api/aliases/$aliasId") { headers() }.ensureOk("SimpleLogin").bool("enabled")
        if (current == active) return
        http.post("$base/api/aliases/$aliasId/toggle") { headers() }.ensureOk("SimpleLogin")
    }

    override suspend fun delete(aliasId: String) {
        http.delete("$base/api/aliases/$aliasId") { headers() }.ensureOk("SimpleLogin")
    }

    override suspend fun test(): String {
        val body = http.get("$base/api/user_info") { headers() }.ensureOk("SimpleLogin")
        return body.str("email") ?: body.str("name") ?: "connected"
    }

    /** Goes through /v2/aliases page by page (20 a page). This relay deletes for good, so deleted aliases aren't listed. */
    override suspend fun listAliases(): List<RemoteAlias> {
        val out = mutableListOf<RemoteAlias>()
        var page = 0
        while (page < MAX_PAGES) {
            val aliases = http.get("$base/api/v2/aliases") { headers(); parameter("page_id", page) }.ensureOk("SimpleLogin").arr("aliases")
            if (aliases.isEmpty()) break
            for (a in aliases) {
                val id = a.str("id") ?: continue
                val activity = "${a.int("nb_forward") ?: 0}/${a.int("nb_block") ?: 0}/${a.int("nb_reply") ?: 0}"
                val mail = listOf("nb_forward", "nb_block", "nb_reply").sumOf { a.int(it) ?: 0 }
                out += RemoteAlias(id, a.str("email").orEmpty(), if (a.bool("enabled") == false) AliasState.DISABLED else AliasState.ACTIVE, activity, mail)
            }
            page++
        }
        return out
    }

    override suspend fun inboxes(): List<String> =
        http.get("$base/api/v2/mailboxes") { headers() }.ensureOk("SimpleLogin").arr("mailboxes")
            .filter { it.bool("verified") != false }.mapNotNull { emailIn(it.str("email")) }.distinct()

    /** Clears the alias's note. The relay also keeps where an alias was used, and that can't be removed from here. */
    override suspend fun forgetSite(aliasId: String) {
        http.patch("$base/api/aliases/$aliasId") {
            headers()
            contentType(ContentType.Application.Json)
            setBody(buildJsonObject { put("note", "") }.toString())
        }.ensureOk("SimpleLogin")
    }

    /**
     * Each alias's contacts (20 a page): everyone who has emailed it, plus anyone you've emailed from it.
     * Aliases with no mail at all aren't asked about. If the relay stops answering part of the way
     * (like when it's asked too often), what came back so far is kept.
     */
    @OptIn(kotlin.time.ExperimentalTime::class)
    override suspend fun senders(aliases: List<RemoteAlias>): SenderLog {
        val out = mutableMapOf<String, List<AliasSender>>()
        for (a in aliases) {
            if (a.activity == "0/0/0") {
                out[a.id] = emptyList()
                continue
            }
            try {
                val list = mutableListOf<AliasSender>()
                var page = 0
                while (page < MAX_PAGES) {
                    val contacts = http.get("$base/api/aliases/${a.id}/contacts") { headers(); parameter("page_id", page) }.ensureOk("SimpleLogin").arr("contacts")
                    for (c in contacts) {
                        val address = emailIn(c.str("contact")) ?: continue
                        val since = c.str("creation_timestamp")?.toLongOrNull()?.let { kotlin.time.Instant.fromEpochSeconds(it).toString() } ?: c.str("creation_date")
                        list += AliasSender(address, since, blocked = c.bool("block_forward") == true, writtenTo = c.str("last_email_sent_timestamp") != null)
                    }
                    if (contacts.size < 20) break
                    page++
                }
                out[a.id] = list
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                return SenderLog(out, complete = true, error = e.message ?: "stopped answering")
            }
        }
        return SenderLog(out, complete = true)
    }
}

/* ------------------------------------------------------------------ catch-all / manual */

/**
 * A catch-all web address on your own mail server: the app makes a part before the @ that can't be
 * guessed, and your server takes mail for any address on that web address. The app can't talk to it,
 * so turning an alias off means blocking the address on your mail server.
 */
class CatchAllRelay(override val config: RelayConfig, private val generators: Generators) : AliasProvider {
    override val capabilities = RelayCapabilities(create = true, toggle = false, delete = false, deleteIsPermanent = false)

    override suspend fun create(host: String, note: String): MintedAlias {
        // The vault library's catch-all maker: a random part before the @ (the "website" format uses the site name instead).
        val email = generators.username(UsernameOptions.CatchAll(config.domain, useWebsite = config.format == "website", website = host))
        return MintedAlias(id = email, email = email)
    }

    override suspend fun setActive(aliasId: String, active: Boolean) = noApi()

    override suspend fun delete(aliasId: String) = noApi()

    override suspend fun test(): String = config.domain

    private fun noApi(): Nothing = throw UserError("A catch-all domain has no API. Block or allow this address in your mail server.", code = "NO_RELAY_API")
}

/**
 * Aliases made by the vault library: forwarding aliases from email forwarding services, or a
 * +extra part on your own email. These services only give back the address, so the app can't turn
 * them off later; turn them off in the service itself.
 */
class SdkGeneratorRelay(override val config: RelayConfig, private val generators: Generators) : AliasProvider {
    override val capabilities = RelayCapabilities(create = true, toggle = false, delete = false, deleteIsPermanent = false)

    override suspend fun create(host: String, note: String): MintedAlias {
        // The forwarding service is told the site as the alias's description, unless that's hidden.
        val site = host.takeIf { !config.hideSite && it.isNotBlank() }
        val options = when (config.kind) {
            RelayKind.SUBADDRESS -> UsernameOptions.Subaddress(config.domain, useWebsite = config.format == "website", website = host)
            RelayKind.DUCKDUCKGO -> UsernameOptions.Forwarded(ForwarderService.DuckDuckGo(config.token), site)
            RelayKind.FIREFOX_RELAY -> UsernameOptions.Forwarded(ForwarderService.FirefoxRelay(config.token), site)
            RelayKind.FASTMAIL -> UsernameOptions.Forwarded(ForwarderService.Fastmail(config.token), site)
            RelayKind.FORWARD_EMAIL -> UsernameOptions.Forwarded(ForwarderService.ForwardEmail(config.token, config.domain), site)
            else -> throw UserError("Unsupported relay.")
        }
        val email = generators.username(options)
        return MintedAlias(id = email, email = email)
    }

    override suspend fun setActive(aliasId: String, active: Boolean) =
        throw UserError("${config.kind.label} aliases are managed in that service; turn this one off there.", code = "NO_RELAY_API")

    override suspend fun delete(aliasId: String) = setActive(aliasId, false)

    override suspend fun test(): String = if (config.kind == RelayKind.SUBADDRESS) config.domain else "token saved (checked on first use)"
}

/** No relay service: you type the alias when you sign up. */
class ManualRelay(override val config: RelayConfig) : AliasProvider {
    override val capabilities = RelayCapabilities(create = false, toggle = false, delete = false, deleteIsPermanent = false)

    override suspend fun create(host: String, note: String): MintedAlias = throw UserError("Type the email address to use for this login.", code = "MANUAL_ALIAS")

    override suspend fun setActive(aliasId: String, active: Boolean) =
        throw UserError("Manual aliases have no API. Turn this address off wherever you created it.", code = "NO_RELAY_API")

    override suspend fun delete(aliasId: String) = setActive(aliasId, false)

    override suspend fun test(): String = "manual"
}
