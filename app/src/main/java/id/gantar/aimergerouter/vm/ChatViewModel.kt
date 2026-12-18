package id.gantar.aimergerouter.vm

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import id.gantar.aimergerouter.data.ProviderRepository
import id.gantar.aimergerouter.net.ChatMessage
import id.gantar.aimergerouter.net.FailoverRouter
import id.gantar.aimergerouter.net.RouterEvent
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

data class ChatUiMessage(
    val id: Long,
    val role: String,
    val text: String,
    val providerLabel: String? = null,
    val note: String? = null,
    val streaming: Boolean = false,
    val failed: Boolean = false
)

class ChatViewModel(app: Application) : AndroidViewModel(app) {

    private val repo = ProviderRepository.get(app)
    private val router = FailoverRouter(repo)

    val messages = MutableStateFlow<List<ChatUiMessage>>(emptyList())
    val busy = MutableStateFlow(false)
    val activeLabel = MutableStateFlow<String?>(null)
    val queueInfo = MutableStateFlow("")

    private var job: Job? = null
    private var nextId = 1L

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

    fun send(text: String) {
        val prompt = text.trim()
        if (prompt.isEmpty() || busy.value) return
        refreshQueueInfo()

        val userMessage = ChatUiMessage(nextId++, "user", prompt)
        val placeholder = ChatUiMessage(nextId++, "assistant", "", streaming = true)
        messages.value = messages.value + userMessage + placeholder

        val history = messages.value
            .filter { it.id != placeholder.id }
            .filter { it.role == "user" || (it.role == "assistant" && it.text.isNotBlank()) }
            .map { ChatMessage(it.role, it.text) }

        busy.value = true
        job = viewModelScope.launch {
            val buffer = StringBuilder()
            var label: String? = null
            var notices = StringBuilder()
            try {
                router.stream(history).collect { event ->
                    when (event) {
                        is RouterEvent.Attempt -> {
                            label = "${event.providerName} (${event.position}/${event.total})"
                            activeLabel.value = label
                            update(placeholder.id) { it.copy(providerLabel = label, streaming = true) }
                        }

                        is RouterEvent.Delta -> {
                            buffer.append(event.text)
                            val snapshot = buffer.toString()
                            update(placeholder.id) { it.copy(text = snapshot, streaming = true, providerLabel = label) }
                        }

                        is RouterEvent.Notice -> {
                            notices.append(event.text).append('\n')
                            val text = notices.toString().trim()
                            update(placeholder.id) { it.copy(note = text, providerLabel = label) }
                        }

                        is RouterEvent.Finished -> {
                            val snapshot = buffer.toString()
                            update(placeholder.id) {
                                it.copy(
                                    text = snapshot,
                                    streaming = false,
                                    failed = false,
                                    providerLabel = "${event.providerName}",
                                    note = notices.toString().trim().ifBlank { null }
                                )
                            }
                        }

                        is RouterEvent.AllFailed -> {
                            val snapshot = buffer.toString()
                            val detail = event.errors.joinToString("\n")
                            update(placeholder.id) {
                                it.copy(
                                    text = if (snapshot.isBlank()) "Semua provider gagal menjawab." else snapshot,
                                    streaming = false,
                                    failed = true,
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

    private fun update(id: Long, transform: (ChatUiMessage) -> ChatUiMessage) {
        messages.value = messages.value.map { if (it.id == id) transform(it) else it }
    }
}
