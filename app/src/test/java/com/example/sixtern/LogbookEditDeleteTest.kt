package com.example.sixtern

import com.example.sixtern.data.model.Logbook
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Aturan aksi mahasiswa pada kartu logbook: hanya logbook yang BELUM direview
 * mentor (status pending) yang boleh diubah dan dihapus.
 */
class LogbookEditDeleteTest {

    @Test
    fun pendingLogbook_canBeModified() {
        val logbook = Logbook(id = "log-1", title = "Kegiatan", status = Logbook.STATUS_PENDING)
        assertTrue(logbook.canStudentModify)
    }

    @Test
    fun approvedLogbook_cannotBeModified() {
        val logbook = Logbook(id = "log-2", title = "Kegiatan", status = Logbook.STATUS_APPROVED)
        assertFalse(logbook.canStudentModify)
    }

    @Test
    fun revisionLogbook_cannotBeModified() {
        // Revisi memakai jalur "Perbaiki Revisi", bukan edit/hapus bebas.
        val logbook = Logbook(id = "log-3", title = "Kegiatan", status = Logbook.STATUS_REVISION)
        assertFalse(logbook.canStudentModify)
    }

    @Test
    fun newLogbook_defaultsToPending() {
        // Logbook baru dari repository selalu mulai dari status pending.
        assertTrue(Logbook().canStudentModify)
    }
}
