package app.sudopersona

import app.sudopersona.bitwarden.CardData
import app.sudopersona.bitwarden.FieldType
import app.sudopersona.bitwarden.IdentityData
import app.sudopersona.bitwarden.ItemField
import app.sudopersona.bitwarden.ItemType
import app.sudopersona.bitwarden.KdfConfig
import app.sudopersona.bitwarden.PassphraseOptions
import app.sudopersona.bitwarden.PasswordOptions
import app.sudopersona.bitwarden.UsernameOptions
import app.sudopersona.bitwarden.VaultItem
import app.sudopersona.sdk.SdkVaultCore
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Tests that lock and unlock real data with the real vault library (made by
 * scripts/build-sdk.sh), with no network, using a public made-up test account.
 */
class SdkRoundTripTest {
    private val material = BitwardenTestAccount.material

    private suspend fun unlocked() = SdkVaultCore().also { it.unlock("asdfasdfasdf", material) }

    @Test
    fun unlockAcceptsTheRightPasswordOnly() = runTest {
        val core = unlocked()
        assertTrue(core.isUnlocked)
        assertTrue(core.verifyPassword("asdfasdfasdf"))
        assertFalse(core.verifyPassword("wrong"))
        assertFailsWith<Exception> { SdkVaultCore().unlock("wrong password", material) }
    }

    @Test
    fun serverLoginHashIsDeterministicBase64() = runTest {
        val core = SdkVaultCore()
        val a = core.hashPassword("test@bitwarden.com", "asdfasdfasdf", KdfConfig(0, 100_000))
        assertEquals(a, core.hashPassword("test@bitwarden.com", "asdfasdfasdf", KdfConfig(0, 100_000)))
        assertTrue(Regex("^[A-Za-z0-9+/]{43}=$").matches(a), a)
    }

    private suspend fun roundTrip(item: VaultItem): Pair<JsonObject, VaultItem> {
        val core = unlocked()
        val body = core.encryptItem(item)
        val back = assertNotNull(core.decryptItem(body))
        return body to back
    }

    @Test
    fun loginRoundTripsAndIsEncrypted() = runTest {
        val item = VaultItem(
            type = ItemType.LOGIN, name = "Example Bank Online Banking", notes = "Created by SudoPersona.",
            username = "bank-fin92@relay.io", password = "S3cret!pass-word#1", uris = listOf("https://examplebank.com"),
            totp = "JBSWY3DPEHPK3PXP", fields = listOf(ItemField("persona", "p1"), ItemField("alias_id", "a1", FieldType.HIDDEN)), reprompt = true,
        )
        val (body, back) = roundTrip(item)
        val text = body.toString()
        listOf("Example Bank Online Banking", "bank-fin92", "S3cret", "examplebank", "JBSWY3DP", "alias_id").forEach { assertFalse(text.contains(it), "plaintext \"$it\" leaked into the request body") }
        assertEquals(1, body["type"]?.jsonPrimitive?.content?.toInt())
        assertEquals(item.name, back.name)
        assertEquals(item.username, back.username)
        assertEquals(item.password, back.password)
        assertEquals(item.uris, back.uris)
        assertEquals(item.totp, back.totp)
        assertEquals(item.notes, back.notes)
        assertEquals("a1", back.field("alias_id"))
        assertEquals(FieldType.HIDDEN, back.fields.first { it.name == "alias_id" }.type)
        assertTrue(back.reprompt)
    }

    @Test
    fun cardIdentityAndNoteRoundTrip() = runTest {
        val card = CardData("A. Mercer", "Visa", "4111111111114821", "09", "2028", "123")
        val (cb, c) = roundTrip(VaultItem(type = ItemType.CARD, name = "Example Bank Travel Visa", card = card))
        assertEquals(card, c.card)
        assertEquals(ItemType.CARD, c.type)
        assertFalse(cb.toString().contains("4111"))

        val id = IdentityData(firstName = "Alex", lastName = "Mercer", email = "bank-fin92@relay.io", address1 = "1 Example Street", city = "Springfield", state = "ON", passportNumber = "AB123456")
        val (ib, i) = roundTrip(VaultItem(type = ItemType.IDENTITY, name = "Banking KYC Profile", identity = id))
        assertEquals(id, i.identity)
        assertFalse(ib.toString().contains("AB123456"))

        val note = "Transit: 00002 • Institution: 003\nRecovery: 8821-9940-1120"
        val (nb, n) = roundTrip(VaultItem(type = ItemType.SECURE_NOTE, name = "Wire Routing & Recovery Codes", notes = note))
        assertEquals(note, n.notes)
        assertEquals(ItemType.SECURE_NOTE, n.type)
        assertFalse(nb.toString().contains("8821"))
    }

    @Test
    fun editKeepsPasswordHistoryAndReencrypts() = runTest {
        val core = unlocked()
        val first = assertNotNull(core.decryptItem(core.encryptItem(VaultItem(type = ItemType.LOGIN, name = "x", username = "u", password = "old-password-123"))))
        val second = assertNotNull(core.decryptItem(core.encryptItem(first.copy(password = "new-password-456"))))
        assertEquals("new-password-456", second.password)
        assertEquals("u", second.username)
        // Old passwords are unlocked and shown. Saving a new password keeps the old one there.
        assertEquals(listOf("old-password-123"), second.passwordHistory.map { it.password })
    }

    @Test
    fun attachmentsEncryptAndDecrypt() = runTest {
        val core = unlocked()
        val body = core.encryptItem(VaultItem(type = ItemType.SECURE_NOTE, name = "Passport scan", notes = "x"))
        val pdf = "%PDF-1.7 pretend booking confirmation".encodeToByteArray() + ByteArray(5000) { it.toByte() }
        val enc = core.encryptAttachment(body, "booking.pdf", pdf)
        assertFalse(enc.contents.contentEquals(pdf))
        assertTrue(enc.encryptedFileName.startsWith("2."))
        // What the server sends back after the upload: the item now lists the attachment.
        val withAttachment = JsonObject(
            body + ("attachments" to buildJsonArray {
                add(buildJsonObject {
                    put("id", "att1")
                    put("fileName", enc.encryptedFileName)
                    put("key", enc.encryptedKey)
                    put("size", enc.contents.size.toString())
                    put("sizeName", "5 KB")
                })
            }),
        )
        val item = assertNotNull(core.decryptItem(withAttachment))
        assertEquals("booking.pdf", item.attachments.single().fileName)
        assertContentEquals(pdf, core.decryptAttachment(withAttachment, "att1", enc.contents))
    }

    @Test
    fun foldersRoundTrip() = runTest {
        val core = unlocked()
        val enc = core.encryptFolderName("SudoPersona/Finance/Example Bank")
        assertTrue(enc.startsWith("2."))
        val folder = buildJsonObject {
            put("id", "6c3f6a2e-1d0b-4f5e-9a51-2a8f0e7c4b11")
            put("name", enc)
        }
        assertEquals("SudoPersona/Finance/Example Bank", core.decryptFolderName(folder))
    }

    @Test
    fun generatorsAndTotp() = runTest {
        val core = SdkVaultCore()
        val pw = core.generators.password(PasswordOptions(length = 30, minNumbers = 3, minSpecial = 3))
        assertEquals(30, pw.length)
        assertTrue(pw.count { it.isDigit() } >= 3)
        assertTrue(pw.count { !it.isLetterOrDigit() } >= 3)
        val noSpecial = core.generators.password(PasswordOptions(length = 16, special = false))
        assertTrue(noSpecial.all { it.isLetterOrDigit() })
        val phrase = core.generators.passphrase(PassphraseOptions(words = 6, separator = "-"))
        assertEquals(6, phrase.split('-').size)
        assertTrue(core.generators.username(UsernameOptions.RandomWord()).isNotBlank())
        val sub = core.generators.username(UsernameOptions.Subaddress("me@example.com", useWebsite = false, website = null))
        assertTrue(Regex("^me\\+.+@example\\.com$").matches(sub), sub)
        val catchAll = core.generators.username(UsernameOptions.CatchAll("mail.example.com", useWebsite = true, website = "examplebank.com"))
        assertTrue(catchAll.endsWith("@mail.example.com"), catchAll)
        val code = assertNotNull(core.totp("JBSWY3DPEHPK3PXP"))
        assertTrue(Regex("^\\d{6}$").matches(code.code))
        assertEquals(30, code.periodSeconds)
        // An otpauth:// link carries its own settings (here, 8-digit codes).
        val uri = assertNotNull(core.totp("otpauth://totp/Bank:me?secret=JBSWY3DPEHPK3PXP&digits=8&period=30"))
        assertTrue(Regex("^\\d{8}$").matches(uri.code), uri.code)
    }

    @Suppress("unused")
    private fun JsonObject.arr(k: String) = this[k] as? JsonArray

    @Suppress("unused")
    private fun s(v: String) = JsonPrimitive(v)
}
