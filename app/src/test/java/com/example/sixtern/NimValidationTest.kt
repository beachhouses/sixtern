package com.example.sixtern

import com.example.sixtern.data.model.SixternUser
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Aturan NIM pada form registrasi mahasiswa: tepat 9 digit angka
 * (input dibatasi `maxLength=9` + `digits=0123456789`, validasi di AuthViewModel).
 */
class NimValidationTest {

    @Test
    fun nineDigits_isValid() {
        assertTrue(SixternUser.isValidNim("123456789"))
    }

    @Test
    fun trimmedNineDigits_isValid() {
        assertTrue(SixternUser.isValidNim("  123456789  "))
    }

    @Test
    fun eightDigits_isInvalid() {
        assertFalse(SixternUser.isValidNim("12345678"))
    }

    @Test
    fun tenDigits_isInvalid() {
        assertFalse(SixternUser.isValidNim("1234567890"))
    }

    @Test
    fun lettersOrSymbols_areInvalid() {
        assertFalse(SixternUser.isValidNim("12345678a"))
        assertFalse(SixternUser.isValidNim("1234-6789"))
    }

    @Test
    fun blankOrNull_isInvalid() {
        assertFalse(SixternUser.isValidNim(""))
        assertFalse(SixternUser.isValidNim("   "))
        assertFalse(SixternUser.isValidNim(null))
    }
}
