package app.sudopersona.platform

import okhttp3.Interceptor
import java.io.IOException
import java.security.MessageDigest
import java.security.cert.X509Certificate
import java.util.Base64

/** The error used when a server's certificate doesn't match. It must be this kind of error, or the app would crash instead of just failing the request. */
class TlsPinMismatch(message: String) : IOException(message)

/**
 * Checks each connection to a watched server (your own servers) against [TlsPins]. It runs after
 * the normal certificate check, on the real connection.
 */
object TlsPinning {
    val interceptor = Interceptor { chain ->
        val request = chain.request()
        val host = request.url.host
        val handshake = chain.connection()?.handshake()
        if (handshake != null && TlsPins.isWatched(host)) {
            val certs = handshake.peerCertificates.filterIsInstance<X509Certificate>()
            val keys = certs.map { Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-256").digest(it.publicKey.encoded)) }
            // The last certificate sent is signed by the trusted root. Its issuer is that root's name.
            val anchor = certs.lastOrNull()?.issuerX500Principal?.name.orEmpty()
            TlsPins.check(host, anchor, keys, java.time.Instant.now().toString())?.let { throw TlsPinMismatch(it) }
        }
        chain.proceed(request)
    }
}
