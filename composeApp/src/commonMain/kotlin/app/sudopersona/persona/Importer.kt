package app.sudopersona.persona

import app.sudopersona.bitwarden.ItemType
import app.sudopersona.bitwarden.VaultItem
import app.sudopersona.bitwarden.VaultSnapshot
import app.sudopersona.core.hostOf

/*
 * Import: turns vault logins the app doesn't look after yet into personas, profiles and accounts,
 * one vault folder at a time. This part only makes the plan and changes nothing.
 * PersonaService.importFolders does the actual moving.
 */

/** The name shown for items that aren't in any vault folder. */
const val NO_FOLDER = "No Folder"

/** One vault folder (or [NO_FOLDER]) with items the app doesn't look after yet. */
data class ImportSource(val folderId: String?, val folderName: String, val items: List<VaultItem>) {
    val logins: Int get() = items.count { it.type == ItemType.LOGIN }
}

/**
 * Where a folder goes. [persona] is matched by name to a persona that's already there (capital
 * letters don't matter), or else a new one is made. [profile] works the same way inside it. Each
 * website in the folder becomes an account in that profile.
 */
data class ImportTarget(val include: Boolean, val persona: String, val profile: String)

/** One account the import will make (or add to), with the items it gets. */
data class PlannedAccount(val name: String, val website: String, val items: List<VaultItem>)

/** What happened: how many of each, plus one line for each item or folder that failed (the rest kept going). */
data class ImportReport(val personas: Int, val profiles: Int, val accounts: Int, val items: Int, val failed: List<String>)

/** The account name for a folder's cards, identities and notes that don't match any website. */
internal const val OTHER_ITEMS = "Other Items"

/**
 * The folders (plus "No Folder") with items to import: items not in the app's folders, not already
 * marked with a persona, and not the app's own settings notes. The biggest folders come first.
 */
fun importSources(snap: VaultSnapshot, personas: List<Persona>): List<ImportSource> {
    val owned = ownedFolderNames(personas).flatMap { snap.folderIds(it) }.toSet()
    val personaIds = personas.map { it.id }.toSet()
    val candidates = snap.items.filter { item ->
        val folder = item.folderId?.let { snap.folders[it] }
        item.folderId !in owned &&
            (folder == null || !isSudoVaultFolder(folder)) &&
            item.field(Fields.PERSONA) !in personaIds &&
            !(item.type == ItemType.SECURE_NOTE && item.name.startsWith("SudoPersona/"))
    }
    return candidates
        .groupBy { it.folderId?.takeIf { id -> snap.folders.containsKey(id) } }
        .map { (id, items) -> ImportSource(id, id?.let { snap.folders.getValue(it) } ?: NO_FOLDER, items) }
        .sortedWith(compareBy({ it.folderId == null }, { -it.items.size }, { it.folderName.lowercase() }))
}

private fun isSudoVaultFolder(name: String) = name.equals("SudoPersona", ignoreCase = true) || name.startsWith("SudoPersona/", ignoreCase = true)

/**
 * Where a folder goes at first: its top name becomes the persona (one with that name is reused),
 * and the rest of its path becomes the profile, like "Gaming/Consoles" → Gaming › Consoles.
 * A top-level folder becomes a profile with the same name. "No Folder" goes to Imported › Unsorted.
 */
fun defaultImportTarget(source: ImportSource, personas: List<Persona>): ImportTarget {
    if (source.folderId == null) return ImportTarget(include = true, persona = "Imported", profile = "Unsorted")
    val parts = source.folderName.split('/').map { it.trim() }.filter { it.isNotEmpty() }
    val top = cleanName(parts.firstOrNull() ?: source.folderName, 40)
    val persona = personas.firstOrNull { it.name.equals(top, ignoreCase = true) }?.name
        ?: if (top.equals(RESERVED_PERSONA_NAME, ignoreCase = true)) "$top (Imported)" else top
    val profile = cleanName(parts.drop(1).joinToString(" - ").ifEmpty { top }, 60)
    return ImportTarget(include = true, persona = persona, profile = profile)
}

/**
 * Works out the accounts for one folder's items. Logins are grouped by website (sign-in addresses
 * like login.example.com join example.com). Other items join the account whose name they mention
 * (like "Xbox recovery codes" → Xbox), or else [OTHER_ITEMS].
 */
fun planAccounts(items: List<VaultItem>): List<PlannedAccount> {
    val logins = items.filter { it.type == ItemType.LOGIN }
    val groups = logins.groupBy { login -> siteKey(login)?.let { "site:$it" } ?: "name:${login.name.trim().lowercase()}" }
    val used = mutableSetOf<String>()
    val accounts = groups.map { (key, list) ->
        val site = key.removePrefix("site:").takeIf { key.startsWith("site:") }
        val name = uniqueName(accountName(list, site), used)
        PlannedAccount(name, site.orEmpty(), list)
    }.toMutableList()

    val others = items.filter { it.type != ItemType.LOGIN }
    val byLongestName = accounts.indices.sortedByDescending { accounts[it].name.length }
    val leftovers = mutableListOf<VaultItem>()
    for (item in others) {
        val n = item.name.lowercase()
        val i = byLongestName.firstOrNull { accounts[it].name.length >= 3 && n.contains(accounts[it].name.lowercase()) }
        if (i != null) accounts[i] = accounts[i].copy(items = accounts[i].items + item) else leftovers += item
    }
    if (leftovers.isNotEmpty()) accounts += PlannedAccount(uniqueName(OTHER_ITEMS, used), "", leftovers)
    return accounts.sortedWith(compareBy({ it.name == OTHER_ITEMS }, { it.name.lowercase() }))
}

/** The main web address of a login's first website: "account.xbox.com" → "xbox.com", and "bbc.co.uk" stays. */
internal fun siteKey(login: VaultItem): String? = login.uris.firstNotNullOfOrNull { hostOf(it) }?.let(::registrableDomain)

/** The main web address of a site name, using the built-in list of endings: "account.xbox.com" → "xbox.com", and "bbc.co.uk" stays. */
fun registrableDomain(host: String): String = app.sudopersona.core.PublicSuffix.registrableDomain(host)

/** The name most of the group's logins use. If that's just a web address, the site's name is used instead ("xbox.com" → "Xbox"). */
private fun accountName(logins: List<VaultItem>, site: String?): String {
    val common = logins.map { it.name.trim() }.filter { it.isNotEmpty() }.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key
    val looksLikeAddress = common == null || (!common.contains(' ') && common.contains('.'))
    val name = if (looksLikeAddress && site != null) site.substringBefore('.').replaceFirstChar { it.uppercase() } else common ?: "Untitled"
    return cleanName(name, 60)
}

/** A name that's safe for the vault: no slashes, no extra spaces, at most [max] characters, and never empty. */
internal fun cleanName(name: String, max: Int): String =
    name.replace('/', '-').replace('\\', '-').trim().take(max).trim().ifEmpty { "Untitled" }

/** Gives [name], or "[name] (2)", "(3)"… if it's already in [used] (capital letters don't matter), and adds the result to [used]. */
internal fun uniqueName(name: String, used: MutableSet<String>): String {
    var candidate = name
    var n = 2
    while (candidate.lowercase() in used) candidate = "${name.take(54)} ($n)".also { n++ }
    used += candidate.lowercase()
    return candidate
}
