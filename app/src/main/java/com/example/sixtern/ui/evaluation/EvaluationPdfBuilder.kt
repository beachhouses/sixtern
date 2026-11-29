package com.example.sixtern.ui.evaluation

import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import com.example.sixtern.data.model.Evaluation
import com.example.sixtern.data.model.gradeOf
import com.example.sixtern.data.model.predicateOf
import com.example.sixtern.data.model.prodiApprovedScore
import com.example.sixtern.data.model.systemAttendanceScore
import com.example.sixtern.data.model.weightedTotal
import com.example.sixtern.ui.evaluation.EvaluationViewModel.AttendanceDigest
import java.util.Locale

/**
 * Data siap cetak untuk transkrip PDF penilaian magang.
 * Dipisah dari ViewModel agar mudah di-unit-test tanpa context Android.
 */
data class TranscriptData(
    val studentName: String = "",
    val nim: String = "",
    val major: String = "",
    val university: String = "",
    val companyName: String = "",
    val periodText: String = "",
    val evaluation: Evaluation = Evaluation(),
    val digest: AttendanceDigest = AttendanceDigest(),
    /** Nama mentor pembimbing lapangan (kolom tanda tangan kiri). */
    val mentorName: String = "",
    /** Nama pejabat prodi (kolom kanan); kosong = diisi manual. */
    val prodiSignerName: String = "",
    /** Nama prodi untuk jabatan kanan, mis. "Prodi TI USU". */
    val prodiName: String = "",
    /** Kota + tanggal pengesahan, mis. "Medan, 30 Nov 2026". */
    val signerCityDate: String = ""
)

/**
 * Builder PDF "Transkrip Hasil Penilaian Magang" (A4, 1-2 halaman).
 * Isi: kop + identitas + ringkasan + tabel 3 komponen + rincian
 * (nilai plus, kompetensi, catatan) + tanda tangan.
 */
object EvaluationPdfBuilder {

    const val PAGE_W = 595
    const val PAGE_H = 842
    private const val MARGIN = 44f
    private const val CONTENT_W = PAGE_W - 44f * 2

    fun build(data: TranscriptData): PdfDocument {
        val document = PdfDocument()
        val lines = collectLines(data)
        var pageNo = 1
        var page = document.startPage(PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, pageNo).create())
        var y = drawHeader(page, 64f, pageNo)
        for (entry in lines) {
            val need = entry.height()
            if (y + need > PAGE_H - 56f) {
                document.finishPage(page)
                pageNo++
                page = document.startPage(PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, pageNo).create())
                y = 64f
            }
            y = entry.draw(page, MARGIN, y)
        }
        drawFooter(page)
        document.finishPage(page)
        return document
    }

    private fun drawHeader(page: PdfDocument.Page, y: Float, pageNo: Int): Float {
        val c = page.canvas
        c.drawText(
            "SIXTERN", MARGIN, y,
            Paint().apply {
                textSize = 20f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
        )
        c.drawText(
            "Transkrip Hasil Penilaian Magang", MARGIN, y + 22f,
            Paint().apply {
                textSize = 14f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
        )
        c.drawText("Halaman $pageNo", PAGE_W - MARGIN - 60f, y, Paint().apply { textSize = 11f })
        val yy = y + 40f
        c.drawLine(MARGIN, yy, PAGE_W - MARGIN, yy, Paint().apply { strokeWidth = 1.5f })
        return yy + 18f
    }

    private fun drawFooter(page: PdfDocument.Page) {
        page.canvas.drawText(
            "SixTern 2026 - Penilaian Magang, Lebih Mudah", PAGE_W / 2f, (PAGE_H - 32).toFloat(),
            Paint().apply { textSize = 10f; textAlign = Paint.Align.CENTER }
        )
    }

    // ---------- baris dokumen ----------

    private sealed class Entry {
        abstract fun height(): Float
        abstract fun draw(page: PdfDocument.Page, x: Float, y: Float): Float
    }

    private class Title(val text: String) : Entry() {
        override fun height() = 30f
        override fun draw(page: PdfDocument.Page, x: Float, y: Float): Float {
            page.canvas.drawText(
                text, x, y + 18f,
                Paint().apply {
                    textSize = 14f
                    typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                }
            )
            return y + 30f
        }
    }

    private class Row(val label: String, val value: String, val bold: Boolean = false) : Entry() {
        override fun height(): Float {
            val p = Paint().apply { textSize = 11.5f }
            return wrappedLines(value.ifBlank { "-" }, p, CONTENT_W - 160f).size * 16f + 6f
        }
        override fun draw(page: PdfDocument.Page, x: Float, y: Float): Float {
            val labelP = Paint().apply { textSize = 11.5f }
            val valueP = Paint().apply {
                textSize = 11.5f
                if (bold) typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            page.canvas.drawText(label, x, y + 14f, labelP)
            var yy = y + 14f
            for (line in wrappedLines(value.ifBlank { "-" }, valueP, CONTENT_W - 160f)) {
                page.canvas.drawText(line, x + 160f, yy, valueP)
                yy += 16f
            }
            return yy + 6f
        }
    }

    private class Bullet(val text: String) : Entry() {
        override fun height(): Float {
            val p = Paint().apply { textSize = 11.5f }
            return wrappedLines(text, p, CONTENT_W - 20f).size * 16f + 4f
        }
        override fun draw(page: PdfDocument.Page, x: Float, y: Float): Float {
            val p = Paint().apply { textSize = 11.5f }
            val lines = wrappedLines(text, p, CONTENT_W - 20f)
            var yy = y + 14f
            page.canvas.drawText("-", x, yy, p)
            for ((i, line) in lines.withIndex()) {
                page.canvas.drawText(line, x + 16f, yy, p)
                if (i < lines.size - 1) yy += 16f
            }
            return yy + 20f
        }
    }

    private class Gap(val h: Float = 10f) : Entry() {
        override fun height() = h
        override fun draw(page: PdfDocument.Page, x: Float, y: Float) = y + h
    }

    /**
     * Blok tanda tangan dua kolom sejajar: kiri perusahaan + kanan prodi.
     * Tiap kolom: role di atas, ruang tanda tangan (±4x enter), jabatan,
     * garis horizontal, lalu nama penandatangan di bawah garis (nama mentor
     * di kiri; placeholder titik-titik di kanan untuk nama kaprodi karena
     * nama pejabat belum tersimpan di database). Baris kota + tanggal
     * dicetak tepat di atas kolom kanan (rata kiri kolom, bukan rata kanan
     * halaman) agar sejajar dengan tempat tanda tangan prodi.
     */
    private class SignatureColumns(
        val cityDate: String,
        val leftRole: String,
        val leftTitle: String,
        val leftName: String,
        val rightRole: String,
        val rightTitle: String
    ) : Entry() {
        override fun height() = 20f + 14f + 4 * 16f + 14f + 8f + 20f
        override fun draw(page: PdfDocument.Page, x: Float, y: Float): Float {
            val plainP = Paint().apply { textSize = 11.5f }
            val titleP = Paint().apply {
                textSize = 11.5f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val lineP = Paint().apply { strokeWidth = 1f }
            val colW = CONTENT_W / 2f
            val lineLen = 180f
            // Kota + tanggal tepat di atas kolom kanan.
            page.canvas.drawText(cityDate, x + colW, y + 12f, plainP)
            var yy = y + 20f
            // Role sejajar kiri-kanan.
            page.canvas.drawText(leftRole, x, yy + 12f, plainP)
            page.canvas.drawText(rightRole, x + colW, yy + 12f, plainP)
            // Ruang tanda tangan ±4 baris, lalu jabatan.
            val titleY = yy + 12f + 4 * 16f
            page.canvas.drawText(leftTitle, x, titleY, titleP)
            page.canvas.drawText(rightTitle, x + colW, titleY, titleP)
            // Garis horizontal di bawah jabatan.
            val lineY = titleY + 8f
            page.canvas.drawLine(x, lineY, x + lineLen, lineY, lineP)
            page.canvas.drawLine(x + colW, lineY, x + colW + lineLen, lineY, lineP)
            // Bawah garis: nama mentor (kiri), placeholder titik-titik (kanan).
            page.canvas.drawText(leftName, x, lineY + 16f, plainP)
            page.canvas.drawText("( ........................................ )", x + colW, lineY + 16f, plainP)
            return lineY + 24f
        }
    }

    private fun wrappedLines(text: String, paint: Paint, maxW: Float): List<String> {
        if (text.isBlank()) return listOf("-")
        val words = text.split(" ")
        val out = mutableListOf<String>()
        var cur = ""
        for (w in words) {
            val cand = if (cur.isEmpty()) w else "$cur $w"
            if (paint.measureText(cand) <= maxW || cur.isEmpty()) {
                cur = cand
            } else {
                out.add(cur)
                cur = w
            }
        }
        if (cur.isNotEmpty()) out.add(cur)
        return out
    }

    // ---------- susunan isi ----------

    private fun collectLines(data: TranscriptData): List<Entry> {
        val out = mutableListOf<Entry>()
        val e = data.evaluation
        val attendanceScore = systemAttendanceScore(
            data.digest.validPercent, data.digest.logbookDays, data.digest.totalDays
        )
        val total = if (e.totalScore > 0) e.totalScore
        else weightedTotal(e.mentorScore, prodiApprovedScore(e), attendanceScore)

        out += Title("Identitas Peserta")
        out += Row("Nama", data.studentName)
        out += Row("NIM", data.nim)
        out += Row("Program Studi", (data.major + " - " + data.university).trim(' ', '-'))
        out += Row("Perusahaan", data.companyName)
        out += Row("Periode Magang", data.periodText)
        out += Row(
            "Status Validasi",
            if (e.status == Evaluation.STATUS_FINALIZED) "Resmi Tervalidasi"
            else "Menunggu Validasi Prodi"
        )
        out += Gap()

        out += Title("Ringkasan Penilaian")
        out += Row("Rata-Rata Akhir", fmt(total) + " / 100", bold = true)
        out += Row("Grade", gradeOf(total))
        out += Row("Predikat", predicateOf(total))
        out += Row(
            "Kelayakan 20 SKS",
            if (total >= 80.0) "Terpenuhi (" + total.toInt() + "%)"
            else "Belum terpenuhi (" + total.toInt() + "%)"
        )
        out += Gap()

        out += Title("Rincian Komponen (50 - 30 - 20)")
        out += Row(
            "1. Pembimbing Lapangan (50%)",
            fmt(e.mentorScore) + " - Grade " + gradeOf(e.mentorScore), bold = true
        )
        for (p in e.plusPoints.filter { it.isNotBlank() }) out += Bullet("Nilai plus: $p")
        if (e.mentorNotes.isNotBlank()) out += Bullet("Catatan mentor: " + e.mentorNotes)
        out += Row(
            "2. Penilaian Prodi (30%)",
            fmt(prodiApprovedScore(e)) + statusSuffix(e), bold = true
        )
        if (e.prodiNotes.isNotBlank()) out += Bullet("Catatan prodi: " + e.prodiNotes)
        out += Row(
            "3. Presensi dan Logbook (20%)",
            fmt(attendanceScore) + " - Grade " + gradeOf(attendanceScore), bold = true
        )
        out += Bullet("Absen masuk valid (dalam radius): " + data.digest.validPercent + "% tepat")
        out += Bullet("Logbook harian: " + data.digest.logbookDays + " dari " + data.digest.totalDays + " hari")
        out += Gap()

        if (e.competencyScores.isNotEmpty()) {
            out += Title("Capaian Kompetensi (versi mentor)")
            e.competencyScores.entries.sortedBy { it.key }.forEach { (name, pct) ->
                out += Row(name, fmt(pct) + "%")
            }
            out += Gap()
        }

        out += Title("Pengesahan")
        out += Row("Divalidasi prodi pada", stamp())
        out += Gap(4f)
        // Dua kolom sejajar: kiri = perusahaan, kanan = prodi.
        // Format tiap kolom: role, 4x enter (ruang tanda tangan),
        // jabatan, garis horizontal, nama di bawah garis (kiri = nama
        // mentor, kanan = placeholder karena nama kaprodi belum tersimpan).
        // Kota + tanggal dicetak tepat di atas kolom kanan agar sejajar
        // dengan tempat tanda tangan prodi.
        out += SignatureColumns(
            cityDate = data.signerCityDate.ifBlank { stamp() },
            leftRole = data.companyName.ifBlank { "Perusahaan" },
            leftTitle = "Pembimbing Lapangan",
            leftName = data.mentorName,
            rightRole = data.prodiName.ifBlank { "Prodi TI USU" },
            rightTitle = "Kaprodi " + data.prodiName
                .removePrefix("Prodi ").removePrefix("prodi ").ifBlank { "TI USU" }
        )
        return out
    }

    private fun statusSuffix(e: Evaluation): String = when (e.status) {
        Evaluation.STATUS_FINALIZED -> " (disetujui prodi)"
        Evaluation.STATUS_SUBMITTED -> " (menunggu persetujuan prodi)"
        else -> " (belum diajukan mentor)"
    }

    private fun fmt(score: Double): String =
        String.format(Locale.US, if ((score * 10) % 1 == 0.0) "%.1f" else "%.2f", score)

    private fun stamp(): String = java.text.SimpleDateFormat(
        "dd MMM yyyy, HH:mm", java.util.Locale("id")
    ).format(java.util.Date())
}
