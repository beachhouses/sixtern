package com.example.sixtern.ui.evaluation

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.sixtern.data.model.Evaluation
import com.example.sixtern.data.model.SixternUser
import com.example.sixtern.data.model.activeDays
import com.example.sixtern.data.model.countWorkdays
import com.example.sixtern.data.repository.AuthRepository
import com.example.sixtern.data.repository.InternshipRepository
import kotlinx.coroutines.launch
import java.io.File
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

    /**
     * Bangun data transkrip lengkap untuk PDF: identitas mahasiswa +
     * perusahaan + periode + evaluasi + digest presensi + penandatangan.
     */
    private suspend fun buildTranscript(uid: String): TranscriptData? {
        val user = try {
            authRepository.getUser(uid)
        } catch (e: Exception) { null } ?: return null
        val evaluation = try {
            internshipRepository.getEvaluation(uid)
        } catch (e: Exception) { null } ?: return null
        val company = user.companyId?.takeIf { it.isNotBlank() }?.let { id ->
            try {
                authRepository.getCompanies().firstOrNull { it.id == id }
            } catch (e: Exception) { null }
        }
        // Nama mentor pembimbing: dari akun mentor pengelola perusahaan.
        val mentorName = company?.mentorId?.takeIf { it.isNotBlank() }?.let { mentorId ->
            try {
                authRepository.getUser(mentorId)?.name.orEmpty()
            } catch (e: Exception) { "" }
        }.orEmpty()
        // Nama prodi + kota pengesahan dari profil kampus milik prodi.
        var prodiDisplayName = ""
        var prodiName = ""
        var cityName = ""
        try {
            authRepository.getCampusInfo()?.let { campus ->
                prodiDisplayName = campus.prodiName
                prodiName = campus.prodiName
                cityName = campus.address.substringBefore(",").trim()
            }
        } catch (e: Exception) { /* fallback di bawah */ }
        val dateText = java.text.SimpleDateFormat(
            "dd MMM yyyy", java.util.Locale("id")
        ).format(java.util.Date())
        return TranscriptData(
            studentName = user.name,
            nim = user.nim.orEmpty(),
            major = user.major,
            university = user.university,
            companyName = company?.name.orEmpty().ifBlank { "-" },
            periodText = SixternUser.formatInternshipPeriod(
                user.internshipStartDate, user.internshipEndDate
            ),
            evaluation = evaluation,
            digest = _digest.value ?: AttendanceDigest(),
            mentorName = mentorName,
            prodiSignerName = prodiDisplayName,
            prodiName = prodiName,
            signerCityDate = (cityName.ifBlank { "Medan" }) + ", " + dateText
        )
    }

    /**
     * Unduh transkrip PDF detail ke folder Download.
     * Berjalan di background; hasilnya berupa pesan toast.
     */
    fun downloadPdf(context: Context, uid: String) {
        viewModelScope.launch {
            try {
                val data = buildTranscript(uid) ?: run {
                    _message.value = "Belum ada nilai"
                    return@launch
                }
                val document = EvaluationPdfBuilder.build(data)
                val fileName = "transkrip-sixtern-" + System.currentTimeMillis() + ".pdf"
                val output = openOutput(context, fileName)
                    ?: throw IllegalStateException("Tidak bisa membuat file")
                output.use { document.writeTo(it) }
                document.close()
                _message.value = "Transkrip tersimpan: $fileName"
            } catch (e: Exception) {
                _message.value = e.message ?: "Gagal membuat PDF"
            }
        }
    }

    /**
     * Bagikan transkrip PDF via sheet berbagi sistem (WhatsApp, Drive, dll).
     * File ditulis ke cache internal lalu dibagikan via FileProvider
     * (aman untuk Android 7+, tanpa izin tambahan).
     */
    fun sharePdf(context: Context, uid: String) {
        viewModelScope.launch {
            try {
                val data = buildTranscript(uid) ?: run {
                    _message.value = "Belum ada nilai"
                    return@launch
                }
                val document = EvaluationPdfBuilder.build(data)
                val file = File(context.cacheDir, "transkrip-sixtern.pdf")
                file.outputStream().use { document.writeTo(it) }
                document.close()
                val uri = FileProvider.getUriForFile(
                    context, context.packageName + ".fileprovider", file
                )
                val share = Intent(Intent.ACTION_SEND).apply {
                    type = "application/pdf"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                context.startActivity(Intent.createChooser(share, "Bagikan Transkrip"))
            } catch (e: Exception) {
                _message.value = e.message ?: "Gagal membagikan PDF"
            }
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
