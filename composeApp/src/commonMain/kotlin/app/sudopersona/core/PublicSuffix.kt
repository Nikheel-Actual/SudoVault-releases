package app.sudopersona.core

/**
 * Works out where a website's name ends, using the built-in list of web address endings (see
 * data/publicsuffix). "bbc.co.uk" and "you.example.io" are sites of their own, while
 * "login.xbox.com" belongs to "xbox.com". The list's rules are followed exactly: the longest
 * matching rule wins, "*." matches any one part, "!" rules beat everything, and an ending that
 * isn't listed counts as one part. Shared hosting endings are included too, so one person's page
 * can't pass for someone else's.
 */
object PublicSuffix {
    private class Rules(val exact: Set<String>, val wildcard: Set<String>, val exception: Set<String>)

    private val rules: Rules by lazy {
        val exact = HashSet<String>(PublicSuffixData.RULE_COUNT * 2)
        val wildcard = HashSet<String>()
        val exception = HashSet<String>()
        for (r in PublicSuffixData.rules().split('\n')) when {
            r.startsWith("!") -> exception += r.substring(1)
            r.startsWith("*.") -> wildcard += r.substring(2)
            r.isNotEmpty() -> exact += r
        }
        Rules(exact, wildcard, exception)
    }

    /** The ending of [host] ("co.uk" for "news.bbc.co.uk"). [host] must be in small, plain letters. */
    fun suffixOf(host: String): String {
        val labels = host.split('.')
        val r = rules
        // For a "!" rule, the ending is the rule without its first part (!www.ck → ck).
        for (i in labels.indices) {
            if (labels.subList(i, labels.size).joinToString(".") in r.exception) return labels.subList(i + 1, labels.size).joinToString(".")
        }
        // Otherwise use the longest matching rule. Looking from the left finds it first.
        for (i in labels.indices) {
            val rest = labels.subList(i, labels.size).joinToString(".")
            if (i > 0 && rest in r.wildcard) return labels.subList(i - 1, labels.size).joinToString(".")
            if (rest in r.exact) return rest
        }
        return labels.last() // the rule used when nothing else matches
    }

    /**
     * [host] and each shorter name above it, down to its main web address and no further:
     * "a.b.example.co.uk" → a.b.example.co.uk, b.example.co.uk, example.co.uk. It never gives just
     * "co.uk", so a list entry for a shared ending can't count for every page under it.
     */
    fun hostAndParents(host: String): List<String> {
        val h = host.trim().trimEnd('.').lowercase().removePrefix("www.")
        val site = registrableDomain(h)
        val out = mutableListOf(h)
        var cur = h
        while (cur != site && cur.length > site.length && '.' in cur) {
            cur = cur.substringAfter('.')
            out += cur
        }
        return out
    }

    /**
     * The main web address of [host]: its ending plus one more part ("account.xbox.com" →
     * "xbox.com"; "bbc.co.uk" and "you.example.io" stay as they are). A name that is only an ending,
     * a number address or one word comes back the same (in small letters, without "www.").
     */
    fun registrableDomain(host: String): String {
        val h = host.trim().trimEnd('.').lowercase().removePrefix("www.")
        val labels = h.split('.')
        if (labels.size < 2 || labels.any { it.isEmpty() } || labels.all { it.toIntOrNull() != null } || ':' in h) return h
        val suffix = suffixOf(h)
        if (suffix == h) return h
        val suffixLabels = suffix.count { it == '.' } + 1
        return labels.takeLast(suffixLabels + 1).joinToString(".")
    }
}
