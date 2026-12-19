package app.sudopersona.platform

import app.sudopersona.bitwarden.DeviceKind
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.Structure
import com.sun.jna.WString
import com.sun.jna.win32.StdCallLibrary
import java.security.SecureRandom
import java.util.Base64
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

actual object SecretBox {
    private const val DPAPI = "dpapi"
    private const val KEYRING = "keyring"
    private val b64 = Base64.getEncoder()
    private val unb64 = Base64.getDecoder()

    actual fun seal(plain: String): String? = runCatching {
        when (Platform.deviceKind) {
            DeviceKind.WINDOWS -> "$SEALED_PREFIX$DPAPI:" + b64.encodeToString(Dpapi.protect(plain.encodeToByteArray()))
            else -> {
                val key = Keyring.key(create = true) ?: return null
                "$SEALED_PREFIX$KEYRING:" + b64.encodeToString(Aes.seal(key, plain.encodeToByteArray()))
            }
        }
    }.getOrNull()

    actual fun open(sealed: String): String? = runCatching {
        val body = sealed.removePrefix(SEALED_PREFIX)
        val scheme = body.substringBefore(':')
        val data = unb64.decode(body.substringAfter(':'))
        when (scheme) {
            DPAPI -> Dpapi.unprotect(data).decodeToString()
            KEYRING -> Aes.open(Keyring.key(create = false) ?: return null, data).decodeToString()
            else -> null
        }
    }.getOrNull()

    /* ------------------------------------------------------------ Windows: locked to your Windows user */

    @Suppress("unused", "PropertyName")
    @Structure.FieldOrder("cbData", "pbData")
    class DataBlob : Structure() {
        @JvmField var cbData: Int = 0
        @JvmField var pbData: Pointer? = null
    }

    @Suppress("FunctionName")
    private interface Crypt32 : StdCallLibrary {
        fun CryptProtectData(pDataIn: DataBlob, szDataDescr: WString?, pOptionalEntropy: DataBlob?, pvReserved: Pointer?, pPromptStruct: Pointer?, dwFlags: Int, pDataOut: DataBlob): Boolean
        fun CryptUnprotectData(pDataIn: DataBlob, ppszDataDescr: Pointer?, pOptionalEntropy: DataBlob?, pvReserved: Pointer?, pPromptStruct: Pointer?, dwFlags: Int, pDataOut: DataBlob): Boolean
    }

    @Suppress("FunctionName")
    private interface Kernel32 : StdCallLibrary {
        fun LocalFree(hMem: Pointer?): Pointer?
    }

    private object Dpapi {
        private const val UI_FORBIDDEN = 0x1
        private val crypt32 by lazy { Native.load("Crypt32", Crypt32::class.java) }
        private val kernel32 by lazy { Native.load("Kernel32", Kernel32::class.java) }

        /** An extra word mixed into the lock, so other apps using the same Windows lock can't open it by mistake. */
        private val entropy = "SudoVault refresh token v1".encodeToByteArray()

        fun protect(data: ByteArray): ByteArray = run(data) { input, ent, out -> crypt32.CryptProtectData(input, WString("SudoVault"), ent, null, null, UI_FORBIDDEN, out) }

        fun unprotect(data: ByteArray): ByteArray = run(data) { input, ent, out -> crypt32.CryptUnprotectData(input, null, ent, null, null, UI_FORBIDDEN, out) }

        private fun blob(bytes: ByteArray): DataBlob {
            val mem = com.sun.jna.Memory(bytes.size.toLong().coerceAtLeast(1))
            mem.write(0, bytes, 0, bytes.size)
            return DataBlob().apply { cbData = bytes.size; pbData = mem; write() }
        }

        private fun run(data: ByteArray, call: (DataBlob, DataBlob, DataBlob) -> Boolean): ByteArray {
            val out = DataBlob()
            check(call(blob(data), blob(entropy), out)) { "DPAPI failed (error ${Native.getLastError()})" }
            out.read()
            val ptr = out.pbData ?: error("DPAPI returned nothing")
            try {
                return ptr.getByteArray(0, out.cbData)
            } finally {
                ptr.clear(out.cbData.toLong())
                kernel32.LocalFree(ptr)
            }
        }
    }

    /* ------------------------------------------------------------ Mac / Linux: key kept in the system's keyring */

    private object Aes {
        private val rng = SecureRandom()

        fun seal(key: ByteArray, plain: ByteArray): ByteArray {
            val iv = ByteArray(12).also(rng::nextBytes)
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
            return iv + c.doFinal(plain)
        }

        fun open(key: ByteArray, data: ByteArray): ByteArray {
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, data, 0, 12))
            return c.doFinal(data, 12, data.size - 12)
        }
    }

    /** A random key, kept in the system's password keyring on Mac or Linux. */
    private object Keyring {
        private const val SERVICE = "SudoVault"
        private const val ACCOUNT = "token-key"

        @Volatile private var cached: ByteArray? = null

        @Synchronized
        fun key(create: Boolean): ByteArray? {
            cached?.let { return it }
            val found = lookup()?.let { runCatching { unb64.decode(it.trim()) }.getOrNull() }?.takeIf { it.size == 32 }
            if (found != null) return found.also { cached = it }
            if (!create) return null
            val fresh = ByteArray(32).also(SecureRandom()::nextBytes)
            if (!store(b64.encodeToString(fresh))) return null
            // Read the key back, so nothing is ever locked with a key the keyring didn't really keep.
            val stored = lookup()?.let { runCatching { unb64.decode(it.trim()) }.getOrNull() }
            return stored?.takeIf { it.contentEquals(fresh) }?.also { cached = it }
        }

        private fun lookup(): String? = when (Platform.deviceKind) {
            DeviceKind.MAC -> exec(listOf("security", "find-generic-password", "-s", SERVICE, "-a", ACCOUNT, "-w"))
            else -> exec(listOf("secret-tool", "lookup", "service", SERVICE, "account", ACCOUNT))
        }?.takeIf { it.isNotBlank() }

        private fun store(value: String): Boolean = when (Platform.deviceKind) {
            // The Mac tool only takes the value on its command line. It's a random key, never the secret itself.
            DeviceKind.MAC -> exec(listOf("security", "add-generic-password", "-U", "-s", SERVICE, "-a", ACCOUNT, "-w", value)) != null
            else -> exec(listOf("secret-tool", "store", "--label=SudoVault token key", "service", SERVICE, "account", ACCOUNT), stdin = value) != null
        }

        /** Runs a tool and gives back what it printed if it worked. Otherwise nothing (tool missing, keyring locked, or you said no). */
        private fun exec(cmd: List<String>, stdin: String? = null): String? = runCatching {
            val p = ProcessBuilder(cmd).redirectErrorStream(false).start()
            p.outputStream.use { out -> stdin?.let { out.write(it.encodeToByteArray()) } }
            val text = p.inputStream.bufferedReader().readText()
            if (!p.waitFor(30, TimeUnit.SECONDS)) {
                p.destroyForcibly()
                null
            } else if (p.exitValue() == 0) text else null
        }.getOrNull()
    }
}
