package com.example.sixtern.ui.evaluation

import android.content.ContentValues
import android.content.Context
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.sixtern.data.model.Evaluation
import com.example.sixtern.data.model.activeDays
import com.example.sixtern.data.model.countWorkdays
import com.example.sixtern.data.model.prodiApprovedScore
import com.example.sixtern.data.model.systemAttendanceScore
import com.example.sixtern.data.model.weightedTotal
import com.example.sixtern.data.repository.AuthRepository
import com.example.sixtern.data.repository.InternshipRepository
import kotlinx.coroutines.launch
import java.io.OutputStream

class EvaluationViewModel(
    private val authRepository: AuthRepository = AuthRepository(),
    private val internshipRepository: InternshipRepository = InternshipRepository()
) : ViewModel() {

    private val _evaluation = MutableLiveData<Evaluation?>()
    val evaluation: LiveData<Evaluation?> = _evaluation

    private val _userName = MutableLiveData("")
    val userName: LiveData<String> = _userName

    /** Akumulasi presensi & logbook untuk bullet kartu ketiga. */
    data class AttendanceDigest(
        val validPercent: Int = 0,
        val logbookDays: Int = 0,
        val totalDays: Int = 0
    )
    private val _digest = MutableLiveData(AttendanceDigest())
    val digest: LiveData<AttendanceDigest> = _digest

    private val _companyId = MutableLiveData("")
    val companyId: LiveData<String> = _companyId

    private val _message = MutableLiveData<String?>(null)
    val message: LiveData<String?> = _message

    fun load(uid: String) {
        viewModelScope.launch {
            try {
                val user = authRepository.getUser(uid)
                _userName.value = user?.name.orEmpty()
                _companyId.value = user?.companyId.orEmpty()
                _evaluation.value = internshipRepository.getEvaluation(uid)
                loadDigest(uid, user?.companyId)
            } catch (e: Exception) {
                _message.value = e.message ?: "Gagal memuat evaluasi"
            }
        }
    }

    /**
     * Hitung ringkasan presensi + logbook untuk bullet kartu ketiga:
     * persen absen valid (radius) dan X dari Y hari (logbook unik / hari magang).
     * Gagal sebagian -> digest default (0) agar layar tetap tampil.
     */
    private suspend fun loadDigest(uid: String, companyId: String?) {
        try {
            val records = internshipRepository.getAttendanceByStudent(uid)
            val ins = records.filter {
                it.type == com.example.sixtern.data.model.Attendance.TYPE_IN
            }
            val valid = ins.count { it.isValid }
            val validPercent = if (ins.isEmpty()) 0
                else ((valid * 100) / ins.size).coerceIn(0, 100)
            val logbooks = try {
                internshipRepository.getLogbooks(uid)
            } catch (e: Exception) { emptyList() }
            val logbookDays = logbooks.mapNotNull { it.createdAt?.toDate() }
                .map { date ->
                    val cal = java.util.Calendar.getInstance().apply { time = date }
                    cal.get(java.util.Calendar.YEAR) to
                        cal.get(java.util.Calendar.DAY_OF_YEAR)
                }.toSet().size
            // Total hari = hari KERJA perusahaan (Senin-Jumat dst. sesuai jadwal),
            // bukan hari kalender — konsisten dengan persen kehadiran beranda.
            var totalDays = logbookDays
            try {
                val user = authRepository.getUser(uid)
                val days = if (user?.companyId.isNullOrBlank()) {
                    emptyList()
                } else {
                    try {
                        authRepository.getCompanies()
                            .firstOrNull { it.id == user?.companyId }?.activeDays()
                            .orEmpty()
                    } catch (e: Exception) { emptyList<String>() }
                }
                if (days.isNotEmpty()) {
                    val (elapsedWork, totalWork) = countWorkdays(
                        user?.internshipStartDate.orEmpty(),
                        user?.internshipEndDate.orEmpty(),
                        days
                    )
                    totalDays = if (totalWork > 0) totalWork.coerceAtLeast(elapsedWork)
                    else logbookDays
                } else {
                    val (elapsed, total, _) =
                        com.example.sixtern.data.model.SixternUser.internshipProgress(
                            user?.internshipStartDate.orEmpty(),
                            user?.internshipEndDate.orEmpty()
                        )
                    totalDays = if (total > 0) total.coerceAtLeast(elapsed) else logbookDays
                }
                if (totalDays <= 0) totalDays = logbookDays
            } catch (e: Exception) { /* pertahankan logbookDays */ }
            _digest.value = AttendanceDigest(validPercent, logbookDays, totalDays)
        } catch (e: Exception) {
            _digest.value = AttendanceDigest()
        }
    }

    fun downloadPdf(context: Context) {
        val evaluation = _evaluation.value
        if (evaluation == null) {
            _message.value = "Belum ada nilai"
            return
        }
        try {
            val document = PdfDocument()
            val pageInfo = PdfDocument.PageInfo.Builder(595, 842, 1).create()
            val page = document.startPage(pageInfo)
            val canvas = page.canvas
            val titlePaint = Paint().apply {
                textSize = 22f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val bodyPaint = Paint().apply { textSize = 14f }
            var y = 80f
            canvas.drawText("Transkrip Magang SixTern", 40f, y, titlePaint)
            y += 36f
            canvas.drawText("Nama: ${_userName.value}", 40f, y, bodyPaint)
            y += 28f
            canvas.drawText("Pembimbing lapangan: ${evaluation.mentorScore}", 40f, y, bodyPaint)
            y += 24f
            canvas.drawText("Penilaian prodi: ${prodiApprovedScore(evaluation)}", 40f, y, bodyPaint)
            y += 24f
            val digestNow = _digest.value
            val attendanceNow = systemAttendanceScore(
                digestNow?.validPercent ?: 0,
                digestNow?.logbookDays ?: 0,
                digestNow?.totalDays ?: 0
            )
            canvas.drawText("Presensi dan logbook: $attendanceNow", 40f, y, bodyPaint)
            y += 24f
            val totalNow = if (evaluation.totalScore > 0) evaluation.totalScore
            else weightedTotal(
                evaluation.mentorScore, prodiApprovedScore(evaluation), attendanceNow
            )
            canvas.drawText("Total: $totalNow", 40f, y, bodyPaint)
            document.finishPage(page)
            val fileName = "transkrip-sixtern-${System.currentTimeMillis()}.pdf"
            val output = openOutput(context, fileName)
                ?: throw IllegalStateException("Tidak bisa membuat file")
            output.use { document.writeTo(it) }
            document.close()
            _message.value = "Transkrip tersimpan: $fileName"
        } catch (e: Exception) {
            _message.value = e.message ?: "Gagal membuat PDF"
        }
    }

    private fun openOutput(context: Context, fileName: String): OutputStream? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                put(MediaStore.MediaColumns.MIME_TYPE, "application/pdf")
                put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
            }
            val uri = context.contentResolver
                .insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: return null
            context.contentResolver.openOutputStream(uri)
        } else {
            @Suppress("DEPRECATION")
            val file = java.io.File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                fileName
            )
            java.io.FileOutputStream(file)
        }
    }

    fun clearMessage() {
        _message.value = null
    }
}
