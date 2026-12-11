package com.example.sixtern.util

import android.content.Context
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.example.sixtern.R

/**
 * Aturan warna badge/chip status agar teks selalu terbaca:
 * - latar TERANG (pending: biru muda `chip_pending_bg`, badge navy muda) -> teks navy
 * - latar GELAP (diterima hijau, ditolak merah, navy) -> teks putih
 *
 * Sebelumnya beberapa badge memakai teks putih di atas latar biru muda sehingga
 * angka/label pada badge notifikasi nyaris tidak terlihat.
 */
object StatusBadge {

    /** Resource warna teks yang kontras untuk latar badge [backgroundRes]. */
    fun textColorRes(backgroundRes: Int): Int = when (backgroundRes) {
        R.color.chip_pending_bg, R.color.login_badge_bg -> R.color.chip_pending_text
        else -> android.R.color.white
    }

    /** Terapkan latar + warna teks badge (TextView) yang saling kontras. */
    fun apply(context: Context, view: TextView, backgroundRes: Int) {
        val drawable = (view.background?.mutate()
            ?: ContextCompat.getDrawable(context, R.drawable.bg_chip_status)?.mutate())
            ?.apply { setTint(ContextCompat.getColor(context, backgroundRes)) }
        view.background = drawable
        view.setTextColor(ContextCompat.getColor(context, textColorRes(backgroundRes)))
    }
}
