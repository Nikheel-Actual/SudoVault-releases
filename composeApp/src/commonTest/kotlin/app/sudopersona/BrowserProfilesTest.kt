package app.sudopersona

import app.sudopersona.browser.ChromiumProfile
import app.sudopersona.browser.ProfileMatch
import app.sudopersona.browser.matchChromiumProfile
import app.sudopersona.browser.parseChromiumProfiles
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class BrowserProfilesTest {
    /** A cut-down browser settings file. Profiles made in the browser's menu live in folders called "Profile N". */
    private val localState = """
        {"browser":{"enabled_labs_experiments":[]},
         "profile":{"last_used":"Profile 3","info_cache":{
           "Default":{"name":"Personal","avatar_icon":"chrome://theme/IDR_PROFILE_AVATAR_26"},
           "Profile 3":{"name":"Shopping"},
           "Work":{"name":"Work"},
           "Profile 5":{"name":"Alex's 🎮"},
           "Profile 6":{}
         }}}
    """.trimIndent()

    private val profiles = parseChromiumProfiles(localState)

    @Test fun parsesFoldersAndShownNames() {
        assertEquals(
            listOf(
                ChromiumProfile("Default", "Personal"),
                ChromiumProfile("Profile 3", "Shopping"),
                ChromiumProfile("Work", "Work"),
                ChromiumProfile("Profile 5", "Alex's 🎮"),
                ChromiumProfile("Profile 6", "Profile 6"),
            ),
            profiles,
        )
        assertTrue(parseChromiumProfiles("not json").isEmpty())
        assertTrue(parseChromiumProfiles("{\"profile\":{}}").isEmpty())
    }

    @Test fun findsAProfileMadeInTheBrowserByItsShownName() {
        // Using the shown name "Shopping" as the folder would open a new, empty profile.
        assertEquals("Profile 3", (matchChromiumProfile(profiles, "Shopping") as ProfileMatch.Found).profile.dir)
        assertEquals("Profile 3", (matchChromiumProfile(profiles, "  shopping ") as ProfileMatch.Found).profile.dir)
        assertEquals("Default", (matchChromiumProfile(profiles, "Personal") as ProfileMatch.Found).profile.dir)
        assertEquals("Profile 5", (matchChromiumProfile(profiles, "alex's 🎮") as ProfileMatch.Found).profile.dir)
    }

    @Test fun findsAProfileByItsFolderName() {
        assertEquals("Profile 3", (matchChromiumProfile(profiles, "Profile 3") as ProfileMatch.Found).profile.dir)
        assertEquals("Work", (matchChromiumProfile(profiles, "work") as ProfileMatch.Found).profile.dir)
    }

    @Test fun missingNameIsReportedNotCreated() {
        assertIs<ProfileMatch.Missing>(matchChromiumProfile(profiles, "Gaming"))
        assertIs<ProfileMatch.Missing>(matchChromiumProfile(emptyList(), "Shopping"))
    }

    @Test fun nameTwoProfilesAnswerToIsAmbiguous() {
        val clash = profiles + ChromiumProfile("Profile 9", "Work")
        val m = matchChromiumProfile(clash, "Work")
        assertIs<ProfileMatch.Ambiguous>(m)
        assertEquals(setOf("Work", "Profile 9"), m.profiles.map { it.dir }.toSet())
        // A folder name that is also another profile's shown name.
        val crossed = listOf(ChromiumProfile("Profile 1", "Profile 2"), ChromiumProfile("Profile 2", "Travel"))
        assertIs<ProfileMatch.Ambiguous>(matchChromiumProfile(crossed, "Profile 2"))
    }
}
