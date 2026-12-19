package app.sudopersona.update

import app.sudopersona.bitwarden.DeviceKind
import app.sudopersona.core.UserError
import app.sudopersona.platform.Platform
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.system.exitProcess

actual object UpdateInstaller {
    actual val assetKeys: List<String> = when (Platform.deviceKind) {
        DeviceKind.WINDOWS -> listOf("windows-msi")
        DeviceKind.LINUX -> when {
            File("/usr/bin/dpkg").exists() -> listOf("linux-deb")
            File("/usr/bin/rpm").exists() -> listOf("linux-rpm")
            else -> emptyList()
        }
        else -> emptyList() // there's no Mac version
    }

    actual suspend fun install(bytes: ByteArray, version: String, assetKey: String): String? {
        val ext = when (assetKey) {
            "windows-msi" -> "msi"
            "linux-deb" -> "deb"
            "linux-rpm" -> "rpm"
            else -> throw UserError("This update can't be installed here.")
        }
        val file = withContext(Dispatchers.IO) {
            val dir = File(Platform.dataDir, "updates")
            dir.mkdirs()
            dir.listFiles()?.forEach { it.delete() } // delete older downloads
            File(dir, "SudoVault-${version.filter { it.isDigit() || it == '.' }}.$ext").apply { writeBytes(bytes) }
        }
        return if (ext == "msi") installMsi(file) else {
            // On Linux, installing needs admin rights, so the system's installer takes over and asks for a password.
            ProcessBuilder("xdg-open", file.absolutePath).start()
            "The installer opened. Follow its steps, then restart the app."
        }
    }

    /**
     * Installs the update for your user only, so no admin question pops up. A helper waits for this
     * app to close, installs quietly (just a progress bar), then starts the new version.
     */
    private fun installMsi(file: File): Nothing {
        val sys = System.getenv("SystemRoot") ?: "C:\\Windows"
        val powershell = "$sys\\System32\\WindowsPowerShell\\v1.0\\powershell.exe"
        val msiexec = "$sys\\System32\\msiexec.exe"
        val relaunch = System.getProperty("jpackage.app-path") // set by the packaged launcher
        fun q(s: String) = "'" + s.replace("'", "''") + "'"
        val script = buildString {
            append("Start-Sleep -Seconds 2; ")
            append("\$p = Start-Process -FilePath ${q(msiexec)} -ArgumentList ${q("/i \"${file.absolutePath}\" /passive /norestart")} -Wait -PassThru; ")
            if (relaunch != null) append("if (\$p.ExitCode -eq 0 -or \$p.ExitCode -eq 3010) { Start-Process -FilePath ${q(relaunch)} }")
        }
        // The helper's commands are packed up so no quote marks can get mixed up.
        val encoded = java.util.Base64.getEncoder().encodeToString(script.toByteArray(Charsets.UTF_16LE))
        ProcessBuilder(powershell, "-NoProfile", "-NonInteractive", "-WindowStyle", "Hidden", "-EncodedCommand", encoded).start()
        exitProcess(0)
    }
}
