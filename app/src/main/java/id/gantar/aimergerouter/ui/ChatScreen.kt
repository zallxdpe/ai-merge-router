package id.gantar.aimergerouter.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import id.gantar.aimergerouter.R
import id.gantar.aimergerouter.vm.ChatUiMessage
import id.gantar.aimergerouter.vm.ChatViewModel
import id.gantar.aimergerouter.vm.UiAttachment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Layar chat. Router memilih provider otomatis; lampiran didahulukan ke provider vision. */
@Composable
fun ChatScreen(vm: ChatViewModel) {
    val messages by vm.messages.collectAsState()
    val busy by vm.busy.collectAsState()
    val active by vm.activeLabel.collectAsState()
    val queueInfo by vm.queueInfo.collectAsState()
    val pending by vm.attachments.collectAsState()
    var input by remember { mutableStateOf("") }
    val listState = rememberLazyListState()
    val glass = LocalGlass.current
    val dark = isSystemInDarkTheme()

    LaunchedEffect(messages.size, messages.lastOrNull()?.text) {
        if (messages.isNotEmpty()) listState.animateScrollToItem(messages.lastIndex)
    }

    val pickFiles = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris -> uris.forEach { vm.addAttachment(it) } }

    Column(modifier = Modifier.fillMaxSize()) {
        // strip status kecil: apa yang sedang dikerjakan router
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 6.dp)
        ) {
            Text(
                text = active?.let { "Sedang dipakai: $it" }
                    ?: "Kirim pesan atau lampiran, router pilih provider otomatis",
                style = MaterialTheme.typography.bodySmall,
                color = Color(0xCCF6EADB)
            )
            Text(
                text = queueInfo,
                style = MaterialTheme.typography.bodySmall,
                color = Color(0x8CF6EADB),
                maxLines = 2
            )
        }

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            state = listState,
            contentPadding = PaddingValues(start = 14.dp, end = 14.dp, bottom = 86.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(messages, key = { it.id }) { message -> MessageBubble(vm, message, dark) }
        }

        Composer(
            input = input,
            onInput = { input = it },
            busy = busy,
            pending = pending,
            onSend = {
                val text = input
                input = ""
                vm.send(text)
            },
            onStop = { vm.stop() },
            onAttach = {
                pickFiles.launch(arrayOf("*/*"))
            },
            onRemoveAttachment = { vm.removeAttachment(it) },
            onClear = { vm.clear() }
        )
    }
}

@Composable
private fun Composer(
    input: String,
    onInput: (String) -> Unit,
    busy: Boolean,
    pending: List<UiAttachment>,
    onSend: () -> Unit,
    onStop: () -> Unit,
    onAttach: () -> Unit,
    onRemoveAttachment: (Long) -> Unit,
    onClear: () -> Unit
) {
    val glass = LocalGlass.current
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
        if (pending.isNotEmpty()) {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(bottom = 8.dp)
            ) {
                items(pending, key = { it.id }) { att ->
                    AttachmentThumb(att, onRemove = { onRemoveAttachment(att.id) })
                }
            }
        }
        GlassBar(modifier = Modifier.fillMaxWidth(), padding = 6.dp) {
            IconButton(onClick = onAttach) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_attach),
                    contentDescription = "Lampirkan file",
                    tint = glass.onPanelMuted,
                    modifier = Modifier.size(22.dp)
                )
            }
            OutlinedTextField(
                value = input,
                onValueChange = onInput,
                modifier = Modifier.weight(1f),
                placeholder = { Text("Tanya apa saja...", style = MaterialTheme.typography.bodyMedium) },
                maxLines = 5,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Color.Transparent,
                    unfocusedBorderColor = Color.Transparent,
                    focusedContainerColor = Color.Transparent,
                    unfocusedContainerColor = Color.Transparent,
                    cursorColor = MaterialTheme.colorScheme.primary
                ),
                textStyle = MaterialTheme.typography.bodyMedium
            )
            IconButton(
                onClick = { if (busy) onStop() else onSend() },
                modifier = Modifier
                    .size(42.dp)
                    .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(14.dp))
            ) {
                Icon(
                    painter = painterResource(id = if (busy) R.drawable.ic_close else R.drawable.ic_send),
                    contentDescription = if (busy) "Hentikan" else "Kirim",
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(19.dp)
                )
            }
        }
        Row(modifier = Modifier.padding(start = 10.dp, top = 2.dp, bottom = 68.dp)) {
            TextButton(onClick = onClear) {
                Text("Bersihkan percakapan", style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

@Composable
private fun AttachmentThumb(att: UiAttachment, onRemove: () -> Unit) {
    val glass = LocalGlass.current
    GlassPanel(modifier = Modifier.width(120.dp), padding = 6.dp, radius = 14.dp) {
        Column {
            if (att.kind == id.gantar.aimergerouter.data.Attachments.Kind.IMAGE) {
                AsyncImage(
                    model = att.uri,
                    contentDescription = att.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(64.dp)
                        .background(Color(0x22000000), RoundedCornerShape(9.dp))
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(64.dp)
                        .background(Color(0x22000000), RoundedCornerShape(9.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = att.kind.name,
                        style = MaterialTheme.typography.labelSmall,
                        color = glass.onPanelMuted
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = att.name.take(14),
                    style = MaterialTheme.typography.labelSmall,
                    color = glass.onPanel,
                    modifier = Modifier.weight(1f),
                    maxLines = 1
                )
                Text(
                    text = att.sizeLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = glass.onPanelMuted
                )
                IconButton(onClick = onRemove, modifier = Modifier.size(22.dp)) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_close),
                        contentDescription = "Hapus lampiran",
                        tint = glass.onPanelMuted,
                        modifier = Modifier.size(13.dp)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MessageBubble(vm: ChatViewModel, message: ChatUiMessage, dark: Boolean) {
    val context = LocalContext.current
    var bubbleMenu by remember(message.id) { mutableStateOf(false) }
    if (message.role == "system-note") {
        Text(
            text = message.text,
            style = MaterialTheme.typography.bodySmall,
            color = Color(0xB3F6EADB),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp)
        )
        return
    }
    val isUser = message.role == "user"
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start
    ) {
        GlassPanel(
            modifier = Modifier
                .widthIn(max = 340.dp)
                .combinedClickable(
                    onClick = {},
                    onLongClick = { bubbleMenu = true }
                ),
            padding = 10.dp,
            strong = isUser,
            radius = if (isUser) 18.dp else 16.dp
        ) {
            // lampiran yang dibawa pesan pengguna
            if (message.attachments.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (att in message.attachments) {
                        if (att.kind == id.gantar.aimergerouter.data.Attachments.Kind.IMAGE) {
                            AsyncImage(
                                model = att.uri,
                                contentDescription = att.name,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(160.dp)
                                    .background(Color(0x22000000), RoundedCornerShape(10.dp))
                            )
                        } else {
                            Text(
                                text = "[${att.kind.name.lowercase()}] ${att.name} (${att.sizeLabel})",
                                style = MaterialTheme.typography.labelSmall,
                                color = LocalGlass.current.onPanelMuted
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
            }

            val body = when {
                message.text.isNotBlank() -> message.text
                message.streaming -> "menunggu balasan..."
                else -> "(kosong)"
            }
            Text(text = body, style = MaterialTheme.typography.bodyMedium)

            // gambar yang dikirim balik oleh model
            if (message.outputImages.isNotEmpty()) {
                Spacer(modifier = Modifier.height(8.dp))
                for (url in message.outputImages) {
                    OutputImage(url = url)
                    Spacer(modifier = Modifier.height(6.dp))
                }
            }

            message.providerLabel?.let { label ->
                Text(
                    text = if (message.streaming) "via $label - menulis..." else "via $label",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            message.note?.takeIf { it.isNotBlank() }?.let { note ->
                Text(
                    text = note,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (message.failed) MaterialTheme.colorScheme.error
                    else LocalGlass.current.onPanelMuted
                )
            }

            // tekan lama bubble: salin teks atau hapus pesan ini
            DropdownMenu(expanded = bubbleMenu, onDismissRequest = { bubbleMenu = false }) {
                DropdownMenuItem(
                    text = { Text("Salin") },
                    onClick = {
                        val cm = context.getSystemService(android.content.ClipboardManager::class.java)
                        cm?.setPrimaryClip(android.content.ClipData.newPlainText("chat", message.text))
                        bubbleMenu = false
                    }
                )
                DropdownMenuItem(
                    text = { Text("Hapus") },
                    onClick = {
                        vm.deleteMessage(message.id)
                        bubbleMenu = false
                    }
                )
            }
        }
    }
}

@Composable
private fun OutputImage(url: String) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    AsyncImage(
        model = url,
        contentDescription = "Gambar dari model",
        contentScale = ContentScale.FillWidth,
        modifier = Modifier
            .fillMaxWidth()
            .height(220.dp)
            .background(Color(0x22000000), RoundedCornerShape(10.dp))
    )
    Row {
        IconButton(onClick = {
            scope.launch {
                val bitmap = withContext(Dispatchers.IO) { loadBitmap(url) }
                if (bitmap != null) ShareHelper.saveImage(context, bitmap)
            }
        }) {
            Icon(
                painter = painterResource(id = R.drawable.ic_save),
                contentDescription = "Simpan ke galeri",
                tint = LocalGlass.current.onPanelMuted,
                modifier = Modifier.size(18.dp)
            )
        }
        IconButton(onClick = {
            scope.launch {
                val bitmap = withContext(Dispatchers.IO) { loadBitmap(url) }
                if (bitmap != null) ShareHelper.shareImage(context, bitmap) else ShareHelper.shareUrl(context, url)
            }
        }) {
            Icon(
                painter = painterResource(id = R.drawable.ic_share),
                contentDescription = "Bagikan gambar",
                tint = LocalGlass.current.onPanelMuted,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

private suspend fun loadBitmap(url: String): Bitmap? = withContext(Dispatchers.IO) {
    try {
        val bytes = id.gantar.aimergerouter.net.Api.fetchBytes(url)
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
    } catch (t: Throwable) {
        null
    }
}
