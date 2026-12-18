package id.gantar.aimergerouter.net

import id.gantar.aimergerouter.data.KeyStatus
import id.gantar.aimergerouter.data.ProviderConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject

/** Satu gambar inline untuk pesan multimodal (base64 tanpa header data URL). */
data class ChatImage(val mediaType: String, val base64: String)

data class ChatMessage(
    val role: String,
    val content: String,
    val images: List<ChatImage> = emptyList()
) {
    /** Konten dalam bentuk array multimodal; teks pola kalau tidak ada gambar. */
    fun messageJson(): Any =
        if (images.isEmpty()) content
        else {
            val arr = JSONArray()
            for (img in images) {
                arr.put(
                    JSONObject()
                        .put("type", "image_url")
                        .put("image_url", JSONObject().put("url", "data:${img.mediaType};base64,${img.base64}"))
                )
            }
            arr.put(JSONObject().put("type", "text").put("text", content))
            arr
        }

    /** Blok konten gaya Anthropic (base64 source). */
    fun anthropicJson(): Any =
        if (images.isEmpty()) content
        else {
            val arr = JSONArray()
            for (img in images) {
                arr.put(
                    JSONObject()
                        .put("type", "image")
                        .put(
                            "source",
                            JSONObject()
                                .put("type", "base64")
                                .put("media_type", img.mediaType)
                                .put("data", img.base64)
                        )
                )
            }
            arr.put(JSONObject().put("type", "text").put("text", content))
            arr
        }
}

/** HTTP error dari provider (status != 2xx). */
class ProviderHttpException(
    val code: Int,
    val bodySnippet: String,
    override val message: String,
    val retryAfterSeconds: Long? = null
) : Exception(message)

/** Provider membalas 200 tapi isinya error (kuota habis, key dicabut, dsb). */
class UpstreamErrorException(
    val detail: String,
    override val message: String
) : Exception(message)

data class ProbeResult(val status: KeyStatus, val message: String) {
    val ok: Boolean get() = status == KeyStatus.OK || status == KeyStatus.LIMITED
}

/**
 * Penerjemah protokol. Dua format didukung:
 *  - OpenAI-compatible : POST {base}/chat/completions, header Authorization: Bearer <key>
 *  - Anthropic-compatible: POST {anthropic}/v1/messages, header x-api-key + anthropic-version
 */
object Api {

    private val jsonType = "application/json; charset=utf-8".toMediaType()

    // --------------------------------------------------------------- endpoints

    fun chatUrl(cfg: ProviderConfig): String {
        val base = cfg.resolvedBaseUrl()
        return when {
            cfg.useAnthropic && cfg.anthropicUrl.isNotBlank() -> "$base/v1/messages"
            cfg.apiType == "anthropic" -> "$base/v1/messages"
            base.endsWith("/v1") -> "$base/chat/completions"
            else -> "$base/v1/chat/completions"
        }
    }

    fun imageUrl(cfg: ProviderConfig): String {
        val base = cfg.resolvedBaseUrl()
        return if (base.endsWith("/v1")) "$base/images/generations" else "$base/v1/images/generations"
    }

    // --------------------------------------------------------------- request

    private fun JSONObject.putChatBody(
        cfg: ProviderConfig,
        messages: List<ChatMessage>,
        stream: Boolean,
        maxTokens: Int,
        systemPrompt: String
    ) {
        put("model", cfg.model)
        put("stream", stream)
        if (cfg.useAnthropic || cfg.apiType == "anthropic") {
            put("max_tokens", maxTokens)
            val sys = systemPrompt.trim()
            if (sys.isNotEmpty()) put("system", sys)
            val arr = JSONArray()
            for (m in messages) {
                if (m.role == "system") continue
                arr.put(JSONObject().put("role", m.role).put("content", m.anthropicJson()))
            }
            put("messages", arr)
        } else {
            put("max_tokens", maxTokens)
            val arr = JSONArray()
            if (systemPrompt.isNotBlank()) {
                arr.put(JSONObject().put("role", "system").put("content", systemPrompt))
            }
            for (m in messages) {
                arr.put(JSONObject().put("role", m.role).put("content", m.messageJson()))
            }
            put("messages", arr)
        }
    }

    fun buildChatRequest(
        cfg: ProviderConfig,
        messages: List<ChatMessage>,
        stream: Boolean,
        maxTokens: Int,
        systemPrompt: String = "",
        apiKey: String? = null
    ): Request {
        val body = JSONObject().apply { putChatBody(cfg, messages, stream, maxTokens, systemPrompt) }
        val builder = Request.Builder().url(chatUrl(cfg)).post(body.toString().toRequestBody(jsonType))
        if (stream) builder.header("Accept", "text/event-stream")
        val key = apiKey?.trim().orEmpty()
        if (key.isNotEmpty()) {
            if (cfg.useAnthropic || cfg.apiType == "anthropic") {
                builder.header("x-api-key", key)
                builder.header("anthropic-version", "2023-06-01")
            } else {
                builder.header("Authorization", "Bearer $key")
            }
        }
        return builder.build()
    }

    fun buildImageRequest(cfg: ProviderConfig, model: String, prompt: String, apiKey: String?): Request {
        val body = JSONObject().apply {
            put("model", model)
            put("prompt", prompt)
            put("n", 1)
            put("response_format", "b64_json")
        }
        val builder = Request.Builder().url(imageUrl(cfg)).post(body.toString().toRequestBody(jsonType))
        val key = apiKey?.trim().orEmpty()
        if (key.isNotEmpty()) builder.header("Authorization", "Bearer $key")
        return builder.build()
    }

    // --------------------------------------------------------------- streaming

    /**
     * Kirim chat dan alirkan potongan teks (SSE). Setiap elemen Flow adalah delta teks baru.
     * Error provider dilempar sebagai exception supaya router bisa pindah provider.
     */
    fun streamChat(
        cfg: ProviderConfig,
        messages: List<ChatMessage>,
        stream: Boolean,
        maxTokens: Int,
        systemPrompt: String,
        apiKey: String?
    ): Flow<String> = flow {
        val request = buildChatRequest(cfg, messages, stream, maxTokens, systemPrompt, apiKey)
        val response = Http.client.newCall(request).execute()
        response.use { resp ->
            if (!resp.isSuccessful) throw httpFailure(cfg, resp, apiKey)
            val source = resp.body?.source()
                ?: throw ProviderHttpException(resp.code, "", "${cfg.name}: respons kosong")
            var emitted = false
            source.use { src ->
                while (true) {
                    val rawLine = src.readUtf8Line() ?: break
                    val line = rawLine.trim()
                    if (line.isEmpty()) continue
                    val payload = when {
                        line.startsWith("data:") -> line.substring(5).trim()
                        line.startsWith("{") -> line
                        else -> continue // baris "event:", komentar ": ping", dsb.
                    }
                    if (payload.isEmpty() || payload == "[DONE]") {
                        if (payload == "[DONE]") break else continue
                    }
                    val text = extractText(cfg, payload, apiKey)
                    if (text.isNotEmpty()) {
                        emitted = true
                        emit(text)
                    }
                }
            }
            if (!emitted) {
                throw UpstreamErrorException(
                    "${cfg.name}: provider membalas tanpa teks (cek nama model / kuota)",
                    "${cfg.name}: jawaban kosong"
                )
            }
        }
    }.flowOn(Dispatchers.IO)

    /** Versi non-streaming: ambil seluruh jawaban sekaligus. */
    suspend fun chatOnce(
        cfg: ProviderConfig,
        messages: List<ChatMessage>,
        maxTokens: Int,
        systemPrompt: String,
        apiKey: String?
    ): String {
        var out = StringBuilder()
        streamChat(cfg, messages, false, maxTokens, systemPrompt, apiKey).collect { out.append(it) }
        return out.toString()
    }

    // --------------------------------------------------------------- helpers

    private fun httpFailure(cfg: ProviderConfig, resp: Response, apiKey: String?): ProviderHttpException {
        val body = runCatching { resp.body?.string().orEmpty() }.getOrDefault("")
        val snippet = redact(body.take(600), apiKey)
        val detail = extractErrorMessage(body).ifEmpty { snippet }
        return ProviderHttpException(
            resp.code,
            snippet,
            "${cfg.name}: HTTP ${resp.code} ${redact(detail, apiKey)}".trim(),
            parseRetryAfter(resp.header("Retry-After"))
        )
    }

    /** Retry-After bisa berupa detik atau tanggal HTTP; kita pakai detik saja. */
    private fun parseRetryAfter(raw: String?): Long? {
        val value = raw?.trim().orEmpty()
        if (value.isEmpty()) return null
        return value.toLongOrNull()?.takeIf { it >= 0 }
    }

    private fun extractErrorMessage(body: String): String = runCatching {
        val o = JSONObject(body)
        val err = o.opt("error")
        when (err) {
            is JSONObject -> err.optString("message")
            is String -> err
            else -> o.optString("message")
        }
    }.getOrDefault("")

    /**
     * Ambil teks dari satu payload JSON (format OpenAI maupun Anthropic).
     * Melempar [UpstreamErrorException] kalau payload-nya pesan error.
     */
    private fun extractText(cfg: ProviderConfig, payload: String, apiKey: String?): String {
        val o = runCatching { JSONObject(payload) }.getOrNull() ?: return ""
        val type = o.optString("type")
        if (type == "error" || o.has("error")) {
            val detail = runCatching {
                val err = o.opt("error")
                when (err) {
                    is JSONObject -> err.optString("message")
                    is String -> err
                    else -> o.optString("message")
                }
            }.getOrDefault("")
            throw UpstreamErrorException(
                redact(detail, apiKey),
                "${cfg.name}: ${redact(detail.ifEmpty { "provider melaporkan error" }, apiKey)}"
            )
        }
        // Anthropic streaming
        if (type == "content_block_delta") return o.optJSONObject("delta")?.optString("text").orEmpty()
        if (type == "content_block_start") return o.optJSONObject("content_block")?.optString("text").orEmpty()
        // Anthropic non-stream
        o.optJSONArray("content")?.let { arr ->
            val sb = StringBuilder()
            for (i in 0 until arr.length()) sb.append(arr.optJSONObject(i)?.optString("text").orEmpty())
            if (sb.isNotEmpty()) return sb.toString()
        }
        // OpenAI-compatible streaming
        o.optJSONArray("choices")?.let { choices ->
            if (choices.length() > 0) {
                val c = choices.optJSONObject(0) ?: return ""
                c.optJSONObject("delta")?.optString("content")?.let { if (it.isNotEmpty() && it != "null") return it }
                c.optJSONObject("message")?.optString("content")?.let { if (it.isNotEmpty() && it != "null") return it }
                c.optString("text").let { if (it.isNotEmpty()) return it }
            }
        }
        o.optString("completion").let { if (it.isNotEmpty()) return it }
        o.optString("output_text").let { if (it.isNotEmpty()) return it }
        return ""
    }

    /**
     * Buang potongan rahasia sebelum teks/tampil di UI. Body error dari provider kadang
     * mengutip balik API key, jadi ini wajib.
     */
    fun redact(text: String, secret: String?): String {
        var out = text
        val key = secret?.trim().orEmpty()
        if (key.length >= 6) out = out.replace(key, "***")
        out = Regex("sk-[A-Za-z0-9_\\-]{6,}").replace(out, "sk-***")
        out = Regex("(?i)bearer\\s+[A-Za-z0-9._\\-]{6,}").replace(out, "Bearer ***")
        out = Regex("[A-Za-z0-9_\\-]{32,}").replace(out, "***")
        return out
    }

    /** Tes key dengan satu permintaan mini (1 token), tanpa membuka isi key di UI. */
    suspend fun probe(cfg: ProviderConfig, apiKey: String?): ProbeResult {
        return try {
            val request = buildChatRequest(
                cfg,
                listOf(ChatMessage("user", "hi")),
                stream = false,
                maxTokens = 1,
                systemPrompt = "",
                apiKey = apiKey
            )
            Http.client.newCall(request).execute().use { resp ->
                when {
                    resp.isSuccessful -> ProbeResult(KeyStatus.OK, "key aktif (HTTP 200)")
                    resp.code == 429 -> ProbeResult(KeyStatus.LIMITED, "key benar, tapi kena limit (HTTP 429)")
                    resp.code == 401 || resp.code == 403 ->
                        ProbeResult(KeyStatus.INVALID, "key ditolak (HTTP ${resp.code})")
                    resp.code == 404 ->
                        ProbeResult(KeyStatus.ERROR, "endpoint/model tidak ditemukan (HTTP 404)")
                    else -> ProbeResult(KeyStatus.ERROR, "HTTP ${resp.code}")
                }
            }
        } catch (t: Throwable) {
            ProbeResult(KeyStatus.ERROR, "gagal konek: ${t.javaClass.simpleName}")
        }
    }

    /** Ambil gambar: kembalikan byte gambar atau URL. */
    fun generateImage(cfg: ProviderConfig, model: String, prompt: String, apiKey: String?): ImageResult {
        val request = buildImageRequest(cfg, model, prompt, apiKey)
        Http.client.newCall(request).execute().use { resp ->
            val body = runCatching { resp.body?.string().orEmpty() }.getOrDefault("")
            if (!resp.isSuccessful) {
                throw ProviderHttpException(
                    resp.code,
                    redact(body.take(600), apiKey),
                    "${cfg.name}: HTTP ${resp.code} ${redact(extractErrorMessage(body).ifEmpty { body.take(200) }, apiKey)}"
                )
            }
            val o = runCatching { JSONObject(body) }.getOrNull()
                ?: throw UpstreamErrorException(body.take(300), "${cfg.name}: format balasan tidak dikenali")
            o.optJSONArray("data")?.let { arr ->
                if (arr.length() > 0) {
                    val first = arr.optJSONObject(0) ?: JSONObject()
                    first.optString("b64_json").takeIf { it.isNotBlank() }?.let { return ImageResult.Base64(it) }
                    first.optString("url").takeIf { it.isNotBlank() }?.let { return ImageResult.Url(it) }
                }
            }
            o.optString("image").takeIf { it.isNotBlank() }?.let { return ImageResult.Base64(it) }
            o.optString("url").takeIf { it.isNotBlank() }?.let { return ImageResult.Url(it) }
            throw UpstreamErrorException(
                redact(body.take(400), apiKey),
                "${cfg.name}: balasan tidak berisi gambar (mungkin model video/asinkron)"
            )
        }
    }

    fun fetchBytes(url: String): ByteArray {
        val request = Request.Builder().url(url).get().build()
        Http.client.newCall(request).execute().use { resp ->
            if (!resp.isSuccessful) throw ProviderHttpException(resp.code, "", "gagal mengunduh gambar (HTTP ${resp.code})")
            return resp.body?.bytes() ?: throw ProviderHttpException(resp.code, "", "gambar kosong")
        }
    }
}

sealed interface ImageResult {
    data class Base64(val value: String) : ImageResult
    data class Url(val value: String) : ImageResult
}
