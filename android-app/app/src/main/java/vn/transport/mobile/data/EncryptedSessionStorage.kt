package vn.transport.mobile.data

import android.content.Context
import android.annotation.SuppressLint
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONArray
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Only the opaque session cookie is retained. Passwords and card PINs are never persisted. */
@SuppressLint("ApplySharedPref") // Session rotation/removal must reach disk before the next API operation.
class EncryptedSessionStorage(context: Context) : SessionStorage {
    private val preferences = context.getSharedPreferences("transit_session", Context.MODE_PRIVATE)
    private val alias = "vn.transport.mobile.session"
    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(alias, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
        }.generateKey()
    }
    override fun read(): List<String> {
        val stored = preferences.getString("cookie", null) ?: return emptyList()
        return try {
            val pieces = stored.split(":", limit = 2)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, Base64.decode(pieces[0], Base64.NO_WRAP)))
            val json = JSONArray(String(cipher.doFinal(Base64.decode(pieces[1], Base64.NO_WRAP)), Charsets.UTF_8))
            (0 until json.length()).map(json::getString)
        } catch (_: Exception) { clear(); emptyList() }
    }
    override fun write(cookies: List<String>) {
        if (cookies.isEmpty()) { clear(); return }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key()) }
        val encrypted = cipher.doFinal(JSONArray(cookies).toString().toByteArray(Charsets.UTF_8))
        val stored = Base64.encodeToString(cipher.iv, Base64.NO_WRAP) + ":" + Base64.encodeToString(encrypted, Base64.NO_WRAP)
        check(preferences.edit().putString("cookie", stored).commit()) { "Không lưu được phiên đăng nhập trên thiết bị." }
    }
    override fun clear() { preferences.edit().remove("cookie").commit() }
}
