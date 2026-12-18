package id.gantar.aimergerouter.vm

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import id.gantar.aimergerouter.data.Attachments
import id.gantar.aimergerouter.data.ProviderRepository
import id.gantar.aimergerouter.net.ChatImage
import id.gantar.aimergerouter.net.ChatMessage
import id.gantar.aimergerouter.net.FailoverRouter
import id.gantar.aimergerouter.net.RouterEvent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class UiAttachment(
    val id: Long,
    val uri: Uri,
    val name: String,
    val mime: String,
    val sizeBytes: Long,
    val kind: Attachments.Kind
) {
    val sizeLabel: String
        get() = when {
            sizeBytes >= 1_000_000 -> "%.1f MB".format(sizeBytes / 1_000_000f)
            sizeBytes >= 1_000 -> "%d KB".format(sizeBytes / 1_000)
            else -> "$sizeBytes B"
        }
}

data class ChatUiMessage(
    val id: Long,
    val role: String,
    val text: String,
    val providerLabel: String? = null,
    val note: String? = null,
    val streaming: Boolean = false,
    val failed: Boolean = false,
    val attachments: List<UiAttachment> = emptyList(),
    val outputImages: List<String> = emptyList()
)

class ChatViewModel(app: Application) : AndroidViewModel(app) {

    private val repo = ProviderRepository.get(app)
    private val router = FailoverRouter(repo)

    val messages = MutableStateFlow<List<ChatUiMessage>>(emptyList())
    val busy = MutableStateFlow(false)
    val activeLabel = MutableStateFlow<String?>(null)
    val queueInfo = MutableStateFlow("")
    val attachments = MutableStateFlow<List<UiAttachment>>(emptyList())

    private var job: Job? = null
    private var nextId = 1L
    private var nextAttachmentId = 1L

    init {
        refreshQueueInfo()
    }

    fun refreshQueueInfo() {
        val queue = repo.routerQueue()
        queueInfo.value = if (queue.isEmpty()) {
            "Belum ada provider aktif"
        } else {
            "Urutan: " + queue.joinToString(" → ") { it.name }
        }
    }

    // ------------------------------------------------------------- attachments

    fun addAttachment(uri: Uri) {
        if (attachments.value.size >= 4) return
        viewModelScope.launch(Dispatchers.IO) {
            val context = getApplication<Application>()
            try {
                val meta = Attachments.queryMeta(context, uri)
                if (meta.size > Attachments.MAX_BYTES) {
                    pushSystemNote("Lampiran ${meta.name} dilewati: ${meta.size / 1_000_000} MB melebihi batas 25 MB.")
                    return@launch
                }
                val item = UiAttachment(
                    id = nextAttachmentId++, uri = uri, name = meta.name,
                    mime = meta.mime, sizeBytes = meta.size, kind = Attachments.kindOf(meta.mime)
                )
                if (attachments.value.any { it.uri == uri }) return@launch
                attachments.value = attachments.value + item
            } catch (t: Throwable) {
                pushSystemNote("Lampiran tidak bisa dibaca: ${t.message ?: t.javaClass.simpleName}")
            }
        }
    }

    fun removeAttachment(id: Long) {
        attachments.value = attachments.value.filter { it.id != id }
    }

    private fun pushSystemNote(text: String) {
        messages.value = messages.value + ChatUiMessage(
            id = nextId++, role = "system-note", text = text
        )
    }

    // ------------------------------------------------------------------ send

    fun send(text: String) {
        val prompt = text.trim()
        val pending = attachments.value
        if ((prompt.isEmpty() && pending.isEmpty()) || busy.value) return
        refreshQueueInfo()

        val userMessage = ChatUiMessage(
            id = nextId++, role = "user", text = prompt, attachments = pending
        )
        val placeholder = ChatUiMessage(nextId++, "assistant", "", streaming = true)
        messages.value = messages.value + userMessage + placeholder

        // hanya pesan pengguna terbaru yang membawa gambar; body request tetap ramping
        busy.value = true
        job = viewModelScope.launch {
            val preparedImages = ArrayList<ChatImage>()
            val withImages = pending.filter { it.kind == Attachments.Kind.IMAGE }
            if (withImages.isNotEmpty()) {
                withContext(Dispatchers.IO) {
                    for (a in withImages) {
                        try {
                            val p = Attachments.prepare(getApplication(), a.uri)
                            p.base64?.let { preparedImages.add(ChatImage(p.mime, it)) }
                            p.note?.let { pushSystemNote("${a.name}: $it") }
                        } catch (t: Throwable) {
                            pushSystemNote("${a.name}: gagal disiapkan (${t.message ?: t.javaClass.simpleName})")
                        }
                    }
                }
            }

            val history = messages.value
            .filter { it.id != placeholder.id }
            .filter { it.role == "user" || it.role == "assistant" && it.text.isNotBlank() }
            .map { m ->
                if (m.id == userMessage.id && preparedImages.isNotEmpty()) {
                    ChatMessage(m.role, m.text, preparedImages)
                } else ChatMessage(m.role, m.text)
            }

            attachments.value = emptyList()
            val buffer = StringBuilder()
            var label: String? = null
            var notices = StringBuilder()
            var lastRender = 0L
            try {
            router.stream(history, requiresVision = preparedImages.isNotEmpty()).collect { event ->
                    when (event) {
                        is RouterEvent.Attempt -> {
                            label = "${event.providerName} (${event.position}/${event.total})"
                            activeLabel.value = label
                            update(placeholder.id) { it.copy(providerLabel = label, streaming = true) }
                        }

                        is RouterEvent.Delta -> {
                            buffer.append(event.text)
                            // throttle render: update UI maksimal tiap ~120ms supaya token cepat
                            // tidak memicu recomposition per kata (hemat frame di HP RAM kecil)
                            val now = android.os.SystemClock.elapsedRealtime()
                            if (now - lastRender >= 120L) {
                                lastRender = now
                                val snapshot = buffer.toString()
                                update(placeholder.id) {
                                    it.copy(
                                        text = snapshot, streaming = true, providerLabel = label,
                                        outputImages = extractImageUrls(snapshot)
                                    )
                                }
                            }
                        }

                        is RouterEvent.Notice -> {
                            notices.append(event.text).append('\n')
                            update(placeholder.id) { it.copy(note = notices.toString().trim(), providerLabel = label) }
                        }

                        is RouterEvent.Finished -> {
                            val snapshot = buffer.toString()
                            update(placeholder.id) {
                                it.copy(
                                    text = snapshot, streaming = false, failed = false,
                                    providerLabel = event.providerName,
                                    note = notices.toString().trim().ifBlank { null },
                                    outputImages = extractImageUrls(snapshot)
                                )
                            }
                        }

                        is RouterEvent.AllFailed -> {
                            val snapshot = buffer.toString()
                            val detail = event.errors.joinToString("\n")
                            update(placeholder.id) {
                                it.copy(
                                    text = if (snapshot.isBlank()) "Semua provider gagal menjawab." else snapshot,
                                    streaming = false, failed = true,
                                    note = (notices.toString() + "\n" + detail).trim()
                                )
                            }
                        }
                    }
                }
            } finally {
                busy.value = false
                activeLabel.value = null
                refreshQueueInfo()
            }
        }
    }

    /** Ambil URL gambar dari jawaban (markdown image + URL telanjang berakhiran ekstensi gambar). */
    private fun extractImageUrls(text: String): List<String> {
        val out = LinkedHashSet<String>()
        Regex("!\\[[^\\]]*\\]\\((https?://[^)\\s]+)\\)").findAll(text).forEach { out.add(it.groupValues[1]) }
        Regex("(https?://[^\\s)\"'<>]+\\.(?:png|jpe?g|webp|gif)(?:\\?[^\\s)\"'<>]*)?)", RegexOption.IGNORE_CASE)
            .findAll(text).forEach { out.add(it.groupValues[1]) }
        return out.take(2)
    }

    fun stop() {
        job?.cancel()
        job = null
        busy.value = false
        activeLabel.value = null
        messages.value = messages.value.map {
            if (it.streaming) it.copy(streaming = false, note = (it.note ?: "") + "\n(dihentikan)") else it
        }
    }

    fun clear() {
        stop()
        messages.value = emptyList()
    }

    fun deleteMessage(id: Long) {
        messages.value = messages.value.filter { it.id != id }
    }

    private fun update(id: Long, transform: (ChatUiMessage) -> ChatUiMessage) {
        messages.value = messages.value.map { if (it.id == id) transform(it) else it }
    }
}
