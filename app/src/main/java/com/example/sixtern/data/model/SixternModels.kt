package com.example.sixtern.data.model

import com.google.firebase.Timestamp
import com.google.firebase.firestore.GeoPoint

data class WorkDaySchedule(
    val start: String = "",
    val end: String = ""
) {
    val isActive: Boolean get() = start.isNotBlank() || end.isNotBlank()
}

/** Urutan hari untuk form jadwal + tampilan ringkas. */
val DAY_ORDER = listOf(
    "Senin", "Selasa", "Rabu", "Kamis", "Jumat", "Sabtu", "Minggu"
)

/** Nama hari Indonesia hari ini, mis. "Senin". */
fun todayDayName(): String {
    val cal = java.util.Calendar.getInstance()
    // Calendar: Minggu=1 .. Sabtu=7 -> DAY_ORDER: Senin=0 .. Minggu=6.
    val names = listOf("Minggu", "Senin", "Selasa", "Rabu", "Kamis", "Jumat", "Sabtu")
    return names[cal.get(java.util.Calendar.DAY_OF_WEEK) - 1]
}

/** Jam pulang kerja hari ini "HH:MM" dari workSchedule, fallback endTime legacy. */
fun Company.endTimeForToday(): String {
    val today = todayDayName()
    val end = workSchedule[today]?.end?.takeIf { it.isNotBlank() }
    return end ?: endTime.ifBlank { "17:00" }
}

/** "HH:MM" -> menit sejak tengah malam; null bila format tidak valid. */
fun timeToMinutes(raw: String): Int? {
    val parts = raw.trim().split(":")
    if (parts.size != 2) return null
    val h = parts[0].toIntOrNull() ?: return null
    val m = parts[1].toIntOrNull() ?: return null
    if (h !in 0..23 || m !in 0..59) return null
    return h * 60 + m
}

/** Status badge logbook harian untuk beranda: belum isi / sudah isi / terlewat. */
enum class DailyLogbookStatus { OPEN, DONE, MISSED }

/**
 * Nama hari Indonesia dari tanggal (Calendar.DAY_OF_WEEK) — dipakai untuk
 * mencocokkan jadwal kerja perusahaan per tanggal spesifik.
 */
fun dayNameOf(cal: java.util.Calendar): String {
    val names = listOf("Minggu", "Senin", "Selasa", "Rabu", "Kamis", "Jumat", "Sabtu")
    return names[cal.get(java.util.Calendar.DAY_OF_WEEK) - 1]
}

/**
 * Hitung jumlah hari KERJA perusahaan dalam rentang [startIso] - [endIso]
 * (inklusif, format yyyy-MM-dd), hanya hari yang ada di [activeDays].
 * Hari libur perusahaan / akhir pekan non-aktif TIDAK dihitung, sehingga
 * perusahaan Senin-Jumat tidak pernah membagi persen kehadiran dengan 7.
 *
 * @param untilMillis batas atas perhitungan (default hari ini) — hari setelah
 * ini tidak dihitung sebagai "berjalan".
 * @return Pair(hariKerjaBerjalan, totalHariKerja). (0, 0) bila tanggal invalid.
 */
fun countWorkdays(
    startIso: String,
    endIso: String,
    activeDays: List<String>,
    untilMillis: Long = System.currentTimeMillis()
): Pair<Int, Int> {
    return try {
        if (startIso.isBlank() || endIso.isBlank() || activeDays.isEmpty()) return 0 to 0
        val parser = java.text.SimpleDateFormat(
            SixternUser.DATE_PATTERN, java.util.Locale.US
        ).apply { isLenient = false }
        val start = parser.parse(startIso)?.time ?: return 0 to 0
        val end = parser.parse(endIso)?.time ?: return 0 to 0
        if (end < start) return 0 to 0
        val dayMs = 24L * 60 * 60 * 1000
        fun midnight(millis: Long): Long {
            val cal = java.util.Calendar.getInstance().apply { timeInMillis = millis }
            cal.set(java.util.Calendar.HOUR_OF_DAY, 0)
            cal.set(java.util.Calendar.MINUTE, 0)
            cal.set(java.util.Calendar.SECOND, 0)
            cal.set(java.util.Calendar.MILLISECOND, 0)
            return cal.timeInMillis
        }
        val lastCounted = minOf(midnight(untilMillis), midnight(end))
        // Total memakai seluruh rentang (until = end) agar "dari Y hari" stabil.
        val totalDays = ((midnight(end) - midnight(start)) / dayMs).toInt() + 1
        fun isWorkday(millis: Long): Boolean {
            val cal = java.util.Calendar.getInstance().apply { timeInMillis = millis }
            return dayNameOf(cal) in activeDays
        }
        var total = 0
        var elapsed = 0
        var cursor = midnight(start)
        val endMid = midnight(end)
        while (cursor <= endMid) {
            if (isWorkday(cursor)) {
                total++
                if (cursor <= lastCounted) elapsed++
            }
            cursor += dayMs
            if (total > 3660) break
        }
        elapsed.coerceIn(0, total) to total
    } catch (e: Exception) {
        0 to 0
    }
}

/**
 * Persentase kehadiran mahasiswa untuk kartu statistik beranda.
 *
 * @param presentDays jumlah hari unik dengan absen masuk valid.
 * @param elapsedDays hari magang berjalan (dari `internshipProgress`).
 * @return 0..100; 0 bila belum ada hari berjalan.
 */
fun attendancePercentage(presentDays: Int, elapsedDays: Int): Int {
    if (elapsedDays <= 0 || presentDays <= 0) return 0
    return ((presentDays * 100) / elapsedDays).coerceIn(0, 100)
}

/** Bobot resmi tiap komponen penilaian tri-partit (lihat mockup evaluasi). */
const val WEIGHT_MENTOR = 0.50
/** Bobot prodi 30%: komponen = nilai mentor bila finalized (Tafsir 1). */
const val WEIGHT_PRODI = 0.30
/** Alias legacy: supervisorScore dulu menempati slot 30% dospem. */
const val WEIGHT_SUPERVISOR = WEIGHT_PRODI
const val WEIGHT_ATTENDANCE = 0.20

/**
 * Rata-rata akhir tertimbang: 50% pembimbing lapangan + 30% prodi
 * (Tafsir 1) + 20% presensi & logbook sistem. Dibulatkan 2 desimal.
 */
fun weightedTotal(mentor: Double, supervisor: Double, attendance: Double): Double {
    val total = mentor * WEIGHT_MENTOR +
        supervisor * WEIGHT_SUPERVISOR +
        attendance * WEIGHT_ATTENDANCE
    return kotlin.math.round(total * 100) / 100.0
}

/**
 * Komponen prodi 30% (Tafsir 1, tanpa input angka): = nilai mentor bila
 * evaluasi sudah `finalized` (disetujui prodi), 0 bila belum.
 */
fun prodiApprovedScore(evaluation: Evaluation?): Double {
    if (evaluation == null) return 0.0
    return if (evaluation.status == Evaluation.STATUS_FINALIZED) evaluation.mentorScore else 0.0
}

/**
 * Skor sistem Presensi & Logbook (20%, otomatis): rata-rata persen absen
 * masuk valid (radius) dan persen kepatuhan logbook harian.
 * @return 0..100 (double agar presisi total 2 desimal tetap terjaga).
 */
fun systemAttendanceScore(validPercent: Int, logbookDays: Int, totalDays: Int): Double {
    val logbookPercent = if (totalDays <= 0) 0.0
    else (logbookDays.coerceAtLeast(0).toDouble() * 100.0 / totalDays).coerceIn(0.0, 100.0)
    return (validPercent.coerceIn(0, 100).toDouble() + logbookPercent) / 2.0
}

/** Grade huruf dari skor 0-100 (batas mengikuti pola mockup evaluasi). */
fun gradeOf(score: Double): String = when {
    score >= 97 -> "A+"
    score >= 90 -> "A"
    score >= 85 -> "A-"
    score >= 80 -> "B+"
    score >= 75 -> "B"
    score >= 70 -> "B-"
    score >= 65 -> "C+"
    score >= 60 -> "C"
    score >= 55 -> "D"
    else -> "E"
}

/**
 * Grade sederhana A/B/C/D untuk nilai mentor di form penilaian peserta.
 * A >= 85, B >= 70, C >= 55, D di bawahnya.
 */
fun mentorGradeOf(score: Double): String = when {
    score >= 85 -> "A"
    score >= 70 -> "B"
    score >= 55 -> "C"
    else -> "D"
}

/** Batas form penilaian mentor (hemat Firestore, selaras benefit perusahaan). */
const val MAX_PLUS_POINTS = 10
const val MAX_PLUS_POINT_LEN = 200
const val MAX_MENTOR_NOTES_LEN = 1000

/** Batas daftar standar kompetensi milik prodi. */
const val MAX_COMPETENCIES = 20
const val MAX_COMPETENCY_LEN = 100

/**
 * Clamp persen kompetensi 0-100; null bila input kosong/tidak valid.
 * Dipakai form mentor agar ProgressBar selalu aman digambar.
 */
fun competencyPercentOrNull(raw: String): Int? {
    val t = raw.trim()
    if (t.isEmpty()) return null
    val v = t.toDoubleOrNull() ?: return null
    if (v.isNaN() || v.isInfinite()) return null
    return v.coerceIn(0.0, 100.0).toInt()
}

/** Predikat kelulusan untuk rata-rata akhir (pola mockup evaluasi). */
fun predicateOf(score: Double): String = when {
    score >= 90 -> "Sangat Memuaskan"
    score >= 80 -> "Memuaskan"
    score >= 70 -> "Baik"
    score >= 60 -> "Cukup"
    else -> "Kurang"
}

/**
 * Tentukan status badge dari jam sekarang vs batas jam pulang + apakah
 * logbook hari ini sudah ada. Menit pembanding bisa di-inject untuk unit test.
 */
fun dailyLogbookStatus(
    hasLogbookToday: Boolean,
    endTimeToday: String,
    nowMinutes: Int? = null
): DailyLogbookStatus {
    if (hasLogbookToday) return DailyLogbookStatus.DONE
    val now = nowMinutes ?: run {
        val cal = java.util.Calendar.getInstance()
        cal.get(java.util.Calendar.HOUR_OF_DAY) * 60 + cal.get(java.util.Calendar.MINUTE)
    }
    val limit = timeToMinutes(endTimeToday) ?: return DailyLogbookStatus.OPEN
    return if (now > limit) DailyLogbookStatus.MISSED else DailyLogbookStatus.OPEN
}

/** Hari aktif (ada di workDays) atau dari workSchedule bila workDays kosong. */
fun Company.activeDays(): List<String> {
    if (workDays.any { it.isNotBlank() }) return workDays.filter { it.isNotBlank() }
    return DAY_ORDER.filter { workSchedule[it]?.isActive == true }
}

/**
 * Perusahaan yang boleh tampil di beranda mahasiswa:
 * sudah diverifikasi prodi DAN kerja samanya masih aktif.
 * Perusahaan yang belum diverifikasi atau sudah dihentikan prodi tidak
 * ditampilkan (dipakai beranda memakai listener realtime agar verifikasi
 * prodi langsung terlihat tanpa perlu login ulang).
 */
fun List<Company>.studentVisibleCompanies(): List<Company> =
    filter { it.verified && it.partnershipActive }
        .sortedBy { it.name.lowercase() }

/**
 * Satu baris tab Mahasiswa pada layar Verifikasi prodi: akun mahasiswa +
 * nama perusahaan tempat magangnya bila sudah punya.
 */
data class StudentVerification(
    val user: SixternUser,
    val companyName: String = ""
)

/**
 * Pasangkan tiap mahasiswa dengan nama tempat magangnya
 * (`users.companyId` -> `companies.id`). Mahasiswa yang belum punya
 * perusahaan mendapat `companyName` kosong sehingga baris tempat magang
 * tidak ditampilkan di kartu verifikasi.
 */
fun List<SixternUser>.studentVerifications(companies: List<Company>): List<StudentVerification> {
    val namesById = companies.associate { it.id to it.name }
    return map { user ->
        val companyId = user.companyId?.takeIf { it.isNotBlank() }
        StudentVerification(
            user = user,
            companyName = companyId?.let { namesById[it] }.orEmpty()
        )
    }
}

/** Ringkasan jadwal untuk kartu mahasiswa, mis. "Senin sampai Jumat • 08:00 sampai 17:00". */
fun Company.scheduleSummary(): String {
    val active = workSchedule.filterValues { it.isActive }
    if (active.isEmpty()) {
        val days = activeDays().joinToString(", ").ifBlank { "-" }
        return "$days • ${startTime.ifBlank { "-" }} sampai ${endTime.ifBlank { "-" }}"
    }
    val orderedDays = DAY_ORDER.filter { active.containsKey(it) }
    val dayLabel = orderedDays.collapseDayRange()
    // Jam umum = jam yang paling sering dipakai; fallback jam hari aktif pertama.
    val times = active.values.map { it.start.ifBlank { "-" } + " sampai " + it.end.ifBlank { "-" } }
    val commonTime = times.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key
        ?: times.firstOrNull().orEmpty()
    return "$dayLabel • $commonTime"
}

/** "Senin, Selasa, Rabu" -> "Senin sampai Rabu"; non-berurutan tetap koma. */
private fun List<String>.collapseDayRange(): String {
    if (isEmpty()) return "-"
    if (size == 1) return first()
    val idx = map { DAY_ORDER.indexOf(it) }.sorted()
    val contiguous = idx.zipWithNext().all { (a, b) -> b == a + 1 }
    return if (contiguous) "${DAY_ORDER[idx.first()]} sampai ${DAY_ORDER[idx.last()]}"
    else joinToString(", ")
}

data class Company(
    val id: String = "",
    val mentorId: String = "",
    val name: String = "",
    val description: String = "",
    val bannerUrl: String = "",
    val logoUrl: String = "",
    val internshipSlots: Int = 0,
    val benefits: List<String> = emptyList(),
    val workDays: List<String> = emptyList(),
    val startTime: String = "08:00",
    val endTime: String = "17:00",
    val workSchedule: Map<String, WorkDaySchedule> = emptyMap(),
    val location: GeoPoint? = null,
    val radiusMeters: Double = 100.0,
    /**
     * Verifikasi perusahaan oleh prodi. Default true agar perusahaan lama
     * (tanpa field ini di Firestore) tetap dianggap terverifikasi.
     */
    val verified: Boolean = true,
    /**
     * Kerja sama prodi dengan perusahaan masih aktif. Prodi bisa menghentikan
     * kerja sama (nilai false) sehingga perusahaan tidak tampil di beranda
     * mahasiswa dan pengajuan baru ditutup. Default true agar dokumen lama
     * (tanpa field ini) tetap tampil.
     */
    val partnershipActive: Boolean = true
) {
    /**
     * Tombol "Hentikan Kerja Sama" hanya tersedia untuk perusahaan yang SUDAH
     * diverifikasi prodi. Perusahaan yang belum diverifikasi belum punya kerja
     * sama berjalan, jadi tidak boleh dihentikan.
     */
    val canManagePartnership: Boolean get() = verified

    companion object {
        const val COLLECTION = "companies"

        /** Baca benefits lama (String campur koma/baris) maupun baru (List). */
        fun parseBenefits(raw: Any?): List<String> = when (raw) {
            is List<*> -> raw.filterIsInstance<String>().map { it.trim() }.filter { it.isNotEmpty() }
            is String -> raw.split(",", ";", "\n").map { it.trim() }.filter { it.isNotEmpty() }
            else -> emptyList()
        }

        /** Baca workSchedule mentah dari Firestore (Map of Map) ke typed map. */
        fun parseSchedule(raw: Any?): Map<String, WorkDaySchedule> {
            val map = raw as? Map<*, *> ?: return emptyMap()
            return map.mapNotNull { (k, v) ->
                val day = k as? String ?: return@mapNotNull null
                if (day !in DAY_ORDER) return@mapNotNull null
                val inner = v as? Map<*, *> ?: return@mapNotNull null
                val start = (inner["start"] as? String).orEmpty().trim()
                val end = (inner["end"] as? String).orEmpty().trim()
                if (start.isBlank() && end.isBlank()) return@mapNotNull null
                day to WorkDaySchedule(start, end)
            }.toMap()
        }
    }
}

data class Logbook(
    val id: String = "",
    val studentId: String = "",
    val companyId: String = "",
    val title: String = "",
    val description: String = "",
    val createdAt: Timestamp? = null,
    val status: String = STATUS_PENDING,
    val mentorNotes: String? = null,
    /**
     * Lampiran logbook. Format baru: data URI Base64
     * (`data:image/jpeg;base64,…` / `data:application/pdf;base64,…`) agar
     * mentor di perangkat lain bisa membuka lampiran (tanpa Firebase Storage).
     * Logbook lama bisa berisi URI `content://` lokal perangkat mahasiswa.
     */
    val attachmentUrl: String? = null,
    /** Nama file lampiran (opsional) untuk label di kartu & dialog pratinjau. */
    val attachmentName: String? = null,
    /** Waktu mentor mereview (epoch millis); 0 = belum pernah / sudah direset saat revisi. */
    val reviewedAt: Long = 0
) {
    /**
     * True bila mahasiswa masih boleh mengubah atau menghapus logbook ini.
     * Hanya logbook yang BELUM direview mentor (status pending) yang boleh
     * diubah/dihapus; setelah mentor menyetujui atau meminta revisi, isi
     * logbook menjadi bagian riwayat penilaian.
     */
    val canStudentModify: Boolean
        get() = status == STATUS_PENDING

    companion object {
        const val COLLECTION = "logbooks"
        const val STATUS_PENDING = "pending"
        const val STATUS_APPROVED = "approved"
        const val STATUS_REVISION = "revision"
    }
}

data class Attendance(
    val id: String = "",
    val studentId: String = "",
    val companyId: String = "",
    val type: String = TYPE_IN,
    val timestamp: Timestamp? = null,
    /**
     * Selfie absensi berupa Base64 kecil (`data:image/jpeg;base64,...`, sisi
     * terpanjang maks 480px) agar tanpa Firebase Storage berbayar. Ditampilkan
     * di rekap absensi sisi mentor & prodi. String kosong = absensi lama
     * sebelum fitur selfie.
     */
    val photoUrl: String = "",
    val location: GeoPoint? = null,
    val isValid: Boolean = false,
    /** True jika absen masuk melewati jam masuk perusahaan. */
    val isLate: Boolean = false,
    /** Selisih menit dari jam masuk; 0 untuk absen pulang atau absen tepat waktu. */
    val lateMinutes: Int = 0
) {
    companion object {
        const val COLLECTION = "attendance"
        const val TYPE_IN = "in"
        const val TYPE_OUT = "out"
    }
}

data class Evaluation(
    val id: String = "",
    val studentId: String = "",
    val mentorScore: Double = 0.0,
    val supervisorScore: Double = 0.0,
    val attendanceLogbookScore: Double = 0.0,
    val totalScore: Double = 0.0,
    val transcriptUrl: String? = null,
    val status: String = STATUS_DRAFT,
    /**
     * Nilai plus peserta versi mentor (baris dinamis di form penilaian).
     * Disimpan apa adanya; baris kosong dibuang saat simpan.
     */
    val plusPoints: List<String> = emptyList(),
    /**
     * Capaian tiap kompetensi versi mentor: nama kompetensi -> persen 0-100.
     * Nama kompetensi berasal dari standar prodi (`campus/info.competencies`).
     */
    val competencyScores: Map<String, Double> = emptyMap(),
    /** Catatan umum mentor untuk peserta. */
    val mentorNotes: String = "",
    /** Alasan pengembalian dari prodi (tampil di kartu mentor bila dikembalikan). */
    val prodiNotes: String = "",
) {
    companion object {
        const val COLLECTION = "evaluations"
        const val STATUS_DRAFT = "draft"
        const val STATUS_SUBMITTED = "submitted"
        const val STATUS_FINALIZED = "finalized"
    }
}

/**
 * Permintaan reset kata sandi lewat OTP email (koleksi `password_resets`).
 * Doc id = email (huruf kecil) agar satu email hanya punya satu OTP aktif.
 * Kode TIDAK disimpan mentah: hanya hash SHA-256 agar tidak terbaca langsung
 * di Firestore. Berlaku untuk semua peran (mahasiswa, mentor, prodi).
 */
data class PasswordReset(
    val email: String = "",
    val codeHash: String = "",
    val createdAt: Long = 0,
    val expiresAt: Long = 0,
    val attempts: Int = 0,
    val verified: Boolean = false
) {
    companion object {
        const val COLLECTION = "password_resets"

        /** Panjang kode OTP yang dikirim ke email. */
        const val OTP_LENGTH = 6

        /** Masa berlaku kode (10 menit). */
        const val TTL_MILLIS = 10 * 60 * 1000L

        /** Jeda minimal sebelum boleh minta kode baru (60 detik). */
        const val RESEND_COOLDOWN_MILLIS = 60 * 1000L

        /** Maksimal salah memasukkan kode sebelum harus minta kode baru. */
        const val MAX_ATTEMPTS = 5
    }
}
