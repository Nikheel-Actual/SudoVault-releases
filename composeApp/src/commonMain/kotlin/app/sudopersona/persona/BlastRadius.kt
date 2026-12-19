@file:OptIn(kotlin.time.ExperimentalTime::class)

package app.sudopersona.persona

import app.sudopersona.bitwarden.ItemType
import app.sudopersona.bitwarden.VaultItem
import app.sudopersona.core.Sha1
import app.sudopersona.core.hostOf
import app.sudopersona.relay.RelayConfig
import app.sudopersona.relay.RelayKind
import app.sudopersona.relay.RemoteAlias
import app.sudopersona.relay.emailIn
import kotlinx.serialization.Serializable
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

/*
 * Blast radius: if one thing is taken over, what else goes with it?
 *
 * Every site account can be reset by email. The email is an alias, the alias forwards through a relay
 * account to an inbox, and that inbox has its own login and recovery. Whoever controls any step in that
 * chain controls every account below it. This file maps the chains, warns about the weak steps, and
 * holds the trap aliases (canaries) and the sign-up timing check.
 */

/* ------------------------------------------------------------------ known sites */

/** Sites whose logins are email inboxes: whoever has one can reset the accounts that send mail to it. */
internal val MAIL_PROVIDERS = setOf(
    "proton.me", "protonmail.com", "pm.me", "gmail.com", "google.com", "outlook.com", "live.com", "hotmail.com",
    "microsoft.com", "yahoo.com", "icloud.com", "apple.com", "tuta.com", "tutanota.com", "fastmail.com", "mailbox.org",
    "posteo.de", "zoho.com", "gmx.com", "gmx.net", "gmx.de", "web.de", "aol.com", "hey.com", "startmail.com",
    "runbox.com", "disroot.org", "riseup.net", "mail.com", "yandex.com", "countermail.com", "mailfence.com",
)

/** The relay services' own sites, on top of whatever server address a relay is set to. */
private val RELAY_SITES = mapOf(
    RelayKind.ADDY to setOf("addy.io", "anonaddy.com"),
    RelayKind.SIMPLELOGIN to setOf("simplelogin.io", "simplelogin.com"),
    RelayKind.DUCKDUCKGO to setOf("duckduckgo.com"),
    RelayKind.FIREFOX_RELAY to setOf("relay.firefox.com", "firefox.com", "mozilla.com"),
    RelayKind.FASTMAIL to setOf("fastmail.com"),
    RelayKind.FORWARD_EMAIL to setOf("forwardemail.net"),
)

private fun VaultItem.siteDomains(): Set<String> = uris.mapNotNull { hostOf(it) }.map { registrableDomain(it) }.toSet()

/** Says yes if [item] is the login for [relay]'s own account (where its key, forwarding and aliases are managed). */
fun isRelayLogin(item: VaultItem, relay: RelayConfig): Boolean {
    if (item.type != ItemType.LOGIN) return false
    val sites = RELAY_SITES[relay.kind].orEmpty() + listOfNotNull(hostOf(relay.baseUrl)?.let { registrableDomain(it) })
    return item.siteDomains().any { it in sites }
}

/** Says yes if [item] is the login for the inbox [inbox] (an email provider's site, or the inbox's own web address). */
fun isInboxLogin(item: VaultItem, inbox: String): Boolean {
    if (item.type != ItemType.LOGIN) return false
    val who = listOfNotNull(item.loginEmail(), item.username).map { it.trim().lowercase() }
    if (inbox.lowercase() !in who) return false
    val inboxDomain = registrableDomain(inbox.substringAfterLast('@'))
    return item.siteDomains().any { it in MAIL_PROVIDERS || it == inboxDomain }
}

/** The inbox addresses whose logins are in [logins] (logins on email providers' sites). */
fun heldInboxes(logins: List<VaultItem>): Set<String> = logins
    .filter { it.type == ItemType.LOGIN && it.siteDomains().any { d -> d in MAIL_PROVIDERS } }
    .mapNotNull { emailIn(it.loginEmail() ?: it.username) }
    .toSet()

/* ------------------------------------------------------------------ recovery chains */

/** One step in a recovery chain that has a login, and how well that login is protected. */
data class ChainLink(val label: String, val login: VaultItem?) {
    /** Its two-step key is saved in this vault, next to its password. */
    val keyStoredHere: Boolean get() = !login?.totp.isNullOrBlank()

    /** No two-step sign-in is marked at all. */
    val noTwoStep: Boolean get() = login != null && login.twoFactor() == null
}

/**
 * Everything one inbox can reset. [inbox] is empty when a relay's inbox isn't known yet (then [relays]
 * names the relay). [accounts] are the logins whose mail ends up there; [relayLinks] are the relay
 * accounts in between; [inboxLink] is the inbox's own login, if this vault has it; [recovery] is the
 * real info tied to that login's account (like a backup phone).
 */
data class RecoveryChain(
    val inbox: String?,
    val relays: List<RelayConfig>,
    val accounts: List<Pair<Persona, VaultItem>>,
    val relayLinks: List<ChainLink>,
    val inboxLink: ChainLink?,
    val recovery: List<RealInfo>,
) {
    val personas: List<Pair<Persona, Int>> get() = accounts.groupBy { it.first.id }.map { (_, l) -> l.first().first to l.size }.sortedByDescending { it.second }

    /** Like "a@mail.example can reset 143 accounts". */
    fun headline(): String {
        val n = accounts.size
        val what = "$n account${if (n == 1) "" else "s"}"
        return if (inbox != null) "$inbox can reset $what" else "${relays.joinToString { it.name }} forwards mail for $what to an inbox SudoVault doesn't know"
    }
}

/**
 * Works out the recovery chains of [logins]. A login whose alias comes from a relay sits under that
 * relay's inboxes ([inboxesByRelay] from the relay, plus [RelayConfig.forwardsTo]). One with a typed-in
 * or unknown address sits under that address itself. [vaultLogins] is every login here, used to find
 * the relay accounts' and inboxes' own logins; [recoveryOf] gives the real info tied to a login's account.
 */
fun recoveryChains(
    logins: List<Pair<Persona, VaultItem>>,
    relays: List<RelayConfig>,
    inboxesByRelay: Map<String, List<String>>,
    vaultLogins: List<VaultItem>,
    recoveryOf: (VaultItem) -> List<RealInfo>,
): List<RecoveryChain> {
    data class Key(val inbox: String?, val unknownRelay: String?)
    val accounts = linkedMapOf<Key, MutableList<Pair<Persona, VaultItem>>>()
    val relaysOf = mutableMapOf<Key, MutableSet<String>>()
    for ((p, item) in logins) {
        if (item.type != ItemType.LOGIN) continue
        if (AliasStatus.of(item) in setOf("deleted", "forgotten")) continue
        val email = emailIn(item.loginEmail()) ?: continue
        val relay = relays.firstOrNull { it.id == item.field(Fields.RELAY) }?.takeIf { it.kind != RelayKind.MANUAL }
        val keys = when {
            relay == null -> listOf(Key(email, null))
            else -> (inboxesByRelay[relay.id].orEmpty() + relay.forwardsTo).distinct().map { Key(it, null) }.ifEmpty { listOf(Key(null, relay.id)) }
        }
        for (k in keys) {
            accounts.getOrPut(k) { mutableListOf() } += p to item
            if (relay != null) relaysOf.getOrPut(k) { mutableSetOf() } += relay.id
        }
    }
    return accounts.map { (k, list) ->
        val chainRelays = relays.filter { it.id in relaysOf[k].orEmpty() || it.id == k.unknownRelay }
        // The inbox's own login doesn't count as an account it resets (it's the inbox).
        val inboxLogin = k.inbox?.let { inbox -> vaultLogins.firstOrNull { isInboxLogin(it, inbox) } }
        val resets = list.filterNot { it.second.id != null && it.second.id == inboxLogin?.id }.distinctBy { it.second.id ?: it.second.name }
        RecoveryChain(
            inbox = k.inbox,
            relays = chainRelays,
            accounts = resets,
            relayLinks = chainRelays.map { r -> ChainLink("${r.name} account", vaultLogins.firstOrNull { isRelayLogin(it, r) }) },
            inboxLink = k.inbox?.let { ChainLink("Inbox login", inboxLogin) },
            recovery = inboxLogin?.let(recoveryOf).orEmpty(),
        )
    }.filter { it.accounts.isNotEmpty() }.sortedByDescending { it.accounts.size }
}

/** Warnings from the chains: weak steps, rated by how much sits under them, and inboxes not known yet. */
fun chainFindings(chains: List<RecoveryChain>): List<Finding> {
    val out = mutableListOf<Finding>()
    val seen = mutableSetOf<String>()
    for (c in chains) {
        val n = c.accounts.size
        val big = n >= 10
        for (link in c.relayLinks + listOfNotNull(c.inboxLink)) {
            val login = link.login ?: continue
            val key = login.id ?: login.name
            if (!seen.add(key)) continue
            val whose = if (link in c.relayLinks) "${c.relays.firstOrNull { isRelayLogin(login, it) }?.name ?: "Relay"} account" else "inbox ${c.inbox}"
            if (link.noTwoStep) {
                out += Finding(
                    if (big) Severity.HIGH else Severity.MEDIUM,
                    "${login.name}: the $whose can reset $n account${if (n == 1) "" else "s"}, but has no two-step login marked. Turn on a security key or an authenticator app there.",
                    null,
                    login.id,
                )
            }
        }
        if (c.inbox == null) {
            out += Finding(
                Severity.INFO,
                "${c.relays.joinToString { it.name }} forwards mail for $n account${if (n == 1) "" else "s"}, but SudoVault doesn't know to which inbox. " +
                    "Check the relays in the Audit tab, or add the inbox under Settings › Relays › Forwards To.",
            )
        }
    }
    return out
}

/* ------------------------------------------------------------------ two-step keys saved in the vault */

/**
 * Why [item] matters more than most, or nothing: it's the vault account itself, a relay account, an
 * inbox, or a money account. For these, a two-step key saved next to the password means one vault
 * leak gives away both.
 */
fun highValueReason(item: VaultItem, relays: List<RelayConfig>, vaultHost: String?, financial: Boolean): String? {
    if (item.type != ItemType.LOGIN) return null
    val sites = item.siteDomains()
    return when {
        vaultHost != null && registrableDomain(vaultHost) in sites || sites.any { it == "bitwarden.com" || it == "bitwarden.eu" } -> "your vault account"
        relays.any { isRelayLogin(item, it) } -> "a relay account"
        sites.any { it in MAIL_PROVIDERS } -> "a mailbox"
        financial -> "a financial account"
        else -> null
    }
}

/** The warning for an important login whose two-step key is saved here. [resets] is how many accounts it can reset, if known. */
fun keyStoredHereFinding(p: Persona?, item: VaultItem, reason: String, resets: Int?): Finding = Finding(
    if ((resets ?: 0) >= 10 || reason == "your vault account") Severity.HIGH else Severity.MEDIUM,
    "${listOfNotNull(p?.name, item.name).joinToString(" / ")}: this is $reason${resets?.let { " that can reset $it accounts" } ?: ""}, and its two-step key is stored here with its password, " +
        "so one breach of this vault gives both. Use a security key or an authenticator app outside Bitwarden for it, then remove the key here (keep Two-Step Login set).",
    p?.id,
    item.id,
)

/* ------------------------------------------------------------------ canaries */

/**
 * A trap alias (canary): made at a relay and saved only here, never given to any site. Any mail to it
 * means someone has read this vault or the relay account.
 */
@Serializable
data class Canary(val id: String, val relayId: String, val aliasId: String, val email: String, val createdAt: String)

/** A trap alias that went off: [mail] emails reached it, from [senders] if the relay says; [gone] means the relay no longer has it. */
data class CanaryAlert(val canary: Canary, val relayName: String, val mail: Int, val senders: List<String>, val gone: Boolean)

/** Trap aliases that went off at the last check: mail reached them, or they disappeared from a relay that answered. */
fun canaryAlerts(canaries: List<Canary>, relays: List<RelayConfig>, check: RelayCheck?): List<CanaryAlert> {
    check ?: return emptyList()
    return canaries.mapNotNull { c ->
        val remote: Map<String, RemoteAlias> = check.remote[c.relayId] ?: return@mapNotNull null
        val name = relays.firstOrNull { it.id == c.relayId }?.name ?: "the relay"
        val alias = remote[c.aliasId] ?: return@mapNotNull CanaryAlert(c, name, 0, emptyList(), gone = true)
        val senders = check.senders[c.relayId]?.byAlias?.get(c.aliasId).orEmpty().map { it.address }
        val mail = maxOf(alias.mailCount ?: 0, senders.size)
        if (mail > 0) CanaryAlert(c, name, mail, senders, gone = false) else null
    }
}

fun CanaryAlert.finding(): Finding = if (gone) {
    Finding(Severity.MEDIUM, "Canary ${canary.email} is gone from $relayName. If you didn't delete it there, someone else may be in your $relayName account: change its password and check its sessions.")
} else {
    Finding(
        Severity.HIGH,
        "Canary ${canary.email} at $relayName got $mail email${if (mail == 1) "" else "s"}${if (senders.isEmpty()) "" else " (from ${senders.joinToString()})"}. " +
            "It was never given to any site, so someone has seen it in this vault or in your $relayName account. " +
            "Change your Bitwarden master password and the relay's password, sign out other sessions on both, and check their recent activity.",
    )
}

/* ------------------------------------------------------------------ the same inbox behind two profiles */

/** A one-way scrambled form of an inbox address, so profiles can be compared while locked without keeping the address. */
fun inboxPrint(email: String): String = Sha1.hex("sudovault-inbox-v1|${email.trim().lowercase()}")

/**
 * Finds profiles tied together through inboxes. [forwards] maps each profile to the scrambled forms of
 * the inboxes its relays forward to; [held] maps each profile to the scrambled forms of the inboxes whose
 * logins it has. Gives back warnings.
 */
fun sharedInboxFindings(forwards: Map<String, Set<String>>, held: Map<String, Set<String>>): List<Finding> {
    val out = mutableListOf<Finding>()
    val profiles = forwards.keys.toList()
    for (i in profiles.indices) for (j in i + 1 until profiles.size) {
        val a = profiles[i]
        val b = profiles[j]
        val shared = forwards[a].orEmpty() intersect forwards[b].orEmpty()
        if (shared.isNotEmpty()) out += Finding(
            Severity.HIGH,
            "Your $a and $b profiles' relays forward to the same inbox${if (shared.size > 1) "es" else ""}. That inbox links both profiles' personas, and whoever gets into it can reset accounts in both. Give each profile its own inbox.",
        )
    }
    for ((a, fwd) in forwards) for ((b, h) in held) {
        if (a == b) continue
        if ((fwd intersect h).isNotEmpty()) out += Finding(
            Severity.HIGH,
            "Your $a profile's relays forward to an inbox whose login is kept in your $b profile. A breach of $b (or of that inbox) reaches every $a account, and the inbox links the two. Give $a an inbox of its own, kept in $a.",
        )
    }
    return out
}

/* ------------------------------------------------------------------ sign-up timing */

/** Accounts made for two personas closer together than this, from one connection, can be tied together by their timing. */
val SIGNUP_GAP: Duration = 30.minutes

/** A sign-up done since the app started (kept in memory only). [profileKey] is the risk profile; [persona] is the persona's name. */
data class SignupMoment(val profileKey: String, val personaId: String, val persona: String, val at: Instant)

/**
 * A warning when the last sign-up for another persona (in any risk profile) was within [SIGNUP_GAP]
 * of [now], unless this sign-up goes through the private-network browser ([viaTorBrowser]), which
 * uses a separate route for each site.
 */
fun timingWarning(recent: List<SignupMoment>, profileKey: String, personaId: String, now: Instant, viaTorBrowser: Boolean): String? {
    if (viaTorBrowser) return null
    val last = recent.filter { !(it.profileKey == profileKey && it.personaId == personaId) && now - it.at < SIGNUP_GAP }.maxByOrNull { it.at } ?: return null
    val mins = (now - last.at).inWholeMinutes.coerceAtLeast(0)
    return "You signed up as ${last.persona} ${if (mins < 1) "just now" else "$mins minute${if (mins == 1L) "" else "s"} ago"}. " +
        "Sites and relays can link two accounts made close together from the same connection. Wait about ${(SIGNUP_GAP - (now - last.at)).inWholeMinutes + 1} minutes, or sign up over a different connection (e.g. Tor Browser or another network)."
}
