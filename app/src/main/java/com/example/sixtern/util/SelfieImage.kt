package com.example.sixtern.util

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.util.Base64
import android.util.LruCache
import androidx.exifinterface.media.ExifInterface
import java.io.ByteArrayOutputStream
import java.io.File

/**
 * Utilitas selfie absensi.
 *
 * Project ini tidak memakai Firebase Storage (butuh paket Blaze), jadi foto
 * selfie disimpan sebagai Base64 kecil langsung di field `attendance.photoUrl`
 * berformat `data:image/jpeg;base64,…` (sisi terpanjang maks 480px, kualitas
 * JPEG 60). Hasilnya sekitar 30 sampai 60 KB per foto sehingga satu dokumen
 * absensi tetap jauh di bawah batas 1 MB Firestore.
 */
object SelfieImage {

    /** Sisi terpanjang foto selfie yang disimpan (piksel). */
    const val MAX_SIDE = 480

    /** Kualitas kompresi JPEG saat menyimpan selfie. */
    const val QUALITY = 60

    private const val PREFIX = "data:image/jpeg;base64,"

    /** Cache thumbnail agar daftar rekap absensi tidak decode Base64 berulang. */
    private val cache by lazy {
        val maxKb = (Runtime.getRuntime().maxMemory() / 1024 / 8).toInt()
        object : LruCache<String, Bitmap>(maxKb) {
            override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount / 1024
        }
    }

    /**
     * Bitmap hasil kamera -> data URI Base64 siap disimpan ke `attendance.photoUrl`.
     * Bitmap masukan TIDAK di-recycle sehingga masih bisa dipakai untuk preview.
     */
    fun encode(bitmap: Bitmap, maxSide: Int = MAX_SIDE, quality: Int = QUALITY): String {
        val w = bitmap.width.coerceAtLeast(1)
        val h = bitmap.height.coerceAtLeast(1)
        val scale = maxSide.toFloat() / maxOf(w, h).toFloat()
        val scaled = if (scale < 1f) {
            Bitmap.createScaledBitmap(
                bitmap,
                (w * scale).toInt().coerceAtLeast(1),
                (h * scale).toInt().coerceAtLeast(1),
                true
            )
        } else {
            bitmap
        }
        val out = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, quality, out)
        if (scaled !== bitmap) scaled.recycle()
        return PREFIX + Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
    }

    /**
     * Baca foto hasil kamera (bisa puluhan megapiksel + putaran EXIF) menjadi
     * Bitmap kecil siap tampil/simpan. Null bila file kosong atau rusak.
     */
    fun readPhoto(file: File, maxSide: Int = MAX_SIDE): Bitmap? = try {
        if (!file.exists() || file.length() == 0L) {
            null
        } else {
            // Tahap 1: baca dimensi saja (murah) untuk menentukan inSampleSize.
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            val longest = maxOf(bounds.outWidth, bounds.outHeight)
            var sample = 1
            while (longest > 0 && longest / (sample * 2) >= maxSide) sample *= 2
            // Tahap 2: decode dengan sample agar memori kecil.
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            val decoded = BitmapFactory.decodeFile(file.absolutePath, opts) ?: return null
            scaleToSide(rotateByExif(file, decoded), maxSide)
        }
    } catch (e: Exception) {
        null
    } catch (e: OutOfMemoryError) {
        null
    }

    /** data URI -> Bitmap ukuran penuh (dipakai dialog perbesar selfie). */
    fun decode(dataUri: String?): Bitmap? {
        val base64 = dataUri?.substringAfter("base64,", "")?.takeIf { it.isNotBlank() }
            ?: return null
        return try {
            val bytes = Base64.decode(base64, Base64.DEFAULT)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        } catch (e: Exception) {
            null
        } catch (e: OutOfMemoryError) {
            null
        }
    }

    /**
     * data URI -> Bitmap kecil untuk thumbnail daftar (di-cache per ukuran).
     * `reqSizePx` = perkiraan ukuran tampil dalam piksel (dp x density).
     */
    fun decodeThumb(dataUri: String, reqSizePx: Int): Bitmap? {
        if (dataUri.isBlank()) return null
        val key = "${dataUri.hashCode()}:$reqSizePx"
        cache.get(key)?.let { return it }
        val base64 = dataUri.substringAfter("base64,", "")
        if (base64.isBlank()) return null
        return try {
            val bytes = Base64.decode(base64, Base64.DEFAULT)
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            val longest = maxOf(bounds.outWidth, bounds.outHeight)
            var sample = 1
            while (longest > 0 && longest / (sample * 2) >= reqSizePx) sample *= 2
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)?.also {
                cache.put(key, it)
            }
        } catch (e: Exception) {
            null
        } catch (e: OutOfMemoryError) {
            null
        }
    }

    /** True bila field foto berisi selfie Base64 (bukan string kosong / URL lama). */
    fun hasSelfie(dataUri: String?): Boolean =
        dataUri != null && dataUri.startsWith("data:image", ignoreCase = true)

    /** Perkecil bitmap bila sisi terpanjang masih melebihi `maxSide`. */
    private fun scaleToSide(src: Bitmap, maxSide: Int): Bitmap {
        val longest = maxOf(src.width, src.height)
        if (longest <= maxSide || longest <= 0) return src
        val scale = maxSide.toFloat() / longest.toFloat()
        val scaled = Bitmap.createScaledBitmap(
            src,
            (src.width * scale).toInt().coerceAtLeast(1),
            (src.height * scale).toInt().coerceAtLeast(1),
            true
        )
        if (scaled !== src) src.recycle()
        return scaled
    }

    /** Putar/flip bitmap sesuai tag orientasi EXIF dari kamera. */
    private fun rotateByExif(file: File, src: Bitmap): Bitmap {
        val orientation = try {
            ExifInterface(file.absolutePath).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            )
        } catch (e: Exception) {
            ExifInterface.ORIENTATION_NORMAL
        }
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            else -> return src
        }
        return try {
            Bitmap.createBitmap(src, 0, 0, src.width, src.height, matrix, true)
        } catch (e: Exception) {
            src
        }
    }
}
