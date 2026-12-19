package app.sudopersona.platform

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PersistableBundle
import app.sudopersona.bitwarden.DeviceKind
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import java.io.File

/** Keeps a handle to the app so other code can reach it. It's set once when the app starts. */
object AndroidContext {
    lateinit var app: Context
}

actual object Platform {
    actual val deviceKind: DeviceKind = DeviceKind.ANDROID

    private val files by lazy { JvmFiles(File(AndroidContext.app.filesDir, "sudopersona")) }
    private val handler = Handler(Looper.getMainLooper())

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

    private fun clipboard() = AndroidContext.app.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager

    actual fun copySecret(text: String, clearAfterSeconds: Int) {
        val clip = ClipData.newPlainText("SudoVault", text)
        // On newer phones, hide the copied text from the clipboard pop-up and keyboard suggestions.
        clip.description.extras = PersistableBundle().apply {
            putBoolean(if (Build.VERSION.SDK_INT >= 33) ClipDescription.EXTRA_IS_SENSITIVE else "android.content.extra.IS_SENSITIVE", true)
        }
        val cm = clipboard()
        cm.setPrimaryClip(clip)
        if (clearAfterSeconds > 0) {
            handler.postDelayed({
                runCatching {
                    val current = cm.primaryClip?.getItemAt(0)?.text?.toString()
                    if (current == text) cm.clearPrimaryClip()
                }
            }, clearAfterSeconds * 1000L)
        }
    }

    actual fun copyPlain(text: String) {
        clipboard().setPrimaryClip(ClipData.newPlainText("SudoVault", text))
    }

    actual fun openExternal(url: String) {
        val safe = app.sudopersona.browser.safeWebUrl(url)
        AndroidContext.app.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(safe)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
