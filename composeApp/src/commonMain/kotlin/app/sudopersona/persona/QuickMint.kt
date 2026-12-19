package app.sudopersona.persona

import app.sudopersona.bitwarden.ItemType
import app.sudopersona.bitwarden.VaultItem
import app.sudopersona.core.hostOf

/*
 * Make a new identity right where you sign up, in one step: find (or make) the site's account in
 * a persona's profile, make a new alias with its relay, make a password, and save the login.
 * The computer shortcut and the phone autofill both use this.
 */

/** Where the last identity was made, so the next one starts there too. */
data class MintTarget(val personaId: String, val profileId: String)

/** A login made by [PersonaService.mintIdentity]. */
data class MintedIdentity(
    val item: VaultItem,
    val email: String,
    val password: String,
    val persona: Persona,
    val profile: Profile,
    val account: Account,
    /** A username in the persona's style ([CoverIdentity.suggestUsername]), saved on the login. Empty if none was asked for. */
    val username: String? = null,
    /** The persona's cover identity, so its name and birthday can be copied or filled in too. */
    val cover: CoverIdentity? = null,
    /** Yes if the account was made just now for this site; no if the login was added to an account that was already there. */
    val newAccount: Boolean,
)

/** The account in [profile] for [host]'s site (the same main web address), if there is one. */
fun accountForSite(profile: Profile, host: String): Account? {
    val key = registrableDomain(host)
    return profile.accounts.firstOrNull { a -> a.website.isNotBlank() && hostOf(a.website)?.let(::registrableDomain) == key }
}

/** A name for a new account on [host], like "signup.xbox.com" → "Xbox". It's never the same as another account's name in [profile]. */
fun accountNameForSite(profile: Profile, host: String): String {
    val base = cleanName(registrableDomain(host).substringBefore('.').replaceFirstChar { it.uppercase() }, 54)
    return uniqueName(base, profile.accounts.map { it.name.lowercase() }.toMutableSet())
}

/** Says yes when a saved login belongs to [host]'s site (the same main web address). */
fun VaultItem.matchesSite(host: String): Boolean {
    if (type != ItemType.LOGIN) return false
    val key = registrableDomain(host)
    return uris.any { u -> hostOf(u)?.let(::registrableDomain) == key }
}

/** Says yes when a saved login is for the phone app [packageName] (saved as androidapp://…). */
fun VaultItem.matchesApp(packageName: String): Boolean =
    type == ItemType.LOGIN && uris.any { it.trim().equals("androidapp://$packageName", ignoreCase = true) }

/** If the text looks like a web address, gives back its website (used to fill in the site from the clipboard). */
fun siteFromText(text: String?): String? {
    val t = text?.trim()?.takeIf { it.length in 4..2048 && !it.contains(' ') && !it.contains('\n') && !it.contains('@') } ?: return null
    return runCatching { app.sudopersona.core.normalizeSite(t).host }.getOrNull()
}
