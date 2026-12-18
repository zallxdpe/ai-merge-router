package id.gantar.aimergerouter.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.content.Intent
import android.net.Uri
import android.util.Base64
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth as keepW
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextButton as M3TextButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import id.gantar.aimergerouter.vm.ProviderViewModel

/**
 * Tab opsional: generate gambar/video dengan model gratis yang endpoint-nya
 * OpenAI-compatible (/images/generations). Video masih eksperimental karena banyak
 * provider memakai cara asinkron; kalau balasannya bukan gambar, pesan provider
 * ditampilkan apa adanya.
 */
@Composable
fun ImageScreen(vm: ProviderViewModel) {
    val all by vm.providers.collectAsState()
    val busy by vm.testing.collectAsState()
    val context = LocalContext.current

    val candidates = all.filter { it.imageModels().isNotEmpty() }
    var providerId by remember { mutableStateOf("") }
    LaunchedEffect(candidates.size) {
        if (providerId.isEmpty() && candidates.isNotEmpty()) providerId = candidates.first().id
    }
    val selected = candidates.firstOrNull { it.id == providerId }
    val models = selected?.imageModels().orEmpty()
    var model by remember(selected?.id) { mutableStateOf(models.firstOrNull()?.id ?: "") }
    var prompt by remember { mutableStateOf("") }
    var status by remember { mutableStateOf<String?>(null) }
    var bitmap by remember { mutableStateOf<Bitmap?>(null) }
    var urlResult by remember { mutableStateOf<String?>(null) }
    var menuOpen by remember { mutableStateOf(false) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        GlassPanel(modifier = Modifier.fillMaxWidth(), padding = 14.dp) {
        Column {
        Text("Gambar / video (opsional, eksperimental)", style = MaterialTheme.typography.titleMedium)
        Text(
            "Cuma jalan di provider dengan endpoint OpenAI-compatible /images/generations. " +
                "Contoh model gratis: FLUX.2 Dev (Cloudflare), SDXL (OVH), CogView-3-Flash (NovAI).",
            style = MaterialTheme.typography.bodySmall
        )
        }
        }

        if (candidates.isEmpty()) {
            GlassPanel(modifier = Modifier.fillMaxWidth(), padding = 14.dp) {
            Text(
                "Belum ada provider dengan model gambar. Isi key untuk Cloudflare Workers AI, OVH AI " +
                    "Endpoints, NovAI atau Agnes AI di tab Provider.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error
            )
            }
            return
        }

        GlassPanel(modifier = Modifier.fillMaxWidth(), padding = 14.dp) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        TextButton(onClick = { menuOpen = true }) {
            Text("Provider: ${selected?.name ?: "-"}")
        }
        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
            candidates.forEach { cfg ->
                DropdownMenuItem(
                    text = { Text(cfg.name) },
                    onClick = {
                        providerId = cfg.id
                        model = cfg.imageModels().firstOrNull()?.id ?: ""
                        menuOpen = false
                    }
                )
            }
        }

        OutlinedTextField(
            value = model,
            onValueChange = { model = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Model (mis. @cf/black-forest-labs/flux-2-dev)") },
            singleLine = true
        )
        if (models.isNotEmpty()) {
            Text("Model dari preset: " + models.joinToString(", ") { it.id }, style = MaterialTheme.typography.bodySmall)
        }

        OutlinedTextField(
            value = prompt,
            onValueChange = { prompt = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Prompt gambar") },
            minLines = 2
        )

        Button(
            onClick = {
                status = "Meminta gambar ke ${selected?.name}..."
                bitmap = null
                urlResult = null
                vm.renderImage(providerId, model, prompt) { outcome ->
                    when {
                        outcome.startsWith("b64:") -> {
                            val raw = outcome.removePrefix("b64:")
                            val bytes = runCatching { Base64.decode(raw, Base64.DEFAULT) }.getOrNull()
                            val decoded = bytes?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }
                            if (decoded != null) {
                                bitmap = decoded
                                status = "Gambar diterima dari ${selected?.name}"
                            } else {
                                status = "Balasan gambar tidak bisa didekode."
                            }
                        }
                        outcome.startsWith("url:") -> {
                            urlResult = outcome.removePrefix("url:")
                            status = "Provider mengirim URL gambar."
                        }
                        else -> status = outcome.removePrefix("err:")
                    }
                }
            },
            enabled = busy != providerId
        ) { Text(if (busy == providerId) "Memproses..." else "Buat") }

        status?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        }
        }

        bitmap?.let { bmp ->
            GlassPanel(modifier = Modifier.fillMaxWidth(), padding = 10.dp) {
            Column {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = "Hasil generate",
                modifier = Modifier
                    .fillMaxWidth()
                    .height(260.dp)
            )
            Spacer(modifier = Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                M3TextButton(onClick = {
                    scope.launch { ShareHelper.saveImage(context, bmp) }
                }) { Text("Simpan ke galeri") }
                M3TextButton(onClick = {
                    scope.launch { ShareHelper.shareImage(context, bmp) }
                }) { Text("Bagikan") }
            }
            }
            }
        }
        urlResult?.let { url ->
            GlassPanel(modifier = Modifier.fillMaxWidth(), padding = 12.dp) {
            Column {
            Text(url, style = MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = {
                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                }) { Text("Buka di browser") }
                M3TextButton(onClick = {
                    scope.launch { ShareHelper.saveUrl(context, url) }
                }) { Text("Simpan ke galeri") }
            }
            }
            }
        }
    }
}
