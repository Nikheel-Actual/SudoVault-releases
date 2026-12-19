package app.sudopersona.ui

import app.sudopersona.bitwarden.VaultCore
import app.sudopersona.sdk.SdkVaultCore
import com.bitwarden.sdk.LogLevel
import com.bitwarden.sdk.initLogger

actual fun createVaultCore(): VaultCore {
    SdkLogging.init()
    return SdkVaultCore()
}

/**
 * The vault library normally prints details (account ids, unlock timing, errors) where they could
 * end up in a log file. This keeps it quiet, unless SUDOVAULT_SDK_LOG is set to
 * trace, debug, info, warn or error to help find a problem.
 * It must run before the vault library is first used. Later calls do nothing.
 */
internal object SdkLogging {
    private var done = false

    @Synchronized
    fun init() {
        if (done) return
        done = true
        val wanted = System.getenv("SUDOVAULT_SDK_LOG")?.trim()?.uppercase()
            ?.let { name -> LogLevel.entries.firstOrNull { it.name == name } }
        runCatching { initLogger(null, wanted ?: LogLevel.ERROR, platformLogger = wanted != null) }
    }
}
