package id.gantar.aimergerouter.ui

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** Simpan / bagikan gambar hasil AI tanpa butuh izin storage (MediaStore di API 29+). */
object ShareHelper {

    private fun shareDir(context: Context): File =
        File(context.cacheDir, "share").apply { mkdirs() }

    private fun shareUri(context: Context, file: File): Uri =
        FileProvider.getUriForFile(context, "${context.packageName}.files", file)

    suspend fun shareImage(context: Context, bitmap: Bitmap) = withContext(Dispatchers.IO) {
        val file = File(shareDir(context), "aimerge_${System.currentTimeMillis()}.jpg")
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 92, it) }
        val uri = shareUri(context, file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "image/jpeg"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(send, "Bagikan gambar"))
    }

    suspend fun saveImage(context: Context, bitmap: Bitmap): String = withContext(Dispatchers.IO) {
        if (Build.VERSION.SDK_INT >= 29) {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, "aimerge_${System.currentTimeMillis()}.jpg")
                put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
                put(MediaStore.MediaColumns.RELATIVE_PATH, "Pictures/AI Merge")
            }
            val uri = context.contentResolver.insert(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values
            ) ?: return@withContext "gagal menyimpan (MediaStore menolak)"
            context.contentResolver.openOutputStream(uri)?.use { os ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 92, os)
            }
            "tersimpan di galeri (Pictures/AI Merge)"
        } else {
            shareImage(context, bitmap)
            "Android < 10 tidak bisa simpan langsung; dibagikan lewat aplikasi lain"
        }
    }

    suspend fun shareUrl(context: Context, url: String) = withContext(Dispatchers.IO) {
        val bytes = id.gantar.aimergerouter.net.Api.fetchBytes(url)
        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            ?: return@withContext run {
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, url)
                }
                context.startActivity(Intent.createChooser(send, "Bagikan"))
                Unit
            }
        shareImage(context, bitmap)
    }

    suspend fun saveUrl(context: Context, url: String): String = withContext(Dispatchers.IO) {
        val bytes = id.gantar.aimergerouter.net.Api.fetchBytes(url)
        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            ?: return@withContext "gagal mengunduh gambar dari URL"
        saveImage(context, bitmap)
    }
}
