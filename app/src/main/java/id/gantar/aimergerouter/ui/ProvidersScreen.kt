package id.gantar.aimergerouter.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.Modifier as M
import id.gantar.aimergerouter.R
import id.gantar.aimergerouter.data.KeyStatus
import id.gantar.aimergerouter.data.ProviderConfig
import id.gantar.aimergerouter.vm.ProviderViewModel

/**
 * Manajemen key + urutan provider. Semua 89 preset provider gratis sudah terpasang;
 * pengguna cukup menempel key dan mengatur urutan dengan tombol panah.
 * Key tidak pernah ditampilkan kembali: kolom selalu kosong dan disimpan terenkripsi.
 */
@Composable
fun ProvidersScreen(vm: ProviderViewModel) {
    val providers by vm.providers.collectAsState()
    val testing by vm.testing.collectAsState()
    val message by vm.message.collectAsState()
    val vaultError by vm.vaultError.collectAsState()
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf("semua") }
    var showAdd by remember { mutableStateOf(false) }

    val filtered = providers.filter { cfg ->
        val matchQuery = query.isBlank() ||
            cfg.name.contains(query, ignoreCase = true) ||
            cfg.id.contains(query, ignoreCase = true)
        val matchFilter = when (filter) {
            "aktif" -> cfg.enabled
            "siap" -> cfg.usable
            "permanen" -> cfg.tier == "permanent"
            "kredit" -> cfg.tier == "renewable"
            "trial" -> cfg.tier == "trial"
            "custom" -> cfg.isCustom
            else -> true
        }
        matchQuery && matchFilter
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            GlassPanel(modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp), padding = 14.dp) {
            Column {
            Text(
                "${providers.size} slot total: ${vm.totalPresets} preset gratis + ${vm.slotLabel()} - " +
                    "${providers.count { it.enabled }} aktif, ${providers.count { it.usable }} siap dipakai",
                style = MaterialTheme.typography.bodySmall
            )
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Cari provider") },
                singleLine = true
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf("semua", "aktif", "siap", "permanen", "kredit", "trial", "custom").forEach { key ->
                    FilterChip(
                        selected = filter == key,
                        onClick = { filter = key },
                        label = { Text(key, style = MaterialTheme.typography.bodySmall) }
                    )
                }
            }
            Row(modifier = Modifier.padding(top = 4.dp)) {
                TextButton(onClick = { vm.testAll() }) { Text("Tes semua") }
                TextButton(onClick = { vm.resetStatuses() }) { Text("Reset status") }
                TextButton(onClick = { showAdd = !showAdd }) { Text("+ Provider manual") }
                TextButton(onClick = { vm.addSlots(1) }) { Text("+1 slot") }
                TextButton(onClick = { vm.addSlots(5) }) { Text("+5 slot") }
                TextButton(onClick = { vm.addSlots(10) }) { Text("+10 slot") }
            }
            message?.takeIf { it.isNotBlank() }?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
            }
            vaultError?.takeIf { it.isNotBlank() }?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
            }
            }
        }

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (showAdd) item(key = "add-custom") { AddCustomCard(vm) }
            items(filtered, key = { it.id }) { cfg -> ProviderCard(vm, cfg, testing == cfg.id) }
        }
    }
}

@Composable
private fun AddCustomCard(vm: ProviderViewModel) {
    var name by remember { mutableStateOf("") }
    var baseUrl by remember { mutableStateOf("") }
    var model by remember { mutableStateOf("") }
    var apiType by remember { mutableStateOf("openai") }

    GlassPanel(modifier = Modifier.fillMaxWidth(), padding = 14.dp) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Tambah slot key manual (sampai 100 slot)", style = MaterialTheme.typography.titleSmall)
            Text(
                "Boleh dikosongkan dulu: nama dan base URL bisa diisi nanti langsung di slotnya. " +
                    "Key selalu kamu tempel sendiri di sini, tidak lewat chat.",
                style = MaterialTheme.typography.bodySmall
            )
            OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Nama") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = baseUrl, onValueChange = { baseUrl = it }, label = { Text("Base URL, mis. https://api.contoh.com/v1") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = model, onValueChange = { model = it }, label = { Text("Nama model") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(selected = apiType == "openai", onClick = { apiType = "openai" }, label = { Text("OpenAI-compatible") })
                FilterChip(selected = apiType == "anthropic", onClick = { apiType = "anthropic" }, label = { Text("Anthropic") })
            }
            Button(onClick = {
                vm.addCustom(name, baseUrl, apiType, model)
                name = ""
                baseUrl = ""
                model = ""
            }) { Text("Tambah ke urutan router") }
        }
    }
}

@Composable
private fun ProviderCard(vm: ProviderViewModel, cfg: ProviderConfig, testing: Boolean) {
    val context = LocalContext.current
    var keyInput by remember(cfg.id) { mutableStateOf("") }
    var expanded by remember(cfg.id) { mutableStateOf(false) }
    var modelMenu by remember(cfg.id) { mutableStateOf(false) }
    var modelDraft by remember(cfg.id, cfg.model) { mutableStateOf(cfg.model) }
    var baseDraft by remember(cfg.id, cfg.baseUrl) { mutableStateOf(cfg.baseUrl) }

    GlassPanel(modifier = Modifier.fillMaxWidth(), padding = 14.dp, strong = cfg.usable) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(cfg.name, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                Text(
                    vm.statusBadge(cfg),
                    style = MaterialTheme.typography.bodySmall,
                    color = when (cfg.status) {
                        KeyStatus.OK -> MaterialTheme.colorScheme.primary
                        KeyStatus.INVALID, KeyStatus.ERROR -> MaterialTheme.colorScheme.error
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
            }
            Text(
                "${cfg.tierLabel} - ${cfg.apiTypeLabel}" + if (cfg.cardRequired) " - butuh kartu" else " - tanpa kartu",
                style = MaterialTheme.typography.bodySmall
            )
            if (cfg.needsAdapter) {
                Text(
                    "Perlu adapter: provider ini tidak memakai format OpenAI/Anthropic. " +
                        (cfg.extraSetup.takeIf { it.isNotBlank() } ?: "Perlu kode sendiri."),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            OutlinedTextField(
                value = keyInput,
                onValueChange = { keyInput = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text(if (cfg.requiresKey) "Tempel API key" else "Key opsional") },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation()
            )
            // key hanya tampil dalam bentuk tertutup: 4 awal + titik-titik + 4 akhir
            Text(
                if (cfg.hasKey) {
                    val mask = vm.maskedKey(cfg.id)
                    "Key tersimpan: $mask - enkripsi Android Keystore (AES-256-GCM)"
                } else {
                    "Belum ada key - tempel di atas, disimpan terenkripsi"
                },
                style = MaterialTheme.typography.bodySmall
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Button(onClick = {
                    vm.saveKey(cfg.id, keyInput)
                    keyInput = ""
                }) { Text("Simpan") }
                OutlinedButton(onClick = { vm.test(cfg.id) }, enabled = !testing) {
                    Text(if (testing) "Tes..." else "Tes key")
                }
                if (cfg.hasKey) {
                    OutlinedButton(onClick = { vm.clearKey(cfg.id) }) { Text("Hapus") }
                }
                if (cfg.keyUrl.isNotBlank()) {
                    TextButton(onClick = {
                        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(cfg.keyUrl))) }
                    }) { Text("Halaman key") }
                }
            }

            HorizontalDivider()

            Text("Model: " + cfg.model.ifBlank { "(belum diisi)" }, style = MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TextButton(onClick = { modelMenu = true }) { Text("Pilih model") }
                TextButton(onClick = {
                    vm.setModel(cfg.id, modelDraft)
                }) { Text("Pakai isian") }
            }
            DropdownMenu(expanded = modelMenu, onDismissRequest = { modelMenu = false }) {
                cfg.chatModels().take(40).forEach { model ->
                    DropdownMenuItem(
                        text = { Text(model.id + if (model.vision) "  (vision)" else "") },
                        onClick = {
                            vm.setModel(cfg.id, model.id)
                            modelDraft = model.id
                            modelMenu = false
                        }
                    )
                }
            }
            OutlinedTextField(
                value = modelDraft,
                onValueChange = { modelDraft = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Isi model manual (kalau tidak ada di daftar)") },
                singleLine = true
            )

            if (cfg.placeholders.isNotEmpty()) {
                for ((name, value) in cfg.placeholders) {
                    OutlinedTextField(
                        value = value,
                        onValueChange = { vm.setPlaceholder(cfg.id, name, it) },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Isi $name (mis. Account ID Cloudflare)") },
                        singleLine = true
                    )
                }
            }

            if (cfg.isCustom) {
                OutlinedTextField(
                    value = baseDraft,
                    onValueChange = { baseDraft = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Base URL") },
                    singleLine = true
                )
                TextButton(onClick = { vm.setBaseUrl(cfg.id, baseDraft) }) { Text("Simpan base URL") }
            }

            if (cfg.apiType == "both") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Switch(checked = cfg.useAnthropic, onCheckedChange = { vm.setUseAnthropic(cfg.id, it) })
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        if (cfg.useAnthropic) "Pakai endpoint Anthropic /v1/messages" else "Pakai endpoint OpenAI /chat/completions",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Switch(checked = cfg.enabled, onCheckedChange = { vm.toggle(cfg.id, it) })
                Spacer(modifier = Modifier.width(8.dp))
                Text("Aktif di router", style = MaterialTheme.typography.bodySmall)
                Spacer(modifier = Modifier.weight(1f))
                IconButton(onClick = { vm.move(cfg.id, -1) }) {
                    Icon(painterResource(id = R.drawable.ic_arrow_up), "Naikkan urutan", Modifier.size(18.dp))
                }
                IconButton(onClick = { vm.move(cfg.id, 1) }) {
                    Icon(painterResource(id = R.drawable.ic_arrow_down), "Turunkan urutan", Modifier.size(18.dp))
                }
                IconButton(onClick = { vm.moveToTop(cfg.id) }) {
                    Icon(painterResource(id = R.drawable.ic_pin_top), "Taruh paling atas", Modifier.size(18.dp))
                }
            }

            if (cfg.cooling) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Cooldown ${cfg.cooldownSecondsLeft}s (${cfg.statusMessage})", style = MaterialTheme.typography.bodySmall)
                    TextButton(onClick = { vm.clearCooldown(cfg.id) }) { Text("paksa coba lagi") }
                }
            } else if (cfg.statusMessage.isNotBlank()) {
                Text(cfg.statusMessage, style = MaterialTheme.typography.bodySmall)
            }

            TextButton(onClick = { expanded = !expanded }) {
                Text(if (expanded) "Sembunyikan detail" else "Lihat limit, syarat, dan catatan")
            }
            if (expanded) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    DetailRow("Batas laju", cfg.rateLimit)
                    DetailRow("Kuota gratis", cfg.quota)
                    DetailRow("Cara daftar", cfg.signup)
                    DetailRow("Penawaran", cfg.freeOffer)
                    if (cfg.extraSetup.isNotBlank()) DetailRow("Setup tambahan", cfg.extraSetup)
                    DetailRow("Catatan", cfg.notes)
                    if (cfg.verified.isNotBlank()) DetailRow("Data diverifikasi", cfg.verified)
                    if (cfg.isCustom) {
                        TextButton(onClick = { vm.remove(cfg.id) }) { Text("Hapus provider custom ini") }
                    }
                }
            }
            Spacer(modifier = Modifier.height(0.dp))
        }
    }
}

@Composable
private fun DetailRow(label: String, value: String) {
    if (value.isBlank()) return
    Column {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
        Text(value, style = MaterialTheme.typography.bodySmall)
    }
}
