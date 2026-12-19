package app.sudopersona

import app.sudopersona.update.platformUpdateVerifier
import java.security.KeyPairGenerator
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Signs and checks an update list the same way the build's signing step does. */
class UpdateSignatureTest {
    @Test fun signAndVerifyRoundTrip() {
        val pair = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()
        val manifest = """{"version":"1.1.0"}""".encodeToByteArray()
        val sig = Signature.getInstance("SHA256withECDSA").run { initSign(pair.private); update(manifest); sign() }

        assertTrue(platformUpdateVerifier.verify(manifest, sig, pair.public.encoded))
        assertFalse(platformUpdateVerifier.verify("""{"version":"9.9.9"}""".encodeToByteArray(), sig, pair.public.encoded))
        val other = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()
        assertFalse(platformUpdateVerifier.verify(manifest, sig, other.public.encoded))
    }
}
