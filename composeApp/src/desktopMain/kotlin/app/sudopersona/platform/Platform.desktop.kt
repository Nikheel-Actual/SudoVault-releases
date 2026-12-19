package app.sudopersona.platform

import app.sudopersona.bitwarden.DeviceKind
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import java.awt.Desktop
import java.awt.Toolkit
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.StringSelection
import java.io.File
import java.net.URI
import java.util.Timer
import kotlin.concurrent.schedule

actual object Platform {
    private val os = System.getProperty("os.name").lowercase()

    actual val deviceKind: DeviceKind = when {
        os.contains("win") -> DeviceKind.WINDOWS
        os.contains("mac") -> DeviceKind.MAC
        else -> DeviceKind.LINUX
    }

    /** The folder for the app's own files: %APPDATA%\SudoPersona on Windows, ~/.config/sudopersona on Linux. */
    val dataDir: File = when (deviceKind) {
        DeviceKind.WINDOWS -> File(System.getenv("APPDATA") ?: "${System.getProperty("user.home")}\\AppData\\Roaming", "SudoPersona")
        DeviceKind.MAC -> File(System.getProperty("user.home"), "Library/Application Support/SudoPersona")
        else -> File(System.getenv("XDG_CONFIG_HOME") ?: "${System.getProperty("user.home")}/.config", "sudopersona")
    }.let { base -> System.getenv("SUDOPERSONA_DATA_DIR")?.let(::File) ?: base }

    private val files by lazy { JvmFiles(dataDir) }
    private val timer = Timer("clipboard-clear", true)

    actual fun httpClient(route: NetworkRoute?): HttpClient = HttpClient(OkHttp) {
        engine {
            addNetworkInterceptor(TlsPinning.interceptor)
            config { routeThrough(route) }
        }
        install(HttpTimeout) {
            requestTimeoutMillis = 60_000
            connectTimeoutMillis = 15_000
        }
        expectSuccess = false
    }

    actual fun findTorPort(): Int? = app.sudopersona.platform.findTorPort()

    actual fun iconHttpClient(route: NetworkRoute?): HttpClient = HttpClient(OkHttp) {
        engine {
            config {
                routeThrough(route)
                followRedirects(false)
                followSslRedirects(false)
                cache(null)
                cookieJar(okhttp3.CookieJar.NO_COOKIES)
                addNetworkInterceptor(TlsPinning.interceptor)
            }
        }
        install(HttpTimeout) {
            requestTimeoutMillis = 10_000
            connectTimeoutMillis = 10_000
        }
        followRedirects = false
        expectSuccess = false
    }

    actual fun readFile(name: String): String? = files.read(name)

    actual fun writeFile(name: String, text: String) = files.write(name, text)

    actual fun deleteFile(name: String) = files.delete(name)

    actual fun copySecret(text: String, clearAfterSeconds: Int) {
        val clipboard = Toolkit.getDefaultToolkit().systemClipboard
        clipboard.setContents(StringSelection(text), null)
        if (clearAfterSeconds > 0) {
            timer.schedule(clearAfterSeconds * 1000L) {
                runCatching {
                    val current = clipboard.getData(DataFlavor.stringFlavor) as? String
                    if (current == text) clipboard.setContents(StringSelection(""), null)
                }
            }
        }
    }

    actual fun copyPlain(text: String) {
        Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(text), null)
    }

    actual fun openExternal(url: String) {
        val safe = app.sudopersona.browser.safeWebUrl(url)
        if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
            Desktop.getDesktop().browse(URI(safe))
        } else if (deviceKind == DeviceKind.LINUX) {
            ProcessBuilder("xdg-open", safe).start()
        }
    }
}
