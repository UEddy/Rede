package app.reved.vault

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.core.content.edit
import app.reved.wallet.Base58
import org.bouncycastle.crypto.params.Ed25519PrivateKeyParameters
import org.bouncycastle.crypto.signers.Ed25519Signer
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * A Solana key that lives in reved on this phone and signs vault transactions (F8).
 *
 * The Ed25519 seed is encrypted with an AES key held by Android Keystore, which never leaves the
 * phone's secure hardware. On devnet this keeps the demo independent of wallet network settings;
 * the same key also makes this phone someone else's trusted person.
 */
class DeviceKey(context: Context, private val name: String) {
    private val prefs = context.applicationContext.getSharedPreferences("vault.keys", Context.MODE_PRIVATE)

    private val seed: ByteArray by lazy { load() ?: create() }

    val publicKey: ByteArray by lazy { Ed25519PrivateKeyParameters(seed, 0).generatePublicKey().encoded }
    val address: String get() = Base58.encode(publicKey)

    /** Whether this phone has made the key yet. Reading [address] makes it. */
    val exists: Boolean get() = prefs.contains(name)

    fun sign(message: ByteArray): ByteArray = Ed25519Signer().run {
        init(true, Ed25519PrivateKeyParameters(seed, 0))
        update(message, 0, message.size)
        generateSignature()
    }

    private fun load(): ByteArray? {
        val blob = prefs.getString(name, null) ?: return null
        val bytes = Base64.decode(blob, Base64.NO_WRAP)
        val cipher = Cipher.getInstance(AES)
        cipher.init(Cipher.DECRYPT_MODE, wrapKey(), GCMParameterSpec(128, bytes, 0, 12))
        return cipher.doFinal(bytes, 12, bytes.size - 12)
    }

    private fun create(): ByteArray {
        val seed = ByteArray(32).also { SecureRandom().nextBytes(it) }
        val cipher = Cipher.getInstance(AES)
        cipher.init(Cipher.ENCRYPT_MODE, wrapKey())
        val blob = cipher.iv + cipher.doFinal(seed)
        prefs.edit { putString(name, Base64.encodeToString(blob, Base64.NO_WRAP)) }
        return seed
    }

    private fun wrapKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build(),
        )
        return gen.generateKey()
    }

    companion object {
        private const val ALIAS = "reved.vault"
        private const val AES = "AES/GCM/NoPadding"

        /** Your key: owner of your vault, and trusted person for anyone who adds you. */
        fun mine(context: Context) = DeviceKey(context, "owner")

        /** A stand-in trusted person on the same phone, so the cancel can be tried alone. */
        fun demoTrusted(context: Context) = DeviceKey(context, "demo-trusted")
    }
}
