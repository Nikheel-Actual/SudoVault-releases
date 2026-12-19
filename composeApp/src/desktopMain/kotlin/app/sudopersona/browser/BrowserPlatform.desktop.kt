package app.sudopersona.browser

import app.sudopersona.bitwarden.DeviceKind
import app.sudopersona.core.UserError
import app.sudopersona.platform.Platform
import java.io.File

/**
 * Browsers on computers (Windows and Linux). They're found in their normal install folders, or
 * you type where it is. The system's search path is never used, so a fake program put there is
 * never run. Each browser is started straight, with its settings as a list, never through a shell.
 */
actual object BrowserPlatform {
    private enum class Family { CHROMIUM, FIREFOX, NO_PROFILES }

    /** [windowsData] / [linuxData]: where the browser keeps its data folder, which holds its list of profiles. */
    private data class Def(
        val id: String,
        val label: String,
        val family: Family,
        val windows: List<String>,
        val linux: List<String>,
        val hint: String = "",
        val windowsData: List<String> = emptyList(),
        val linuxData: List<String> = emptyList(),
    )

    private val env = System.getenv()
    private fun w(base: String?, vararg rest: String): String? = base?.let { File(it, rest.joinToString(File.separator)).path }
    private val pf = env["ProgramFiles"]
    private val pf86 = env["ProgramFiles(x86)"]
    private val local = env["LOCALAPPDATA"]
    private val home = System.getProperty("user.home")
    private val config = env["XDG_CONFIG_HOME"]?.takeIf { it.isNotBlank() } ?: "$home/.config"

    private val defs = listOf(
        Def(
            "brave", "Brave", Family.CHROMIUM,
            listOfNotNull(w(pf, "BraveSoftware", "Brave-Browser", "Application", "brave.exe"), w(pf86, "BraveSoftware", "Brave-Browser", "Application", "brave.exe"), w(local, "BraveSoftware", "Brave-Browser", "Application", "brave.exe")),
            listOf("/usr/bin/brave-browser", "/usr/bin/brave", "/opt/brave.com/brave/brave", "/snap/bin/brave", "/var/lib/flatpak/exports/bin/com.brave.Browser", "$home/.local/share/flatpak/exports/bin/com.brave.Browser"),
            windowsData = listOfNotNull(w(local, "BraveSoftware", "Brave-Browser", "User Data")),
            linuxData = listOf("$config/BraveSoftware/Brave-Browser", "$home/.var/app/com.brave.Browser/config/BraveSoftware/Brave-Browser", "$home/snap/brave/current/.config/BraveSoftware/Brave-Browser"),
        ),
        Def(
            "chrome", "Google Chrome", Family.CHROMIUM,
            listOfNotNull(w(pf, "Google", "Chrome", "Application", "chrome.exe"), w(pf86, "Google", "Chrome", "Application", "chrome.exe"), w(local, "Google", "Chrome", "Application", "chrome.exe")),
            listOf("/usr/bin/google-chrome", "/usr/bin/google-chrome-stable", "/opt/google/chrome/chrome"),
            windowsData = listOfNotNull(w(local, "Google", "Chrome", "User Data")),
            linuxData = listOf("$config/google-chrome", "$home/.var/app/com.google.Chrome/config/google-chrome"),
        ),
        Def(
            "chromium", "Chromium / Ungoogled Chromium", Family.CHROMIUM,
            listOfNotNull(w(local, "Chromium", "Application", "chrome.exe"), w(pf, "Chromium", "Application", "chrome.exe")),
            listOf("/usr/bin/chromium", "/usr/bin/chromium-browser", "/snap/bin/chromium", "/var/lib/flatpak/exports/bin/io.github.ungoogled_software.ungoogled_chromium", "/var/lib/flatpak/exports/bin/org.chromium.Chromium"),
            windowsData = listOfNotNull(w(local, "Chromium", "User Data")),
            linuxData = listOf(
                "$config/chromium",
                "$home/snap/chromium/common/chromium",
                "$home/.var/app/org.chromium.Chromium/config/chromium",
                "$home/.var/app/io.github.ungoogled_software.ungoogled_chromium/config/chromium",
            ),
        ),
        Def(
            "edge", "Microsoft Edge", Family.CHROMIUM,
            listOfNotNull(w(pf86, "Microsoft", "Edge", "Application", "msedge.exe"), w(pf, "Microsoft", "Edge", "Application", "msedge.exe")),
            listOf("/usr/bin/microsoft-edge", "/usr/bin/microsoft-edge-stable", "/opt/microsoft/msedge/msedge"),
            windowsData = listOfNotNull(w(local, "Microsoft", "Edge", "User Data")),
            linuxData = listOf("$config/microsoft-edge", "$home/.var/app/com.microsoft.Edge/config/microsoft-edge"),
        ),
        Def(
            "vivaldi", "Vivaldi", Family.CHROMIUM,
            listOfNotNull(w(local, "Vivaldi", "Application", "vivaldi.exe"), w(pf, "Vivaldi", "Application", "vivaldi.exe")),
            listOf("/usr/bin/vivaldi", "/usr/bin/vivaldi-stable", "/opt/vivaldi/vivaldi"),
            windowsData = listOfNotNull(w(local, "Vivaldi", "User Data")),
            linuxData = listOf("$config/vivaldi", "$home/.var/app/com.vivaldi.Vivaldi/config/vivaldi"),
        ),
        Def(
            "firefox", "Firefox", Family.FIREFOX,
            listOfNotNull(w(pf, "Mozilla Firefox", "firefox.exe"), w(pf86, "Mozilla Firefox", "firefox.exe")),
            listOf("/usr/bin/firefox", "/usr/lib/firefox/firefox", "/snap/bin/firefox", "/var/lib/flatpak/exports/bin/org.mozilla.firefox", "$home/.local/share/flatpak/exports/bin/org.mozilla.firefox"),
        ),
        Def(
            "librewolf", "LibreWolf", Family.FIREFOX,
            listOfNotNull(w(pf, "LibreWolf", "librewolf.exe")),
            listOf("/usr/bin/librewolf", "/var/lib/flatpak/exports/bin/io.gitlab.librewolf-community"),
        ),
        Def(
            "mullvad-browser", "Mullvad Browser", Family.NO_PROFILES,
            listOfNotNull(w(local, "Mullvad", "MullvadBrowser", "Release", "mullvadbrowser.exe"), w(pf, "Mullvad Browser", "Browser", "mullvadbrowser.exe")),
            listOf("/usr/bin/mullvad-browser", "/opt/mullvad-browser/Browser/start-mullvad-browser", "/var/lib/flatpak/exports/bin/net.mullvad.MullvadBrowser"),
            hint = "Uniform fingerprint; no profiles.",
        ),
        Def(
            "tor-browser", "Tor Browser", Family.NO_PROFILES,
            listOfNotNull(w(home, "Desktop", "Tor Browser", "Browser", "firefox.exe"), w(local, "Tor Browser", "Browser", "firefox.exe")),
            listOf("$home/.local/share/torbrowser/tbb/x86_64/tor-browser/Browser/start-tor-browser", "/var/lib/flatpak/exports/bin/org.torproject.torbrowser-launcher", "/usr/bin/torbrowser-launcher"),
            hint = "Routes through Tor; no profiles.",
        ),
    )

    actual val presets: List<BrowserPreset> =
        listOf(BrowserPreset("system", "System default browser", hint = "Whatever browser this computer opens links with.")) +
            defs.map { BrowserPreset(it.id, it.label, supportsProfiles = it.family != Family.NO_PROFILES, hint = it.hint) } +
            BrowserPreset("custom", "Custom command", supportsProfiles = true, hint = "Any browser: give its program path and arguments ({url}, {profile}).")

    private fun installed(def: Def): String? {
        val list = if (Platform.deviceKind == DeviceKind.WINDOWS) def.windows else def.linux
        return list.firstOrNull { File(it).let { f -> f.isFile && f.canExecute() } }
    }

    actual fun isAvailable(choice: BrowserChoice): Boolean = when (choice.preset) {
        "system" -> true
        "custom" -> choice.path.isNotBlank() && File(choice.path).isFile
        else -> choice.path.isNotBlank() && File(choice.path).isFile || defs.firstOrNull { it.id == choice.preset }?.let(::installed) != null
    }

    actual fun open(url: String?, choice: BrowserChoice) {
        val safe = url?.let(::safeWebUrl)
        val profile = choice.profile.trim()
        // For some browsers the profile is looked up in the browser's own list, so any name it shows works.
        // Other browsers and custom commands get the name itself, so it must be plain.
        fun checkPlain() {
            if (profile.isNotEmpty() && !Regex("^[A-Za-z0-9 _.-]{1,64}$").matches(profile)) {
                throw UserError("Profile names may use letters, digits, spaces, '.', '-' and '_'.")
            }
        }
        when (choice.preset) {
            "system" -> {
                Platform.openExternal(safe ?: throw UserError("The system browser needs a web address to open."))
                return
            }
            "custom" -> {
                val exe = choice.path.trim()
                if (!File(exe).isFile) throw UserError("Custom browser not found: $exe")
                checkPlain()
                // With a separate profile, {profile} means its folder.
                val folder = choice.separateProfile?.let { separateProfileDir(Def("custom", "", Family.NO_PROFILES, emptyList(), emptyList()), it).path }
                start(listOf(exe) + expandArgs(choice.args.ifBlank { "{url}" }, safe, folder ?: profile))
                return
            }
        }
        val def = defs.firstOrNull { it.id == choice.preset } ?: throw UserError("Unknown browser \"${choice.preset}\".")
        val exe = choice.path.takeIf { it.isNotBlank() && File(it).isFile } ?: installed(def)
            ?: throw UserError("${def.label} wasn't found. Install it, or set its program path for this persona.")
        val args = mutableListOf(exe)
        val separate = choice.separateProfile?.let { separateProfileDir(def, it) }
        when (def.family) {
            // Its own data folder: a separate browser with its own cookies, logins and history.
            // A profile you made: its folder, found by the name you gave it (never a new, empty one).
            Family.CHROMIUM -> if (separate != null) args += "--user-data-dir=${separate.path}" else if (profile.isNotEmpty()) args += "--profile-directory=${chromiumProfileDir(def, profile)}"
            // This browser opens a profile folder straight away. A link for one that's already open goes to that window.
            Family.FIREFOX -> {
                if (separate == null) checkPlain()
                if (separate != null) args += listOf("-profile", separate.path) else if (profile.isNotEmpty()) args += listOf("--new-instance", "-P", profile)
            }
            Family.NO_PROFILES -> Unit
        }
        if (safe != null) args += safe
        start(args)
    }

    /**
     * Finds the folder of the profile named [wanted], from the browser's own settings file. Giving the
     * browser a name that isn't a folder would quietly make a new, empty profile, so unless exactly
     * one profile matches, it stops and says what to do instead.
     */
    private fun chromiumProfileDir(def: Def, wanted: String): String {
        if (wanted.length > 100 || wanted.any { it.isISOControl() }) throw UserError("That browser profile name is too long or has invalid characters.")
        val dataDirs = if (Platform.deviceKind == DeviceKind.WINDOWS) def.windowsData else def.linuxData
        val localState = dataDirs.map { File(it, "Local State") }.firstOrNull { it.isFile }
            ?: throw UserError(
                "SudoVault couldn't find ${def.label}'s list of profiles. Open ${def.label} once, make the profile \"$wanted\" there, then try again. " +
                    "(A portable copy keeps its profiles elsewhere: use Custom Command with --profile-directory instead.)",
            )
        val profiles = runCatching { parseChromiumProfiles(localState.readText()) }.getOrDefault(emptyList())
        return when (val m = matchChromiumProfile(profiles, wanted)) {
            is ProfileMatch.Found -> m.profile.dir
            is ProfileMatch.Ambiguous -> throw UserError(
                "More than one ${def.label} profile answers to \"$wanted\": ${m.profiles.joinToString { "\"${it.name}\" (folder ${it.dir})" }}. " +
                    "Rename one in ${def.label} so the name points at exactly one profile.",
            )
            ProfileMatch.Missing -> throw UserError(
                "${def.label} has no profile named \"$wanted\"" +
                    (if (profiles.isNotEmpty()) " (it has: ${profiles.joinToString { it.name }})" else "") +
                    ". In ${def.label}, open the profile menu (top right), choose Add, and name it \"$wanted\"; " +
                    "or fix the name here. Or tick \"Open in its own separate browser profile\" and SudoVault makes one for you.",
            )
        }
    }

    /**
     * The folder where a persona's separate browser profile is kept, one per browser (browsers can't
     * share profiles): <data>/BrowserProfiles/<browser>-persona-<id>. It's made the first time it's
     * used, and the browser fills it.
     */
    private fun separateProfileDir(def: Def, key: String): File {
        val safeKey = key.replace(Regex("[^A-Za-z0-9-]"), "_").take(80)
        val dir = File(File(Platform.dataDir, "BrowserProfiles"), "${def.id}-$safeKey")
        if (!dir.isDirectory && !dir.mkdirs()) throw UserError("Couldn't create the browser profile folder ${dir.path}.")
        return dir
    }

    private fun start(argv: List<String>) {
        ProcessBuilder(argv).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start()
    }
}
