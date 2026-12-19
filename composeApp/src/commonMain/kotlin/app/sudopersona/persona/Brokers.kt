@file:OptIn(kotlin.time.ExperimentalTime::class)

package app.sudopersona.persona

import app.sudopersona.core.UserError
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant

/**
 * A people-search site and where to ask to be removed. The app never contacts these sites itself:
 * being removed means proving who you are on their site, so it's a checklist you go through by hand.
 */
@Serializable
data class Broker(
    val id: String,
    val name: String,
    val url: String,
    /** What the removal asks for, in a few words. */
    val needs: String = "",
    /** How many days after a removal it's worth checking again (these sites often list people again). */
    val recheckDays: Int = Brokers.RECHECK_DAYS,
    val custom: Boolean = false,
    /** Where it lists people. Empty means anywhere (sites you add yourself always show). */
    val regions: List<Region> = emptyList(),
)

/**
 * Where you live. It decides which sites are shown and which law a removal letter mentions. You pick
 * it yourself (it's never read from the device), and it's saved in the vault with the rest of the checklist.
 */
@Serializable
enum class Region(
    val label: String,
    /** The "right to be deleted" law a letter mentions, if one clearly applies. Empty means a general letter. */
    val law: String?,
    /** How long the law gives them to answer, if it sets a time limit. */
    val deadline: String? = null,
) {
    @SerialName("us") US("United States", "the privacy law of my state, including the California Consumer Privacy Act (CCPA) where it applies"),
    @SerialName("eu") EU("European Union / EEA", "Article 17 of the General Data Protection Regulation (GDPR)", "one month"),
    @SerialName("uk") UK("United Kingdom", "Article 17 of the UK General Data Protection Regulation (UK GDPR)", "one month"),
    @SerialName("br") BRAZIL("Brazil", "Article 18 of the Lei Geral de Proteção de Dados (LGPD)"),
    @SerialName("ca") CANADA("Canada", null),
    @SerialName("au") AUSTRALIA("Australia", null),
    @SerialName("other") OTHER("Somewhere Else", null),
}

object Brokers {
    /** Check a removal or a "not listed" result again after this many days. */
    const val RECHECK_DAYS = 90

    /** After this many days with no answer, it's worth asking again. */
    const val FOLLOW_UP_DAYS = 14

    /** A longer list kept by others (CC BY-NC-SA licence, so it's linked to, not built in). */
    const val MORE_BROKERS_URL = "https://github.com/yaelwrites/Big-Ass-Data-Broker-Opt-Out-List"

    /** People in California can ask every registered people-search company at once. */
    const val CALIFORNIA_DROP_URL = "https://consumer.drop.privacy.ca.gov"

    /** The kinds of real info people-search sites show. Payment cards and ID documents aren't shown. */
    fun appliesTo(kind: InfoKind): Boolean = kind in setOf(InfoKind.NAME, InfoKind.ADDRESS, InfoKind.PHONE, InfoKind.EMAIL, InfoKind.OTHER)

    /** The sites for [region]: built-in ones that list people there, plus every site you added. Empty (not picked yet) means all. */
    fun forRegion(all: List<Broker>, region: Region?): List<Broker> =
        if (region == null) all else all.filter { it.custom || it.regions.isEmpty() || region in it.regions }

    /**
     * A "please delete my data" letter to send a site (or any company) by its privacy email or form,
     * mentioning [region]'s law where one clearly applies. It only has blanks to fill: nothing of
     * yours is put in, so nothing real is copied until you type it.
     */
    fun erasureRequest(region: Region?): String {
        val law = region?.law?.let { " under $it" }.orEmpty()
        val deadline = region?.deadline?.let { ", within the $it the law allows" }.orEmpty()
        return """
            |Subject: Request to delete my personal data
            |
            |Hello,
            |
            |I am asking you to delete all personal data you hold about me$law, and to stop publishing, selling or sharing it.
            |
            |To find my records:
            |Name: [your full name]
            |[Any listing URL, past address, email or phone they show]
            |
            |Please also remove any profile pages about me, tell any company you shared my data with to delete it too, and do not collect or list my data again.
            |
            |Use these details only to handle this request. Please confirm in writing when it is done$deadline.
            |
            |Thank you,
            |[your name]
        """.trimMargin()
    }

    /** Big US people-search sites and their own removal pages. */
    val builtIn: List<Broker> = listOf(
        Broker("spokeo", "Spokeo", "https://www.spokeo.com/optout", "Your listing's URL and an email to confirm"),
        Broker("whitepages", "Whitepages", "https://www.whitepages.com/suppression_requests", "Your listing's URL and a phone that takes an automated call"),
        Broker("beenverified", "BeenVerified", "https://www.beenverified.com/app/optout/search", "Search for yourself, then confirm by email"),
        Broker("peopleconnect", "Intelius & PeopleConnect", "https://suppression.peopleconnect.us/login", "An email to confirm. Covers its sister sites too, e.g. TruthFinder and ZabaSearch"),
        Broker("mylife", "MyLife", "https://www.mylife.com/privacyrequest", "A request form; may ask for more proof"),
        Broker("radaris", "Radaris", "https://radaris.com/control-privacy", "A form for each listing; may need several tries"),
        Broker("acxiom", "Acxiom", "https://www.acxiom.com/optout/", "A form; marketing data rather than a public listing"),
        Broker("checkpeople", "CheckPeople", "https://checkpeople.com/opt-out", "Your full name and date of birth"),
        Broker("thatsthem", "That's Them", "https://thatsthem.com/optout", "A short form"),
        Broker("infotracer", "InfoTracer", "https://infotracer.com/optout/", "A form (or mail and fax)"),
        Broker("socialcatfish", "Social Catfish", "https://socialcatfish.com/opt-out/", "An email to confirm"),
        Broker("usapeoplesearch", "USA People Search", "https://www.usa-people-search.com/removal", "A short form"),
        Broker("searchpeoplefree", "SearchPeopleFree", "https://www.searchpeoplefree.com/opt-out", "A short form"),
        Broker("peoplesearchnow", "PeopleSearchNow", "https://www.peoplesearchnow.com/opt-out", "A short form"),
        Broker("veripages", "Veripages", "https://veripages.com/inner/control-privacy", "Your name and an email to confirm"),
        Broker("smartbackgroundchecks", "SmartBackgroundChecks", "https://www.smartbackgroundchecks.com/optout", "A short form"),
        Broker("zoominfo", "ZoomInfo", "https://privacyrequest.zoominfo.com/remove/verify", "An email code; mostly work contact details"),
    ).map { it.copy(regions = listOf(Region.US)) }

    const val MAX_NAME = 60
    const val MAX_NEEDS = 120

    /** Checks a site you add yourself. Anything that isn't a web page is refused. */
    fun validatedCustom(b: Broker): Broker {
        val name = b.name.trim()
        var url = b.url.trim()
        if (name.isEmpty()) throw UserError("Give the broker a name.")
        if (name.length > MAX_NAME) throw UserError("Names can be up to $MAX_NAME characters.")
        if (url.isNotEmpty() && !url.contains("://")) url = "https://$url"
        if (!Regex("^https?://[^\\s/]+\\.[^\\s]+$", RegexOption.IGNORE_CASE).matches(url)) throw UserError("Enter the opt-out page's address, e.g. https://example.com/optout.")
        return b.copy(name = name, url = url, needs = b.needs.trim().take(MAX_NEEDS), recheckDays = b.recheckDays.coerceIn(7, 365), custom = true)
    }
}

/** How far a removal has got. No record at all means it's still to do. */
@Serializable
enum class OptOutStatus(val label: String) {
    /** Sent, and waiting for the site to act. */
    @SerialName("requested") REQUESTED("Requested"),

    /** You checked and your listing is gone. */
    @SerialName("removed") REMOVED("Removed"),

    /** You searched and they don't list you. */
    @SerialName("not_listed") NOT_LISTED("Not Listed"),
}

/** One site's removal for one piece of real info. [checkedAt] is when you last looked. */
@Serializable
data class OptOut(
    val infoId: String,
    val brokerId: String,
    val status: OptOutStatus,
    val since: String,
    val checkedAt: String = since,
)

/** Why a removal needs you again. */
enum class DueReason { FOLLOW_UP, RECHECK }

data class OptOutDue(val info: RealInfo, val broker: Broker, val reason: DueReason)

/** What's due for this removal at [now], if anything. */
fun OptOut.due(broker: Broker, now: Instant): DueReason? {
    fun older(iso: String, days: Int) = runCatching { now - Instant.parse(iso) >= days.days }.getOrDefault(false)
    return when (status) {
        OptOutStatus.REQUESTED -> if (older(since, Brokers.FOLLOW_UP_DAYS)) DueReason.FOLLOW_UP else null
        OptOutStatus.REMOVED, OptOutStatus.NOT_LISTED -> if (older(checkedAt, broker.recheckDays)) DueReason.RECHECK else null
    }
}

/** When this removal is next due, as a date like 2026-12-18. Nothing if it never will be. */
fun OptOut.nextDueDate(broker: Broker): String? = runCatching {
    when (status) {
        OptOutStatus.REQUESTED -> Instant.parse(since) + Brokers.FOLLOW_UP_DAYS.days
        else -> Instant.parse(checkedAt) + broker.recheckDays.days
    }.toString().take(10)
}.getOrNull()
