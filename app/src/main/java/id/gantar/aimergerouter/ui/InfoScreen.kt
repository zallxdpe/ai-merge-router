package id.gantar.aimergerouter.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import id.gantar.aimergerouter.BuildConfig
import id.gantar.aimergerouter.data.Presets
import id.gantar.aimergerouter.vm.ProviderViewModel

/**
 * Info + pengaturan global + log router (log ini tidak pernah memuat API key;
 * semua potongan rahasia disensor sebelum masuk ke sini).
 */
@Composable
fun InfoScreen(vm: ProviderViewModel) {
    val context = LocalContext.current
    val settings by vm.settings.collectAsState()
    val log by vm.log.collectAsState()
    val counts = remember { Presets.counts(context) }
    var tokenDraft by remember(settings.maxTokens) { mutableStateOf(settings.maxTokens.toString()) }
    var systemDraft by remember(settings.systemPrompt) { mutableStateOf(settings.systemPrompt) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        GlassPanel(modifier = Modifier.fillMaxWidth(), padding = 14.dp) {
        Column {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("AI Merge ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.titleMedium)
            GlassChip(text = "${counts.optInt("providers")} provider", muted = true)
        }
        Text(
            "Satu aplikasi, ${counts.optInt("providers")} provider AI gratis, dengan router failover otomatis: " +
                "kalau provider aktif kena limit (429), key ditolak (401/403), kuota habis, atau timeout, " +
                "router langsung pindah ke provider berikutnya di urutanmu.",
            style = MaterialTheme.typography.bodySmall
        )
        Text(
            "Preset: ${counts.optInt("permanent")} free tier permanen, ${counts.optInt("renewable")} kredit berkala, " +
                "${counts.optInt("trial")} trial, ${counts.optInt("models")} model " +
                "(${counts.optInt("imageModels")} gambar, ${counts.optInt("videoModels")} video), " +
                "${counts.optInt("needsAdapter")} provider butuh adapter.",
            style = MaterialTheme.typography.bodySmall
        )
        }
        }

        GlassPanel(modifier = Modifier.fillMaxWidth(), padding = 14.dp) {
        Column {
        Text("Keamanan key", style = MaterialTheme.typography.titleSmall)
        Text(
            "1. Key hanya disimpan di perangkat, dienkripsi AES-256-GCM dengan kunci yang dibuat di Android Keystore.\n" +
                "2. Key tidak pernah dikirim ke server lain selain provider yang kamu pilih sendiri.\n" +
                "3. Tidak ada logging header/body request, jadi key tidak muncul di Logcat atau notifikasi.\n" +
                "4. Kolom isian selalu kosong setelah disimpan; UI cuma menampilkan status valid/tidak.\n" +
                "5. Backup aplikasi dimatikan supaya file key tidak ikut tersalin keluar.",
            style = MaterialTheme.typography.bodySmall
        )
        }
        }

        GlassPanel(modifier = Modifier.fillMaxWidth(), padding = 14.dp) {
        Column {
        Text("Pengaturan chat", style = MaterialTheme.typography.titleSmall)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Switch(checked = settings.stream, onCheckedChange = { vm.setStream(it) })
            Text(
                if (settings.stream) "Streaming SSE aktif (jawaban muncul bertahap)"
                else "Streaming mati (tunggu jawaban utuh)",
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(start = 8.dp)
            )
        }
        OutlinedTextField(
            value = tokenDraft,
            onValueChange = { tokenDraft = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Maks token balasan") },
            singleLine = true
        )
        TextButton(onClick = { tokenDraft.toIntOrNull()?.let { vm.setMaxTokens(it.coerceIn(64, 8192)) } }) {
            Text("Simpan maks token")
        }
        OutlinedTextField(
            value = systemDraft,
            onValueChange = { systemDraft = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("System prompt (opsional)") },
            minLines = 2
        )
        TextButton(onClick = { vm.setSystemPrompt(systemDraft) }) { Text("Simpan system prompt") }
        }
        }

        GlassPanel(modifier = Modifier.fillMaxWidth(), padding = 14.dp) {
        Column {
        Text("Log router (rahasia disensor)", style = MaterialTheme.typography.titleSmall)
        if (log.isEmpty()) {
            Text("Belum ada aktivitas.", style = MaterialTheme.typography.bodySmall)
        } else {
            log.asReversed().forEach { line ->
                Text(line, style = MaterialTheme.typography.bodySmall)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = { vm.clearLog() }) { Text("Bersihkan log") }
            TextButton(onClick = { vm.resetStatuses() }) { Text("Reset status/cooldown") }
        }
        }
        }

        TextButton(onClick = {
            runCatching {
                context.startActivity(
                    Intent(
                        Intent.ACTION_VIEW,
                        Uri.parse("https://github.com/RitOnchain/awesome-free-ai-apis")
                    )
                )
            }
        }) { Text("Sumber data provider gratis (awesome-free-ai-apis)") }
    }
}
