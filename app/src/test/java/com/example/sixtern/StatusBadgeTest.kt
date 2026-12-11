package com.example.sixtern

import com.example.sixtern.util.StatusBadge
import androidx.core.content.ContextCompat
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Aturan kontras badge status (11 Des 2026): latar terang memakai teks navy,
 * latar gelap memakai teks putih. Sebelumnya badge "Menunggu" (biru muda)
 * memakai teks putih sehingga nyaris tidak terbaca.
 */
class StatusBadgeTest {

    @Test
    fun lightPendingBackground_usesNavyText() {
        assertEquals(
            R.color.chip_pending_text,
            StatusBadge.textColorRes(R.color.chip_pending_bg)
        )
        assertEquals(
            R.color.chip_pending_text,
            StatusBadge.textColorRes(R.color.login_badge_bg)
        )
    }

    @Test
    fun darkBackgrounds_useWhiteText() {
        val white = android.R.color.white
        assertEquals(white, StatusBadge.textColorRes(R.color.chip_accepted_bg))
        assertEquals(white, StatusBadge.textColorRes(R.color.chip_rejected_bg))
        assertEquals(white, StatusBadge.textColorRes(R.color.sixtern_navy))
    }
}
