package app.sudopersona.update

import app.sudopersona.AppBuild
import app.sudopersona.core.AppJson
import app.sudopersona.core.UserError
import io.ktor.client.HttpClient
import io.ktor.client.plugins.timeout
import io.ktor.client.request.get
import io.ktor.client.statement.readRawBytes
import io.ktor.http.isSuccess
import kotlinx.serialization.Serializable
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/** One downloadable build in the update list. */
@Serializable
data class UpdateAsset(val url: String, val sha256: String)

/**
 * The update list published with each release, signed with the publisher's key.
 * Build names: "windows-msi", "linux-deb", "linux-rpm", "android-apk".
 */
@Serializable
data class UpdateManifest(
    val version: String,
    val notes: String? = null,
    val sdkCommit: String? = null,
    val assets: Map<String, UpdateAsset> = emptyMap(),
)

sealed interface UpdateCheck {
    /** This build has no update address or public key. */
    data object NotConfigured : UpdateCheck

    /** This device gets updates from its app store. */
    data object Unsupported : UpdateCheck

    data class UpToDate(val current: String) : UpdateCheck

    /** There's a newer version, but not for this kind of device. */
    data class NoBuildForPlatform(val version: String) : UpdateCheck

    data class Available(val manifest: UpdateManifest, val assetKey: String, val asset: UpdateAsset) : UpdateCheck
}

/** Checks signatures and fingerprints. */
interface UpdateVerifier {
    /** Checks that [signature] (ECDSA P-256 with SHA-256, DER format) was made over [data] by [publicKey] (X.509 format). */
    fun verify(data: ByteArray, signature: ByteArray, publicKey: ByteArray): Boolean

    fun sha256(data: ByteArray): ByteArray
}

expect val platformUpdateVerifier: UpdateVerifier

/** The device's part: which build fits this device, and how to install it. */
expect object UpdateInstaller {
    /** The build names this device can install, best first. Empty means no updates inside the app here. */
    val assetKeys: List<String>

    /**
     * Installs a build that was already checked. It may close the app (Windows) or hand over to the
     * system's installer. Gives back a message to show, if there is one.
     */
    suspend fun install(bytes: ByteArray, version: String, assetKey: String): String?
}

/**
 * Looks for and downloads app updates. Nothing is trusted unless the update list's signature
 * matches the public key built into the app, and the download matches the fingerprint in that
 * signed list.
 */
@OptIn(ExperimentalEncodingApi::class)
class Updater(
    private val http: HttpClient,
    private val manifestUrl: String = AppBuild.UPDATE_MANIFEST_URL,
    private val publicKey: String = AppBuild.UPDATE_PUBLIC_KEY,
    private val currentVersion: String = AppBuild.VERSION,
    private val assetKeys: List<String> = UpdateInstaller.assetKeys,
    private val verifier: UpdateVerifier = platformUpdateVerifier,
) {
    suspend fun check(): UpdateCheck {
        if (manifestUrl.isBlank() || publicKey.isBlank()) return UpdateCheck.NotConfigured
        if (assetKeys.isEmpty()) return UpdateCheck.Unsupported
        requireAllowedUrl(manifestUrl)

        val manifestBytes = fetch(manifestUrl, "the update information")
        val signature = runCatching { Base64.decode(fetch("$manifestUrl.sig", "the update signature").decodeToString().trim()) }
            .getOrElse { if (it is UserError) throw it else throw UserError("The update signature is unreadable, so the update was ignored.") }
        val key = runCatching { Base64.decode(publicKey) }.getOrElse { throw UserError("This build's update key is malformed.") }
        if (!verifier.verify(manifestBytes, signature, key)) {
            throw UserError("The update information isn't signed by the app's publisher, so it was ignored.")
        }

        val manifest = runCatching { AppJson.decodeFromString(UpdateManifest.serializer(), manifestBytes.decodeToString()) }
            .getOrElse { throw UserError("The update information is unreadable.") }
        if (compareVersions(manifest.version, currentVersion) <= 0) return UpdateCheck.UpToDate(currentVersion)
        val assetKey = assetKeys.firstOrNull { it in manifest.assets } ?: return UpdateCheck.NoBuildForPlatform(manifest.version)
        return UpdateCheck.Available(manifest, assetKey, manifest.assets.getValue(assetKey))
    }

    /** Downloads a build and checks it against the signed fingerprint. */
    suspend fun download(update: UpdateCheck.Available): ByteArray {
        requireAllowedUrl(update.asset.url)
        val bytes = fetch(update.asset.url, "the update", longDownload = true)
        val actual = verifier.sha256(bytes).toHex()
        if (!actual.equals(update.asset.sha256.trim(), ignoreCase = true)) {
            throw UserError("The downloaded update didn't match its signed checksum, so it wasn't installed.")
        }
        return bytes
    }

    private suspend fun fetch(url: String, what: String, longDownload: Boolean = false): ByteArray {
        val res = runCatching {
            http.get(url) { if (longDownload) timeout { requestTimeoutMillis = 30 * 60_000L } }
        }.getOrElse { throw UserError("Couldn't reach the update server to get $what.", cause = it) }
        if (!res.status.isSuccess()) throw UserError("Couldn't get $what (HTTP ${res.status.value}).")
        return res.readRawBytes()
    }

    private fun requireAllowedUrl(url: String) {
        val lower = url.lowercase()
        val ok = lower.startsWith("https://") ||
            lower.startsWith("http://127.0.0.1") || lower.startsWith("http://localhost") // only for testing on this computer
        if (!ok) throw UserError("Updates must come from an https:// address.")
    }
}

/** Compares version numbers like "1.10.0" and "1.9.3" (1.10.0 is higher). Missing parts count as 0. */
fun compareVersions(a: String, b: String): Int {
    fun parts(v: String) = v.trim().removePrefix("v").split('.').map { p -> p.takeWhile { it.isDigit() }.toIntOrNull() ?: 0 }
    val pa = parts(a)
    val pb = parts(b)
    for (i in 0 until maxOf(pa.size, pb.size)) {
        val c = pa.getOrElse(i) { 0 }.compareTo(pb.getOrElse(i) { 0 })
        if (c != 0) return c
    }
    return 0
}

private fun ByteArray.toHex(): String = joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }
