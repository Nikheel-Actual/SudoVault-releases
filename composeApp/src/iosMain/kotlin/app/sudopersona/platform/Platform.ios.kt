@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlinx.cinterop.BetaInteropApi::class)

package app.sudopersona.platform

import app.sudopersona.bitwarden.DeviceKind
import io.ktor.client.HttpClient
import io.ktor.client.engine.darwin.Darwin
import platform.Foundation.NSApplicationSupportDirectory
import platform.Foundation.NSDate
import platform.Foundation.NSFileManager
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.NSString
import platform.Foundation.NSURL
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.NSUserDomainMask
import platform.Foundation.dateWithTimeIntervalSinceNow
import platform.Foundation.stringWithContentsOfFile
import platform.Foundation.writeToFile
import platform.UIKit.UIApplication
import platform.UIKit.UIPasteboard
import platform.UIKit.UIPasteboardOptionExpirationDate
import platform.UIKit.UIPasteboardOptionLocalOnly

actual object Platform {
    actual val deviceKind: DeviceKind = DeviceKind.IOS

    private val dir: String by lazy {
        val base = NSSearchPathForDirectoriesInDomains(NSApplicationSupportDirectory, NSUserDomainMask, true).first() as String
        val d = "$base/SudoPersona"
        NSFileManager.defaultManager.createDirectoryAtPath(d, withIntermediateDirectories = true, attributes = null, error = null)
        d
    }

    private fun path(name: String): String {
        require(Regex("^[A-Za-z0-9._-]+$").matches(name)) { "bad file name" }
        return "$dir/$name"
    }

    actual fun httpClient(route: NetworkRoute?): HttpClient = HttpClient(Darwin) {
        expectSuccess = false
        torGuard(route)
    }

    /** Private routing isn't built for iPhone. While it's turned on, requests are refused instead of sent the normal way. */
    private fun io.ktor.client.HttpClientConfig<*>.torGuard(route: NetworkRoute?) {
        if (route == null) return
        install(
            io.ktor.client.plugins.api.createClientPlugin("TorGuard") {
                onRequest { _, _ -> if (route.viaTor) throw app.sudopersona.core.UserError("Tor isn't available on iPhone yet. Turn Tor off for this profile to connect.") }
            },
        )
    }

    actual fun findTorPort(): Int? = null

    actual fun iconHttpClient(route: NetworkRoute?): HttpClient = HttpClient(Darwin) {
        torGuard(route)
        engine {
            configureSession {
                setHTTPShouldSetCookies(false)
                setHTTPCookieStorage(null)
                setURLCache(null)
                setTimeoutIntervalForRequest(10.0)
            }
        }
        // Never follow "go look over there" answers from a server.
        followRedirects = false
        expectSuccess = false
    }

    actual fun readFile(name: String): String? = NSString.stringWithContentsOfFile(path(name), NSUTF8StringEncoding, null)

    actual fun writeFile(name: String, text: String) {
        @Suppress("CAST_NEVER_SUCCEEDS")
        (text as NSString).writeToFile(path(name), atomically = true, encoding = NSUTF8StringEncoding, error = null)
    }

    actual fun deleteFile(name: String) {
        NSFileManager.defaultManager.removeItemAtPath(path(name), null)
    }

    /** Copies to this phone only (not to your other devices), and clears it after the timeout. */
    actual fun copySecret(text: String, clearAfterSeconds: Int) {
        UIPasteboard.generalPasteboard.setItems(
            listOf(mapOf("public.utf8-plain-text" to text)),
            options = mapOf<Any?, Any?>(
                UIPasteboardOptionLocalOnly to true,
                UIPasteboardOptionExpirationDate to NSDate.dateWithTimeIntervalSinceNow(clearAfterSeconds.toDouble()),
            ),
        )
    }

    actual fun copyPlain(text: String) {
        UIPasteboard.generalPasteboard.string = text
    }

    actual fun openExternal(url: String) {
        val safe = app.sudopersona.browser.safeWebUrl(url)
        NSURL.URLWithString(safe)?.let { UIApplication.sharedApplication.openURL(it, options = emptyMap<Any?, Any?>(), completionHandler = null) }
    }
}
