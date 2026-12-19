package app.sudopersona

import app.sudopersona.bitwarden.ItemType
import app.sudopersona.bitwarden.VaultItem
import app.sudopersona.browser.BrowserChoice
import app.sudopersona.core.AppJson
import app.sudopersona.persona.ExposureChecker
import app.sudopersona.persona.Fields
import app.sudopersona.persona.ProfileState
import app.sudopersona.persona.usesPasskey
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PasskeysTest {
    @Test fun parsesThePasskeysDirectory() {
        val json = """{"example.com": {"passwordless": "allowed", "mfa": "allowed", "documentation": "https://x"},
            "www.second.org": {"mfa": "allowed"}, "nothing.net": {"notes": "planned"}, "bad": {}}"""
        val sites = ExposureChecker.parsePasskeyDirectory(json)
        assertEquals(setOf("example.com", "second.org"), sites.keys)
        assertTrue(sites.getValue("example.com").passwordless)
        assertFalse(sites.getValue("second.org").passwordless)
        assertEquals("example.com", ExposureChecker.listedSite("login.example.com", sites.keys))
        assertTrue(ExposureChecker.parsePasskeyDirectory("not json").isEmpty())
    }

    @Test fun knowsWhenALoginAlreadyHasAPasskey() {
        val plain = VaultItem(type = ItemType.LOGIN, name = "x")
        assertFalse(plain.usesPasskey())
        assertTrue(plain.copy(readOnlyReason = "it has a passkey.").usesPasskey())
        assertTrue(plain.withField(Fields.PASSKEY, "elsewhere").usesPasskey())
    }

    @Test fun torAndSeparateProfileSettingsSurviveARoundTrip() {
        val s = ProfileState(tor = true, torPort = 9050)
        assertEquals(s, AppJson.decodeFromString(ProfileState.serializer(), AppJson.encodeToString(ProfileState.serializer(), s)))
        assertFalse(AppJson.decodeFromString(ProfileState.serializer(), "{}").tor)
        // The worked-out folder isn't saved, so a choice can never point at another profile's folder.
        val c = BrowserChoice("firefox", isolated = true, isolationKey = "persona-1")
        val back = AppJson.decodeFromString(BrowserChoice.serializer(), AppJson.encodeToString(BrowserChoice.serializer(), c))
        assertTrue(back.isolated)
        assertNull(back.separateProfile)
        assertEquals("persona-1", c.separateProfile)
    }
}
