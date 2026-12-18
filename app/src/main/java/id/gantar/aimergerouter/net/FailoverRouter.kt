package id.gantar.aimergerouter.net

import id.gantar.aimergerouter.data.KeyStatus
import id.gantar.aimergerouter.data.ProviderConfig
import id.gantar.aimergerouter.data.ProviderRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.random.Random

/** Peristiwa yang dikirim router ke UI. Tidak ada API key di dalamnya. */
sealed interface RouterEvent {
    data class Attempt(
        val providerId: String,
        val providerName: String,
        val position: Int,
        val total: Int,
        val note: String
    ) : RouterEvent

    data class Delta(val text: String) : RouterEvent
    data class Notice(val text: String) : RouterEvent
    data class Finished(val providerId: String, val providerName: String, val text: String) : RouterEvent
    data class AllFailed(val errors: List<String>) : RouterEvent
}

private data class Failure(
    val message: String,
    val status: KeyStatus,
    val cooldownMs: Long,
    val retrySameProvider: Boolean
)

/**
 * Jantung aplikasi: coba provider pertama, kalau gagal pindah ke berikutnya.
 *
 * Aturan failover (semua hasil ini masuk ke repo.log supaya kelihatan di tab Provider):
 *  - 429  -> kalau Retry-After <= 5 detik: backoff lalu coba provider yang sama lagi (maks 3x),
 *            kalau lebih lama: cooldown provider itu (min 60 detik) dan lanjut ke provider berikutnya.
 *  - 401 / 403 -> key dianggap tidak valid, cooldown panjang (30 menit), lanjut ke berikutnya.
 *  - 402 / pesan kuota-kredit -> cooldown 6 jam, lanjut ke berikutnya.
 *  - 404 -> model/endpoint tidak cocok, cooldown 5 menit.
 *  - 5xx / timeout / koneksi putus -> cooldown singkat (30-45 detik).
 * Cooldown disimpan di SharedPreferences jadi tetap berlaku setelah aplikasi direstart.
 */
class FailoverRouter(private val repo: ProviderRepository) {

    /**
     * Jalankan failover. [requiresVision] berarti pesan membawa lampiran gambar:
     * provider dengan kemampuan vision didahulukan di antrian, tapi tidak menyingkirkan
     * provider lain dari rantai failover (tetap dicoba kalau semua vision gagal).
     */
    fun stream(history: List<ChatMessage>, requiresVision: Boolean = false): Flow<RouterEvent> = flow {
        val queue = repo.routerQueue()
            .let { if (requiresVision) it.sortedByDescending { c -> visionScore(c) } else it }
        if (queue.isEmpty()) {
            emit(RouterEvent.AllFailed(listOf(noProviderHint())))
            return@flow
        }
        val settings = repo.settings.value
        val errors = ArrayList<String>()
        var position = 0

        for (cfg in queue) {
            position++
            if (cfg.cooling) {
                val left = cfg.cooldownSecondsLeft
                errors.add("${cfg.name}: cooldown ${left}s")
                emit(RouterEvent.Notice("⏭️ ${cfg.name} masih cooldown ${left}s, dilewati"))
                continue
            }

            var attempt = 0
            while (attempt < 3) {
                attempt++
                if (attempt > 1) {
                    val wait = backoffMillis(attempt)
                    emit(RouterEvent.Notice("🔁 Coba ulang ${cfg.name} setelah ${wait / 1000}s"))
                    delay(wait)
                }
                emit(
                    RouterEvent.Attempt(
                        cfg.id,
                        cfg.name,
                        position,
                        queue.size,
                        if (attempt == 1) "provider ke-$position dari ${queue.size}" else "coba ulang ke-$attempt"
                    )
                )
                repo.setActive(cfg.id)

                val key = repo.keyOf(cfg.id)
                val answer = StringBuilder()
                try {
                    Api.streamChat(cfg, history, settings.stream, settings.maxTokens, settings.systemPrompt, key)
                        .collect { delta ->
                            answer.append(delta)
                            emit(RouterEvent.Delta(delta))
                        }
                    repo.setStatus(cfg.id, KeyStatus.OK, "sukses ${stamp()}")
                    repo.setCooldown(cfg.id, 0L)
                    repo.log("✔ ${cfg.name}: balas ${answer.length} karakter")
                    emit(RouterEvent.Finished(cfg.id, cfg.name, answer.toString()))
                    return@flow
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (t: Throwable) {
                    val failure = classify(t, cfg)
                    errors.add("${cfg.name}: ${failure.message}")
                    repo.setStatus(cfg.id, failure.status, failure.message)
                    repo.log("✖ ${cfg.name}: ${failure.message}")

                    if (answer.isNotEmpty()) {
                        emit(RouterEvent.Notice("⚠️ ${cfg.name} terputus di tengah jawaban, lanjut provider berikutnya"))
                    }
                    if (failure.retrySameProvider && attempt < 3 && answer.isEmpty()) {
                        continue
                    }
                    repo.setCooldown(cfg.id, System.currentTimeMillis() + failure.cooldownMs)
                    emit(RouterEvent.Notice("↪️ Lewati ${cfg.name} (${failure.message})"))
                    break
                }
            }
        }

        repo.setActive(null)
        emit(RouterEvent.AllFailed(errors))
    }.flowOn(Dispatchers.IO)

    /** Tes satu provider (dipakai tombol "Tes" di tab Provider). */
    suspend fun testProvider(cfg: ProviderConfig): ProbeResult {
        val key = repo.keyOf(cfg.id)
        val result = Api.probe(cfg, key)
        repo.setStatus(cfg.id, result.status, result.message)
        repo.log("${if (result.ok) "✔" else "✖"} tes ${cfg.name}: ${result.message}")
        if (!result.ok) repo.setCooldown(cfg.id, System.currentTimeMillis() + 60_000L)
        return result
    }

    private fun noProviderHint(): String {
        val all = repo.providers.value
        val disabled = all.count { !it.enabled }
        val noKey = all.count { it.enabled && it.requiresKey && !it.hasKey }
        val adapter = all.count { it.enabled && it.needsAdapter }
        return "Belum ada provider siap pakai. Aktifkan provider + isi API key di tab Provider " +
            "(sekarang: $disabled nonaktif, $noKey aktif tanpa key, $adapter butuh adapter)."
    }

    /** Skor kemampuan vision dari model preset: 2 = ada model vision, 1 = mungkin, 0 = tidak. */
    private fun visionScore(cfg: ProviderConfig): Int {
        val models = cfg.availableModels.ifEmpty { emptyList() }
        return when {
            models.any { it.vision && it.type == "chat" } -> 2
            models.any { it.vision } -> 1
            else -> 0
        }
    }

    private fun backoffMillis(attempt: Int): Long {
        val base = 700L shl (attempt - 2).coerceIn(0, 3) // 700, 1400, 2800, 5600 ms
        return (base + Random.nextLong(0, 400)).coerceAtMost(8_000L)
    }

    private fun classify(t: Throwable, cfg: ProviderConfig): Failure {
        val lower = (t.message ?: "").lowercase()
        val quota = listOf(
            "quota", "insufficient", "credit", "balance", "exceeded", "too many requests",
            "rate limit", "capacity", "no available", "limit reached", "depleted"
        ).any { lower.contains(it) }

        if (t is ProviderHttpException) {
            when (t.code) {
                401, 403 -> return Failure("key ditolak (HTTP ${t.code})", KeyStatus.INVALID, 30 * 60_000L, false)
                402 -> return Failure("butuh kredit / kuota habis (HTTP 402)", KeyStatus.LIMITED, 6 * 3600_000L, false)
                404 -> return Failure("model atau endpoint tidak cocok (HTTP 404)", KeyStatus.ERROR, 5 * 60_000L, false)
                429 -> {
                    val wait = t.retryAfterSeconds
                    val cooldown = ((wait ?: 60L).coerceAtLeast(60L)).coerceAtMost(15 * 60L) * 1000L
                    val retrySame = wait != null && wait <= 5L
                    return Failure(
                        if (retrySame) "kena limit, coba ulang sebentar lagi (HTTP 429)"
                        else "kena limit / kuota (HTTP 429, cooldown ${cooldown / 1000}s)",
                        KeyStatus.LIMITED,
                        cooldown,
                        retrySame
                    )
                }
                in 500..599 -> return Failure("server provider error (HTTP ${t.code})", KeyStatus.ERROR, 45_000L, false)
                400 -> return Failure("permintaan ditolak provider (HTTP 400)", KeyStatus.ERROR, 2 * 60_000L, false)
                else -> return Failure("HTTP ${t.code}", KeyStatus.ERROR, 60_000L, false)
            }
        }
        if (t is UpstreamErrorException) {
            return if (quota) {
                Failure("kuota/kredit habis: ${t.message}", KeyStatus.LIMITED, 60 * 60_000L, false)
            } else {
                Failure("provider menolak: ${t.message}", KeyStatus.ERROR, 2 * 60_000L, false)
            }
        }
        if (t is SocketTimeoutException) return Failure("timeout menunggu balasan", KeyStatus.ERROR, 30_000L, false)
        if (t is UnknownHostException) return Failure("tidak bisa resolve host (cek koneksi)", KeyStatus.ERROR, 60_000L, false)
        if (t is IOException) {
            return if (quota) Failure("kuota/kredit habis (pesan provider)", KeyStatus.LIMITED, 60 * 60_000L, false)
            else Failure("koneksi gagal/putus", KeyStatus.ERROR, 30_000L, false)
        }
        return Failure(
            "error di ${cfg.name}: ${t.javaClass.simpleName}",
            KeyStatus.ERROR,
            30_000L,
            false
        )
    }

    private fun stamp(): String =
        SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
}
