package com.example.sixtern

import com.example.sixtern.data.model.Company
import com.example.sixtern.data.model.SixternUser
import com.example.sixtern.data.model.studentVisibleCompanies
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Aturan 13 Des 2026:
 * 1. Kerja sama perusahaan (`Company.partnershipActive`) default aktif agar
 *    dokumen lama tetap tampil; prodi bisa menghentikannya.
 * 2. Pengajuan yang sudah DITOLAK mentor tidak boleh menghalangi mahasiswa
 *    mengajukan ke perusahaan lain (`SixternUser.blocksOtherApplication`).
 */
class CompanyPartnershipTest {

    @Test
    fun newCompany_hasActivePartnershipByDefault() {
        assertTrue(Company().partnershipActive)
    }

    @Test
    fun partnershipFlag_survivesCopy() {
        val company = Company(id = "c1", partnershipActive = false)
        assertFalse(company.copy(name = "PT Contoh").partnershipActive)
    }

    @Test
    fun partnershipControl_onlyForVerifiedCompanies() {
        // Perusahaan yang sudah diverifikasi prodi boleh dihentikan kerja samanya.
        assertTrue(Company(verified = true).canManagePartnership)
        // Perusahaan yang belum diverifikasi tidak punya fitur hentikan kerja sama.
        assertFalse(Company(verified = false).canManagePartnership)
    }

    @Test
    fun studentList_showsOnlyVerifiedAndActivePartnership() {
        val companies = listOf(
            Company(id = "a", name = "Beta", verified = true, partnershipActive = true),
            Company(id = "b", name = "Alpha", verified = true, partnershipActive = true),
            Company(id = "c", name = "Pending", verified = false, partnershipActive = true),
            Company(id = "d", name = "Dihentikan", verified = true, partnershipActive = false)
        )
        val visible = companies.studentVisibleCompanies()
        // Hanya perusahaan terverifikasi + kerja sama aktif, urut nama.
        assertEquals(listOf("b", "a"), visible.map { it.id })
    }

    @Test
    fun pendingApplicationAtOtherCompany_blocksNewApplication() {
        assertTrue(
            SixternUser.blocksOtherApplication(
                appliedCompanyId = "A",
                appliedStatus = SixternUser.STATUS_PENDING,
                targetCompanyId = "B"
            )
        )
    }

    @Test
    fun acceptedApplicationAtOtherCompany_blocksNewApplication() {
        assertTrue(
            SixternUser.blocksOtherApplication(
                appliedCompanyId = "A",
                appliedStatus = SixternUser.STATUS_ACCEPTED,
                targetCompanyId = "B"
            )
        )
    }

    @Test
    fun rejectedApplicationAtOtherCompany_doesNotBlock() {
        // Perbaikan bug: setelah ditolak mentor, mahasiswa bebas mengajukan
        // ke perusahaan mana pun (dulu tombol ajukan terkunci di semua
        // perusahaan lain karena companyId lama masih tersimpan).
        assertFalse(
            SixternUser.blocksOtherApplication(
                appliedCompanyId = "A",
                appliedStatus = SixternUser.STATUS_REJECTED,
                targetCompanyId = "B"
            )
        )
    }

    @Test
    fun sameCompany_neverBlocks() {
        listOf(
            SixternUser.STATUS_PENDING,
            SixternUser.STATUS_ACCEPTED,
            SixternUser.STATUS_REJECTED
        ).forEach { status ->
            assertFalse(
                SixternUser.blocksOtherApplication(
                    appliedCompanyId = "A",
                    appliedStatus = status,
                    targetCompanyId = "A"
                )
            )
        }
    }

    @Test
    fun blankAppliedCompany_neverBlocks() {
        assertFalse(
            SixternUser.blocksOtherApplication(null, SixternUser.STATUS_PENDING, "B")
        )
        assertFalse(
            SixternUser.blocksOtherApplication("   ", SixternUser.STATUS_ACCEPTED, "B")
        )
    }
}
