package id.gantar.aimergerouter.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * Satu model yang ditawarkan sebuah provider (diambil dari data/models.json milik
 * repo awesome-free-ai-apis, snapshot 2026-12-10).
 */
data class PresetModel(
    val id: String,
    val name: String,
    val type: String,      // chat / image / video / embedding / transcription / ...
    val context: Long?,
    val vision: Boolean
)

/**
 * Preset provider gratis. Semua 89 provider dari repo referensi dimuat ke sini,
 * jadi pengguna hanya perlu mengisi API key dan mengatur urutan.
 */
data class PresetProvider(
    val id: String,
    val name: String,
    val tier: String,               // permanent / renewable / trial
    val tierLabel: String,
    val apiType: String,            // openai / anthropic / both / adapter
    val baseUrl: String,
    val anthropicUrl: String,
    val nativeUrl: String,
    val keyUrl: String,
    val website: String,
    val rateLimit: String,
    val quota: String,
    val signup: String,
    val freeOffer: String,
    val cardRequired: Boolean,
    val phoneRequired: Boolean,
    val needsAdapter: Boolean,
    val extraSetup: String,
    val notes: String,
    val verified: String,
    val placeholders: List<String>,
    val requiresKey: Boolean,
    val keyOptional: Boolean,
    val defaultModel: String,
    val defaultEnabled: Boolean,
    val models: List<PresetModel>
)

object Presets {

    const val ASSET = "providers.json"

    @Volatile
    private var cache: List<PresetProvider>? = null

    fun load(context: Context): List<PresetProvider> {
        cache?.let { return it }
        val text = context.assets.open(ASSET).bufferedReader().use { it.readText() }
        val root = JSONObject(text)
        val arr = root.getJSONArray("providers")
        val list = ArrayList<PresetProvider>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val modelsArr = o.optJSONArray("models") ?: JSONArray()
            val models = ArrayList<PresetModel>(modelsArr.length())
            for (j in 0 until modelsArr.length()) {
                val m = modelsArr.getJSONObject(j)
                models.add(
                    PresetModel(
                        id = m.optString("id"),
                        name = m.optString("name"),
                        type = m.optString("type", "chat"),
                        context = if (m.isNull("context")) null else m.optLong("context"),
                        vision = m.optBoolean("vision", false)
                    )
                )
            }
            list.add(
                PresetProvider(
                    id = o.getString("id"),
                    name = o.getString("name"),
                    tier = o.optString("tier", "permanent"),
                    tierLabel = o.optString("tierLabel", o.optString("tier")),
                    apiType = o.optString("apiType", "openai"),
                    baseUrl = o.optString("baseUrl"),
                    anthropicUrl = o.optString("anthropicUrl"),
                    nativeUrl = o.optString("nativeUrl"),
                    keyUrl = o.optString("keyUrl"),
                    website = o.optString("website"),
                    rateLimit = o.optString("rateLimit"),
                    quota = o.optString("quota"),
                    signup = o.optString("signup"),
                    freeOffer = o.optString("freeOffer"),
                    cardRequired = o.optBoolean("cardRequired", false),
                    phoneRequired = o.optBoolean("phoneRequired", false),
                    needsAdapter = o.optBoolean("needsAdapter", false),
                    extraSetup = o.optString("extraSetup"),
                    notes = o.optString("notes"),
                    verified = o.optString("verified"),
                    placeholders = o.optJSONArray("placeholders").toStringList(),
                    requiresKey = o.optBoolean("requiresKey", true),
                    keyOptional = o.optBoolean("keyOptional", false),
                    defaultModel = o.optString("defaultModel"),
                    defaultEnabled = o.optBoolean("defaultEnabled", false),
                    models = models
                )
            )
        }
        cache = list
        return list
    }

    fun counts(context: Context): JSONObject = JSONObject(
        context.assets.open(ASSET).bufferedReader().use { it.readText() }
    ).optJSONObject("counts") ?: JSONObject()

    private fun JSONArray?.toStringList(): List<String> {
        if (this == null) return emptyList()
        val out = ArrayList<String>(length())
        for (i in 0 until length()) out.add(getString(i))
        return out
    }
}
