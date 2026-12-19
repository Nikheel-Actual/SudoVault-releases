package app.sudopersona.persona

import app.sudopersona.bitwarden.VaultItem
import app.sudopersona.core.hostOf

/**
 * One search result: a persona, a profile in it, an account in a profile, or an item
 * (in [account], or straight in the persona when [account] is empty).
 */
data class SearchHit(val persona: Persona, val profile: Profile?, val account: Account?, val item: VaultItem?) {
    val title: String get() = item?.name ?: account?.name ?: profile?.name ?: persona.name
}

/**
 * Searches personas, profiles, accounts and items on this device (nothing is sent anywhere). Every
 * word you type must be found somewhere in the result: names, websites, usernames, email aliases,
 * or names on cards and identities. Capital letters don't matter. Notes are only searched for items
 * that don't ask for the master password, since those notes stay hidden until you type it.
 * Results whose name matches come first.
 */
fun searchVault(
    personas: List<Persona>,
    itemsFor: (Persona, Account) -> List<VaultItem>,
    personaLevelItems: (Persona) -> List<VaultItem>,
    query: String,
    limit: Int = 100,
): List<SearchHit> {
    val words = query.lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
    if (words.isEmpty()) return emptyList()
    val scored = mutableListOf<Pair<Int, SearchHit>>()
    fun consider(hit: SearchHit, name: String, vararg more: String?) {
        val hay = (listOf(name) + more.filterNotNull()).joinToString("\n").lowercase()
        if (words.all { it in hay }) {
            val n = name.lowercase()
            val rank = when {
                n.startsWith(words.first()) -> 0
                words.all { it in n } -> 1
                else -> 2
            }
            scored += rank to hit
        }
    }
    for (p in personas) {
        consider(SearchHit(p, null, null, null), p.name)
        for (pr in p.profiles) {
            consider(SearchHit(p, pr, null, null), pr.name, p.name)
            for (a in pr.accounts) {
                consider(SearchHit(p, pr, a, null), a.name, a.website, pr.name, p.name)
                itemsFor(p, a).forEach { consider(SearchHit(p, pr, a, it), it.name, *itemText(it), a.name, pr.name, p.name) }
            }
        }
        personaLevelItems(p).forEach { consider(SearchHit(p, null, null, it), it.name, *itemText(it), p.name) }
    }
    return scored.sortedWith(compareBy({ it.first }, { it.second.title.lowercase() })).map { it.second }.distinct().take(limit)
}

private fun itemText(i: VaultItem): Array<String?> = arrayOf(
    i.username,
    i.loginEmail(),
    *i.uris.flatMap { listOf(it, hostOf(it)) }.toTypedArray(),
    i.card?.cardholderName,
    i.card?.brand,
    i.identity?.let { listOfNotNull(it.firstName, it.lastName, it.company, it.email).joinToString(" ") },
    i.notes.takeUnless { i.reprompt },
)
