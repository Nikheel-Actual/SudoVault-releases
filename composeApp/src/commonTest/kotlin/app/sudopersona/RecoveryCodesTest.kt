package app.sudopersona

import app.sudopersona.bitwarden.ItemType
import app.sudopersona.bitwarden.VaultItem
import app.sudopersona.persona.RecoveryCodes
import app.sudopersona.persona.isRecoveryCodes
import app.sudopersona.persona.recoveryCodes
import app.sudopersona.persona.unusedRecoveryCodes
import app.sudopersona.persona.usedRecoveryCodes
import app.sudopersona.persona.withRecoveryCodeUsed
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RecoveryCodesTest {
    @Test
    fun newItemIsAMarkedSecureNote() {
        val item = RecoveryCodes.new()
        assertEquals(ItemType.SECURE_NOTE, item.type)
        assertTrue(item.isRecoveryCodes())
        assertFalse(VaultItem(type = ItemType.SECURE_NOTE, name = "Plain note").isRecoveryCodes())
    }

    @Test
    fun pastedCodesAreCleanedUp() {
        val item = RecoveryCodes.new().copy(notes = "1. abcd-efgh\n2) ijkl-mnop\n\n  qrst-uvwx  \nabcd-efgh\n1234 5678")
        assertEquals(listOf("abcd-efgh", "ijkl-mnop", "qrst-uvwx", "1234 5678"), item.recoveryCodes())
    }

    @Test
    fun usedCodesAreTrackedNotDeleted() {
        var item = RecoveryCodes.new().copy(notes = "aaa\nbbb\nccc")
        item = item.withRecoveryCodeUsed("bbb", true)
        assertEquals(setOf("bbb"), item.usedRecoveryCodes())
        assertEquals(listOf("aaa", "ccc"), item.unusedRecoveryCodes())
        assertEquals(3, item.recoveryCodes().size)
        item = item.withRecoveryCodeUsed("bbb", false)
        assertTrue(item.usedRecoveryCodes().isEmpty())
        assertNull(item.field(RecoveryCodes.USED_FIELD), "no empty field left behind")
        // When old codes are swapped for new ones, the old ones leave the used list.
        item = item.withRecoveryCodeUsed("aaa", true).copy(notes = "new1\nnew2").withRecoveryCodeUsed("new1", true)
        assertEquals(setOf("new1"), item.usedRecoveryCodes())
    }
}
