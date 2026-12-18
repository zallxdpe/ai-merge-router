package id.gantar.aimergerouter.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipFile

/**
 * Lampiran chat: foto, video, teks, ZIP, PDF, atau file lain.
 *
 * Batas keras supaya aman di perangkat RAM kecil (Samsung SM-A025F):
 *  - maksimal 25 MB per file, gambar dipampatkan ulang <= 1024 px sebelum dikirim,
 *  - PDF tidak dibaca isinya di perangkat (hanya metadata + catatan jujur ke model),
 *  - ZIP hanya dibaca daftar entrinya (maksimal 60 baris).
 */
object Attachments {

    const val MAX_BYTES = 25L * 1024 * 1024
    const val MAX_IMAGE_EDGE = 1024
    const val MAX_TEXT_CHARS = 64 * 1024
    const val MAX_ZIP_ENTRIES = 60
    const val IMAGE_JPEG_QUALITY = 82

    enum class Kind { IMAGE, VIDEO, TEXT, ZIP, PDF, OTHER }

    data class Prepared(
        val kind: Kind,
        val displayName: String,
        val mime: String,
        val sizeBytes: Long,
        val base64: String? = null,      // gambar siap kirim (data URL / block base64)
        val textExcerpt: String? = null, // teks / listing zip
        val zipListing: String? = null,
        val note: String? = null         // catatan jujur kalau isi tidak bisa dibaca
    )

    data class Meta(val name: String, val size: Long, val mime: String)

    fun queryMeta(context: Context, uri: Uri): Meta {
        var name = ""
        var size = -1L
        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val iName = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            val iSize = cursor.getColumnIndex(OpenableColumns.SIZE)
            if (cursor.moveToFirst()) {
                if (iName >= 0) name = cursor.getString(iName).orEmpty()
                if (iSize >= 0 && !cursor.isNull(iSize)) size = cursor.getLong(iSize)
            }
        }
        if (name.isBlank()) name = uri.lastPathSegment ?: "lampiran"
        if (size < 0L) size = runCatching {
            context.contentResolver.openInputStream(uri)?.use { it.available().toLong() }
        }.getOrNull() ?: 0L
        return Meta(name, size, mimeOf(context, uri, name))
    }

    fun mimeOf(context: Context, uri: Uri, name: String): String {
        val fromResolver = context.contentResolver.getType(uri)
        if (!fromResolver.isNullOrBlank()) return fromResolver
        val ext = name.substringAfterLast('.', "").lowercase()
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
    }

    fun kindOf(mime: String): Kind = when {
        mime.startsWith("image/") -> Kind.IMAGE
        mime.startsWith("video/") -> Kind.VIDEO
        mime.startsWith("text/") || mime.contains("json") || mime.contains("xml") ||
            mime.contains("javascript") || mime.contains("csv") -> Kind.TEXT
        mime == "application/zip" || mime.contains("zip") || mime.contains("compressed") -> Kind.ZIP
        mime == "application/pdf" -> Kind.PDF
        else -> Kind.OTHER
    }

    fun cacheDir(context: Context): File =
        File(context.cacheDir, "attachments").apply { mkdirs() }

    /** Baca URI, pampatkan bila perlu, dan siapkan payload untuk dikirim ke provider. */
    fun prepare(context: Context, uri: Uri): Prepared {
        val meta = queryMeta(context, uri)
        if (meta.size > MAX_BYTES) {
            throw TooLargeException(meta.size)
        }
        return when (val kind = kindOf(meta.mime)) {
            Kind.IMAGE -> prepareImage(context, uri, meta)
            Kind.TEXT -> prepareText(context, uri, meta)
            Kind.ZIP -> prepareZip(context, uri, meta)
            Kind.PDF -> Prepared(
                kind = kind, displayName = meta.name, mime = meta.mime, sizeBytes = meta.size,
                note = "PDF tidak dibaca isinya; hanya nama dan ukuran yang dikirim."
            )
            Kind.VIDEO -> Prepared(
                kind = kind, displayName = meta.name, mime = meta.mime, sizeBytes = meta.size,
                note = "Video tidak diproses; hanya metadata yang dikirim."
            )
            Kind.OTHER -> Prepared(
                kind = kind, displayName = meta.name, mime = meta.mime, sizeBytes = meta.size,
                note = "Tipe file tidak dikenal; hanya metadata yang dikirim."
            )
        }
    }

    class TooLargeException(val sizeBytes: Long) : Exception("file melebihi 25 MB")

    // ---------------------------------------------------------------- image

    private fun prepareImage(context: Context, uri: Uri, meta: Meta): Prepared {
        val raw = readBytes(context, uri)
        val bitmap = decodeOriented(raw) ?: run {
            // bukan bitmap (mis. GIF/webp eksotik): kirim mentah sebagai base64
            return Prepared(
                kind = Kind.IMAGE, displayName = meta.name, mime = meta.mime,
                sizeBytes = raw.size.toLong(), base64 = android.util.Base64.encodeToString(raw, android.util.Base64.NO_WRAP),
                note = "Gambar tidak bisa diproses ulang; dikirim apa adanya."
            )
        }
        val scaled = downscale(bitmap, MAX_IMAGE_EDGE)
        val bos = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, IMAGE_JPEG_QUALITY, bos)
        val bytes = bos.toByteArray()
        return Prepared(
            kind = Kind.IMAGE, displayName = meta.name, mime = "image/jpeg",
            sizeBytes = bytes.size.toLong(),
            base64 = android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP),
            note = if (scaled !== bitmap || bytes.size != raw.size) "dipampatkan ulang (JPEG q$IMAGE_JPEG_QUALITY)" else null
        )
    }

    private fun decodeOriented(bytes: ByteArray): Bitmap? =
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)

    private fun downscale(src: Bitmap, maxEdge: Int): Bitmap {
        val largest = maxOf(src.width, src.height)
        if (largest <= maxEdge) return src
        val scale = maxEdge.toFloat() / largest
        return Bitmap.createScaledBitmap(
            src, (src.width * scale).toInt().coerceAtLeast(1),
            (src.height * scale).toInt().coerceAtLeast(1), true
        )
    }

    // ---------------------------------------------------------------- text

    private fun prepareText(context: Context, uri: Uri, meta: Meta): Prepared {
        val text = context.contentResolver.openInputStream(uri)?.use { stream ->
            stream.bufferedReader(Charsets.UTF_8).readText()
        }.orEmpty()
        val clipped = if (text.length > MAX_TEXT_CHARS) {
            text.take(MAX_TEXT_CHARS) + "\n[...dipotong, sisa ${text.length - MAX_TEXT_CHARS} karakter]"
        } else text
        return Prepared(
            kind = Kind.TEXT, displayName = meta.name, mime = meta.mime, sizeBytes = meta.size,
            textExcerpt = clipped
        )
    }

    // ---------------------------------------------------------------- zip

    private fun prepareZip(context: Context, uri: Uri, meta: Meta): Prepared {
        val listing = StringBuilder()
        var count = 0
        val copy = File(cacheDir(context), "z_${System.currentTimeMillis()}_${meta.name}")
        context.contentResolver.openInputStream(uri)?.use { input ->
            copy.outputStream().use { input.copyTo(it) }
        }
        try {
            ZipFile(copy).use { zf ->
                val entries = zf.entries().asSequence().toList()
                for (e in entries) {
                    if (e.isDirectory) continue
                    if (count >= MAX_ZIP_ENTRIES) {
                        listing.append("[... ${entries.size - MAX_ZIP_ENTRIES} entri lain ...]\n")
                        break
                    }
                    listing.append("${e.name} (${e.size} B)\n")
                    count++
                }
            }
        } catch (t: Throwable) {
            listing.append("[gagal membaca isi ZIP: ${t.javaClass.simpleName}]")
        }
        copy.delete()
        return Prepared(
            kind = Kind.ZIP, displayName = meta.name, mime = meta.mime, sizeBytes = meta.size,
            zipListing = listing.toString().trim(),
            note = "Hanya daftar isi ZIP yang dikirim, bukan filenya."
        )
    }

    private fun readBytes(context: Context, uri: Uri): ByteArray =
        context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            ?: throw IllegalStateException("tidak bisa membaca $uri")
}
