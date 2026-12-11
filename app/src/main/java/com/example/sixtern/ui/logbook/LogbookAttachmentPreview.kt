package com.example.sixtern.ui.logbook

import android.content.Intent
import android.net.Uri
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import androidx.lifecycle.lifecycleScope
import com.example.sixtern.R
import com.example.sixtern.util.LogbookAttachment
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Pratinjau lampiran logbook untuk mahasiswa dan mentor:
 * - gambar (data URI Base64) -> dialog pratinjau ukuran besar,
 * - PDF (data URI Base64) -> viewer PDF sistem lewat FileProvider,
 * - lampiran lama (`content://`/URL) -> dicoba dibuka langsung, bila gagal
 *   tampil pesan agar mahasiswa mengunggah ulang.
 */
object LogbookAttachmentPreview {

    fun show(activity: AppCompatActivity, value: String, fileName: String?) {
        when {
            value.isBlank() -> toast(activity, R.string.logbook_attachment_missing)
            value.startsWith("data:image/", ignoreCase = true) ->
                showImage(activity, value, fileName)
            value.startsWith("data:application/pdf", ignoreCase = true) ->
                openPdf(activity, value, fileName)
            else -> openExternal(activity, value)
        }
    }

    /** Gambar: decode Base64 di background lalu tampilkan dialog. */
    private fun showImage(activity: AppCompatActivity, dataUri: String, fileName: String?) {
        activity.lifecycleScope.launch {
            val bitmap = withContext(Dispatchers.IO) {
                LogbookAttachment.decodeImage(dataUri)
            }
            if (bitmap == null) {
                toast(activity, R.string.logbook_attachment_preview_error)
                return@launch
            }
            val view = activity.layoutInflater.inflate(R.layout.dialog_selfie_view, null)
            view.findViewById<ImageView>(R.id.selfieFull).setImageBitmap(bitmap)
            view.findViewById<TextView>(R.id.selfieCaption).text =
                fileName?.takeIf { it.isNotBlank() }
                    ?: activity.getString(R.string.logbook_attachment_image)
            MaterialAlertDialogBuilder(activity)
                .setTitle(activity.getString(R.string.logbook_attachment_preview_title))
                .setView(view)
                .setPositiveButton(activity.getString(R.string.logbook_attachment_close), null)
                .show()
        }
    }

    /** PDF: tulis Base64 ke cache lalu buka dengan aplikasi PDF di perangkat. */
    private fun openPdf(activity: AppCompatActivity, dataUri: String, fileName: String?) {
        activity.lifecycleScope.launch {
            val bytes = withContext(Dispatchers.IO) {
                LogbookAttachment.decodePdf(dataUri)
            }
            if (bytes == null || bytes.isEmpty()) {
                toast(activity, R.string.logbook_attachment_preview_error)
                return@launch
            }
            try {
                val safeName = fileName?.trim().orEmpty()
                    .ifBlank { "lampiran_logbook.pdf" }
                    .replace(Regex("[^A-Za-z0-9._-]"), "_")
                    .let { if (it.lowercase().endsWith(".pdf")) it else "$it.pdf" }
                val file = File(activity.cacheDir, "${System.currentTimeMillis()}_$safeName")
                withContext(Dispatchers.IO) { file.writeBytes(bytes) }
                val uri: Uri = FileProvider.getUriForFile(
                    activity, "${activity.packageName}.fileprovider", file
                )
                val intent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(uri, "application/pdf")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    addFlags(Intent.FLAG_ACTIVITY_NO_HISTORY)
                }
                activity.startActivity(intent)
            } catch (e: Exception) {
                toast(activity, R.string.logbook_attachment_open_error)
            }
        }
    }

    /** Lampiran lama (URI/URL): coba buka langsung sesuai tipe kontennya. */
    private fun openExternal(activity: AppCompatActivity, value: String) {
        try {
            val uri = Uri.parse(value)
            val mime = activity.contentResolver.getType(uri)
                ?: if (LogbookAttachment.isPdf(value)) "application/pdf" else "image/*"
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, mime)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NO_HISTORY)
            }
            activity.startActivity(intent)
        } catch (e: Exception) {
            // URI `content://` perangkat mahasiswa tidak bisa diakses mentor.
            toast(activity, R.string.logbook_attachment_legacy_error)
        }
    }

    private fun toast(activity: AppCompatActivity, messageRes: Int) {
        Toast.makeText(activity, activity.getString(messageRes), Toast.LENGTH_LONG).show()
    }
}
