package app.sudopersona

import app.sudopersona.bitwarden.ItemType
import app.sudopersona.bitwarden.VaultItem
import app.sudopersona.persona.Account
import app.sudopersona.persona.FieldInfo
import app.sudopersona.persona.FieldKind
import app.sudopersona.persona.FillData
import app.sudopersona.persona.Profile
import app.sudopersona.persona.accountForSite
import app.sudopersona.persona.accountNameForSite
import app.sudopersona.persona.classifyField
import app.sudopersona.persona.fillValues
import app.sudopersona.persona.matchesApp
import app.sudopersona.persona.matchesSite
import app.sudopersona.persona.registrableDomain
import app.sudopersona.persona.siteFromText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class QuickMintTest {
    private val gaming = Profile(
        id = "g",
        name = "Gaming",
        accounts = listOf(Account("a1", "Xbox Live", website = "xbox.com"), Account("a2", "Steam", website = "")),
    )

    @Test
    fun findsTheAccountForASiteBySiteNotSubdomain() {
        assertEquals("a1", accountForSite(gaming, "signup.live.xbox.com")?.id)
        assertEquals("a1", accountForSite(gaming, "xbox.com")?.id)
        assertNull(accountForSite(gaming, "xbox.co.uk"))
        assertNull(accountForSite(gaming, "steampowered.com"), "an account without a website never matches")
    }

    @Test
    fun newAccountNamesComeFromTheSiteAndStayUnique() {
        assertEquals("Instagram", accountNameForSite(gaming, "www.instagram.com"))
        assertEquals("Bbc", accountNameForSite(gaming, "account.bbc.co.uk"))
        assertEquals("Steam (2)", accountNameForSite(gaming, "store.steam.com"))
    }

    @Test
    fun registrableDomainKeepsTwoPartSuffixes() {
        assertEquals("xbox.com", registrableDomain("www.login.live.xbox.com"))
        assertEquals("bbc.co.uk", registrableDomain("account.bbc.co.uk"))
        assertEquals("example.org", registrableDomain("EXAMPLE.org"))
    }

    @Test
    fun savedLoginsMatchSiteOrApp() {
        val web = VaultItem(type = ItemType.LOGIN, name = "Xbox", uris = listOf("https://account.xbox.com/login"))
        assertTrue(web.matchesSite("signup.xbox.com"))
        assertFalse(web.matchesSite("xbox.com.evil.net"))
        val app = VaultItem(type = ItemType.LOGIN, name = "Insta", uris = listOf("androidapp://com.instagram.android"))
        assertTrue(app.matchesApp("com.instagram.android"))
        assertFalse(app.matchesApp("com.instagram"))
        assertFalse(VaultItem(type = ItemType.SECURE_NOTE, name = "n", uris = listOf("https://xbox.com")).matchesSite("xbox.com"))
    }

    @Test
    fun clipboardTextBecomesASiteOnlyWhenItLooksLikeOne() {
        assertEquals("instagram.com", siteFromText("https://www.instagram.com/accounts/emailsignup/"))
        assertEquals("xbox.com", siteFromText("  xbox.com "))
        assertNull(siteFromText("john@example.com"))
        assertNull(siteFromText("a sentence with words"))
        assertNull(siteFromText("hunter2"))
        assertNull(siteFromText(null))
    }

    @Test
    fun classifiesFieldsFromHintsHtmlAndInputType() {
        assertEquals(FieldKind.EMAIL, classifyField(FieldInfo(hints = listOf("emailAddress"))))
        assertEquals(FieldKind.PASSWORD, classifyField(FieldInfo(htmlType = "password")))
        assertEquals(FieldKind.PASSWORD, classifyField(FieldInfo(autocomplete = "new-password")))
        assertEquals(FieldKind.USERNAME, classifyField(FieldInfo(autocomplete = "username")))
        assertEquals(FieldKind.EMAIL, classifyField(FieldInfo(htmlType = "email", name = "user")))
        assertEquals(FieldKind.PASSWORD, classifyField(FieldInfo(inputType = 0x81))) // a text box for a password
        assertEquals(FieldKind.EMAIL, classifyField(FieldInfo(inputType = 0x21))) // a text box for an email address
        assertEquals(FieldKind.USERNAME, classifyField(FieldInfo(name = "login_id")))
        assertEquals(FieldKind.EMAIL, classifyField(FieldInfo(placeholder = "Your e-mail")))
    }

    @Test
    fun leavesCodesSearchAndOtherFieldsAlone() {
        assertNull(classifyField(FieldInfo(autocomplete = "one-time-code", name = "password")))
        assertNull(classifyField(FieldInfo(htmlType = "search", name = "user search")))
        assertNull(classifyField(FieldInfo(htmlType = "hidden", name = "password")))
        assertNull(classifyField(FieldInfo(autocomplete = "tel", name = "username")), "a known non-login field")
        assertEquals(FieldKind.FIRST_NAME, classifyField(FieldInfo(autocomplete = "given-name", name = "username")), "the explicit autocomplete wins")
        assertNull(classifyField(FieldInfo(name = "passport_number")))
        assertNull(classifyField(FieldInfo(inputType = 0x12))) // a number-only password box (a PIN)
        assertNull(classifyField(FieldInfo()))
    }

    @Test
    fun signupFormGetsAliasInEmailAndPasswordInBothBoxes() {
        val form = listOf(FieldKind.USERNAME, FieldKind.EMAIL, FieldKind.PASSWORD, FieldKind.PASSWORD, null)
        val v = fillValues(form, email = "x7k2@alias.example", username = null, password = "pw")
        assertEquals(mapOf(1 to "x7k2@alias.example", 2 to "pw", 3 to "pw"), v, "the display-name box is left for the user")
    }

    @Test
    fun usernameBoxGetsTheEmailWhenTheFormHasNoEmailBox() {
        val v = fillValues(listOf(FieldKind.USERNAME, FieldKind.PASSWORD), email = "a@b.example", username = null, password = "pw")
        assertEquals(mapOf(0 to "a@b.example", 1 to "pw"), v)
        val saved = fillValues(listOf(FieldKind.USERNAME, FieldKind.PASSWORD), email = "a@b.example", username = "johnny", password = "pw")
        assertEquals("johnny", saved[0])
    }

    @Test
    fun nameFieldsAreRecognised() {
        assertEquals(FieldKind.FIRST_NAME, classifyField(FieldInfo(autocomplete = "given-name")))
        assertEquals(FieldKind.LAST_NAME, classifyField(FieldInfo(hints = listOf("personFamilyName"))))
        assertEquals(FieldKind.FULL_NAME, classifyField(FieldInfo(autocomplete = "name")))
        assertEquals(FieldKind.FIRST_NAME, classifyField(FieldInfo(name = "first_name")))
        assertEquals(FieldKind.LAST_NAME, classifyField(FieldInfo(placeholder = "Surname")))
        assertEquals(FieldKind.FULL_NAME, classifyField(FieldInfo(placeholder = "Full name")))
        assertEquals(FieldKind.USERNAME, classifyField(FieldInfo(name = "username")), "username isn't a name box")
        assertEquals(FieldKind.USERNAME, classifyField(FieldInfo(hints = listOf("newUsername"))))
    }

    @Test
    fun aNewIdentityFillsNamesAndUsername() {
        val kinds = listOf(FieldKind.FIRST_NAME, FieldKind.LAST_NAME, FieldKind.FULL_NAME, FieldKind.EMAIL, FieldKind.USERNAME, FieldKind.PASSWORD)
        val v = fillValues(kinds, FillData("a@b.example", "janesmith42", "pw", "Jane", "Smith"))
        assertEquals(mapOf(0 to "Jane", 1 to "Smith", 2 to "Jane Smith", 3 to "a@b.example", 4 to "janesmith42", 5 to "pw"), v)
        val noCover = fillValues(kinds, FillData("a@b.example", null, "pw"))
        assertEquals(setOf(3, 5), noCover.keys, "no cover identity: name boxes are left alone")
    }
}
