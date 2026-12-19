package app.sudopersona.bitwarden

import app.sudopersona.core.UserError
import kotlinx.serialization.Serializable

/** Where the vault lives: the hosted service (US or EU), or a server you run yourself. */
@Serializable
data class ServerConfig(
    val kind: Kind,
    /** The address of your own server, like https://vault.example.com. Empty for the hosted service. */
    val baseUrl: String = "",
) {
    @Serializable
    enum class Kind { CLOUD_US, CLOUD_EU, SELF_HOSTED }

    val apiUrl: String
        get() = when (kind) {
            Kind.CLOUD_US -> "https://api.bitwarden.com"
            Kind.CLOUD_EU -> "https://api.bitwarden.eu"
            Kind.SELF_HOSTED -> "${base()}/api"
        }

    val identityUrl: String
        get() = when (kind) {
            Kind.CLOUD_US -> "https://identity.bitwarden.com"
            Kind.CLOUD_EU -> "https://identity.bitwarden.eu"
            Kind.SELF_HOSTED -> "${base()}/identity"
        }

    val webVaultUrl: String
        get() = when (kind) {
            Kind.CLOUD_US -> "https://vault.bitwarden.com"
            Kind.CLOUD_EU -> "https://vault.bitwarden.eu"
            Kind.SELF_HOSTED -> base()
        }

    /** Where this server hands out website icons. */
    val iconsUrl: String
        get() = when (kind) {
            Kind.CLOUD_US -> "https://icons.bitwarden.net"
            Kind.CLOUD_EU -> "https://icons.bitwarden.eu"
            Kind.SELF_HOSTED -> "${base()}/icons"
        }

    val label: String
        get() = when (kind) {
            Kind.CLOUD_US -> "Bitwarden cloud (US)"
            Kind.CLOUD_EU -> "Bitwarden cloud (EU)"
            Kind.SELF_HOSTED -> base().removePrefix("https://")
        }

    private fun base() = baseUrl.trim().trimEnd('/')

    companion object {
        /** Checks your own server's address: it must start with https, and may only have a folder path after it. */
        fun selfHosted(url: String): ServerConfig {
            val u = url.trim().trimEnd('/')
            if (!Regex("^https://[A-Za-z0-9.-]+(:\\d+)?(/[A-Za-z0-9._~/-]*)?$").matches(u)) {
                throw UserError("Enter your server address, starting with https:// (e.g. https://vault.example.com).")
            }
            return ServerConfig(Kind.SELF_HOSTED, u)
        }
    }
}

/** How the server says to turn your master password into a key. Type 0 is PBKDF2-SHA256, type 1 is Argon2id. */
@Serializable
data class KdfConfig(val type: Int, val iterations: Int, val memoryMiB: Int? = null, val parallelism: Int? = null) {
    init {
        require(type == 0 || type == 1) { "Unsupported KDF type $type" }
    }
}

/** The kinds of device this app runs on, with the numbers and names the server uses for them. */
enum class DeviceKind(val deviceType: Int, val clientId: String) {
    ANDROID(0, "mobile"),
    IOS(1, "mobile"),
    WINDOWS(6, "desktop"),
    MAC(7, "desktop"),
    LINUX(8, "desktop"),
}
