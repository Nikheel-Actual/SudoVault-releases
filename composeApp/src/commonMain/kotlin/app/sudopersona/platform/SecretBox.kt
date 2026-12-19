package app.sudopersona.platform

/**
 * Locks small secrets (like the key that keeps you signed in) with a key that the device keeps
 * for your user only. If someone copies the app's folder to another computer or user, they can't open it.
 *
 * Locked values look like `sv1:<scheme>:<base64>`. Anything else is an old, unlocked value.
 */
expect object SecretBox {
    /** The locked form of [plain]. Nothing if this device has no place to keep keys (then it stays unlocked). */
    fun seal(plain: String): String?

    /** The unlocked value of a locked string. Nothing if it can't be opened here (another computer or user, or the key is gone). */
    fun open(sealed: String): String?
}

const val SEALED_PREFIX = "sv1:"

fun isSealed(value: String): Boolean = value.startsWith(SEALED_PREFIX)

/**
 * App files that are locked as a whole with [SecretBox], so a copied app folder shows nothing
 * (not which accounts, servers or how many identities). Unlocked files from older versions are
 * read once and then locked. If the device has no place to keep keys, files stay unlocked.
 */
object SealedFiles {
    /** The file's text. Nothing if it's missing, or locked with a key this device or user doesn't have. */
    fun read(name: String): String? {
        val text = Platform.readFile(name) ?: return null
        if (isSealed(text)) return SecretBox.open(text)
        write(name, text) // an old unlocked file: lock it now
        return text
    }

    fun write(name: String, text: String) = Platform.writeFile(name, SecretBox.seal(text) ?: text)
}
