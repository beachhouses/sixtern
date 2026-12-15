package com.example.sixtern

import com.example.sixtern.data.model.Company
import com.example.sixtern.data.model.SixternUser
import com.example.sixtern.data.model.studentVerifications
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Baris tab Mahasiswa pada layar Verifikasi prodi menampilkan tempat magang
 * hanya untuk mahasiswa yang sudah memilikinya (`users.companyId`).
 */
class StudentVerificationRowsTest {

    private fun student(uid: String, companyId: String? = null) = SixternUser(
        uid = uid,
        role = SixternUser.ROLE_MAHASISWA,
        name = "Mahasiswa $uid",
        companyId = companyId
    )

    @Test
    fun studentWithCompany_showsCompanyName() {
        val rows = listOf(student("u1", "c1")).studentVerifications(
            listOf(Company(id = "c1", name = "PT Contoh Digital"))
        )
        assertEquals(1, rows.size)
        assertEquals("PT Contoh Digital", rows[0].companyName)
    }

    @Test
    fun studentWithoutCompany_hasEmptyCompanyName() {
        val rows = listOf(student("u1")).studentVerifications(
            listOf(Company(id = "c1", name = "PT Contoh Digital"))
        )
        assertTrue(rows[0].companyName.isEmpty())
    }

    @Test
    fun blankCompanyId_isTreatedAsNoCompany() {
        val rows = listOf(student("u1", "   ")).studentVerifications(
            listOf(Company(id = "c1", name = "PT Contoh Digital"))
        )
        assertTrue(rows[0].companyName.isEmpty())
    }

    @Test
    fun unknownCompanyId_hidesCompanyName() {
        // companyId lama yang perusahaannya sudah tidak ada tidak menampilkan teks.
        val rows = listOf(student("u1", "hilang")).studentVerifications(emptyList())
        assertTrue(rows[0].companyName.isEmpty())
    }

    @Test
    fun everyStudent_keepsItsOwnCompanyByCompanyId() {
        val rows = listOf(
            student("u1", "c1"),
            student("u2", "c2"),
            student("u3")
        ).studentVerifications(
            listOf(
                Company(id = "c1", name = "PT Satu"),
                Company(id = "c2", name = "PT Dua")
            )
        )
        assertEquals(listOf("PT Satu", "PT Dua", ""), rows.map { it.companyName })
        assertEquals(listOf("u1", "u2", "u3"), rows.map { it.user.uid })
    }
}
