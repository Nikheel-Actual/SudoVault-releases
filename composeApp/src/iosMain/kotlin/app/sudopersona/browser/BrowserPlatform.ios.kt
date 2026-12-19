@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package app.sudopersona.browser

import app.sudopersona.core.UserError
import platform.Foundation.NSCharacterSet
import platform.Foundation.NSString
import platform.Foundation.NSURL
import platform.Foundation.URLQueryAllowedCharacterSet
import platform.Foundation.stringByAddingPercentEncodingWithAllowedCharacters
import platform.UIKit.UIApplication

/**
 * On iPhone: opens sites in the usual browser, or in a chosen browser app using that app's own
 * link format. iPhone browsers don't let other apps open their profiles, so each persona uses its own browser app.
 */
actual object BrowserPlatform {
    /** Each browser's id, name and link pattern. {u} is the web address made safe for a link, {h} is the address without "https://". */
    private val schemes = linkedMapOf(
        "firefox" to ("Firefox" to "firefox://open-url?url={u}"),
        "focus" to ("Firefox Focus" to "firefox-focus://open-url?url={u}"),
        "brave" to ("Brave" to "brave://open-url?url={u}"),
        "duckduckgo" to ("DuckDuckGo" to "ddgQuickLink://{h}"),
        "chrome" to ("Chrome" to "googlechromes://{h}"),
        "edge" to ("Edge" to "microsoft-edge-https://{h}"),
    )

    actual val presets: List<BrowserPreset> =
        listOf(BrowserPreset("system", "Default browser")) + schemes.map { (id, v) -> BrowserPreset(id, v.first) }

    private fun target(url: String, choice: BrowserChoice): NSURL? {
        val safe = safeWebUrl(url)
        val template = schemes[choice.preset]?.second ?: return NSURL.URLWithString(safe)
        @Suppress("CAST_NEVER_SUCCEEDS")
        val encoded = (safe as NSString).stringByAddingPercentEncodingWithAllowedCharacters(NSCharacterSet.URLQueryAllowedCharacterSet) ?: safe
        return NSURL.URLWithString(template.replace("{u}", encoded).replace("{h}", safe.removePrefix("https://").removePrefix("http://")))
    }

    actual fun isAvailable(choice: BrowserChoice): Boolean =
        choice.preset == "system" || target("https://example.com", choice)?.let { UIApplication.sharedApplication.canOpenURL(it) } == true

    actual fun open(url: String?, choice: BrowserChoice) {
        val u = target(url ?: throw UserError("Open a login's website instead."), choice) ?: throw UserError("Invalid address.")
        UIApplication.sharedApplication.openURL(u, options = emptyMap<Any?, Any?>(), completionHandler = null)
    }
}
