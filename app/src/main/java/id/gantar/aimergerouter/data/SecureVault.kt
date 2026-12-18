package id.gantar.aimergerouter.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import org.json.JSONObject
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Penyimpanan API key.
 *
 * - Kunci enkripsi AES-256-GCM dibuat dan disimpan di dalam Android Keystore, jadi
 *   kunci itu sendiri tidak pernah ada di disk.
 * - Ciphertext disimpan di private storage aplikasi (filesDir/keys.vault), terenkripsi
 *   sebagai [12 byte IV][ciphertext+tag].
 * - Tidak pernah ada key yang ditulis ke Logcat, notifikasi, atau dikirim ke server lain.
 *   Aplikasi juga mematikan backup (allowBackup=false) di AndroidManifest.
 *
 * Ini implementasi Keystore langsung supaya APK tetap kecil (tanpa dependency tambahan).
 * Kalau kamu mau versi EncryptedSharedPreferences, lihat docs/cara-pakai.md.
 */
class SecureVault(context: Context) {

    private val file = File(context.filesDir, "keys.vault")
    private var cache: MutableMap<String, String>? = null

    @Synchronized
    fun put(id: String, value: String) {
        val map = read().toMutableMap()
        map[id] = value.trim()
        write(map)
    }

    @Synchronized
    fun get(id: String): String? = read()[id]

    @Synchronized
    fun has(id: String): Boolean = !read()[id].isNullOrBlank()

    @Synchronized
    fun remove(id: String) {
        val map = read().toMutableMap()
        map.remove(id)
        write(map)
    }

    @Synchronized
    fun ids(): Set<String> = read().keys.toSet()

    // ---------------------------------------------------------------- internal

    private fun read(): Map<String, String> {
        cache?.let { return it }
        val loaded: Map<String, String> = try {
            if (!file.exists() || file.length() == 0L) {
                emptyMap()
            } else {
                val json = JSONObject(decrypt(file.readBytes()))
                val out = HashMap<String, String>()
                val it = json.keys()
                while (it.hasNext()) {
                    val k = it.next()
                    out[k] = json.optString(k)
                }
                out
            }
        } catch (t: Throwable) {
            // Key tidak valid lagi (mis. data restored di perangkat lain) -> mulai bersih.
            runCatching { file.delete() }
            emptyMap()
        }
        cache = loaded.toMutableMap()
        return loaded
    }

    private fun write(map: Map<String, String>) {
        cache = map.toMutableMap()
        val json = JSONObject()
        for ((k, v) in map) json.put(k, v)
        val blob = encrypt(json.toString())
        runCatching { file.writeBytes(blob) }
    }

    private fun secretKey(): SecretKey {
        val ks = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        val existing = ks.getEntry(ALIAS, null)
        if (existing is KeyStore.SecretKeyEntry) return existing.secretKey
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(
                ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .setRandomizedEncryptionRequired(true)
                .build()
        )
        return generator.generateKey()
    }

    private fun encrypt(plain: String): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORM)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        val iv = cipher.iv
        val body = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        return iv + body
    }

    private fun decrypt(blob: ByteArray): String {
        require(blob.size > IV_LENGTH)
        val iv = blob.copyOfRange(0, IV_LENGTH)
        val body = blob.copyOfRange(IV_LENGTH, blob.size)
        val cipher = Cipher.getInstance(TRANSFORM)
        cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(128, iv))
        return String(cipher.doFinal(body), Charsets.UTF_8)
    }

    /** Ringkasan status untuk UI: key tidak pernah ditampilkan, hanya panjangnya. */
    fun describe(id: String): String {
        val v = get(id)
        return if (v.isNullOrEmpty()) "-" else "tersimpan (${v.length} karakter)"
    }

    private companion object {
        const val KEYSTORE = "AndroidKeyStore"
        const val ALIAS = "aimr_vault_key_v1"
        const val TRANSFORM = "AES/GCM/NoPadding"
        const val IV_LENGTH = 12
    }
}
