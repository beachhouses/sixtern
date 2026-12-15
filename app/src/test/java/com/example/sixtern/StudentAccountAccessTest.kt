package com.example.sixtern

import com.example.sixtern.data.model.SixternUser
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Aturan 15 Des 2026: mahasiswa yang DITOLAK prodi tetap bisa login dalam
 * mode terbatas (hanya Beranda + Profil/edit profil) agar profilnya masih
 * bisa diperbarui. Akses fitur penuh tetap menunggu persetujuan prodi.
 */
class StudentAccountAccessTest {

    @Test
    fun rejectedStudent_canStillSignIn() {
        assertTrue(
            SixternUser.allowsSignIn(
                SixternUser.ROLE_MAHASISWA,
                SixternUser.ACCOUNT_REJECTED
            )
        )
    }

    @Test
    fun rejectedStudent_hasLimitedAccess() {
        val user = SixternUser(
            role = SixternUser.ROLE_MAHASISWA,
            accountStatus = SixternUser.ACCOUNT_REJECTED
        )
        assertTrue(user.hasLimitedAccess)
    }

    @Test
    fun rejectedMentor_stillBlockedFromSignIn() {
        assertFalse(
            SixternUser.allowsSignIn(
                SixternUser.ROLE_MENTOR,
                SixternUser.ACCOUNT_REJECTED
            )
        )
    }

    @Test
    fun pendingStudentsAndMentors_canSignInWithLimitedAccess() {
        listOf(SixternUser.ROLE_MAHASISWA, SixternUser.ROLE_MENTOR).forEach { role ->
            assertTrue(SixternUser.allowsSignIn(role, SixternUser.ACCOUNT_PENDING))
            assertTrue(
                SixternUser(role = role, accountStatus = SixternUser.ACCOUNT_PENDING)
                    .hasLimitedAccess
            )
        }
        // Akun prodi tidak pernah berstatus pending: tetap ditolak.
        assertFalse(SixternUser.allowsSignIn(SixternUser.ROLE_PRODI, SixternUser.ACCOUNT_PENDING))
    }

    @Test
    fun verifiedAccounts_haveFullAccess() {
        listOf(
            SixternUser.ROLE_MAHASISWA,
            SixternUser.ROLE_MENTOR,
            SixternUser.ROLE_PRODI
        ).forEach { role ->
            assertTrue(SixternUser.allowsSignIn(role, SixternUser.ACCOUNT_VERIFIED))
            assertFalse(
                SixternUser(role = role, accountStatus = SixternUser.ACCOUNT_VERIFIED)
                    .hasLimitedAccess
            )
        }
    }

    @Test
    fun legacyAccountWithoutStatus_isTreatedAsVerified() {
        // Akun lama tanpa field accountStatus memakai default "verified".
        val user = SixternUser()
        assertTrue(SixternUser.allowsSignIn(user.role, user.accountStatus))
        assertFalse(user.hasLimitedAccess)
    }
}
