package app.sudopersona.platform

/**
 * On iPhone this doesn't lock anything itself: it passes data through unchanged. The phone
 * already keeps each app's files locked and hidden from other apps.
 */
actual object SecretBox {
    actual fun seal(plain: String): String? = null

    actual fun open(sealed: String): String? = null
}
