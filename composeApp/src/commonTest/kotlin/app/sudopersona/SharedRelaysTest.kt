package app.sudopersona

import app.sudopersona.persona.relayIdentity
import app.sudopersona.persona.sharedRelays
import app.sudopersona.relay.RelayConfig
import app.sudopersona.relay.RelayKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SharedRelaysTest {
    private fun addy(id: String, token: String, url: String = RelayKind.ADDY.defaultBaseUrl) = RelayConfig(id, RelayKind.ADDY, "Addy $id", baseUrl = url, token = token)

    @Test
    fun sameTokenInTwoProfilesIsShared() {
        val shared = sharedRelays(
            listOf(
                "Verified" to listOf(addy("a", "tok1")),
                "Pseudonym" to listOf(addy("b", " tok1 ", RelayKind.ADDY.defaultBaseUrl + "/")),
                "Verified Alias" to listOf(addy("c", "tok2")),
            ),
        )
        assertEquals(listOf("Addy a" to listOf("Verified", "Pseudonym")), shared)
    }

    @Test
    fun differentTokensOrOneProfileAreNotShared() {
        assertTrue(sharedRelays(listOf("Verified" to listOf(addy("a", "t1")), "Pseudonym" to listOf(addy("b", "t2")))).isEmpty())
        // Two relays with the same key inside one profile don't tie anything new together.
        assertTrue(sharedRelays(listOf("Verified" to listOf(addy("a", "t1"), addy("b", "t1")))).isEmpty())
    }

    @Test
    fun catchAllDomainCountsAndManualIsIgnored() {
        val catchAll = RelayConfig("x", RelayKind.CATCH_ALL, "Mine", domain = "Example.com")
        assertEquals(1, sharedRelays(listOf("Verified" to listOf(catchAll), "Pseudonym" to listOf(catchAll.copy(id = "y", domain = "example.com")))).size)
        assertNull(relayIdentity(RelayConfig("m", RelayKind.MANUAL, "Manual")))
    }
}
