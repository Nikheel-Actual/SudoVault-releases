package app.sudopersona

import app.sudopersona.bitwarden.BitwardenApi
import app.sudopersona.core.UserError
import app.sudopersona.update.UpdateCheck
import app.sudopersona.update.UpdateVerifier
import app.sudopersona.update.Updater
import app.sudopersona.update.compareVersions
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.test.runTest
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertTrue

@OptIn(ExperimentalEncodingApi::class)
class UpdaterTest {
    private val url = "https://updates.example/manifest.json"
    private val apk = "APK-BYTES".encodeToByteArray()

    /** A pretend checker: a signature is good only if it says "good", and the fingerprint is the first 4 bytes as hex. */
    private val fake = object : UpdateVerifier {
        override fun verify(data: ByteArray, signature: ByteArray, publicKey: ByteArray) = signature.decodeToString() == "good"
        override fun sha256(data: ByteArray) = data.copyOf(4)
    }
    private val apkHash = apk.copyOf(4).joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }

    private fun manifest(version: String, hash: String = apkHash, key: String = "android-apk") =
        """{"version":"$version","notes":"n","assets":{"$key":{"url":"https://updates.example/app.apk","sha256":"$hash"}}}"""

    private fun updater(manifestJson: String, sig: String = "good", current: String = "1.0.0", manifestUrl: String = url) = Updater(
        http = HttpClient(MockEngine { req ->
            when (req.url.toString()) {
                url -> respond(manifestJson)
                "$url.sig" -> respond(Base64.encode(sig.encodeToByteArray()))
                "https://updates.example/app.apk" -> respond(apk)
                else -> respond("", HttpStatusCode.NotFound)
            }
        }),
        manifestUrl = manifestUrl,
        publicKey = Base64.encode("key".encodeToByteArray()),
        currentVersion = current,
        assetKeys = listOf("android-apk"),
        verifier = fake,
    )

    @Test fun newerVersionIsAvailableAndDownloads() = runTest {
        val c = updater(manifest("1.1.0")).check()
        assertIs<UpdateCheck.Available>(c)
        assertEquals("1.1.0", c.manifest.version)
        assertTrue(updater(manifest("1.1.0")).download(c).contentEquals(apk))
    }

    @Test fun sameOrOlderVersionIsUpToDate() = runTest {
        assertIs<UpdateCheck.UpToDate>(updater(manifest("1.0.0")).check())
        assertIs<UpdateCheck.UpToDate>(updater(manifest("0.9.9")).check())
    }

    @Test fun badSignatureIsRejected() = runTest {
        assertFailsWith<UserError> { updater(manifest("2.0.0"), sig = "forged").check() }
    }

    @Test fun wrongChecksumIsRejected() = runTest {
        val u = updater(manifest("1.1.0", hash = "deadbeef"))
        val c = assertIs<UpdateCheck.Available>(u.check())
        assertFailsWith<UserError> { u.download(c) }
    }

    @Test fun noBuildForThisPlatform() = runTest {
        assertIs<UpdateCheck.NoBuildForPlatform>(updater(manifest("1.1.0", key = "windows-msi")).check())
    }

    @Test fun emptyUrlMeansNotConfigured() = runTest {
        assertIs<UpdateCheck.NotConfigured>(updater(manifest("1.1.0"), manifestUrl = "").check())
    }

    @Test fun plainHttpIsRefused() = runTest {
        assertFailsWith<UserError> { updater(manifest("1.1.0"), manifestUrl = "http://updates.example/manifest.json").check() }
    }

    @Test fun versionOrdering() {
        assertTrue(compareVersions("1.10.0", "1.9.3") > 0)
        assertTrue(compareVersions("1.0", "1.0.0") == 0)
        assertTrue(compareVersions("v2.0.0", "1.99.99") > 0)
    }

    @Test fun outdatedClientErrorsAreRecognised() {
        assertTrue(BitwardenApi.isOutdatedClientError("No client version header found, required to prevent encryption errors. Please confirm your client is supplying the header: \"Bitwarden-Client-Version\""))
        // The error a server sends when it thinks the app is too old.
        assertTrue(BitwardenApi.isOutdatedClientError("invalid_client_version Please update your app to continue using Bitwarden"))
        assertTrue(BitwardenApi.isOutdatedClientError("Please update your app to continue using Bitwarden"))
        assertTrue(!BitwardenApi.isOutdatedClientError("Username or password is incorrect. Try again."))
        assertTrue(!BitwardenApi.isOutdatedClientError("invalid_grant invalid_username_or_password"))
    }
}
