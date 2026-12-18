package id.gantar.aimergerouter.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONArray
import org.json.JSONObject

enum class KeyStatus { UNKNOWN, OK, LIMITED, INVALID, ERROR }

/** Satu provider dalam urutan router: presets + perubahan yang dibuat pengguna. */
data class ProviderConfig(
    val id: String,
    val name: String,
    val tier: String,
    val tierLabel: String,
    val apiType: String,
    val baseUrl: String,
    val anthropicUrl: String,
    val useAnthropic: Boolean,
    val model: String,
    val enabled: Boolean,
    val hasKey: Boolean,
    val requiresKey: Boolean,
    val keyOptional: Boolean,
    val cardRequired: Boolean,
    val keyUrl: String,
    val rateLimit: String,
    val quota: String,
    val signup: String,
    val freeOffer: String,
    val notes: String,
    val needsAdapter: Boolean,
    val extraSetup: String,
    val placeholders: Map<String, String>,
    val availableModels: List<PresetModel>,
    val status: KeyStatus,
    val statusMessage: String,
    val cooldownUntil: Long,
    val isCustom: Boolean,
    val verified: String
) {
    val cooling: Boolean get() = cooldownUntil > System.currentTimeMillis()
    val cooldownSecondsLeft: Long get() = ((cooldownUntil - System.currentTimeMillis()) / 1000).coerceAtLeast(0)
    /** Siap dipakai router: aktif, punya key (kalau perlu), dan tidak butuh adapter. */
    val usable: Boolean get() = enabled && !needsAdapter && (!requiresKey || hasKey)

    val apiTypeLabel: String
        get() = when {
            needsAdapter -> "perlu adapter"
            apiType == "both" -> if (useAnthropic) "Anthropic-compatible" else "OpenAI-compatible"
            apiType == "anthropic" -> "Anthropic-compatible"
            else -> "OpenAI-compatible"
        }

    fun resolvedBaseUrl(): String {
        var url = if (useAnthropic && anthropicUrl.isNotBlank()) anthropicUrl else baseUrl
        for ((k, v) in placeholders) url = url.replace("{$k}", v)
        return url.trim().trimEnd('/')
    }

    fun imageModels(): List<PresetModel> = availableModels.filter { it.type == "image" || it.type == "video" }
    fun chatModels(): List<PresetModel> = availableModels.filter { it.type == "chat" }
}

/** Pengaturan global aplikasi. */
data class AppSettings(
    val stream: Boolean = true,
    val maxTokens: Int = 1024,
    val systemPrompt: String = ""
)

/**
 * Sumber kebenaran tunggal untuk daftar provider, key, urutan router, status dan cooldown.
 *
 * Key disimpan lewat [SecureVault] (Android Keystore). Sisanya (urutan, model, toggle,
 * status, cooldown) disimpan di SharedPreferences supaya cooldown tetap berlaku setelah
 * aplikasi ditutup.
 */
class ProviderRepository private constructor(context: Context) {

    private val prefs: SharedPreferences = context.getSharedPreferences("aimr_config", Context.MODE_PRIVATE)
    private val vault = SecureVault(context)
    private val presets: List<PresetProvider> = Presets.load(context)
    private val presetById: Map<String, PresetProvider> = presets.associateBy { it.id }

    val providers = MutableStateFlow<List<ProviderConfig>>(emptyList())
    val activeProviderId = MutableStateFlow<String?>(null)
    val routerLog = MutableStateFlow<List<String>>(emptyList())
    val settings = MutableStateFlow(AppSettings())
    val totalPresets: Int = presets.size
    /** Pesan error/pemulihan vault terakhir, tampil di tab Provider (tanpa isi key). */
    val vaultError = MutableStateFlow<String?>(null)

    // ------------------------------------------------------------------ load

    fun load() {
        val savedById = HashMap<String, JSONObject>()
        prefs.getString(KEY_ITEMS, null)?.let { raw ->
            runCatching {
                val arr = JSONArray(raw)
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    savedById[o.getString("id")] = o
                }
            }
        }

        val byId = LinkedHashMap<String, ProviderConfig>()
        // 1) semua preset (89 provider) selalu ada
        for (p in presets) byId[p.id] = fromPreset(p, savedById[p.id])
        // 2) provider custom buatan pengguna
        for ((id, o) in savedById) {
            if (o.optBoolean("custom", false) && !byId.containsKey(id)) byId[id] = fromCustom(o)
        }

        // 3) urutan: simpanan pengguna, lalu default (3 provider cepat di depan), sisanya menyusul
        val savedOrder = prefs.getString(KEY_ORDER, null)
        val order = ArrayList<String>()
        if (savedOrder != null) {
            runCatching {
                val arr = JSONArray(savedOrder)
                for (i in 0 until arr.length()) {
                    val id = arr.getString(i)
                    if (byId.containsKey(id) && !order.contains(id)) order.add(id)
                }
            }
        }
        if (order.isEmpty()) {
            for (p in presets) if (p.defaultEnabled && byId.containsKey(p.id)) order.add(p.id)
            for (p in presets) if (!order.contains(p.id)) order.add(p.id)
        }
        for (id in byId.keys) if (!order.contains(id)) order.add(id)

        providers.value = order.mapNotNull { byId[it] }
        syncVaultError()
        settings.value = AppSettings(
            stream = prefs.getBoolean(KEY_STREAM, true),
            maxTokens = prefs.getInt(KEY_MAX_TOKENS, 1024),
            systemPrompt = prefs.getString(KEY_SYSTEM, "") ?: ""
        )
    }

    private fun fromPreset(p: PresetProvider, saved: JSONObject?): ProviderConfig {
        val hasKey = vault.has(p.id)
        return ProviderConfig(
            id = p.id,
            name = saved?.optString("name")?.takeIf { it.isNotBlank() } ?: p.name,
            tier = p.tier,
            tierLabel = p.tierLabel,
            apiType = p.apiType,
            baseUrl = saved?.optString("baseUrl")?.takeIf { it.isNotBlank() } ?: p.baseUrl,
            anthropicUrl = p.anthropicUrl,
            useAnthropic = saved?.optBoolean("useAnthropic", false) ?: (p.apiType == "anthropic"),
            model = saved?.optString("model")?.takeIf { it.isNotBlank() } ?: p.defaultModel,
            enabled = saved?.optBoolean("enabled", p.defaultEnabled) ?: p.defaultEnabled,
            hasKey = hasKey,
            requiresKey = p.requiresKey,
            keyOptional = p.keyOptional,
            cardRequired = p.cardRequired,
            keyUrl = p.keyUrl,
            rateLimit = p.rateLimit,
            quota = p.quota,
            signup = p.signup,
            freeOffer = p.freeOffer,
            notes = p.notes,
            needsAdapter = p.needsAdapter,
            extraSetup = p.extraSetup,
            placeholders = saved?.optJSONObject("placeholders")?.toStringMap()
                ?: p.placeholders.associateWith { "" },
            availableModels = p.models,
            status = statusOf(saved?.optString("status")),
            statusMessage = saved?.optString("statusMessage") ?: "",
            cooldownUntil = saved?.optLong("cooldownUntil", 0L) ?: 0L,
            isCustom = false,
            verified = p.verified
        )
    }

    private fun fromCustom(o: JSONObject): ProviderConfig = ProviderConfig(
        id = o.getString("id"),
        name = o.optString("name", "Provider saya"),
        tier = "custom",
        tierLabel = "Custom",
        apiType = o.optString("apiType", "openai"),
        baseUrl = o.optString("baseUrl", ""),
        anthropicUrl = o.optString("anthropicUrl", ""),
        useAnthropic = o.optBoolean("useAnthropic", false),
        model = o.optString("model", ""),
        enabled = o.optBoolean("enabled", true),
        hasKey = vault.has(o.getString("id")),
        requiresKey = o.optBoolean("requiresKey", true),
        keyOptional = false,
        cardRequired = false,
        keyUrl = "",
        rateLimit = "",
        quota = "",
        signup = "",
        freeOffer = "",
        notes = o.optString("notes", ""),
        needsAdapter = false,
        extraSetup = "",
        placeholders = o.optJSONObject("placeholders")?.toStringMap() ?: emptyMap(),
        availableModels = emptyList(),
        status = statusOf(o.optString("status")),
        statusMessage = o.optString("statusMessage", ""),
        cooldownUntil = o.optLong("cooldownUntil", 0L),
        isCustom = true,
        verified = ""
    )

    // ------------------------------------------------------------------ mutate

    fun saveKey(id: String, key: String, autoEnable: Boolean = true) {
        val trimmed = key.trim()
        if (trimmed.isEmpty()) {
            vault.remove(id)
        } else {
            vault.put(id, trimmed)
        }
        syncVaultError()
        update(id) { c ->
            c.copy(
                hasKey = trimmed.isNotEmpty(),
                // isi key untuk provider yang masih nonaktif = langsung dipakai router
                enabled = if (autoEnable && trimmed.isNotEmpty()) true else c.enabled,
                status = KeyStatus.UNKNOWN,
                statusMessage = "",
                cooldownUntil = 0L
            )
        }
    }

    fun setEnabled(id: String, enabled: Boolean) = update(id) { it.copy(enabled = enabled) }
    fun setModel(id: String, model: String) = update(id) { it.copy(model = model) }
    fun setUseAnthropic(id: String, value: Boolean) = update(id) { it.copy(useAnthropic = value) }
    fun setBaseUrl(id: String, url: String) = update(id) { it.copy(baseUrl = url.trim()) }
    fun setPlaceholder(id: String, name: String, value: String) = update(id) { c ->
        c.copy(placeholders = c.placeholders.toMutableMap().apply { put(name, value.trim()) })
    }

    fun setStatus(id: String, status: KeyStatus, message: String) =
        update(id, persistNow = true) { it.copy(status = status, statusMessage = message) }

    fun setCooldown(id: String, untilMs: Long) =
        update(id, persistNow = true) { it.copy(cooldownUntil = untilMs) }

    fun clearCooldown(id: String) = update(id, persistNow = true) { it.copy(cooldownUntil = 0L) }

    fun setActive(id: String?) { activeProviderId.value = id }

    fun log(line: String) {
        val stamp = android.text.format.DateFormat.format("HH:mm:ss", System.currentTimeMillis()).toString()
        routerLog.value = (routerLog.value + "$stamp  $line").takeLast(60)
    }

    fun clearLog() { routerLog.value = emptyList() }

    /** Pindahkan provider di dalam urutan router (delta -1 naik, +1 turun). */
    fun move(id: String, delta: Int) {
        val list = providers.value.toMutableList()
        val from = list.indexOfFirst { it.id == id }
        val to = from + delta
        if (from < 0 || to < 0 || to >= list.size) return
        val item = list.removeAt(from)
        list.add(to, item)
        providers.value = list
        persistOrder()
    }

    fun moveToTop(id: String) {
        val list = providers.value.toMutableList()
        val from = list.indexOfFirst { it.id == id }
        if (from <= 0) return
        val item = list.removeAt(from)
        list.add(0, item)
        providers.value = list
        persistOrder()
    }

    /** Jumlah slot key yang masih kosong (custom) - dipakai UI buat hitungan "x/100 slot". */
    fun customSlotCount(): Int = providers.value.count { it.isCustom }

    fun slotLimit(): Int = MAX_CUSTOM_SLOTS

    fun canAddSlot(): Boolean = customSlotCount() < MAX_CUSTOM_SLOTS

    /**
     * Tambah slot key manual (provider OpenAI-compatible atau Anthropic).
     * Dipakai juga untuk bikin slot kosong: nama dan base URL boleh dikosongkan dulu,
     * diisi lewat formulir aman di tab Provider. Maksimal [MAX_CUSTOM_SLOTS] slot.
     */
    fun addCustom(name: String, baseUrl: String, apiType: String, model: String): String? {
        if (!canAddSlot()) return null
        val id = "custom-" + System.currentTimeMillis().toString(36) + "-" + customSlotCount()
        val list = providers.value.toMutableList()
        val slotNo = customSlotCount() + 1
        list.add(
            ProviderConfig(
                id = id, name = name.ifBlank { "Slot key $slotNo" }, tier = "custom", tierLabel = "Custom",
                apiType = apiType, baseUrl = baseUrl.trim(), anthropicUrl = "", useAnthropic = apiType == "anthropic",
                model = model.trim(), enabled = baseUrl.isNotBlank(), hasKey = false, requiresKey = true, keyOptional = false,
                cardRequired = false, keyUrl = "", rateLimit = "", quota = "", signup = "", freeOffer = "",
                notes = "Provider custom buatan kamu sendiri.", needsAdapter = false, extraSetup = "",
                placeholders = emptyMap(), availableModels = emptyList(), status = KeyStatus.UNKNOWN,
                statusMessage = "", cooldownUntil = 0L, isCustom = true, verified = ""
            )
        )
        providers.value = list
        persistAll()
        return id
    }

    /** Tambah beberapa slot kosong sekaligus (tombol "+5 slot" / "+10 slot"). */
    fun addEmptySlots(count: Int): Int {
        var added = 0
        repeat(count) {
            if (addCustom("", "", "openai", "") != null) added++
        }
        return added
    }

    fun remove(id: String) {
        val cfg = providers.value.firstOrNull { it.id == id } ?: return
        if (!cfg.isCustom) return
        vault.remove(id)
        providers.value = providers.value.filterNot { it.id == id }
        persistAll()
    }

    // ------------------------------------------------------------------ settings

    fun setStream(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_STREAM, enabled).apply()
        settings.value = settings.value.copy(stream = enabled)
    }

    fun setMaxTokens(value: Int) {
        prefs.edit().putInt(KEY_MAX_TOKENS, value).apply()
        settings.value = settings.value.copy(maxTokens = value)
    }

    fun setSystemPrompt(value: String) {
        prefs.edit().putString(KEY_SYSTEM, value).apply()
        settings.value = settings.value.copy(systemPrompt = value)
    }

    // ------------------------------------------------------------------ helpers

    fun byId(id: String): ProviderConfig? = providers.value.firstOrNull { it.id == id }

    /** Ambil API key untuk keperluan request. Hanya dipakai di memori, tidak pernah ditampilkan. */
    fun keyOf(id: String): String? = vault.get(id)
    fun keyMasked(id: String): String? = vault.masked(id)

    private fun syncVaultError() {
        vaultError.value = vault.error()
    }

    fun keySummary(id: String): String? = vault.masked(id)

    /** Urutan yang dipakai router: aktif + punya key + endpoint kompatibel. */
    /** Urutan provider yang benar-benar dicoba router: siap dipakai dan base URL-nya sudah terisi. */
    fun routerQueue(): List<ProviderConfig> =
        providers.value.filter { it.usable && it.resolvedBaseUrl().isNotBlank() }

    fun resetAllStatuses() {
        providers.value = providers.value.map { it.copy(status = KeyStatus.UNKNOWN, statusMessage = "", cooldownUntil = 0L) }
        persistAll()
    }

    private inline fun update(id: String, persistNow: Boolean = true, transform: (ProviderConfig) -> ProviderConfig) {
        val list = providers.value.toMutableList()
        val idx = list.indexOfFirst { it.id == id }
        if (idx < 0) return
        list[idx] = transform(list[idx])
        providers.value = list
        if (persistNow) persistAll()
    }

    private fun persistAll() {
        val arr = JSONArray()
        for (c in providers.value) {
            arr.put(
                JSONObject().apply {
                    put("id", c.id)
                    put("name", c.name)
                    put("custom", c.isCustom)
                    put("tier", c.tier)
                    put("apiType", c.apiType)
                    put("baseUrl", c.baseUrl)
                    put("anthropicUrl", c.anthropicUrl)
                    put("useAnthropic", c.useAnthropic)
                    put("model", c.model)
                    put("enabled", c.enabled)
                    put("placeholders", JSONObject(c.placeholders as Map<*, *>))
                    put("status", c.status.name)
                    put("statusMessage", c.statusMessage)
                    put("cooldownUntil", c.cooldownUntil)
                    put("notes", c.notes)
                }
            )
        }
        // hanya simpan entri yang berbeda dari default supaya prefs tetap ringkas
        val editor = prefs.edit().putString(KEY_ITEMS, arr.toString())
        persistOrder(editor)
        editor.apply()
    }

    private fun persistOrder(editor: SharedPreferences.Editor? = null) {
        val arr = JSONArray()
        for (c in providers.value) arr.put(c.id)
        val e = editor ?: prefs.edit()
        e.putString(KEY_ORDER, arr.toString()).apply()
    }

    private fun statusOf(name: String?): KeyStatus =
        runCatching { KeyStatus.valueOf(name ?: "UNKNOWN") }.getOrDefault(KeyStatus.UNKNOWN)

    private fun JSONObject.toStringMap(): Map<String, String> {
        val out = HashMap<String, String>()
        val it = keys()
        while (it.hasNext()) {
            val k = it.next()
            out[k] = optString(k)
        }
        return out
    }

    companion object {
        /** Batas slot key manual yang bisa ditambahkan di atas 89 preset gratis. */
        const val MAX_CUSTOM_SLOTS = 100

        private const val KEY_ITEMS = "items"
        private const val KEY_ORDER = "order"
        private const val KEY_STREAM = "stream"
        private const val KEY_MAX_TOKENS = "maxTokens"
        private const val KEY_SYSTEM = "systemPrompt"

        @Volatile
        private var INSTANCE: ProviderRepository? = null

        fun get(context: Context): ProviderRepository =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: ProviderRepository(context.applicationContext).also {
                    it.load()
                    INSTANCE = it
                }
            }
    }
}
