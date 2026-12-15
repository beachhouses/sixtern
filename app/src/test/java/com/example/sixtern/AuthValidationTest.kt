package com.example.sixtern

import com.example.sixtern.data.model.SixternUser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Aturan validasi form login & registrasi (15 Des 2026):
 * - email wajib berformat `nama@domain.tld` (login, daftar mahasiswa,
 *   daftar mentor, lupa kata sandi);
 * - nama lengkap minimal 5 karakter (daftar mahasiswa & mentor);
 * - NIM tepat 9 digit angka (daftar mahasiswa);
 * - kata sandi minimal 6 karakter.
 */
class AuthValidationTest {

    @Test
    fun validEmail_isAccepted() {
        assertTrue(SixternUser.isValidEmail("alya@example.com"))
        assertTrue(SixternUser.isValidEmail("alya.mufthia+magang@usu.ac.id"))
        assertTrue(SixternUser.isValidEmail("  alya@example.com  "))
        assertNull(SixternUser.emailError("alya@example.com"))
    }

    @Test
    fun invalidEmail_isRejected() {
        listOf(
            "",
            "   ",
            "alya",
            "alya@",
            "alya@example",
            "@example.com",
            "alya example@mail.com",
            "alya@@example.com"
        ).forEach { email ->
            assertFalse("Email '$email' seharusnya ditolak", SixternUser.isValidEmail(email))
        }
        assertEquals(
            "Email wajib diisi",
            SixternUser.emailError("   ")
        )
        assertEquals(
            "Format email tidak valid (contoh: nama@email.com)",
            SixternUser.emailError("alya@example")
        )
    }

    @Test
    fun name_shorterThanFiveCharacters_isRejected() {
        assertEquals("Nama lengkap wajib diisi", SixternUser.nameError(""))
        assertEquals("Nama lengkap wajib diisi", SixternUser.nameError("   "))
        assertEquals(
            "Nama lengkap minimal 5 karakter",
            SixternUser.nameError("Alya")
        )
        // Spasi di tepi dibuang: "  Budi  " tetap 4 karakter.
        assertEquals(
            "Nama lengkap minimal 5 karakter",
            SixternUser.nameError("  Budi  ")
        )
    }

    @Test
    fun name_fiveCharactersOrMore_isAccepted() {
        assertNull(SixternUser.nameError("Alyaa"))
        assertNull(SixternUser.nameError("Alya Mufthia"))
        assertNull(SixternUser.nameError("  Budiman  "))
    }

    @Test
    fun password_shorterThanSixCharacters_isRejected() {
        assertEquals("Kata sandi wajib diisi", SixternUser.passwordError(""))
        assertEquals(
            "Kata sandi minimal 6 karakter",
            SixternUser.passwordError("12345")
        )
        assertNull(SixternUser.passwordError("123456"))
    }
}
