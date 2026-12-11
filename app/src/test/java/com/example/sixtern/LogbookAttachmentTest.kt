package com.example.sixtern

import com.example.sixtern.util.LogbookAttachment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Lampiran logbook: format baru berupa data URI Base64 agar mentor di perangkat
 * lain bisa membuka lampiran (project tanpa Firebase Storage). Logbook lama
 * masih bisa berisi URI `content://` perangkat mahasiswa.
 */
class LogbookAttachmentTest {

    @Test
    fun imageDataUri_detectedAsImage() {
        val value = "data:image/jpeg;base64,AAAA"
        assertTrue(LogbookAttachment.isDataUri(value))
        assertTrue(LogbookAttachment.isImage(value))
        assertFalse(LogbookAttachment.isPdf(value))
    }

    @Test
    fun pdfDataUri_detectedAsPdf() {
        val value = "data:application/pdf;base64,AAAA"
        assertTrue(LogbookAttachment.isPdf(value))
        assertFalse(LogbookAttachment.isImage(value))
    }

    @Test
    fun legacyContentUri_isNotDataUri() {
        val value = "content://com.android.providers.media/documents/1"
        assertFalse(LogbookAttachment.isDataUri(value))
        assertFalse(LogbookAttachment.isImage(value))
        assertFalse(LogbookAttachment.isPdf(value))
    }

    @Test
    fun extensionFallback_detectsFileType() {
        assertTrue(LogbookAttachment.isImage("content://media/external/images/1.JPG"))
        assertTrue(LogbookAttachment.isPdf("file:///storage/surat-lampiran.PDF"))
    }

    @Test
    fun displayName_prefersSavedFileName() {
        assertEquals(
            "foto-kegiatan.jpg",
            LogbookAttachment.displayName(
                "data:image/jpeg;base64,AAAA", "foto-kegiatan.jpg",
                "Lampiran gambar", "Lampiran PDF"
            )
        )
    }

    @Test
    fun displayName_fallsBackToTypeLabel() {
        assertEquals(
            "Lampiran PDF",
            LogbookAttachment.displayName(
                "data:application/pdf;base64,AAAA", null,
                "Lampiran gambar", "Lampiran PDF"
            )
        )
        assertEquals(
            "Lampiran gambar",
            LogbookAttachment.displayName(
                "data:image/png;base64,AAAA", "  ",
                "Lampiran gambar", "Lampiran PDF"
            )
        )
    }
}
