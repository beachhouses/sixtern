package com.example.sixtern.ui.prodi

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.TextView
import android.widget.Toast
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.sixtern.R
import com.example.sixtern.data.model.Company
import com.example.sixtern.data.model.Evaluation
import com.example.sixtern.data.model.SixternUser
import com.example.sixtern.data.model.activeDays
import com.example.sixtern.data.model.countWorkdays
import com.example.sixtern.data.model.gradeOf
import com.example.sixtern.data.model.prodiApprovedScore
import com.example.sixtern.data.model.systemAttendanceScore
import com.example.sixtern.data.model.weightedTotal
import com.example.sixtern.data.repository.AuthRepository
import com.example.sixtern.data.repository.InternshipRepository
import com.example.sixtern.databinding.ActivityProdiVerifyDetailBinding
import com.example.sixtern.ui.auth.LoginActivity
import com.example.sixtern.ui.profile.MentorProfileViewModel
import com.example.sixtern.util.StatusBadge
import com.example.sixtern.util.reverseGeocode
import com.example.sixtern.util.setupPullToRefresh
import kotlinx.coroutines.launch

/** State layar detail: cukup satu data class agar render sekali jalan. */
data class VerifyDetailState(
    val mode: String = ProdiVerifyDetailActivity.MODE_STUDENT,
    val loading: Boolean = true,
    val title: String = "",
    val subtitle: String = "",
    val statusLabel: String = "",
    val statusPending: Boolean = true,
    val accountEmail: String = "",
    val accountNim: String = "",
    val accountExtra: String = "",
    val accountUniversity: String = "",
    val letterDataUri: String = "",
    // Bagian mentor gabungan.
    val mentor: SixternUser? = null,
    val company: Company? = null,
    val applicantsCount: Int = 0,
    // Bagian penilaian.
    val user: SixternUser? = null,
    val companyName: String = "",
    val evaluation: Evaluation? = null,
    val attendanceCaption: String = "",
    val totalText: String = "",
    val companyAddress: String? = null,
    val error: String? = null
)

class ProdiVerifyDetailViewModel(
    private val repository: AuthRepository = AuthRepository(),
    private val internshipRepository: InternshipRepository = InternshipRepository()
) : ViewModel() {

    private val _state = MutableLiveData(VerifyDetailState())
    val state: LiveData<VerifyDetailState> = _state

    private val _result = MutableLiveData<String?>()
    val result: LiveData<String?> = _result

    fun load(mode: String, uid: String, companyId: String = "") {
        _state.value = VerifyDetailState(mode = mode, loading = true)
        viewModelScope.launch {
            try {
                val s = when (mode) {
                    ProdiVerifyDetailActivity.MODE_MENTOR -> loadMentor(uid, companyId)
                    ProdiVerifyDetailActivity.MODE_EVALUATION -> loadEvaluation(uid)
                    else -> loadStudent(uid)
                }
                _state.value = s
            } catch (e: Exception) {
                _state.value = VerifyDetailState(
                    mode = mode, loading = false,
                    error = e.message ?: "Gagal memuat detail"
                )
            }
        }
    }

    /** Detail akun mahasiswa: profil + periode + surat permohonan. */
    private suspend fun loadStudent(uid: String): VerifyDetailState {
        val user = repository.getUser(uid)
            ?: throw IllegalStateException("Data tidak ditemukan")
        val pending = user.accountStatus == SixternUser.ACCOUNT_PENDING
        val email = user.email.ifBlank { "-" }
        val nim = user.nim?.takeIf { it.isNotBlank() }.orEmpty()
        val period = SixternUser.formatInternshipPeriod(
            user.internshipStartDate, user.internshipEndDate
        ).takeIf { it != "-" }.orEmpty()
        return VerifyDetailState(
            mode = ProdiVerifyDetailActivity.MODE_STUDENT,
            loading = false,
            title = user.name.ifBlank { "-" },
            subtitle = nim.ifBlank { email },
            statusLabel = statusLabel(user.accountStatus),
            statusPending = pending,
            accountEmail = email,
            accountNim = nim,
            accountExtra = period,
            accountUniversity = "${user.university} \u2022 ${user.major}",
            letterDataUri = user.applicationLetterUrl,
            user = user
        )
    }

    /**
     * Detail gabungan mentor + perusahaan: akun mentor digabung dengan
     * perusahaan yang dikelolanya. Aksi Setujui menyetujui keduanya.
     */
    private suspend fun loadMentor(uid: String, companyId: String): VerifyDetailState {
        val mentor = repository.getUser(uid)
        val company = when {
            companyId.isNotBlank() -> repository.getCompanies()
                .firstOrNull { it.id == companyId }
            uid.isNotBlank() -> repository.getCompanyByMentor(uid)
            else -> null
        }
        val mentorName = mentor?.name?.takeIf { it.isNotBlank() }
            ?: company?.name?.takeIf { it.isNotBlank() } ?: "-"
        val mentorEmail = mentor?.email.orEmpty()
        val accountPending = mentor?.accountStatus != SixternUser.ACCOUNT_VERIFIED
        val companyPending = company != null && !company.verified
        val pending = accountPending || companyPending
        val nameLine = company?.name?.takeIf { it.isNotBlank() } ?: mentorName
        val applicants = if (company != null) {
            try { repository.getStudentsByCompany(company.id).size } catch (e: Exception) { 0 }
        } else 0
        return VerifyDetailState(
            mode = ProdiVerifyDetailActivity.MODE_MENTOR,
            loading = false,
            title = nameLine,
            subtitle = if (mentorEmail.isNotBlank()) mentorEmail else mentorName,
            statusLabel = if (pending) "Menunggu" else "Terverifikasi",
            statusPending = pending,
            accountEmail = mentorEmail.ifBlank { "-" },
            mentor = mentor ?: SixternUser(uid = uid, role = SixternUser.ROLE_MENTOR),
            company = company,
            applicantsCount = applicants
        )
    }

    /** Detail penilaian: skor mentor + plus + kompetensi + catatan + digest sistem. */
    private suspend fun loadEvaluation(studentId: String): VerifyDetailState {
        val user = repository.getUser(studentId)
            ?: throw IllegalStateException("Data tidak ditemukan")
        val evaluation = internshipRepository.getEvaluation(studentId)
            ?: throw IllegalStateException("Belum ada penilaian mentor")
        val companyName = user.companyId?.takeIf { it.isNotBlank() }?.let { cid ->
            try { repository.getCompanies().firstOrNull { it.id == cid }?.name.orEmpty() }
            catch (e: Exception) { "" }
        }.orEmpty()
        val digest = buildDigest(studentId, user)
        val mentor = evaluation.mentorScore
        val prodi = prodiApprovedScore(evaluation)
        val attendance = systemAttendanceScore(digest.first, digest.second, digest.third)
        val total = if (evaluation.totalScore > 0) evaluation.totalScore
        else weightedTotal(mentor, prodi, attendance)
        val scoreText = if (mentor % 1.0 == 0.0) mentor.toInt().toString() else mentor.toString()
        val pending = evaluation.status == Evaluation.STATUS_SUBMITTED
        return VerifyDetailState(
            mode = ProdiVerifyDetailActivity.MODE_EVALUATION,
            loading = false,
            title = user.name.ifBlank { "-" },
            subtitle = (user.nim?.takeIf { it.isNotBlank() } ?: user.email).ifBlank { "-" },
            statusLabel = if (pending) "Menunggu persetujuan" else evaluation.status,
            statusPending = pending,
            user = user,
            companyName = companyName,
            evaluation = evaluation,
            attendanceCaption = "Akumulasi sistem: presensi valid ${digest.first}%" +
                ", logbook ${digest.second} dari ${digest.third} hari.",
            totalText = "Nilai mentor $scoreText (Grade ${gradeOf(mentor)})" +
                " \u2022 Total sementara ${formatScore(total)}"
        )
    }

    private fun statusLabel(status: String): String = when (status) {
        SixternUser.ACCOUNT_VERIFIED -> "Terverifikasi"
        SixternUser.ACCOUNT_REJECTED -> "Ditolak"
        else -> "Menunggu"
    }

    private fun formatScore(score: Double): String =
        String.format(java.util.Locale.US, "%.2f", score)

    /** Ringkasan sistem: persen valid + hari logbook unik + total hari kerja. */
    private suspend fun buildDigest(uid: String, user: SixternUser): Triple<Int, Int, Int> {
        return try {
            val records = internshipRepository.getAttendanceByStudent(uid)
            val ins = records.filter { it.type == com.example.sixtern.data.model.Attendance.TYPE_IN }
            val validPercent = if (ins.isEmpty()) 0
            else ((ins.count { it.isValid } * 100) / ins.size).coerceIn(0, 100)
            val logbooks = try { internshipRepository.getLogbooks(uid) } catch (e: Exception) { emptyList() }
            val days = logbooks.mapNotNull { it.createdAt?.toDate() }.map { d ->
                val cal = java.util.Calendar.getInstance().apply { time = d }
                cal.get(java.util.Calendar.YEAR) to cal.get(java.util.Calendar.DAY_OF_YEAR)
            }.toSet().size
            var total = days
            try {
                val days2 = if (user.companyId.isNullOrBlank()) emptyList()
                else repository.getCompanies().firstOrNull { it.id == user.companyId }?.activeDays().orEmpty()
                total = if (days2.isNotEmpty()) {
                    val (elapsedWork, totalWork) = countWorkdays(
                        user.internshipStartDate, user.internshipEndDate, days2
                    )
                    if (totalWork > 0) totalWork.coerceAtLeast(elapsedWork) else days
                } else {
                    val (_, t, _) = SixternUser.internshipProgress(
                        user.internshipStartDate, user.internshipEndDate
                    )
                    if (t > 0) t else days
                }
                if (total <= 0) total = days
            } catch (e: Exception) { /* pertahankan */ }
            Triple(validPercent, days, total)
        } catch (e: Exception) {
            Triple(0, 0, 0)
        }
    }

    /** Muat alamat perusahaan belakangan (HTTP Nominatim, tanpa blokir render). */
    fun loadCompanyAddress(company: Company?) {
        val loc = company?.location ?: return
        viewModelScope.launch {
            val address = try { reverseGeocode(loc.latitude, loc.longitude) } catch (e: Exception) { null }
            val cur = _state.value ?: return@launch
            if (!address.isNullOrBlank() && cur.company?.id == company.id) {
                _state.value = cur.copy(companyAddress = address)
            }
        }
    }

    fun acceptUser(uid: String) {
        viewModelScope.launch {
            try {
                repository.updateAccountStatus(uid, SixternUser.ACCOUNT_VERIFIED)
                _result.value = "USER_VERIFIED"
                load(ProdiVerifyDetailActivity.MODE_STUDENT, uid)
            } catch (e: Exception) {
                _result.value = e.message ?: "Gagal memverifikasi akun"
            }
        }
    }

    fun rejectUser(uid: String, mode: String, companyId: String = "") {
        viewModelScope.launch {
            try {
                repository.updateAccountStatus(uid, SixternUser.ACCOUNT_REJECTED)
                _result.value = "USER_REJECTED"
                load(mode, uid, companyId)
            } catch (e: Exception) {
                _result.value = e.message ?: "Gagal menolak akun"
            }
        }
    }

    fun acceptMentor(uid: String, companyId: String) {
        viewModelScope.launch {
            var error: Exception? = null
            // Lewati update akun bila dokumen mentor tidak ada (perusahaan yatim)
            // agar verifikasi perusahaan tidak ikut gagal.
            val mentorExists = if (uid.isNotBlank()) {
                try { repository.getUser(uid) != null } catch (e: Exception) { false }
            } else false
            if (mentorExists) {
                try {
                    repository.updateAccountStatus(uid, SixternUser.ACCOUNT_VERIFIED)
                } catch (e: Exception) {
                    error = e
                }
            }
            // Verifikasi perusahaan tetap dijalankan meski akun mentor gagal
            // (mis. dokumen users belum ada) agar perusahaan bisa tampil.
            if (companyId.isNotBlank()) {
                try {
                    repository.updateCompanyVerified(companyId, true)
                } catch (e: Exception) {
                    if (error == null) error = e
                }
            }
            _result.value = if (error == null) {
                "MENTOR_VERIFIED"
            } else {
                error.message ?: "Gagal memverifikasi mentor"
            }
            load(ProdiVerifyDetailActivity.MODE_MENTOR, uid, companyId)
        }
    }

    fun setPartnership(active: Boolean) {
        val s = _state.value ?: return
        val companyId = s.company?.id.orEmpty()
        if (companyId.isBlank()) return
        val mode = s.mode
        val uid = if (mode == ProdiVerifyDetailActivity.MODE_MENTOR) {
            s.mentor?.uid.orEmpty()
        } else {
            s.user?.uid.orEmpty()
        }
        viewModelScope.launch {
            try {
                repository.updateCompanyPartnership(companyId, active)
                _result.value = if (active) "PARTNERSHIP_RESTORED" else "PARTNERSHIP_REMOVED"
                load(mode, uid, companyId)
            } catch (e: Exception) {
                _result.value = e.message ?: "Gagal mengubah status kerja sama"
            }
        }
    }

    fun approveEvaluation(studentId: String) {
        viewModelScope.launch {
            try {
                internshipRepository.approveEvaluation(studentId)
                _result.value = "EVAL_APPROVED"
                load(ProdiVerifyDetailActivity.MODE_EVALUATION, studentId)
            } catch (e: Exception) {
                _result.value = e.message ?: "Gagal menyetujui penilaian"
            }
        }
    }

    fun returnEvaluation(studentId: String, notes: String) {
        viewModelScope.launch {
            try {
                internshipRepository.returnEvaluation(studentId, notes)
                _result.value = "EVAL_RETURNED"
                load(ProdiVerifyDetailActivity.MODE_EVALUATION, studentId)
            } catch (e: Exception) {
                _result.value = e.message ?: "Gagal mengembalikan penilaian"
            }
        }
    }

    fun clearResult() {
        _result.value = null
    }
}

// ===================== Activity =====================

/**
 * Layar detail persetujuan prodi. Tiga mode lewat EXTRA_MODE:
 * MODE_STUDENT (akun mahasiswa), MODE_MENTOR (akun mentor gabung
 * perusahaan), MODE_EVALUATION (penilaian menunggu persetujuan).
 * Dibuka dari ketukan baris di ProdiVerificationActivity; tombol aksi
 * di bawah mengeksekusi keputusan yang sama seperti aksi cepat di daftar.
 */
class ProdiVerifyDetailActivity : AppCompatActivity() {

    private lateinit var binding: ActivityProdiVerifyDetailBinding
    private val viewModel: ProdiVerifyDetailViewModel by viewModels()

    private var mode: String = MODE_STUDENT
    private var targetUid: String = ""
    private var targetCompanyId: String = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityProdiVerifyDetailBinding.inflate(layoutInflater)
        setContentView(binding.root)

        mode = intent.getStringExtra(EXTRA_MODE) ?: MODE_STUDENT
        targetUid = intent.getStringExtra(EXTRA_UID).orEmpty()
        targetCompanyId = intent.getStringExtra(EXTRA_COMPANY_ID).orEmpty()

        binding.titleText.text = when (mode) {
            MODE_MENTOR -> getString(R.string.prodi_detail_mentor_company_title)
            MODE_EVALUATION -> getString(R.string.prodi_detail_eval_title)
            else -> getString(R.string.prodi_detail_account_title)
        }
        binding.header.backButton.setOnClickListener { finish() }
        binding.acceptButton.setOnClickListener { onAccept() }
        binding.rejectButton.setOnClickListener { onReject() }
        binding.partnershipButton.setOnClickListener { onPartnershipToggle() }
        binding.letterButton.setOnClickListener { openLetter() }
        binding.attendanceButton.setOnClickListener { openAttendanceReport() }

        viewModel.state.observe(this) { render(it) }
        viewModel.result.observe(this) { msg ->
            if (msg != null) {
                val text = when (msg) {
                    "USER_VERIFIED" -> getString(R.string.prodi_verify_user_success)
                    "USER_REJECTED" -> getString(R.string.prodi_verify_user_rejected)
                    "MENTOR_VERIFIED" -> getString(R.string.prodi_verify_mentor_success)
                    "PARTNERSHIP_REMOVED" -> getString(R.string.prodi_partnership_removed)
                    "PARTNERSHIP_RESTORED" -> getString(R.string.prodi_partnership_restored)
                    "EVAL_APPROVED" -> getString(R.string.prodi_eval_approved)
                    "EVAL_RETURNED" -> getString(R.string.prodi_eval_returned)
                    else -> msg
                }
                Toast.makeText(this, text, Toast.LENGTH_SHORT).show()
                viewModel.clearResult()
            }
        }

        if (targetUid.isBlank() && mode != MODE_MENTOR) {
            Toast.makeText(this, getString(R.string.prodi_detail_not_found), Toast.LENGTH_SHORT).show()
            finish()
            return
        }
        viewModel.load(mode, targetUid, targetCompanyId)
        binding.swipeRefresh.setupPullToRefresh {
            viewModel.load(mode, targetUid, targetCompanyId)
        }
        viewModel.state.observe(this) { binding.swipeRefresh.isRefreshing = false }
    }

    private fun render(s: VerifyDetailState) {
        binding.loadingBar.visibility = if (s.loading) View.VISIBLE else View.GONE
        binding.contentGroup.visibility = if (s.loading) View.GONE else View.VISIBLE
        if (s.loading) return
        if (s.error != null) {
            Toast.makeText(this, s.error, Toast.LENGTH_LONG).show()
            finish()
            return
        }
        binding.titleName.text = s.title.ifBlank { "-" }
        binding.subtitleText.text = s.subtitle.ifBlank { "-" }
        binding.statusBadge.text = s.statusLabel.ifBlank { "-" }
        // Warna teks badge mengikuti latar (pending biru muda -> teks navy).
        StatusBadge.apply(
            this,
            binding.statusBadge,
            if (s.statusPending) R.color.chip_pending_bg else R.color.chip_accepted_bg
        )
        val showLogo = s.mode == MODE_MENTOR && s.company != null
        binding.headerLogo.visibility = if (showLogo) View.VISIBLE else View.GONE
        binding.headerAvatar.visibility = if (showLogo) View.GONE else View.VISIBLE
        if (showLogo) {
            val bmp = MentorProfileViewModel.decodeLogoDataUri(s.company?.logoUrl.orEmpty())
            if (bmp != null) {
                binding.headerLogo.setImageBitmap(bmp)
                binding.headerLogo.setPadding(0, 0, 0, 0)
            } else {
                binding.headerLogo.setImageResource(R.drawable.ic_nav_company)
            }
        } else {
            binding.headerAvatar.text = s.title.firstOrNull()?.uppercase() ?: "?"
        }
        renderAccountSection(s)
        renderCompanySection(s)
        renderEvalSection(s)
        renderActions(s)
    }
    /** Kartu akun: tampil di mode mahasiswa & mentor (email + info tambahan). */
    private fun renderAccountSection(s: VerifyDetailState) {
        val show = s.mode == MODE_STUDENT || s.mode == MODE_MENTOR
        binding.accountCard.visibility = if (show) View.VISIBLE else View.GONE
        if (!show) return
        binding.accountEmailText.text = s.accountEmail.ifBlank { "-" }
        if (s.mode == ProdiVerifyDetailActivity.MODE_STUDENT) {
            binding.accountNimText.visibility =
                if (s.accountNim.isBlank()) View.GONE else View.VISIBLE
            binding.accountNimText.text = "NIM: " + s.accountNim
            binding.accountPeriodText.visibility =
                if (s.accountExtra.isBlank()) View.GONE else View.VISIBLE
            binding.accountPeriodText.text = "Magang: " + s.accountExtra
            binding.accountUniversityText.visibility =
                if (s.accountUniversity.isBlank()) View.GONE else View.VISIBLE
            binding.accountUniversityText.text = s.accountUniversity
            binding.letterButton.visibility =
                if (s.letterDataUri.isBlank()) View.GONE else View.VISIBLE
            // Prodi juga bisa membuka rekap absensi mahasiswa (termasuk selfie).
            binding.attendanceButton.visibility =
                if (s.user?.uid.isNullOrBlank()) View.GONE else View.VISIBLE
        } else {
            val mentorCompany = s.company?.name?.takeIf { it.isNotBlank() }
            binding.accountNimText.visibility =
                if (mentorCompany.isNullOrBlank()) View.GONE else View.VISIBLE
            binding.accountNimText.text = "Perusahaan: " + mentorCompany.orEmpty()
            binding.accountPeriodText.visibility = View.GONE
            binding.accountUniversityText.visibility =
                if (s.mentor?.uid.isNullOrBlank()) View.VISIBLE else View.GONE
            binding.accountUniversityText.text = getString(R.string.prodi_detail_mentor_missing)
            binding.letterButton.visibility = View.GONE
            binding.attendanceButton.visibility = View.GONE
        }
    }

    /** Kartu perusahaan: hanya mode mentor bila ada data perusahaan. */
    private fun renderCompanySection(s: VerifyDetailState) {
        val company = s.company
        if (s.mode != MODE_MENTOR || company == null) {
            binding.companySection.visibility = View.GONE
            return
        }
        binding.companySection.visibility = View.VISIBLE
        binding.companyDescText.text = company.description.ifBlank { "-" }
        // Benefit: baris kartu reuse item_benefit_detail.
        val benefits = company.benefits.filter { it.isNotBlank() }
        binding.companyBenefitsLabel.visibility =
            if (benefits.isEmpty()) View.GONE else View.VISIBLE
        binding.companyBenefitsBox.visibility =
            if (benefits.isEmpty()) View.GONE else View.VISIBLE
        binding.companyBenefitsBox.removeAllViews()
        benefits.forEach { benefit ->
            val row = layoutInflater.inflate(R.layout.item_benefit_detail, binding.companyBenefitsBox, false)
            row.findViewById<TextView>(R.id.benefitText).text = benefit
            binding.companyBenefitsBox.addView(row)
        }
        // Jadwal per hari reuse item_schedule_detail.
        binding.companyScheduleBox.removeAllViews()
        com.example.sixtern.data.model.DAY_ORDER.forEach { day ->
            val sched = company.workSchedule[day]
            val start = sched?.start.orEmpty().ifBlank { null }
            val end = sched?.end.orEmpty().ifBlank { null }
            val row = layoutInflater.inflate(R.layout.item_schedule_detail, binding.companyScheduleBox, false)
            row.findViewById<TextView>(R.id.scheduleDay).text = day
            val timeView = row.findViewById<TextView>(R.id.scheduleTime)
            if (start == null && end == null) {
                timeView.text = getString(R.string.schedule_day_off)
                timeView.setTextColor(ContextCompat.getColor(this, R.color.login_text_secondary))
            } else {
                timeView.text = (start ?: "-") + " sampai " + (end ?: "-")
                timeView.setTextColor(ContextCompat.getColor(this, R.color.login_text_primary))
            }
            binding.companyScheduleBox.addView(row)
        }
        val loc = company.location
        binding.companyLocationText.text = if (loc == null) {
            getString(R.string.company_detail_location) + ": -"
        } else if (s.companyAddress.isNullOrBlank()) {
            "%.6f, %.6f".format(loc.latitude, loc.longitude)
        } else {
            s.companyAddress + "\n" + "%.6f, %.6f".format(loc.latitude, loc.longitude)
        }
        if (s.companyAddress.isNullOrBlank()) viewModel.loadCompanyAddress(company)
    }
    /** Kartu penilaian: hanya mode evaluasi (skor + total + plus + catatan). */
    private fun renderEvalSection(s: VerifyDetailState) {
        val eval = s.evaluation
        if (s.mode != MODE_EVALUATION || eval == null) {
            binding.evalSection.visibility = View.GONE
            return
        }
        binding.evalSection.visibility = View.VISIBLE
        binding.evalScoreText.text = if (eval.mentorScore % 1.0 == 0.0) {
            eval.mentorScore.toInt().toString()
        } else eval.mentorScore.toString()
        binding.evalTotalText.text = s.totalText
        binding.evalAttendanceText.text = s.attendanceCaption
        binding.evalPlusBox.removeAllViews()
        val plus = eval.plusPoints.map { it.trim() }.filter { it.isNotEmpty() }
        val scores = eval.competencyScores.toSortedMap()
        plus.forEach { point -> binding.evalPlusBox.addView(bulletRow("Nilai plus: $point")) }
        scores.forEach { (name, pct) ->
            binding.evalPlusBox.addView(bulletRow("$name: ${pct.toInt().coerceIn(0, 100)}%"))
        }
        binding.evalPlusBox.visibility =
            if (plus.isEmpty() && scores.isEmpty()) View.GONE else View.VISIBLE
        val notes = eval.mentorNotes.trim()
        val companyLine = s.companyName.takeIf { it.isNotBlank() }
            ?.let { "Perusahaan: $it" }.orEmpty()
        val combined = listOf(companyLine, notes.ifBlank { null })
            .filterNotNull().filter { it.isNotBlank() }.joinToString("\n")
        binding.evalNotesText.visibility =
            if (combined.isBlank()) View.GONE else View.VISIBLE
        binding.evalNotesText.text = combined
    }

    /** Tombol aksi bawah: label & visibilitas menyesuaikan mode + status. */
    private fun renderActions(s: VerifyDetailState) {
        // Tombol kerja sama hanya untuk detail mentor + perusahaan yang SUDAH
        // diverifikasi prodi (perusahaan pending belum punya kerja sama berjalan).
        if (s.mode != MODE_MENTOR || s.company == null || !s.company.canManagePartnership) {
            binding.partnershipButton.visibility = View.GONE
        } else {
            val active = s.company.partnershipActive
            binding.partnershipButton.visibility = View.VISIBLE
            binding.partnershipButton.text = getString(
                if (active) R.string.prodi_partnership_remove
                else R.string.prodi_partnership_restore
            )
            binding.partnershipButton.setBackgroundResource(
                if (active) R.drawable.bg_button_outline_red
                else R.drawable.bg_button_outline_plum
            )
            binding.partnershipButton.setTextColor(
                ContextCompat.getColor(
                    this, if (active) R.color.chip_rejected_text else R.color.login_button
                )
            )
        }
        when (s.mode) {
            MODE_MENTOR -> {
                binding.actionGroup.visibility = View.VISIBLE
                val uid = s.mentor?.uid.orEmpty()
                val alreadyDone = !s.statusPending
                binding.acceptButton.isEnabled = uid.isNotBlank() && !alreadyDone
                binding.acceptButton.text = getString(R.string.prodi_verify_company)
                binding.rejectButton.visibility =
                    if (s.mentor?.accountStatus == SixternUser.ACCOUNT_PENDING) View.VISIBLE else View.GONE
            }
            MODE_EVALUATION -> {
                val pending = s.statusPending
                binding.actionGroup.visibility = if (pending) View.VISIBLE else View.GONE
                binding.acceptButton.text = getString(R.string.prodi_eval_save)
                binding.rejectButton.text = getString(R.string.prodi_eval_return)
                binding.rejectButton.visibility = View.VISIBLE
            }
            else -> {
                binding.actionGroup.visibility = View.VISIBLE
                val uid = s.user?.uid.orEmpty()
                val alreadyDone = !s.statusPending
                binding.acceptButton.isEnabled = uid.isNotBlank() && !alreadyDone
                binding.acceptButton.text = getString(R.string.participants_accept)
                binding.rejectButton.text = getString(R.string.participants_reject)
                binding.rejectButton.visibility = View.VISIBLE
            }
        }
    }

    private fun bulletRow(text: String): View {
        val row = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.TOP
            val p = android.widget.LinearLayout.LayoutParams(
                android.widget.LinearLayout.LayoutParams.MATCH_PARENT,
                android.widget.LinearLayout.LayoutParams.WRAP_CONTENT
            )
            p.topMargin = (6 * resources.displayMetrics.density).toInt()
            layoutParams = p
        }
        val dot = TextView(this).apply {
            setText("\u2022")
            setTextColor(getColor(R.color.login_button))
            textSize = 14f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
        }
        val body = TextView(this).apply {
            setText(text)
            setTextColor(getColor(R.color.login_text_primary))
            textSize = 13f
            val p = android.widget.LinearLayout.LayoutParams(
                0, android.widget.LinearLayout.LayoutParams.WRAP_CONTENT, 1f
            )
            p.marginStart = (8 * resources.displayMetrics.density).toInt()
            layoutParams = p
        }
        row.addView(dot)
        row.addView(body)
        return row
    }

    private fun onAccept() {
        val s = viewModel.state.value ?: return
        when (s.mode) {
            MODE_MENTOR -> {
                val uid = s.mentor?.uid.orEmpty()
                if (uid.isNotBlank()) viewModel.acceptMentor(uid, s.company?.id.orEmpty())
            }
            MODE_EVALUATION -> {
                val id = s.user?.uid.orEmpty()
                if (id.isBlank()) return
                val label = s.evaluation?.let {
                    if (it.mentorScore % 1.0 == 0.0) it.mentorScore.toInt().toString()
                    else it.mentorScore.toString()
                }.orEmpty()
                com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                    .setTitle(getString(R.string.prodi_eval_approve))
                    .setMessage(getString(R.string.prodi_eval_approve_msg, s.title, label))
                    .setPositiveButton(getString(R.string.prodi_eval_approve)) { _, _ ->
                        viewModel.approveEvaluation(id)
                    }
                    .setNegativeButton(getString(R.string.cancel), null)
                    .show()
            }
            else -> {
                val uid = s.user?.uid.orEmpty()
                if (uid.isNotBlank()) viewModel.acceptUser(uid)
            }
        }
    }

    /**
     * Hentikan / aktifkan kembali kerja sama perusahaan dari layar detail.
     * Perusahaan yang dihentikan tidak tampil di beranda mahasiswa.
     */
    private fun onPartnershipToggle() {
        val s = viewModel.state.value ?: return
        val company = s.company ?: return
        // Perusahaan yang belum diverifikasi prodi belum punya fitur ini.
        if (!company.canManagePartnership) return
        val active = company.partnershipActive
        val name = company.name.ifBlank { s.title }
        com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
            .setTitle(
                getString(
                    if (active) R.string.prodi_partnership_remove_title
                    else R.string.prodi_partnership_restore_title
                )
            )
            .setMessage(
                getString(
                    if (active) R.string.prodi_partnership_remove_msg
                    else R.string.prodi_partnership_restore_msg,
                    name
                )
            )
            .setPositiveButton(
                getString(
                    if (active) R.string.prodi_partnership_remove_yes
                    else R.string.prodi_partnership_restore_yes
                )
            ) { _, _ -> viewModel.setPartnership(!active) }
            .setNegativeButton(getString(R.string.cancel), null)
            .show()
    }

    private fun onReject() {
        val s = viewModel.state.value ?: return
        when (s.mode) {
            MODE_EVALUATION -> showReturnDialog(s)
            else -> {
                val uid = if (s.mode == MODE_MENTOR) s.mentor?.uid.orEmpty() else s.user?.uid.orEmpty()
                if (uid.isBlank()) return
                val name = s.title
                com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                    .setTitle(getString(R.string.participants_reject_title))
                    .setMessage(
                        if (s.mode == MODE_MENTOR) getString(R.string.prodi_reject_mentor_msg, name)
                        else getString(R.string.prodi_reject_user_msg, name)
                    )
                    .setPositiveButton(getString(R.string.participants_reject)) { _, _ ->
                        viewModel.rejectUser(uid, s.mode, s.company?.id.orEmpty())
                    }
                    .setNegativeButton(getString(R.string.cancel), null)
                    .show()
            }
        }
    }

    private fun showReturnDialog(s: VerifyDetailState) {
        val id = s.user?.uid.orEmpty()
        if (id.isBlank()) return
        val dialogView = layoutInflater.inflate(R.layout.dialog_reject_reason, null)
        val reasonInput = dialogView.findViewById<
            com.google.android.material.textfield.TextInputEditText
        >(R.id.rejectReasonInput)
        reasonInput.hint = getString(R.string.prodi_eval_return_hint)
        com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
            .setTitle(getString(R.string.prodi_eval_return_title))
            .setView(dialogView)
            .setPositiveButton(getString(R.string.prodi_eval_return)) { _, _ ->
                val reason = reasonInput.text?.toString().orEmpty()
                if (reason.isBlank()) {
                    Toast.makeText(
                        this, getString(R.string.prodi_eval_return_empty), Toast.LENGTH_SHORT
                    ).show()
                } else viewModel.returnEvaluation(id, reason)
            }
            .setNegativeButton(getString(R.string.cancel), null)
            .show()
    }

    /**
     * Buka rekap absensi mahasiswa (layar yang sama dengan sisi mentor) agar
     * prodi bisa memeriksa selfie tiap absensi masuk/pulang.
     */
    private fun openAttendanceReport() {
        val s = viewModel.state.value ?: return
        val uid = s.user?.uid.orEmpty()
        if (uid.isBlank()) return
        val intent = Intent(this, com.example.sixtern.ui.attendance.AttendanceReportActivity::class.java)
        intent.putExtra(
            com.example.sixtern.ui.attendance.AttendanceReportActivity.EXTRA_STUDENT_ID, uid
        )
        intent.putExtra(
            com.example.sixtern.ui.attendance.AttendanceReportActivity.EXTRA_STUDENT_NAME, s.title
        )
        startActivity(intent)
    }

    /** Buka surat permohonan (PDF Base64) via FileProvider + viewer eksternal. */
    private fun openLetter() {
        val dataUri = viewModel.state.value?.letterDataUri.orEmpty()
        try {
            val base64 = dataUri.substringAfter("base64,", "")
            if (base64.isBlank()) throw IllegalArgumentException("empty")
            val bytes = android.util.Base64.decode(base64, android.util.Base64.DEFAULT)
            val file = java.io.File(cacheDir, "surat_permohonan_${System.currentTimeMillis()}.pdf")
            file.writeBytes(bytes)
            val uri: Uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/pdf")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NO_HISTORY)
            }
            startActivity(intent)
        } catch (e: Exception) {
            Toast.makeText(
                this, getString(R.string.applicant_letter_open_error, e.message.orEmpty()),
                Toast.LENGTH_LONG
            ).show()
        }
    }

    companion object {
        const val EXTRA_MODE = "extra_mode"
        const val EXTRA_UID = "extra_uid"
        const val EXTRA_COMPANY_ID = "extra_company_id"
        const val MODE_STUDENT = "student"
        const val MODE_MENTOR = "mentor"
        const val MODE_EVALUATION = "evaluation"
    }
}
