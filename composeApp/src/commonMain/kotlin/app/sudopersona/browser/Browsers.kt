package app.sudopersona.browser

import app.sudopersona.core.AppJson
import app.sudopersona.core.UserError
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * Which browser to use. Each persona picks a browser for each device (your computer and phone have
 * different browsers), so the choice is saved on each device, not in the vault.
 *
 * preset: an id from [BrowserPlatform.presets] ("system" = the usual browser, "custom" = your own command)
 * profile: the browser profile's name or folder, for browsers that have profiles
 * path / args: for "custom" (computer). args may use {url} and {profile}. No shell is used.
 */
@Serializable
data class BrowserChoice(
    val preset: String = "system",
    val profile: String = "",
    val path: String = "",
    val args: String = "{url}",
    /**
     * Open in a separate browser profile the app makes and keeps just for this persona (or profile,
     * or account), with its own cookies, logins, history and add-ons. It's used instead of [profile].
     */
    val isolated: Boolean = false,
    /** Whose separate profile to open ("persona-<id>"…). Filled in when the choice is looked up, and not saved. */
    @kotlinx.serialization.Transient val isolationKey: String = "",
) {
    /** When [isolated] is on and it's known whose it is, this names the separate profile to open. */
    val separateProfile: String? get() = isolationKey.takeIf { isolated && it.isNotEmpty() }
}

data class BrowserPreset(
    val id: String,
    val label: String,
    val supportsProfiles: Boolean = false,
    val hint: String = "",
)

/** Only plain web addresses are ever given to a browser. This also stops sneaky "--setting" tricks. */
fun safeWebUrl(url: String): String {
    val u = url.trim()
    if (!Regex("^https?://[^\\s]+$", RegexOption.IGNORE_CASE).matches(u)) throw UserError("Only http(s) web addresses can be opened.")
    return u
}

/** Splits a custom command's settings into a list, filling in {url} and {profile}. No shell is used. */
fun expandArgs(template: String, url: String?, profile: String): List<String> {
    val tokens = Regex("\"([^\"]*)\"|(\\S+)").findAll(template).map { it.groupValues[1].ifEmpty { it.groupValues[2] } }.toList()
    return tokens.mapNotNull { t ->
        when {
            t == "{url}" -> url
            t.contains("{profile}") && profile.isBlank() -> null
            else -> t.replace("{profile}", profile).replace("{url}", url ?: "")
        }
    }.filter { it.isNotEmpty() }
}

/**
 * One browser profile: [dir] is its folder inside the browser's data folder ("Default",
 * "Profile 3"), and [name] is what the browser shows ("Shopping").
 */
data class ChromiumProfile(val dir: String, val name: String)

/** The profiles listed in the browser's settings file. Empty if it can't be read. */
fun parseChromiumProfiles(localState: String): List<ChromiumProfile> {
    val root = runCatching { AppJson.parseToJsonElement(localState) as? JsonObject }.getOrNull() ?: return emptyList()
    val cache = ((root["profile"] as? JsonObject)?.get("info_cache") as? JsonObject) ?: return emptyList()
    return cache.map { (dir, info) ->
        val name = ((info as? JsonObject)?.get("name") as? JsonPrimitive)?.takeIf { it.isString }?.content?.takeIf { it.isNotBlank() }
        ChromiumProfile(dir, name ?: dir)
    }
}

/** What a typed profile name points to in the browser. */
sealed interface ProfileMatch {
    data class Found(val profile: ChromiumProfile) : ProfileMatch
    /** More than one profile matches the name (by shown name or folder). */
    data class Ambiguous(val profiles: List<ChromiumProfile>) : ProfileMatch
    data object Missing : ProfileMatch
}

/**
 * Finds the profile [wanted] means. Capital letters don't matter. Profiles made in the browser's own
 * menu live in folders like "Profile 3" but show the name you gave them, so the shown name is checked
 * first and the folder name second. If two profiles match, it's [ProfileMatch.Ambiguous], so the
 * wrong one is never opened.
 */
fun matchChromiumProfile(profiles: List<ChromiumProfile>, wanted: String): ProfileMatch {
    val w = wanted.trim()
    val hits = profiles.filter { it.name.equals(w, ignoreCase = true) || it.dir.equals(w, ignoreCase = true) }
    return when {
        hits.size > 1 -> ProfileMatch.Ambiguous(hits)
        hits.size == 1 -> ProfileMatch.Found(hits.single())
        else -> ProfileMatch.Missing
    }
}

/** Each kind of device's own list of browsers, and how it opens them. */
expect object BrowserPlatform {
    val presets: List<BrowserPreset>

    /** Says yes if this choice works on this device (the browser is installed, the path is there). */
    fun isAvailable(choice: BrowserChoice): Boolean

    /** Opens [url] (or just the browser or profile, if there's no address) with [choice]. Stops with a UserError if it can't. */
    fun open(url: String?, choice: BrowserChoice)
}
