package app.sudopersona

import app.sudopersona.bitwarden.ItemType
import app.sudopersona.bitwarden.VaultItem
import app.sudopersona.core.PublicSuffix
import app.sudopersona.persona.ExposureChecker
import app.sudopersona.persona.matchesSite
import app.sudopersona.persona.registrableDomain
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PublicSuffixTest {
    @Test fun followsTheList() {
        assertEquals("xbox.com", registrableDomain("www.login.live.xbox.com"))
        assertEquals("bbc.co.uk", registrableDomain("account.bbc.co.uk"))
        // Endings a simple guess gets wrong: three-letter country endings and long ones.
        assertEquals("example.com.br", registrableDomain("shop.example.com.br"))
        assertEquals("city.kawasaki.jp", registrableDomain("www.city.kawasaki.jp")) // exception rule
        assertEquals("a.example.nom.br", registrableDomain("www.a.example.nom.br")) // *.nom.br: example.nom.br is itself an ending
        assertEquals("example.gov.uk", registrableDomain("x.example.gov.uk"))
        // Shared hosting endings: each person's page counts as its own site.
        assertEquals("alice.github.io", registrableDomain("alice.github.io"))
        assertEquals("bob.blogspot.com", registrableDomain("www.bob.blogspot.com"))
        // A "*.ck" rule: the ending is two parts long.
        assertEquals("shop.foo.ck", registrableDomain("a.shop.foo.ck"))
        // Just an ending, a number address, and an ending nobody knows.
        assertEquals("co.uk", registrableDomain("co.uk"))
        assertEquals("192.168.1.1", registrableDomain("192.168.1.1"))
        assertEquals("example.unknowntld", registrableDomain("www.example.unknowntld"))
        assertEquals("co.uk", PublicSuffix.suffixOf("bbc.co.uk"))
    }

    @Test fun lookalikesOnSharedEndingsDontMatch() {
        val alice = VaultItem(type = ItemType.LOGIN, name = "Blog", uris = listOf("https://alice.github.io/admin"))
        assertTrue(alice.matchesSite("alice.github.io"))
        assertFalse(alice.matchesSite("mallory.github.io"))
        val shop = VaultItem(type = ItemType.LOGIN, name = "Shop", uris = listOf("https://mystore.myshopify.com"))
        assertFalse(shop.matchesSite("evilstore.myshopify.com"))
    }

    @Test fun directoryLookupsStopAtTheSite() {
        val listed = setOf("example.com", "github.io")
        assertEquals("example.com", ExposureChecker.listedSite("login.example.com", listed))
        // A list entry for a shared ending doesn't count for every page under it.
        assertNull(ExposureChecker.listedSite("mallory.github.io", listed))
        assertEquals(listOf("a.b.example.co.uk", "b.example.co.uk", "example.co.uk"), PublicSuffix.hostAndParents("a.b.example.co.uk"))
    }
}
