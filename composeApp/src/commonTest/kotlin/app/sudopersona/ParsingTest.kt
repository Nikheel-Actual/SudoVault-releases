package app.sudopersona

import app.sudopersona.bitwarden.BitwardenApi
import app.sudopersona.bitwarden.CardData
import app.sudopersona.bitwarden.DeviceKind
import app.sudopersona.bitwarden.ItemJson
import app.sudopersona.bitwarden.ItemType
import app.sudopersona.bitwarden.KdfConfig
import app.sudopersona.bitwarden.ServerConfig
import app.sudopersona.bitwarden.TokenResult
import app.sudopersona.bitwarden.VaultItem
import app.sudopersona.browser.expandArgs
import app.sudopersona.browser.safeWebUrl
import app.sudopersona.core.AppJson
import app.sudopersona.core.UserError
import app.sudopersona.core.normalizeSite
import app.sudopersona.relay.RelayConfig
import app.sudopersona.relay.RelayKind
import app.sudopersona.relay.validateRelay
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import kotlinx.serialization.json.jsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ParsingTest {
    private fun json(s: String) = AppJson.parseToJsonElement(s).jsonObject

    @Test
    fun unlockMaterialFromClassicTokenResponse() {
        val m = assertNotNull(BitwardenApi.unlockMaterial(json("""{"Key":"2.k","PrivateKey":"2.p","Kdf":0,"KdfIterations":600000}"""), "Me@Example.com ", null))
        assertEquals("2.k", m.masterKeyWrappedUserKey)
        assertEquals("2.p", m.privateKey)
        assertEquals(KdfConfig(0, 600_000), m.kdf)
        assertEquals("me@example.com", m.salt)
        assertEquals(false, m.isV2)
    }

    @Test
    fun unlockMaterialPrefersMasterPasswordUnlockAndV2Keys() {
        val body = json(
            """{"Key":"old","PrivateKey":"old",
                "UserDecryptionOptions":{"MasterPasswordUnlock":{"Kdf":{"KdfType":1,"Iterations":3,"Memory":64,"Parallelism":4},"MasterKeyEncryptedUserKey":"2.new","Salt":"custom-salt"}},
                "AccountKeys":{"publicKeyEncryptionKeyPair":{"wrappedPrivateKey":"2.priv","signedPublicKey":"spk"},"signatureKeyPair":{"wrappedSigningKey":"2.sign"},"securityState":{"securityState":"ss"}}}""",
        )
        val m = assertNotNull(BitwardenApi.unlockMaterial(body, "me@example.com", null))
        assertEquals("2.new", m.masterKeyWrappedUserKey)
        assertEquals("custom-salt", m.salt)
        assertEquals(KdfConfig(1, 3, 64, 4), m.kdf)
        assertEquals("2.priv", m.privateKey)
        assertTrue(m.isV2)
    }

    @Test
    fun noMasterPasswordMeansUnsupported() {
        assertNull(BitwardenApi.unlockMaterial(json("""{"access_token":"x"}"""), "me@example.com", KdfConfig(0, 600_000)))
    }

    @Test
    fun tokenErrorsAreClassified() {
        val api = BitwardenApi(HttpClient(MockEngine { respond("") }), BitwardenApi.DeviceInfo(DeviceKind.LINUX, "dev"))
        val twoFactor = api.classifyTokenError(json("""{"error":"invalid_grant","error_description":"Two factor required.","TwoFactorProviders2":{"0":null,"1":{"Email":"m***@example.com"}}}"""), 400)
        assertIs<TokenResult.TwoFactorRequired>(twoFactor)
        assertEquals(listOf(0, 1), twoFactor.providers)
        assertEquals("m***@example.com", twoFactor.emailHint)
        assertIs<TokenResult.NewDeviceVerificationRequired>(api.classifyTokenError(json("""{"error":"invalid_grant","error_description":"New device verification required."}"""), 400))
        val bad = api.classifyTokenError(json("""{"error":"invalid_grant","ErrorModel":{"Message":"Username or password is incorrect. Try again."}}"""), 400)
        assertIs<TokenResult.Failed>(bad)
        assertTrue(bad.badCredentials)
    }

    @Test
    fun serverUrls() {
        assertEquals("https://identity.bitwarden.eu", ServerConfig(ServerConfig.Kind.CLOUD_EU).identityUrl)
        val self = ServerConfig.selfHosted("https://vault.example.com/")
        assertEquals("https://vault.example.com/api", self.apiUrl)
        assertEquals("https://vault.example.com/identity", self.identityUrl)
        assertFailsWith<UserError> { ServerConfig.selfHosted("http://vault.example.com") }
    }

    @Test
    fun itemJsonRoundTrip() {
        val item = VaultItem(id = "1", type = ItemType.CARD, name = "Visa", card = CardData("A", "Visa", "4111", "09", "2028", "123"))
        assertEquals(item, ItemJson.decode(ItemJson.encode(item)))
    }

    @Test
    fun sitesAndUrls() {
        assertEquals("examplebank.com", normalizeSite("https://www.examplebank.com/login").host)
        assertFailsWith<UserError> { normalizeSite("javascript:alert(1)") }
        assertFailsWith<UserError> { safeWebUrl("--disable-web-security") }
        assertEquals(listOf("--profile-directory=Finance", "https://x.com"), expandArgs("--profile-directory={profile} {url}", "https://x.com", "Finance"))
        assertEquals(listOf("https://x.com"), expandArgs("--profile-directory={profile} {url}", "https://x.com", ""))
    }

    @Test
    fun relayValidation() {
        assertFailsWith<UserError> { validateRelay(RelayConfig("1", RelayKind.ADDY, "Addy", token = "")) }
        assertFailsWith<UserError> { validateRelay(RelayConfig("1", RelayKind.SIMPLELOGIN, "SL", baseUrl = "http://evil.example", token = "t")) }
        assertEquals("http://localhost:8080", validateRelay(RelayConfig("1", RelayKind.ADDY, "Addy", baseUrl = "http://localhost:8080/", token = "t")).baseUrl)
        assertFailsWith<UserError> { validateRelay(RelayConfig("1", RelayKind.SUBADDRESS, "Sub", domain = "me+x@example.com")) }
        assertEquals("example.com", validateRelay(RelayConfig("1", RelayKind.CATCH_ALL, "", domain = "Example.com")).domain)
    }
}
