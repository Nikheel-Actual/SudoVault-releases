package app.sudopersona.browser

import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import app.sudopersona.core.UserError
import app.sudopersona.platform.AndroidContext

/**
 * On phones, each persona can use a different browser app. Phone browsers don't let other apps
 * open their profiles, so using a separate browser app for each persona keeps them apart.
 * "Custom" lets you type the name of any installed app.
 */
actual object BrowserPlatform {
    private val known = listOf(
        "com.brave.browser" to "Brave",
        "org.mozilla.firefox" to "Firefox",
        "org.mozilla.fennec_fdroid" to "Fennec (F-Droid)",
        "us.spotco.fennec_dos" to "Mull",
        "io.github.forkmaintainers.iceraven" to "Iceraven",
        "org.mozilla.focus" to "Firefox Focus",
        "org.torproject.torbrowser" to "Tor Browser",
        "com.duckduckgo.mobile.android" to "DuckDuckGo",
        "com.android.chrome" to "Chrome",
        "com.vivaldi.browser" to "Vivaldi",
        "org.cromite.cromite" to "Cromite",
        "com.microsoft.emmx" to "Edge",
    )

    actual val presets: List<BrowserPreset> =
        listOf(BrowserPreset("system", "System default browser")) +
            known.map { (pkg, label) -> BrowserPreset(pkg, label, hint = "Android browser app ($pkg)") } +
            BrowserPreset("custom", "Other app (package name)", hint = "Put the app's package name in “Program path”.")

    private fun installed(pkg: String): Boolean = try {
        AndroidContext.app.packageManager.getPackageInfo(pkg, 0)
        true
    } catch (_: PackageManager.NameNotFoundException) {
        false
    }

    private fun packageOf(choice: BrowserChoice): String? = when (choice.preset) {
        "system" -> null
        "custom" -> choice.path.trim().ifEmpty { throw UserError("Enter the browser app's package name.") }
        else -> choice.preset
    }

    actual fun isAvailable(choice: BrowserChoice): Boolean = packageOf(choice)?.let(::installed) ?: true

    actual fun open(url: String?, choice: BrowserChoice) {
        val pkg = packageOf(choice)
        if (pkg != null && !installed(pkg)) throw UserError("That browser isn't installed on this phone.")
        val intent = if (url != null) {
            Intent(Intent.ACTION_VIEW, Uri.parse(safeWebUrl(url))).apply { if (pkg != null) setPackage(pkg) }
        } else {
            pkg?.let { AndroidContext.app.packageManager.getLaunchIntentForPackage(it) } ?: throw UserError("Pick a browser app for this persona first.")
        }
        AndroidContext.app.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
