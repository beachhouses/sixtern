package com.example.sixtern.util

import android.content.Context
import android.util.AttributeSet
import android.view.View
import androidx.recyclerview.widget.RecyclerView

/**
 * RecyclerView untuk dipakai DI DALAM ScrollView / NestedScrollView.
 *
 * **Mengapa perlu (bug 13 Des 2026):** RecyclerView dengan
 * `layout_height="wrap_content"` di dalam ScrollView diukur dengan batas
 * tinggi = sisa tinggi viewport. Akibatnya LinearLayoutManager hanya menata
 * item yang muat satu viewport, sehingga daftar terpotong. Di beranda
 * mahasiswa hanya 3 dari 8 perusahaan yang tampil, padahal data Firestore
 * sudah lengkap (terbaca 8 dari 8).
 *
 * Solusi: saat diukur, tinggi diberi batas AT_MOST yang sangat besar,
 * sehingga semua item ditata dan tinggi RecyclerView mengikuti total isi
 * daftar. Gulir tetap ditangani ScrollView induknya.
 */
class ExpandableRecyclerView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : RecyclerView(context, attrs, defStyleAttr) {

    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        // Batas tinggi tak terbatas -> semua item ditata.
        val expandedHeight = View.MeasureSpec.makeMeasureSpec(
            Int.MAX_VALUE shr 2,
            View.MeasureSpec.AT_MOST
        )
        super.onMeasure(widthSpec, expandedHeight)
    }
}