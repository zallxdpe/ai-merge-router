package id.gantar.aimergerouter.vm

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import id.gantar.aimergerouter.data.KeyStatus
import id.gantar.aimergerouter.data.PresetModel
import id.gantar.aimergerouter.data.ProviderConfig
import id.gantar.aimergerouter.data.ProviderRepository
import id.gantar.aimergerouter.net.Api
import id.gantar.aimergerouter.net.FailoverRouter
import id.gantar.aimergerouter.net.ImageResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class ProviderViewModel(app: Application) : AndroidViewModel(app) {

    private val repo = ProviderRepository.get(app)
    private val router = FailoverRouter(repo)

    val providers = repo.providers
    val log = repo.routerLog
    val settings = repo.settings
    val testing = MutableStateFlow<String?>(null)
    val message = MutableStateFlow<String?>(null)

    val totalPresets = repo.totalPresets
    val vaultError = repo.vaultError

    fun maskedKey(id: String): String? = repo.keyMasked(id)

    fun saveKey(id: String, key: String) {
        repo.saveKey(id, key)
        message.value = if (key.isBlank()) {
            "Key dihapus. Tidak ada lagi salinan di perangkat."
        } else {
            "Key tersimpan terenkripsi (Android Keystore) dan provider diaktifkan."
        }
    }

    fun clearKey(id: String) {
        repo.saveKey(id, "", autoEnable = false)
        message.value = "Key dihapus untuk provider itu."
    }

    fun toggle(id: String, enabled: Boolean) = repo.setEnabled(id, enabled)
    fun move(id: String, delta: Int) = repo.move(id, delta)
    fun moveToTop(id: String) = repo.moveToTop(id)
    fun setModel(id: String, model: String) = repo.setModel(id, model)
    fun setUseAnthropic(id: String, value: Boolean) = repo.setUseAnthropic(id, value)
    fun setBaseUrl(id: String, url: String) = repo.setBaseUrl(id, url)
    fun setPlaceholder(id: String, name: String, value: String) = repo.setPlaceholder(id, name, value)
    fun clearCooldown(id: String) = repo.clearCooldown(id)
    fun resetStatuses() {
        repo.resetAllStatuses()
        message.value = "Semua status dan cooldown direset."
    }

    fun clearLog() = repo.clearLog()

    fun addCustom(name: String, baseUrl: String, apiType: String, model: String) {
        if (baseUrl.isBlank() && name.isNotBlank()) {
            message.value = "Base URL wajib diisi kalau kamu langsung memberi nama."
            return
        }
        val id = repo.addCustom(name, baseUrl, apiType, model)
        message.value = if (id == null) {
            "Slot key sudah penuh (${repo.customSlotCount()}/${repo.slotLimit()}). Hapus slot yang tidak dipakai dulu."
        } else {
            "Slot key baru ditambahkan di urutan paling bawah. Tempel key-nya di slot itu."
        }
    }

    /** Tambah slot key kosong sekaligus, buat yang mau paste banyak key. */
    fun addSlots(count: Int) {
        val added = repo.addEmptySlots(count)
        message.value = if (added == 0) {
            "Slot key sudah penuh (${repo.customSlotCount()}/${repo.slotLimit()})."
        } else {
            "$added slot key kosong ditambahkan. Sekarang ${repo.customSlotCount()}/${repo.slotLimit()} slot terpakai."
        }
    }

    fun slotLabel(): String = "${repo.customSlotCount()}/${repo.slotLimit()} slot key manual"

    fun remove(id: String) {
        repo.remove(id)
        message.value = "Provider custom dihapus."
    }

    fun test(id: String) {
        val cfg = repo.byId(id) ?: return
        viewModelScope.launch {
            testing.value = id
            val result = router.testProvider(cfg)
            testing.value = null
            message.value = "${cfg.name}: ${result.message}"
        }
    }

    fun testAll() {
        viewModelScope.launch {
            val targets = repo.providers.value.filter { it.usable }.take(25)
            if (targets.isEmpty()) {
                message.value = "Aktifkan provider dan isi key dulu, baru bisa dites."
                return@launch
            }
            var ok = 0
            for (cfg in targets) {
                testing.value = cfg.id
                val result = router.testProvider(cfg)
                if (result.ok) ok++
            }
            testing.value = null
            message.value = "Tes selesai: $ok dari ${targets.size} provider aktif menjawab."
        }
    }

    fun setStream(enabled: Boolean) = repo.setStream(enabled)
    fun setMaxTokens(value: Int) = repo.setMaxTokens(value)
    fun setSystemPrompt(value: String) = repo.setSystemPrompt(value)

    fun statusBadge(cfg: ProviderConfig): String = when {
        cfg.needsAdapter -> "perlu adapter"
        cfg.status == KeyStatus.OK -> "aktif"
        cfg.status == KeyStatus.LIMITED -> "kena limit"
        cfg.status == KeyStatus.INVALID -> "key invalid"
        cfg.status == KeyStatus.ERROR -> "error"
        !cfg.requiresKey -> "tanpa key"
        cfg.hasKey -> "key tersimpan"
        else -> "belum ada key"
    }

    // -------------------------------------------------- generator gambar (opsional)

    val imageProviders get() = repo.providers.value.filter { it.imageModels().isNotEmpty() || it.isCustom }

    fun modelsFor(id: String): List<PresetModel> = repo.byId(id)?.availableModels ?: emptyList()

    fun renderImage(
        providerId: String,
        model: String,
        prompt: String,
        onResult: (String) -> Unit
    ) {
        viewModelScope.launch {
            val cfg = repo.byId(providerId)
            if (cfg == null) {
                onResult("Provider tidak ditemukan.")
                return@launch
            }
            testing.value = providerId
            val outcome = withContext(Dispatchers.IO) {
                runCatching {
                    val key = repo.keyOf(providerId)
                    val result = Api.generateImage(cfg, model, prompt, key)
                    when (result) {
                        is ImageResult.Base64 -> "b64:" + result.value
                        is ImageResult.Url -> "url:" + result.value
                    }
                }.getOrElse { "err:" + Api.redact(it.message ?: it.javaClass.simpleName, repo.keyOf(providerId)) }
            }
            testing.value = null
            onResult(outcome)
        }
    }
}
