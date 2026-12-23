package app.whalerocket.connect

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Conta 2FA (TOTP) guardada cifrada no próprio aparelho. */
@Serializable
data class TotpAccount(
    val id: String,
    val label: String,
    val secretBase32: String,
)

/**
 * Guarda os PCs pareados (inclusive a chave compartilhada) e segredos 2FA cifrados com uma
 * chave do Android Keystore, que nunca sai do aparelho.
 */
class SecureStore(context: Context) {
    private val prefs = context.getSharedPreferences("whale_connect", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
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

    private fun decrypt(prefKey: String): String? {
        val raw = prefs.getString(prefKey, null) ?: return null
        return try {
            val blob = Base64.decode(raw, Base64.NO_WRAP)
            val iv = blob.copyOfRange(0, 12)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, iv))
            String(cipher.doFinal(blob, 12, blob.size - 12), Charsets.UTF_8)
        } catch (_: Exception) {
            null
        }
    }

    private fun encrypt(prefKey: String, plain: String) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val enc = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        prefs.edit().putString(prefKey, Base64.encodeToString(cipher.iv + enc, Base64.NO_WRAP)).apply()
    }

    fun load(): List<PcRecord> {
        val plain = decrypt(KEY_DATA) ?: return emptyList()
        return try { json.decodeFromString<List<PcRecord>>(plain) } catch (_: Exception) { emptyList() }
    }

    fun save(list: List<PcRecord>) = encrypt(KEY_DATA, json.encodeToString(list))

    fun loadTotp(): List<TotpAccount> {
        val plain = decrypt(KEY_TOTP) ?: return emptyList()
        return try { json.decodeFromString<List<TotpAccount>>(plain) } catch (_: Exception) { emptyList() }
    }

    fun saveTotp(list: List<TotpAccount>) = encrypt(KEY_TOTP, json.encodeToString(list))

    private companion object {
        const val ALIAS = "whale_connect_store_v1"
        const val KEY_DATA = "pcs"
        const val KEY_TOTP = "totp_accounts"
    }
}
