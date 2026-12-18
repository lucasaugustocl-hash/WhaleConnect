package app.whalerocket.connect

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Guarda os PCs pareados (inclusive a chave compartilhada) cifrados com uma chave do
 * Android Keystore, que nunca sai do aparelho.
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

    fun load(): List<PcRecord> {
        val raw = prefs.getString(KEY_DATA, null) ?: return emptyList()
        return try {
            val blob = Base64.decode(raw, Base64.NO_WRAP)
            val iv = blob.copyOfRange(0, 12)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, iv))
            val plain = cipher.doFinal(blob, 12, blob.size - 12)
            json.decodeFromString<List<PcRecord>>(String(plain, Charsets.UTF_8))
        } catch (_: Exception) {
            emptyList() // chave perdida ou dados corrompidos: pareia de novo
        }
    }

    fun save(list: List<PcRecord>) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val enc = cipher.doFinal(json.encodeToString(list).toByteArray(Charsets.UTF_8))
        prefs.edit().putString(KEY_DATA, Base64.encodeToString(cipher.iv + enc, Base64.NO_WRAP)).apply()
    }

    private companion object {
        const val ALIAS = "whale_connect_store_v1"
        const val KEY_DATA = "pcs"
    }
}
