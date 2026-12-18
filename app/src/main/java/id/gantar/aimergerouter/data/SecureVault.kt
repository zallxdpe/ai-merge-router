package id.gantar.aimergerouter.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.KeyStore
import java.security.MessageDigest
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
 * Penulisan versi 1.1.1 (atomik + tahan crash):
 * - Tulis dulu ke keys.vault.tmp, fsync, verifikasi baca-balik (dekripsi ulang harus
 *   sama), baru direname menjadi keys.vault. Kalau listrik/matikan aplikasi datang di
 *   tengah jalan, file lama tidak pernah setengah jadi.
 * - Sebelum menimpa, file lama diputar ke backup bergilir: .bak1 (terbaru), .bak2,
 *   .bak3 (terlama), masing-masing dengan checksum SHA-256 di .bakN.sum.
 * - Kalau keys.vault utama rusak/tak terbaca, dibaca berurutan .bak1 -> .bak2 -> .bak3;
 *   backup pertama yang valid dipulihkan ke keys.vault dan pesannya muncul di tab
 *   Provider (vaultError) tanpa pernah menampilkan isi key.
 * - Format lama (tanpa checksum) tetap bisa dibaca supaya key lama tidak hilang saat
 *   upgrade dari 1.1.0.
 */
class SecureVault(context: Context) {

    private val dir: File = context.filesDir
    private val file = File(dir, "keys.vault")
    private val sumFile = File(dir, "keys.vault.sum")
    private val backups = (1..3).map { n ->
        Triple(File(dir, "keys.vault.bak$n"), File(dir, "keys.vault.bak$n.sum"), n)
    }
    private var cache: MutableMap<String, String>? = null
    private var lastError: String? = null

    /** Pesan kejadian penting terakhir (rusak/pulih), untuk UI. Tanpa isi key. */
    fun error(): String? = lastError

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

    /** Bentuk tertutup untuk UI: 4 karakter awal + titik-titik + 4 terakhir, panjang saja. */
    @Synchronized
    fun masked(id: String): String? {
        val v = read()[id] ?: return null
        return if (v.length <= 8) "•••• (${v.length} karakter)"
        else "${v.take(4)}••••${v.takeLast(4)} (${v.length} karakter)"
    }

    // ---------------------------------------------------------------- internal

    private fun read(): Map<String, String> {
        cache?.let { return it }
        val loaded = loadBest()
        cache = loaded.toMutableMap()
        return loaded
    }

    /** Coba file utama, lalu backup .bak1..3 berurutan. Pulihkan otomatis kalau ada yang valid. */
    private fun loadBest(): Map<String, String> {
        if (!file.exists() || file.length() == 0L) {
            // file utama hilang tapi backup masih ada -> pulihkan
            for ((bak, _, n) in backups) {
                val map = tryRead(bak, verifySum = true)
                if (map != null) {
                    restoreFrom(bak)
                    lastError = "keys.vault hilang, dipulihkan dari backup ke-$n."
                    return map
                }
            }
            return emptyMap()
        }
        val map = tryRead(file, verifySum = sumFile.exists())
        if (map != null) return map

        lastError = "keys.vault rusak, mencoba backup..."
        for ((bak, _, n) in backups) {
            val recovered = tryRead(bak, verifySum = true)
            if (recovered != null) {
                restoreFrom(bak)
                lastError = "keys.vault rusak, berhasil dipulihkan dari backup ke-$n."
                return recovered
            }
        }
        runCatching { file.delete(); sumFile.delete() }
        lastError = "keys.vault dan semua backup tidak terbaca; mulai kosong. " +
            "Penyebab umum: data dipulihkan ke perangkat lain (key terikat Android Keystore " +
            "perangkat). Masukkan ulang key di tab Provider."
        return emptyMap()
    }

    /** Kembalikan null kalau file tidak ada atau gagal dekripsi/checksum. */
    private fun tryRead(f: File, verifySum: Boolean): Map<String, String>? {
        if (!f.exists() || f.length() == 0L) return null
        val blob = runCatching { f.readBytes() }.getOrNull() ?: return null
        val sumFile = File(dir, f.name + ".sum")
        if (verifySum && sumFile.exists()) {
            val expected = runCatching { sumFile.readText().trim() }.getOrNull() ?: ""
            if (expected.isNotEmpty() && checksumOf(blob) != expected) return null
        }
        return runCatching {
            val json = JSONObject(decrypt(blob))
            val out = LinkedHashMap<String, String>()
            val it = json.keys()
            while (it.hasNext()) {
                val k = it.next()
                out[k] = json.optString(k)
            }
            out
        }.getOrNull()
    }

    /** Pulihkan [from] ke file utama secara atomik, lengkap dengan checksumnya. */
    private fun restoreFrom(from: File) {
        runCatching {
            val tmp = File(dir, "keys.vault.recover.tmp")
            from.copyTo(tmp, overwrite = true)
            fsync(tmp)
            if (!tmp.renameTo(file)) {
                tmp.delete()
                return
            }
            File(dir, from.name + ".sum").copyTo(sumFile, overwrite = true)
        }
    }

    private fun write(map: Map<String, String>) {
        cache = map.toMutableMap()
        val json = JSONObject()
        for ((k, v) in map) json.put(k, v)
        val blob = encrypt(json.toString())

        val oldOk = tryRead(file, verifySum = sumFile.exists()) != null
        if (oldOk && file.exists()) rotateBackups()

        // 1) tulis ke file sementara + fsync
        val tmp = File(dir, "keys.vault.tmp")
        try {
            FileOutputStream(tmp).use { out ->
                out.write(blob)
                out.flush()
                out.fd.sync()
            }
        } catch (t: Throwable) {
            tmp.delete()
            lastError = "Gagal menulis vault (${t.javaClass.simpleName}); data lama tetap utuh."
            return
        }

        // 2) verifikasi baca-balik: dekripsi ulang harus persis json yang sama
        val verified = runCatching { decrypt(tmp.readBytes()) == json.toString() }.getOrDefault(false)
        if (!verified) {
            tmp.delete()
            lastError = "Verifikasi tulisan vault gagal; data lama tidak disentuh, coba simpan lagi."
            return
        }

        // 3) rename atomik + simpan checksum
        if (tmp.renameTo(file)) {
            runCatching { sumFile.writeText(checksumOf(file.readBytes())) }
        } else {
            tmp.delete()
            lastError = "Gagal memindahkan vault; data lama tetap utuh."
        }
    }

    /** Putar backup: bak3 <- bak2 <- bak1 <- file utama, semua dengan checksumnya. */
    private fun rotateBackups() {
        runCatching {
            val oldest = backups[2]
            oldest.first.delete(); oldest.second.delete()
            // bak3 <- bak2
            backups[1].first.copyTo(backups[0].first, overwrite = true)
            backups[1].second.copyTo(backups[0].second, overwrite = true)
            // bak2 <- bak1
            backups[0].first.copyTo(backups[1].first, overwrite = true)
            backups[0].second.copyTo(backups[1].second, overwrite = true)
            // bak1 <- file utama
            file.copyTo(backups[0].first, overwrite = true)
            sumFile.copyTo(backups[0].second, overwrite = true)
        }
    }

    private fun fsync(f: File) {
        FileInputStream(f).use { it.fd.sync() }
    }

    private fun checksumOf(blob: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(blob)
        return digest.joinToString("") { "%02x".format(it) }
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

    private companion object {
        const val KEYSTORE = "AndroidKeyStore"
        const val ALIAS = "aimr_vault_key_v1"
        const val TRANSFORM = "AES/GCM/NoPadding"
        const val IV_LENGTH = 12
    }
}
