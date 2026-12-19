package app.sudopersona.persona

import app.sudopersona.core.AppJson
import app.sudopersona.platform.Platform
import app.sudopersona.platform.SealedFiles
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer

/**
 * A risk profile is its own vault account with its own personas, so a break-in at one account
 * can't reach the others. The three [tier] profiles are always there, in order from most to least
 * tied to your real self. You can add as many extra "Other" accounts as you like.
 *
 * [key] names the profile's files on this device (account-<key>.json). It must never change.
 * [color] is the colour of the profile's dot. Two profiles are the same when their keys are.
 */
class RiskProfile(
    val key: String,
    val label: String,
    val description: String,
    val examples: String,
    val color: Long,
    val tier: Boolean = true,
    /** For an "Other" account: which tier's audit rules it follows (empty means none). Tiers follow their own. */
    val treatAs: RiskProfile? = null,
) {
    fun renamed(newLabel: String) = RiskProfile(key, newLabel, description, examples, color, tier, treatAs)

    /** The same "Other" account, now following [tier]'s audit rules (empty means none). The three tiers ignore this. */
    fun treatedAs(tier: RiskProfile?) =
        if (this.tier) this else RiskProfile(key, label, description, examples, color, false, tier?.takeIf { it.tier })

    /** Which tier's rules apply here: its own for a tier, or else the one it follows (empty means none). */
    val rules: RiskProfile? get() = if (tier) this else treatAs

    override fun equals(other: Any?) = other is RiskProfile && other.key == key
    override fun hashCode() = key.hashCode()
    override fun toString() = label

    companion object {
        val VERIFIED = RiskProfile("verified", "Verified", "Accounts in your real name", "Banking, school, government", 0xFF3FB97A)
        val ALIAS = RiskProfile("alias", "Verified Alias", "Alias emails, but your real payment or phone", "Gaming, shopping", 0xFFE0A030)
        val PSEUDONYM = RiskProfile("pseudonym", "Pseudonym", "Nothing that leads back to you", "Forums, social media", 0xFFD0507A)

        /** The three risk tiers, always shown. */
        val entries: List<RiskProfile> = listOf(VERIFIED, ALIAS, PSEUDONYM)

        /** The profile that a vault from before risk profiles turns into. */
        val LEGACY = ALIAS

        private const val OTHER_COLOR = 0xFF8A8F98

        /** An extra account that isn't one of the three tiers. */
        fun other(key: String, label: String) = RiskProfile(
            key, label,
            "Its own Bitwarden account, outside the three risk tiers",
            "Work, family, a shared vault",
            OTHER_COLOR,
            tier = false,
        )

        /** "Other N", using the smallest N not already used in [existing]. */
        fun nextOtherLabel(existing: List<RiskProfile>): String {
            val taken = existing.map { it.label }.toSet()
            return generateSequence(1) { it + 1 }.map { "Other $it" }.first { it !in taken }
        }
    }
}

/** The extra profiles (not tiers) added on this device, in the order their buttons are shown. */
object ExtraProfiles {
    private const val FILE = "profiles-extra.json"

    @Serializable
    private data class Entry(val key: String, val label: String, val treatAs: String? = null)

    private val serializer = ListSerializer(Entry.serializer())

    fun load(): List<RiskProfile> = SealedFiles.read(FILE)
        ?.let { runCatching { AppJson.decodeFromString(serializer, it) }.getOrNull() }
        .orEmpty()
        .filter { e -> e.key.isNotBlank() && RiskProfile.entries.none { it.key == e.key } }
        .distinctBy { it.key }
        // Old automatic names like "Unassigned 2" become "Other 2". Names you chose stay the same.
        .map { e ->
            RiskProfile.other(e.key, e.label.replace(Regex("^Unassigned (\\d+)$"), "Other $1"))
                .treatedAs(RiskProfile.entries.firstOrNull { it.key == e.treatAs })
        }

    fun save(profiles: List<RiskProfile>) {
        val extras = profiles.filterNot { it.tier }
        if (extras.isEmpty()) Platform.deleteFile(FILE)
        else SealedFiles.write(FILE, AppJson.encodeToString(serializer, extras.map { Entry(it.key, it.label, it.treatAs?.key) }))
    }
}

/**
 * Stops one account being used in two profiles: compares the [userId] and [email] just signed in
 * with the accounts other profiles have ([others]: profile -> (userId, email)). Gives back the
 * profile that already has it.
 */
fun profileHoldingAccount(userId: String?, email: String, others: Map<RiskProfile, Pair<String?, String>>): RiskProfile? {
    val e = email.trim().lowercase()
    return others.entries.firstOrNull { (_, acct) ->
        val (otherId, otherEmail) = acct
        (userId != null && otherId != null && userId.equals(otherId, ignoreCase = true)) ||
            (e.isNotEmpty() && otherEmail.trim().lowercase() == e)
    }?.key
}
