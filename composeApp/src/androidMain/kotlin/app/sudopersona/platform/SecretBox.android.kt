package app.sudopersona.platform

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Locks and unlocks small secrets with a key the phone keeps for itself. The key can't be copied out, and lives in the phone's security chip when it has one. */
actual object SecretBox {
    private const val SCHEME = "aks"
    private const val ALIAS = "sudovault-token-key"

    private fun key(create: Boolean): SecretKey? {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        if (!create) return null
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return gen.generateKey()
    }

    actual fun seal(plain: String): String? = runCatching {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, key(create = true))
        val out = c.iv + c.doFinal(plain.encodeToByteArray())
        "$SEALED_PREFIX$SCHEME:" + Base64.encodeToString(out, Base64.NO_WRAP)
    }.getOrNull()

    actual fun open(sealed: String): String? = runCatching {
        val body = sealed.removePrefix(SEALED_PREFIX)
        if (body.substringBefore(':') != SCHEME) return null
        val data = Base64.decode(body.substringAfter(':'), Base64.NO_WRAP)
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, key(create = false) ?: return null, GCMParameterSpec(128, data, 0, 12))
        c.doFinal(data, 12, data.size - 12).decodeToString()
    }.getOrNull()
}
