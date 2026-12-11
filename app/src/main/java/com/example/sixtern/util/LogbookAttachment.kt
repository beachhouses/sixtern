package com.example.sixtern.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import java.io.ByteArrayOutputStream

/**
 * Lampiran logbook (gambar/PDF).
 *
 * Project ini tidak memakai Firebase Storage (butuh paket Blaze), sehingga
 * lampiran disimpan sebagai data URI Base64 langsung di field
 * `logbooks.attachmentUrl`:
 * - gambar dikompres JPEG (sisi terpanjang maks 1024px, kualitas 70),
 * - PDF dibatasi 600 KB agar satu dokumen tetap di bawah batas 1 MB Firestore.
 *
 * Format ini membuat mentor di perangkat lain bisa membuka lampiran, karena URI
 * `content://` lokal (format lama) hanya bisa dibaca di perangkat mahasiswa.
 */
object LogbookAttachment {

    /** Batas ukuran file PDF lampiran sebelum diubah ke Base64 (byte). */
    const val MAX_PDF_BYTES = 600 * 1024

    /** Sisi terpanjang gambar lampiran setelah dikompres (piksel). */
    const val MAX_IMAGE_SIDE = 1024

    /** Kualitas kompresi JPEG untuk gambar lampiran. */
    const val IMAGE_QUALITY = 70

    private const val IMAGE_PREFIX = "data:image/jpeg;base64,"
    private const val PDF_PREFIX = "data:application/pdf;base64,"

    private val IMAGE_EXTENSIONS =
        listOf(".jpg", ".jpeg", ".png", ".webp", ".gif", ".bmp")

    /** Alasan lampiran gagal dibaca/diubah menjadi data URI. */
    enum class Reason { UNSUPPORTED_TYPE, TOO_LARGE, READ_FAILED }

    /** Dilempar [encode]; layar memetakan [reason] ke pesan bahasa Indonesia. */
    class AttachmentException(
        val reason: Reason,
        cause: Throwable? = null
    ) : Exception(reason.name, cause)

    /** True bila lampiran sudah berupa data URI Base64 (format baru). */
    fun isDataUri(value: String): Boolean = value.startsWith("data:", ignoreCase = true)

    /** True bila lampiran berupa gambar (data URI gambar atau ekstensi gambar). */
    fun isImage(value: String): Boolean {
        if (value.isBlank()) return false
        val lower = value.trim().lowercase()
        if (lower.startsWith("data:image/")) return true
        if (isDataUri(lower)) return false
        return IMAGE_EXTENSIONS.any { lower.endsWith(it) }
    }

    /** True bila lampiran berupa PDF (data URI PDF atau ekstensi .pdf). */
    fun isPdf(value: String): Boolean {
        if (value.isBlank()) return false
        val lower = value.trim().lowercase()
        if (lower.startsWith("data:application/pdf")) return true
        if (isDataUri(lower)) return false
        return lower.endsWith(".pdf")
    }

    /**
     * Nama lampiran untuk label UI: nama file yang tersimpan, atau label tipe
     * (gambar/PDF) bila nama tidak ada.
     */
    fun displayName(
        value: String,
        savedName: String?,
        imageLabel: String,
        pdfLabel: String
    ): String {
        val name = savedName?.trim().orEmpty()
        if (name.isNotEmpty()) return name
        return when {
            isImage(value) -> imageLabel
            isPdf(value) -> pdfLabel
            else -> {
                // Lampiran lama (URI/URL): ambil segmen terakhir sebagai nama.
                val last = value.trim().substringAfterLast('/').substringAfterLast(':')
                last.ifBlank { imageLabel }
            }
        }
    }

    /**
     * Baca file yang dipilih user dan ubah menjadi data URI Base64 siap disimpan.
     * WAJIB dipanggil dari background thread (membaca file + kompres gambar).
     */
    fun encode(context: Context, uri: Uri, fileName: String? = null): String {
        val mime = try {
            context.contentResolver.getType(uri)
        } catch (e: Exception) {
            null
        }.orEmpty().lowercase()
        val lowerName = fileName.orEmpty().lowercase()
        val imageFile =
            mime.startsWith("image/") || IMAGE_EXTENSIONS.any { lowerName.endsWith(it) }
        val pdfFile = mime == "application/pdf" || lowerName.endsWith(".pdf")
        return when {
            imageFile -> encodeImage(context, uri)
            pdfFile -> encodePdf(context, uri)
            else -> throw AttachmentException(Reason.UNSUPPORTED_TYPE)
        }
    }

    /** Decode data URI gambar menjadi Bitmap (panggil dari background thread). */
    fun decodeImage(dataUri: String): Bitmap? {
        return try {
            val base64 = dataUri.substringAfter("base64,", "")
            if (base64.isBlank()) return null
            val bytes = Base64.decode(base64, Base64.DEFAULT)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        } catch (e: Exception) {
            null
        }
    }

    /** Isi PDF dari data URI; null bila data tidak valid. */
    fun decodePdf(dataUri: String): ByteArray? {
        return try {
            val base64 = dataUri.substringAfter("base64,", "")
            if (base64.isBlank()) return null
            Base64.decode(base64, Base64.DEFAULT)
        } catch (e: Exception) {
            null
        }
    }

    // ===================== Internal =====================

    private fun encodeImage(context: Context, uri: Uri): String {
        // Gambar tidak dibatasi ukuran file: hasilnya selalu dikompres ulang
        // sehingga aman disimpan sebagai Base64.
        val bytes = readBytes(context, uri, Long.MAX_VALUE)
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val longest = maxOf(bounds.outWidth, bounds.outHeight).coerceAtLeast(1)
        // Turunkan resolusi saat decode agar tidak kehabisan memori.
        var sample = 1
        while (longest / (sample * 2) >= MAX_IMAGE_SIDE) sample *= 2
        val decoded = BitmapFactory.decodeByteArray(
            bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample }
        ) ?: throw AttachmentException(Reason.READ_FAILED)
        val width = decoded.width.coerceAtLeast(1)
        val height = decoded.height.coerceAtLeast(1)
        val scale = MAX_IMAGE_SIDE.toFloat() / maxOf(width, height).toFloat()
        val scaled = if (scale < 1f) {
            Bitmap.createScaledBitmap(
                decoded,
                (width * scale).toInt().coerceAtLeast(1),
                (height * scale).toInt().coerceAtLeast(1),
                true
            )
        } else {
            decoded
        }
        val out = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, IMAGE_QUALITY, out)
        if (scaled !== decoded) scaled.recycle()
        decoded.recycle()
        return IMAGE_PREFIX + Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
    }

    private fun encodePdf(context: Context, uri: Uri): String {
        val bytes = readBytes(context, uri, MAX_PDF_BYTES.toLong())
        return PDF_PREFIX + Base64.encodeToString(bytes, Base64.NO_WRAP)
    }

    /** Baca isi file dengan batas ukuran; melempar [Reason.TOO_LARGE] bila lewat. */
    private fun readBytes(context: Context, uri: Uri, maxBytes: Long): ByteArray {
        try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                val out = ByteArrayOutputStream()
                val buffer = ByteArray(8 * 1024)
                var total = 0L
                while (true) {
                    val read = input.read(buffer)
                    if (read <= 0) break
                    total += read
                    if (total > maxBytes) throw AttachmentException(Reason.TOO_LARGE)
                    out.write(buffer, 0, read)
                }
                if (out.size() == 0) throw AttachmentException(Reason.READ_FAILED)
                return out.toByteArray()
            } ?: throw AttachmentException(Reason.READ_FAILED)
        } catch (e: AttachmentException) {
            throw e
        } catch (e: Exception) {
            throw AttachmentException(Reason.READ_FAILED, e)
        }
    }
}
