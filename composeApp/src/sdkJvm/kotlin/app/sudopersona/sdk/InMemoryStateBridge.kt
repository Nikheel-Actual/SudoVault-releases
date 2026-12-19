package app.sudopersona.sdk

import com.bitwarden.core.MasterPasswordUnlockData
import com.bitwarden.core.StateBridgeForeignImpl
import com.bitwarden.core.V2EncryptedMigrationsGracePeriodStart
import com.bitwarden.core.V2UpgradeToken
import com.bitwarden.core.WebAuthnPrfUnlockData
import com.bitwarden.core.WrappedAccountCryptographicState
import com.bitwarden.crypto.EncString
import com.bitwarden.crypto.Kdf
import com.bitwarden.crypto.KeyId
import com.bitwarden.crypto.PasswordProtectedKeyEnvelope
import com.bitwarden.crypto.SymmetricCryptoKey

/*
 * Adapted from the vault library's own test code, used under GPL-3.0.
 * Keeps the vault library's key information in memory only. When the app locks, it's thrown
 * away and a new, empty one is made, so nothing is kept after the vault closes.
 */
internal class InMemoryStateBridge : StateBridgeForeignImpl {
    @Volatile private var userKey: SymmetricCryptoKey? = null
    @Volatile private var userKeyId: KeyId? = null
    @Volatile private var persistentPinEnvelope: PasswordProtectedKeyEnvelope? = null
    @Volatile private var ephemeralPinEnvelope: PasswordProtectedKeyEnvelope? = null
    @Volatile private var encryptedPin: EncString? = null
    @Volatile private var pinLength: UInt? = null
    @Volatile private var v2UpgradeToken: V2UpgradeToken? = null
    @Volatile private var accountCryptographicState: WrappedAccountCryptographicState? = null
    @Volatile private var masterpasswordUnlockData: MasterPasswordUnlockData? = null
    @Volatile private var webauthnPrfUnlockData: WebAuthnPrfUnlockData? = null
    @Volatile private var kdfConfig: Kdf? = null
    @Volatile
    private var v2EncryptedMigrationsGracePeriodStart: V2EncryptedMigrationsGracePeriodStart? = null

    override suspend fun setUserKey(value: SymmetricCryptoKey) { userKey = value }
    override suspend fun getUserKey(): SymmetricCryptoKey? = userKey
    override suspend fun clearUserKey() { userKey = null }

    override suspend fun setUserKeyId(value: KeyId) { userKeyId = value }
    override suspend fun getUserKeyId(): KeyId? = userKeyId
    override suspend fun clearUserKeyId() { userKeyId = null }

    override suspend fun setPersistentPinEnvelope(value: PasswordProtectedKeyEnvelope) {
        persistentPinEnvelope = value
    }
    override suspend fun getPersistentPinEnvelope(): PasswordProtectedKeyEnvelope? =
        persistentPinEnvelope
    override suspend fun clearPersistentPinEnvelope() { persistentPinEnvelope = null }

    override suspend fun setEphemeralPinEnvelope(value: PasswordProtectedKeyEnvelope) {
        ephemeralPinEnvelope = value
    }
    override suspend fun getEphemeralPinEnvelope(): PasswordProtectedKeyEnvelope? =
        ephemeralPinEnvelope
    override suspend fun clearEphemeralPinEnvelope() { ephemeralPinEnvelope = null }

    override suspend fun setEncryptedPin(value: EncString) { encryptedPin = value }
    override suspend fun getEncryptedPin(): EncString? = encryptedPin
    override suspend fun clearEncryptedPin() { encryptedPin = null }

    override suspend fun setPinLength(value: UInt) { pinLength = value }
    override suspend fun getPinLength(): UInt? = pinLength
    override suspend fun clearPinLength() { pinLength = null }

    override suspend fun setV2UpgradeToken(value: V2UpgradeToken) { v2UpgradeToken = value }
    override suspend fun getV2UpgradeToken(): V2UpgradeToken? = v2UpgradeToken
    override suspend fun clearV2UpgradeToken() { v2UpgradeToken = null }

    override suspend fun setAccountCryptographicState(value: WrappedAccountCryptographicState) {
        accountCryptographicState = value
    }
    override suspend fun getAccountCryptographicState(): WrappedAccountCryptographicState? =
        accountCryptographicState
    override suspend fun clearAccountCryptographicState() { accountCryptographicState = null }

    override suspend fun setMasterpasswordUnlockData(value: MasterPasswordUnlockData) {
        masterpasswordUnlockData = value
    }
    override suspend fun getMasterpasswordUnlockData(): MasterPasswordUnlockData? =
        masterpasswordUnlockData
    override suspend fun clearMasterpasswordUnlockData() { masterpasswordUnlockData = null }

    override suspend fun setWebauthnPrfUnlockData(value: WebAuthnPrfUnlockData) {
        webauthnPrfUnlockData = value
    }
    override suspend fun getWebauthnPrfUnlockData(): WebAuthnPrfUnlockData? = webauthnPrfUnlockData
    override suspend fun clearWebauthnPrfUnlockData() { webauthnPrfUnlockData = null }

    override suspend fun setKdfConfig(value: Kdf) { kdfConfig = value }
    override suspend fun getKdfConfig(): Kdf? = kdfConfig
    override suspend fun clearKdfConfig() { kdfConfig = null }

    override suspend fun setV2EncryptedMigrationsGracePeriodStart(
        value: V2EncryptedMigrationsGracePeriodStart,
    ) {
        v2EncryptedMigrationsGracePeriodStart = value
    }
    override suspend fun getV2EncryptedMigrationsGracePeriodStart(): V2EncryptedMigrationsGracePeriodStart? =
        v2EncryptedMigrationsGracePeriodStart
    override suspend fun clearV2EncryptedMigrationsGracePeriodStart() {
        v2EncryptedMigrationsGracePeriodStart = null
    }
}

