package com.example.sixtern

import com.example.sixtern.ui.profile.StudentProfileEditViewModel
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Aturan CV wajib pada form Edit Profil mahasiswa (11 Des 2026): CV baru yang
 * dipilih selalu menang, CV lama dipertahankan bila tidak memilih file baru,
 * dan hasil kosong berarti profil tidak boleh disimpan
 * (lihat `StudentProfileEditViewModel.save`).
 */
class StudentProfileCvTest {

    @Test
    fun noSelectedAndNoSaved_meansCvMissing() {
        // Tidak ada file baru dan tidak ada CV tersimpan -> simpan ditolak.
        assertEquals("", StudentProfileEditViewModel.resolveCvUrl(null, null))
        assertEquals("", StudentProfileEditViewModel.resolveCvUrl("", "   "))
    }

    @Test
    fun savedCv_isKept() {
        assertEquals(
            "content://cv-lama",
            StudentProfileEditViewModel.resolveCvUrl(null, "content://cv-lama")
        )
    }

    @Test
    fun newlyPickedCv_wins() {
        assertEquals(
            "content://cv-baru",
            StudentProfileEditViewModel.resolveCvUrl("content://cv-baru", "content://cv-lama")
        )
    }

    @Test
    fun blankSelection_fallsBackToSavedCv() {
        assertEquals(
            "content://cv-lama",
            StudentProfileEditViewModel.resolveCvUrl("   ", "content://cv-lama")
        )
    }

    @Test
    fun spacingIsTrimmed() {
        assertEquals(
            "content://cv-baru",
            StudentProfileEditViewModel.resolveCvUrl("  content://cv-baru  ", "")
        )
    }
}
