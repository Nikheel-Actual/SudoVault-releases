package app.sudopersona

import app.sudopersona.platform.SecretBox
import app.sudopersona.platform.isSealed
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SecretBoxTest {
    private val windows = System.getProperty("os.name").lowercase().contains("win")

    @Test
    fun sealsAndOpensOnWindows() {
        if (!windows) return // Mac and Linux need a real password keyring running
        val token = "refresh-token-éü-" + "x".repeat(500)
        val sealed = SecretBox.seal(token)!!
        assertTrue(isSealed(sealed))
        assertTrue(!sealed.contains("refresh-token"))
        assertNotEquals(sealed, SecretBox.seal(token)) // new random bytes every time
        assertEquals(token, SecretBox.open(sealed))
    }

    @Test
    fun tamperedOrForeignBlobsDontOpen() {
        if (!windows) return
        val sealed = SecretBox.seal("abc")!!
        val prefix = sealed.substringBeforeLast(':') + ":"
        val bytes = java.util.Base64.getDecoder().decode(sealed.substringAfterLast(':'))
        // Change a few bytes near the end, where the locked data and its seal are. Opening it must then fail.
        for (i in listOf(bytes.size - 1, bytes.size - 40, bytes.size - 80)) {
            val bad = bytes.copyOf().also { it[i] = (it[i].toInt() xor 0x55).toByte() }
            assertNull(SecretBox.open(prefix + java.util.Base64.getEncoder().encodeToString(bad)), "byte $i")
        }
        assertNull(SecretBox.open("sv1:unknown:AAAA"))
    }
}
