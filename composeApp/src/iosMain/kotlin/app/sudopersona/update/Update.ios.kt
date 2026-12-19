package app.sudopersona.update

/** iPhone apps are updated by the phone's app store, so this is never used. */
actual val platformUpdateVerifier: UpdateVerifier = object : UpdateVerifier {
    override fun verify(data: ByteArray, signature: ByteArray, publicKey: ByteArray): Boolean = false

    override fun sha256(data: ByteArray): ByteArray = throw UnsupportedOperationException("No in-app updates on iOS")
}

actual object UpdateInstaller {
    actual val assetKeys: List<String> = emptyList()

    actual suspend fun install(bytes: ByteArray, version: String, assetKey: String): String? =
        "Update the app from the App Store."
}
