package app.sudopersona

import app.sudopersona.bitwarden.ItemType
import app.sudopersona.bitwarden.VaultItem
import app.sudopersona.persona.AliasStatus
import app.sudopersona.persona.Fields
import app.sudopersona.persona.aliasMismatch
import app.sudopersona.persona.aliasTrackingOff
import app.sudopersona.persona.withoutAliasRecord
import app.sudopersona.persona.isManualAlias
import app.sudopersona.persona.recordedAliasEmail
import app.sudopersona.persona.trackingManualAlias
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AliasRecordTest {
    private val login = VaultItem(type = ItemType.LOGIN, name = "site", username = "a@x.com")

    @Test
    fun handTypedAliasIsItsOwnAddress() {
        val item = login.withField(Fields.EMAIL, "a@x.com").withField(Fields.RELAY, "manual").withField(Fields.ALIAS_ID, "a@x.com")
        assertTrue(item.isManualAlias())
        assertEquals("a@x.com", item.recordedAliasEmail())
        assertFalse(item.aliasMismatch())
        // The email was changed somewhere else, so the saved record is out of date.
        assertTrue(item.withField(Fields.EMAIL, "b@x.com").aliasMismatch())
        // Capital letters don't matter.
        assertFalse(item.withField(Fields.EMAIL, "A@X.com").aliasMismatch())
    }

    @Test
    fun relayAliasUsesTheRecordedAddress() {
        val item = login.withField(Fields.EMAIL, "abc@relay.me").withField(Fields.RELAY, "r1").withField(Fields.ALIAS_ID, "uuid-1")
        assertFalse(item.isManualAlias())
        assertNull(item.recordedAliasEmail(), "older relay logins have no recorded address")
        assertFalse(item.aliasMismatch())
        val recorded = item.withField(Fields.ALIAS_EMAIL, "abc@relay.me")
        assertFalse(recorded.aliasMismatch())
        assertTrue(recorded.withField(Fields.EMAIL, "me@real.com").aliasMismatch())
        assertTrue(recorded.withField(Fields.EMAIL, null).copy(username = "handle").aliasMismatch(), "email removed")
    }

    @Test
    fun trackingTheCurrentEmailClearsTheMismatch() {
        val drifted = login.withField(Fields.EMAIL, "me@real.com").withField(Fields.RELAY, "r1")
            .withField(Fields.ALIAS_ID, "uuid-1").withField(Fields.ALIAS_EMAIL, "abc@relay.me").withField(Fields.ALIAS_STATUS, "disabled")
        val fixed = drifted.trackingManualAlias("me@real.com", "2026-12-05")
        assertTrue(fixed.isManualAlias())
        assertFalse(fixed.aliasMismatch())
        assertEquals("active", fixed.field(Fields.ALIAS_STATUS))
        assertEquals("me@real.com", fixed.field(Fields.ALIAS_ID))
        // A login that never had an alias can start keeping track of one the same way.
        assertNull(login.field(Fields.ALIAS_ID))
        assertTrue(login.trackingManualAlias("a@x.com", "t").isManualAlias())
    }

    @Test
    fun stopTrackingRemovesTheRecordButKeepsTheEmail() {
        val item = login.withField(Fields.EMAIL, "me@real.com").withField(Fields.RELAY, "r1").withField(Fields.ALIAS_ID, "uuid-1")
            .withField(Fields.ALIAS_EMAIL, "abc@relay.me").withField(Fields.ALIAS_STATUS, "active").withField(Fields.ALIAS_CHANGED, "t")
        val off = item.withoutAliasRecord()
        assertTrue(off.aliasTrackingOff())
        assertEquals("me@real.com", off.field(Fields.EMAIL))
        listOf(Fields.RELAY, Fields.ALIAS_ID, Fields.ALIAS_EMAIL, Fields.ALIAS_STATUS, Fields.ALIAS_CHANGED).forEach { assertNull(off.field(it), it) }
        assertNull(AliasStatus.of(off))
        assertFalse(off.aliasMismatch())
        // Tracking again later removes the "off" mark.
        assertFalse(off.trackingManualAlias("me@real.com", "t2").aliasTrackingOff())
    }
}

class PasswordHintTest {
    @Test
    fun hintsAreOptionalAndNeverThePassword() {
        assertNull(app.sudopersona.persona.checkedPasswordHint("  ", "secret123"))
        assertEquals("usual + year", app.sudopersona.persona.checkedPasswordHint(" usual + year ", "Tr0ub4dor&3"))
        assertEquals("no password saved", app.sudopersona.persona.checkedPasswordHint("no password saved", null))
        kotlin.test.assertFailsWith<app.sudopersona.core.UserError> { app.sudopersona.persona.checkedPasswordHint("it's Hunter2!", "hunter2") }
    }
}

class TwoFactorTest {
    private val login = VaultItem(type = ItemType.LOGIN, name = "site")

    @Test
    fun markedOrKeyedLoginsCountAsTwoStep() {
        assertNull(app.sudopersona.persona.TwoFactor.best(listOf(login)))
        val sms = login.withField(Fields.TWO_FACTOR, "sms")
        assertEquals(app.sudopersona.persona.TwoFactor.SMS, app.sudopersona.persona.TwoFactor.best(listOf(login, sms)))
        // A saved two-step code key means an authenticator app is used. The strongest method wins.
        val keyed = login.copy(totp = "JBSWY3DP")
        assertEquals(app.sudopersona.persona.TwoFactor.AUTHENTICATOR, app.sudopersona.persona.TwoFactor.best(listOf(sms, keyed)))
        // Notes and cards don't count.
        assertNull(app.sudopersona.persona.TwoFactor.best(listOf(VaultItem(type = ItemType.SECURE_NOTE, name = "n").withField(Fields.TWO_FACTOR, "sms"))))
    }
}
