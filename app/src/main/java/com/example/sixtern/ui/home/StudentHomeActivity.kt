package com.example.sixtern.ui.home

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.sixtern.R
import com.example.sixtern.data.model.Attendance
import com.example.sixtern.data.model.Company
import com.example.sixtern.data.model.endTimeForToday
import com.example.sixtern.databinding.ActivityStudentHomeBinding
import com.example.sixtern.ui.auth.LoginActivity
import com.example.sixtern.ui.evaluation.EvaluationActivity
import com.example.sixtern.ui.logbook.LogbookActivity
import com.example.sixtern.ui.logbook.LogbookFormActivity
import com.example.sixtern.ui.profile.ProfileActivity
import com.example.sixtern.ui.profile.StudentProfileEditActivity
import com.example.sixtern.util.SelfieImage
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority

class StudentHomeActivity : AppCompatActivity() {

    private lateinit var binding: ActivityStudentHomeBinding
    private val viewModel: StudentHomeViewModel by viewModels()
    private lateinit var companyAdapter: CompanyPickAdapter

    /** Jenis absen yang menunggu hasil selfie (in/out). Null = tidak ada. */
    private var pendingAttendanceType: String? = null

    /** File selfie sementara di cache (diisi sebelum kamera dibuka). */
    private var pendingSelfieFile: java.io.File? = null

    /**
     * Hasil kamera untuk selfie absensi (ActivityResultContracts.TakePicture).
     * Tidak butuh izin CAMERA karena memakai aplikasi kamera sistem; file
     * ditulis ke cache internal lalu dibagikan lewat FileProvider.
     */
    private val selfieLauncher = registerForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { success ->
        val type = pendingAttendanceType ?: return@registerForActivityResult
        val file = pendingSelfieFile
        if (!success || file == null || !file.exists()) {
            pendingAttendanceType = null
            pendingSelfieFile = null
            file?.delete()
            Toast.makeText(
                this, getString(R.string.attendance_selfie_cancelled), Toast.LENGTH_LONG
            ).show()
            return@registerForActivityResult
        }
        val bitmap = SelfieImage.readPhoto(file)
        if (bitmap == null) {
            pendingAttendanceType = null
            pendingSelfieFile = null
            file.delete()
            Toast.makeText(
                this, getString(R.string.attendance_selfie_failed), Toast.LENGTH_LONG
            ).show()
            return@registerForActivityResult
        }
        showSelfieConfirmation(type, file, bitmap)
    }

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { granted ->
        if (granted.values.any { it }) {
            fetchLocation()
        } else {
            Toast.makeText(this, getString(R.string.location_denied), Toast.LENGTH_LONG).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityStudentHomeBinding.inflate(layoutInflater)
        setContentView(binding.root)
        companyAdapter = CompanyPickAdapter { company -> openCompanyDetail(company) }
        binding.companyRecycler.layoutManager = LinearLayoutManager(this)
        binding.companyRecycler.adapter = companyAdapter
        val uid = intent.getStringExtra(LoginActivity.EXTRA_USER_ID).orEmpty()
        val name = intent.getStringExtra(LoginActivity.EXTRA_USER_NAME).orEmpty()
        // Sapaan awal (optimistis) dari intent; setelah data user tiba, nama
        // dirender ulang oleh renderIdentity() dari Firestore.
        binding.greetingText.text = if (name.isBlank()) {
            getString(R.string.student_home_greeting_fallback)
        } else {
            getString(R.string.student_home_greeting, name)
        }
        viewModel.load(uid)
        requestLocation()
<<<<<<< HEAD
        binding.homeMenuBar.itemIconTintList = null
=======
>>>>>>> 031499244d3cc7cf41fb8b376d78aa6853a1e364
        // Setup nav diperbarui tiap kali state/notice berubah agar data notif terbaru diteruskan.
        fun refreshNav() {
            val state = viewModel.state.value
            val notice = viewModel.applicationNotice.value
            val companyId = if (state is HomeUiState.Loaded) state.user.companyId.orEmpty() else ""
            val notifStatus = notice?.let {
                if (it.accepted) com.example.sixtern.data.model.SixternUser.STATUS_ACCEPTED
                else com.example.sixtern.data.model.SixternUser.STATUS_REJECTED
            } ?: if ((state as? HomeUiState.Loaded)?.user?.companyId.isNullOrBlank()) ""
                else com.example.sixtern.data.model.SixternUser.STATUS_PENDING
            val notifCompanyName = notice?.companyName
                ?: (state as? HomeUiState.Loaded)?.company?.name.orEmpty()
            val notifReason = notice?.reason.orEmpty()
            // Menunggu verifikasi ATAU ditolak prodi: keduanya mode terbatas
            // (hanya Beranda & Profil yang boleh dibuka).
            val accountLimited = state is HomeUiState.PendingVerification
            StudentNav.setup(
                binding.homeMenuBar, this, R.id.nav_home, uid, companyId,
                notifStatus, notifCompanyName, notifReason,
                accountLimited = accountLimited
            )
        }
        viewModel.state.observe(this) { refreshNav() }
        viewModel.applicationNotice.observe(this) { refreshNav() }
        StudentNav.setup(binding.homeMenuBar, this, R.id.nav_home, uid)
        // Pull-to-refresh: muat ulang data + lokasi GPS.
        binding.swipeRefresh.setColorSchemeColors(
            androidx.core.content.ContextCompat.getColor(this, R.color.sixtern_navy)
        )
        binding.swipeRefresh.setOnRefreshListener {
            val refreshUid = currentUid()
            if (refreshUid.isNotBlank()) {
                viewModel.load(refreshUid, forceServer = true)
                requestLocation(force = true)
            } else {
                binding.swipeRefresh.isRefreshing = false
            }
        }
        binding.pendingEditProfileButton.setOnClickListener {
            val intent = Intent(this, StudentProfileEditActivity::class.java)
            intent.putExtra(LoginActivity.EXTRA_USER_ID, currentUid())
            startActivity(intent)
        }
        binding.quickLogbook.setOnClickListener {
            val intent = Intent(this, LogbookActivity::class.java)
            intent.putExtra(LoginActivity.EXTRA_USER_ID, currentUid())
            intent.putExtra(LogbookActivity.EXTRA_COMPANY_ID, currentCompanyId())
            startActivity(intent)
        }
        binding.quickEval.setOnClickListener {
            val intent = Intent(this, EvaluationActivity::class.java)
            intent.putExtra(LoginActivity.EXTRA_USER_ID, currentUid())
            startActivity(intent)
        }
        binding.quickProfile.setOnClickListener {
            val intent = Intent(this, ProfileActivity::class.java)
            intent.putExtra(LoginActivity.EXTRA_USER_ID, currentUid())
            startActivity(intent)
        }
        binding.checkInButton.setOnClickListener {
            doAttendance(Attendance.TYPE_IN)
        }
        binding.checkOutButton.setOnClickListener {
            doAttendance(Attendance.TYPE_OUT)
        }
        binding.retryCompaniesButton.setOnClickListener {
            val uid = currentUid()
            if (uid.isNotBlank()) viewModel.load(uid, forceServer = true)
        }
        viewModel.state.observe(this) { state ->
            when (state) {
                is HomeUiState.Idle -> Unit
                is HomeUiState.Loading -> binding.loadingBar.visibility = View.VISIBLE
                is HomeUiState.PendingVerification -> {
                    binding.loadingBar.visibility = View.GONE
                    renderPendingVerification(state.user, state.rejected)
                }
                is HomeUiState.Loaded -> {
                    binding.loadingBar.visibility = View.GONE
                    binding.swipeRefresh.isRefreshing = false
                    renderLoaded(state)
                    // GPS kadang kalah cepat dari loadData: setiap data segar
                    // tiba dan lokasi masih kosong, paksa fetch ulang agar
                    // radius + tombol absen langsung terisi tanpa pindah layar.
                    if (state.currentLat == null || state.currentLng == null) {
                        requestLocation(force = true)
                    }
                }
                is HomeUiState.Error -> {
                    binding.loadingBar.visibility = View.GONE
                    binding.swipeRefresh.isRefreshing = false
                    Toast.makeText(this, state.message, Toast.LENGTH_LONG).show()
                }
            }
        }
        viewModel.attendanceResult.observe(this) { attendance ->
            if (attendance != null) {
                val message = if (attendance.isValid) {
                    getString(R.string.attendance_valid, attendance.type)
                } else {
                    getString(R.string.attendance_outside)
                }
                Toast.makeText(this, message, Toast.LENGTH_LONG).show()
                viewModel.clearAttendanceResult()
            }
        }
        viewModel.attendanceError.observe(this) { error ->
            if (error != null) {
                Toast.makeText(this, error, Toast.LENGTH_LONG).show()
                viewModel.clearAttendanceError()
            }
        }
        // Status loading tombol absen: kunci kedua tombol + ganti teks yang
        // terlihat menjadi "Menyimpan…" selama recordAttendance berjalan.
        viewModel.isRecordingAttendance.observe(this) { recording ->
            val saving = recording == true
            if (saving) {
                if (binding.checkInButton.visibility == View.VISIBLE) {
                    binding.checkInButton.tag = binding.checkInButton.text
                }
                if (binding.checkOutButton.visibility == View.VISIBLE) {
                    binding.checkOutButton.tag = binding.checkOutButton.text
                }
                if (binding.checkInButton.visibility == View.VISIBLE) {
                    binding.checkInButton.text = getString(R.string.attendance_saving)
                }
                if (binding.checkOutButton.visibility == View.VISIBLE) {
                    binding.checkOutButton.text = getString(R.string.attendance_saving)
                }
            } else {
                (binding.checkInButton.tag as? CharSequence)?.let {
                    binding.checkInButton.text = it
                }
                (binding.checkOutButton.tag as? CharSequence)?.let {
                    binding.checkOutButton.text = it
                }
                binding.checkInButton.tag = null
                binding.checkOutButton.tag = null
            }
            applyAttendanceButtonsEnabled()
        }
        viewModel.joinResult.observe(this) { name ->
            if (name != null) {
                Toast.makeText(
                    this,
                    getString(R.string.choose_company_joined, name.ifBlank { "perusahaan" }),
                    Toast.LENGTH_LONG
                ).show()
                viewModel.clearJoinResult()
            }
        }
        viewModel.joining.observe(this) { joining ->
            binding.joiningBar.visibility = if (joining) View.VISIBLE else View.GONE
        }

        viewModel.applicationNotice.observe(this) { renderNoticeBadge() }
        // Badge ikut berubah saat mentor mereview logbook (realtime).
        viewModel.reviewNotice.observe(this) { renderNoticeBadge() }

        viewModel.applicationNotice.observe(this) { notice ->
            // Badge dihitung gabungan pengajuan + hasil review (realtime).
            renderNoticeBadge()

            if (notice == null) {
                binding.applicationNoticeCard.visibility = View.GONE
                return@observe
            }
            binding.applicationNoticeCard.visibility = View.VISIBLE
            if (notice.accepted) {
                binding.applicationNoticeCard.setBackgroundResource(R.drawable.bg_notice_accepted)
                binding.noticeIcon.text = "✓"
                binding.noticeTitle.text = getString(R.string.notice_accepted_title)
                binding.noticeBody.text = getString(R.string.notice_accepted_body, notice.companyName)
                binding.noticeReason.visibility = View.GONE
            } else {
                binding.applicationNoticeCard.setBackgroundResource(R.drawable.bg_notice_rejected)
                binding.noticeIcon.text = "✗"
                binding.noticeTitle.text = getString(R.string.notice_rejected_title)
                binding.noticeBody.text = getString(R.string.notice_rejected_body, notice.companyName)
                if (notice.reason.isNotBlank()) {
                    binding.noticeReason.visibility = View.VISIBLE
                    binding.noticeReason.text = getString(R.string.notice_rejected_reason, notice.reason)
                } else {
                    binding.noticeReason.visibility = View.GONE
                }
            }
        }
    }

    /**
     * Badge tab Notifikasi: muncul bila ada pengajuan ATAU hasil review
     * logbook yang belum dilihat (diubah setelah terakhir buka notifikasi).
     */
    private fun renderNoticeBadge() {
        val seenAt =
            com.example.sixtern.util.NotificationPrefs.getSeenAt(this, currentUid())
        val notice = viewModel.applicationNotice.value
        val review = viewModel.reviewNotice.value
        val unseen = (notice != null && notice.statusUpdatedAt > seenAt) ||
            (review != null && review.reviewedAt > seenAt)
        StudentNav.setBadge(binding.homeMenuBar, if (unseen) 1 else 0)
    }

    override fun onResume() {
        super.onResume()
        // Kembali dari layar lain: muat ulang data + lokasi agar kartu absensi
        // (radius, jam, tombol) selalu segar tanpa reload manual.
        val uid = currentUid()
        if (uid.isNotBlank()) {
            viewModel.load(uid)
            requestLocation()
        }
    }

    private fun currentUid(): String =
        intent.getStringExtra(LoginActivity.EXTRA_USER_ID).orEmpty()

    private fun currentCompanyId(): String {
        val state = viewModel.state.value
        return if (state is HomeUiState.Loaded) state.user.companyId.orEmpty() else ""
    }

    private fun renderLoaded(state: HomeUiState.Loaded) {
        // Keluar dari mode pending (mis. setelah diverifikasi prodi tanpa login ulang)
        // -> pastikan grup pending disembunyikan lagi.
        binding.verificationGroup.visibility = View.GONE
        val user = state.user
        renderIdentity(user)
        renderInternshipProgress(state)
        if (state.hasCompany) {
            // MODE 1: sudah magang -> dashboard penuh.
            binding.dashboardGroup.visibility = View.VISIBLE
            binding.companyPickerGroup.visibility = View.GONE
            renderDashboard(state)
        } else {
            // MODE 2: belum memilih -> daftar perusahaan yang bisa dipilih.
            binding.dashboardGroup.visibility = View.GONE
            binding.companyPickerGroup.visibility = View.VISIBLE
            companyAdapter.submitList(state.availableCompanies)
            val isEmpty = state.availableCompanies.isEmpty()
            binding.companyEmptyCard.visibility = if (isEmpty) View.VISIBLE else View.GONE
            binding.companyRecycler.visibility = if (isEmpty) View.GONE else View.VISIBLE
            // Pesan error load daftar ikut tampil di kartu kosong bila ada.
            // Bila semua perusahaan masih menunggu verifikasi prodi, jelaskan
            // agar mahasiswa tidak mengira aplikasinya kosong.
            if (isEmpty) {
                binding.companyEmptyText.text = when {
                    !state.companiesError.isNullOrBlank() -> state.companiesError
                    state.unverifiedCompanies > 0 -> getString(R.string.choose_company_pending_only)
                    state.inactiveCompanies > 0 -> getString(R.string.choose_company_all_inactive)
                    else -> getString(R.string.choose_company_empty)
                }
            } else {
                binding.companyEmptyText.text = getString(R.string.choose_company_empty)
            }
        }
    }

    /**
     * Isi kartu sapaan: avatar inisial, NIM, dan identitas kampus/prodi.
     * Dipakai mode dashboard (Loaded) DAN mode menunggu verifikasi prodi,
     * sehingga NIM dari pendaftaran tidak lagi tampil "-" saat akun pending.
     */
    private fun renderIdentity(user: com.example.sixtern.data.model.SixternUser) {
        val name = user.name.trim().ifBlank {
            intent.getStringExtra(LoginActivity.EXTRA_USER_NAME).orEmpty()
        }
        // Nama pada kartu sapaan SELALU dirender dari data user (bukan hanya dari
        // extra intent). Intent dari bottom nav hanya membawa uid, sehingga
        // sebelumnya nama hilang setiap kali kembali ke beranda dari layar lain.
        binding.greetingText.text = if (name.isBlank()) {
            getString(R.string.student_home_greeting_fallback)
        } else {
            getString(R.string.student_home_greeting, name)
        }
        binding.avatarText.text = name.firstOrNull()?.uppercase() ?: "S"
        // NIM diisi saat pendaftaran; kosong/null = memang belum ada.
        binding.nimText.text = user.nim?.trim()?.takeIf { it.isNotBlank() } ?: "-"
        // Universitas di baris pertama, jurusan di baris bawahnya (view terpisah).
        val campus = user.university.trim().ifBlank {
            com.example.sixtern.data.model.SixternUser.DEFAULT_UNIVERSITY
        }
        val program = user.major.trim().ifBlank {
            com.example.sixtern.data.model.SixternUser.DEFAULT_MAJOR
        }
        binding.universityText.text = campus
        binding.majorText.text = program
    }

    /**
     * Kartu status akun untuk mahasiswa yang belum disetujui prodi:
     * - masih menunggu verifikasi: ikon jam + teks menunggu verifikasi;
     * - sudah DITOLAK prodi: ikon peringatan merah + teks penolakan.
     * Keduanya tetap bisa melengkapi profil (mode terbatas); pemilihan tempat
     * magang, logbook, dan nilai baru terbuka setelah prodi menyetujui.
     */
    private fun renderPendingVerification(
        user: com.example.sixtern.data.model.SixternUser,
        rejected: Boolean
    ) {
        // Kartu sapaan (nama, avatar, NIM, kampus, prodi) dirender dari data user
        // lewat satu pintu yang sama seperti mode dashboard.
        renderIdentity(user)
        binding.dashboardGroup.visibility = View.GONE
        binding.companyPickerGroup.visibility = View.GONE
        binding.applicationNoticeCard.visibility = View.GONE
        binding.internshipProgressGroup.visibility = View.GONE
        binding.verificationGroup.visibility = View.VISIBLE

        val iconRes: Int
        val accentRes: Int
        val title: String
        val messageRes: Int
        if (rejected) {
            iconRes = R.drawable.ic_prodi_pending
            accentRes = R.color.sixtern_alert_red
            title = getString(R.string.student_rejected_title)
            messageRes = R.string.student_rejected_message
        } else {
            iconRes = R.drawable.ic_nav_clock
            accentRes = R.color.login_button
            title = getString(R.string.student_pending_title)
            messageRes = R.string.student_pending_message
        }
        val accent = ContextCompat.getColor(this, accentRes)
        binding.verificationIcon.setImageResource(iconRes)
        binding.verificationIcon.imageTintList =
            android.content.res.ColorStateList.valueOf(accent)
        binding.verificationIcon.contentDescription = title
        binding.verificationTitle.text = title
        binding.verificationTitle.setTextColor(accent)
        binding.verificationMessage.setText(messageRes)
        // Akun ditolak: tombol tetap membuka form edit profil dengan label
        // "Perbarui Profil" karena profilnya sudah pernah diisi.
        binding.pendingEditProfileButton.setText(
            if (rejected) R.string.student_rejected_edit_profile
            else R.string.student_pending_edit_profile
        )
    }

    /**
     * Progres magang di bawah kartu sapaan: ProgressBar + teks "Hari ke-X
     * dari Y hari (Z%)" dari tanggal masuk - tanggal selesai pengajuan.
     *
     * Progres HANYA berjalan setelah pengajuan DITERIMA mentor. Selama status
     * masih pending (atau ditolak) yang ditampilkan hanya status pengajuan,
     * sehingga periode yang diusulkan tidak tampak seolah magang sudah mulai.
     */
    private fun renderInternshipProgress(state: HomeUiState.Loaded) {
        val user = state.user
        val companyName = state.company?.name?.takeIf { it.isNotBlank() }
            ?: getString(R.string.internship_progress_company_fallback)

        // Belum diterima mentor: status pengajuan, bukan progres berjalan.
        if (user.internshipStatus != com.example.sixtern.data.model.SixternUser.STATUS_ACCEPTED) {
            if (user.companyId.isNullOrBlank()) {
                binding.internshipProgressGroup.visibility = View.GONE
                return
            }
            binding.internshipProgressGroup.visibility = View.VISIBLE
            binding.internshipProgressBar.visibility = View.GONE
            binding.internshipProgressTitle.text = getString(R.string.internship_progress_status_title)
            if (user.internshipStatus == com.example.sixtern.data.model.SixternUser.STATUS_REJECTED) {
                binding.internshipProgressText.text = getString(
                    R.string.internship_progress_rejected, companyName
                )
                binding.internshipProgressText.setTextColor(
                    ContextCompat.getColor(this, R.color.chip_rejected_bg)
                )
            } else {
                binding.internshipProgressText.text = getString(
                    R.string.internship_progress_pending, companyName
                )
                binding.internshipProgressText.setTextColor(
                    ContextCompat.getColor(this, R.color.login_button)
                )
            }
            return
        }

        val (elapsed, total, percent) =
            com.example.sixtern.data.model.SixternUser.internshipProgress(
                user.internshipStartDate, user.internshipEndDate
            )
        if (total <= 0) {
            binding.internshipProgressGroup.visibility = View.GONE
            return
        }
        binding.internshipProgressGroup.visibility = View.VISIBLE
        binding.internshipProgressBar.visibility = View.VISIBLE
        binding.internshipProgressBar.progress = percent
        binding.internshipProgressTitle.text = getString(R.string.internship_progress_title)
        binding.internshipProgressText.setTextColor(
            ContextCompat.getColor(this, R.color.sixtern_green_deep)
        )
        val today = System.currentTimeMillis()
        val parser = java.text.SimpleDateFormat(
            com.example.sixtern.data.model.SixternUser.DATE_PATTERN, java.util.Locale.US
        )
        val startMillis = runCatching { parser.parse(user.internshipStartDate)?.time ?: 0L }.getOrDefault(0L)
        val endMillis = runCatching { parser.parse(user.internshipEndDate)?.time ?: 0L }.getOrDefault(0L)
        binding.internshipProgressText.text = when {
            today < startMillis -> getString(
                R.string.internship_progress_not_started,
                com.example.sixtern.data.model.SixternUser.formatInternshipDate(user.internshipStartDate)
            )
            today > endMillis -> getString(R.string.internship_progress_finished, total)
            else -> getString(R.string.internship_progress_days, elapsed, total, percent)
        }
    }

    private fun renderDashboard(state: HomeUiState.Loaded) {
        val company = state.company
        if (company != null) {
            binding.companyText.text = company.name
            binding.scheduleText.text = company.startTime + " sampai " + company.endTime
        } else {
            binding.companyText.text = getString(R.string.no_company)
            binding.scheduleText.text = "-"
        }
        renderDailyLogbookBadge(state)
        binding.attendanceCountText.text = state.attendanceCount.toString()
        binding.attendancePercentText.text = if (state.attendancePercent != null) {
            getString(R.string.stat_attendance_value, state.attendancePercent)
        } else {
            "-"
        }
        val score = state.evaluation?.mentorScore
        binding.mentorScoreText.text = if (score != null) score.toString() else "-"

        // Baris tanggal hari ini (kolom 1) + jam masuk-pulang (kolom 2).
        val dateFmt = java.text.SimpleDateFormat("EEEE, dd MMM", java.util.Locale("id"))
        binding.todayDateText.text = dateFmt.format(java.util.Date())
        val timeFmt = java.text.SimpleDateFormat("HH:mm", java.util.Locale("id"))
        val inTime = state.todayCheckIn?.timestamp?.toDate()?.let { timeFmt.format(it) }
        val outTime = state.todayCheckOut?.timestamp?.toDate()?.let { timeFmt.format(it) }
        binding.todayTimesText.text = when {
            inTime != null && outTime != null -> "$inTime sampai $outTime"
            inTime != null -> inTime
            else -> getString(R.string.attendance_not_yet)
        }

        // Tombol bergantian: belum masuk -> Masuk; sudah masuk -> Pulang;
        // sudah keduanya -> teks "absensi selesai".
        val hasIn = state.todayCheckIn != null
        val hasOut = state.todayCheckOut != null
        when {
            hasIn && hasOut -> {
                binding.checkInButton.visibility = View.GONE
                binding.checkOutButton.visibility = View.GONE
                binding.attendanceDoneText.visibility = View.VISIBLE
            }
            hasIn -> {
                binding.checkInButton.visibility = View.GONE
                binding.checkOutButton.visibility = View.VISIBLE
                binding.attendanceDoneText.visibility = View.GONE
            }
            else -> {
                binding.checkInButton.visibility = View.VISIBLE
                binding.checkOutButton.visibility = View.GONE
                binding.attendanceDoneText.visibility = View.GONE
            }
        }

        when (state.insideRadius) {
            true -> {
                binding.radiusDot.setBackgroundResource(R.drawable.bg_dot_green)
                binding.radiusStatus.text = getString(R.string.inside_radius)
                binding.radiusStatus.setTextColor(ContextCompat.getColor(this, R.color.sixtern_success_green))
            }
            false -> {
                binding.radiusDot.setBackgroundResource(R.drawable.bg_dot_plum)
                binding.radiusStatus.text = getString(R.string.outside_radius)
                binding.radiusStatus.setTextColor(ContextCompat.getColor(this, R.color.login_button))
            }
            null -> {
                binding.radiusDot.setBackgroundResource(R.drawable.bg_dot_grey)
                binding.radiusStatus.text = getString(R.string.checking_radius)
                binding.radiusStatus.setTextColor(ContextCompat.getColor(this, R.color.login_text_secondary))
            }
        }
        val hasLocation = state.currentLat != null && state.currentLng != null
        applyAttendanceButtonsEnabled(hasLocation)
    }

    /**
     * Enable tombol absen: butuh lokasi GPS DAN tidak sedang menyimpan.
     * Dipanggil dari renderDashboard (lokasi berubah) dan dari observer
     * isRecordingAttendance (status loading berubah).
     */
    private fun applyAttendanceButtonsEnabled(hasLocation: Boolean? = null) {
        val state = viewModel.state.value
        val located = hasLocation
            ?: ((state as? HomeUiState.Loaded)?.currentLat != null &&
                (state as? HomeUiState.Loaded)?.currentLng != null)
        val recording = viewModel.isRecordingAttendance.value == true
        val enabled = located && !recording
        binding.checkInButton.isEnabled = enabled
        binding.checkOutButton.isEnabled = enabled
    }

    /**
     * Badge shortcut logbook harian di bawah kartu absensi: tampil bila belum
     * isi logbook hari ini (status OPEN/MISSED). Klik -> halaman buat logbook.
     * Batas pengisian = jam pulang kerja hari ini dari jadwal perusahaan.
     */
    private fun renderDailyLogbookBadge(state: HomeUiState.Loaded) {
        val company = state.company
        if (company == null) {
            binding.dailyLogbookCard.visibility = View.GONE
            return
        }
        val limit = company.endTimeForToday()
        val status = com.example.sixtern.data.model.dailyLogbookStatus(
            hasLogbookToday = state.logbookDoneToday,
            endTimeToday = limit
        )
        when (status) {
            com.example.sixtern.data.model.DailyLogbookStatus.DONE -> {
                binding.dailyLogbookCard.visibility = View.GONE
            }
            com.example.sixtern.data.model.DailyLogbookStatus.OPEN -> {
                binding.dailyLogbookCard.visibility = View.VISIBLE
                binding.dailyLogbookStatus.text =
                    getString(R.string.daily_logbook_open, limit)
                binding.dailyLogbookCard.setOnClickListener { openLogbookForm() }
            }
            com.example.sixtern.data.model.DailyLogbookStatus.MISSED -> {
                binding.dailyLogbookCard.visibility = View.VISIBLE
                binding.dailyLogbookStatus.text =
                    getString(R.string.daily_logbook_missed, limit)
                // Batas lewat: tetap bisa dibuka, tapi beri tahu dulu.
                binding.dailyLogbookCard.setOnClickListener {
                    Toast.makeText(
                        this,
                        getString(R.string.daily_logbook_expired_toast, limit),
                        Toast.LENGTH_LONG
                    ).show()
                    openLogbookForm()
                }
            }
        }
    }

    /** Buka halaman buat logbook (form baru, bukan daftar). */
    private fun openLogbookForm() {
        val intent = Intent(this, LogbookFormActivity::class.java)
        intent.putExtra(LoginActivity.EXTRA_USER_ID, currentUid())
        intent.putExtra(LogbookActivity.EXTRA_COMPANY_ID, currentCompanyId())
        startActivity(intent)
    }

    private val companyDetailLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        // Kembali dari detail setelah mengajukan -> muat ulang beranda (Mode 1).
        if (result.resultCode == RESULT_OK) {
            val uid = currentUid()
            if (uid.isNotBlank()) viewModel.load(uid)
        }
    }

    /** Klik kartu perusahaan -> buka halaman detail + ajukan dari sana. */
    private fun openCompanyDetail(company: Company) {
        val intent = Intent(this, CompanyDetailActivity::class.java)
        intent.putExtra(LoginActivity.EXTRA_USER_ID, currentUid())
        intent.putExtra(CompanyDetailActivity.EXTRA_COMPANY_ID, company.id)
        companyDetailLauncher.launch(intent)
    }

    /**
     * Jika mahasiswa di luar radius, tampilkan dialog konfirmasi dulu.
     * Absen tetap tersimpan dengan isValid = false setelah dikonfirmasi.
     * Setelah dikonfirmasi (atau langsung bila di dalam radius), kamera
     * dibuka untuk mengambil selfie absensi.
     */
    private fun doAttendance(type: String) {
        // Cegah ketuk ganda saat simpan sebelumnya belum selesai.
        if (viewModel.isRecordingAttendance.value == true) return
        val state = viewModel.state.value
        val insideRadius = (state as? HomeUiState.Loaded)?.insideRadius
        if (insideRadius == false) {
            val typeLabel = if (type == Attendance.TYPE_IN)
                getString(R.string.check_in) else getString(R.string.check_out)
            com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                .setTitle(getString(R.string.attendance_outside_radius_title))
                .setMessage(getString(R.string.attendance_outside_radius_msg, typeLabel))
                .setPositiveButton(getString(R.string.attendance_outside_radius_confirm)) { _, _ ->
                    launchSelfie(type)
                }
                .setNegativeButton(getString(R.string.cancel), null)
                .show()
        } else {
            launchSelfie(type)
        }
    }

    /**
     * Buka aplikasi kamera untuk selfie absensi. Foto ditulis ke cache internal
     * dan dibagikan lewat FileProvider (tidak perlu izin CAMERA maupun storage).
     */
    private fun launchSelfie(type: String) {
        val file = java.io.File(cacheDir, "selfie_absensi_${System.currentTimeMillis()}.jpg")
        try {
            val uri: Uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
            pendingAttendanceType = type
            pendingSelfieFile = file
            selfieLauncher.launch(uri)
        } catch (e: Exception) {
            pendingAttendanceType = null
            pendingSelfieFile = null
            file.delete()
            Toast.makeText(
                this, getString(R.string.attendance_selfie_no_camera), Toast.LENGTH_LONG
            ).show()
        }
    }

    /**
     * Dialog konfirmasi selfie: preview foto + tombol "Ambil Ulang" /
     * "Simpan Absensi". Absensi baru disimpan setelah mahasiswa menyetujui
     * selfie-nya, sehingga wajah yang tampil di sisi mentor & prodi jelas.
     */
    private fun showSelfieConfirmation(
        type: String,
        file: java.io.File,
        bitmap: android.graphics.Bitmap
    ) {
        val dialogView = layoutInflater.inflate(R.layout.dialog_selfie_preview, null)
        dialogView.findViewById<android.widget.ImageView>(R.id.selfiePreview)
            .setImageBitmap(bitmap)
        dialogView.findViewById<android.widget.TextView>(R.id.selfiePreviewCaption).text =
            getString(
                R.string.attendance_selfie_confirm_msg
            )
        val dialog = com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
            .setTitle(getString(R.string.attendance_selfie_confirm_title))
            .setView(dialogView)
            .setCancelable(false)
            .setPositiveButton(getString(R.string.attendance_selfie_save)) { _, _ ->
                pendingAttendanceType = null
                pendingSelfieFile = null
                val photoDataUri = SelfieImage.encode(bitmap)
                file.delete()
                viewModel.recordAttendance(type, photoDataUri)
            }
            .setNeutralButton(getString(R.string.attendance_selfie_retake), null)
            .setNegativeButton(getString(R.string.cancel)) { _, _ ->
                pendingAttendanceType = null
                pendingSelfieFile = null
                file.delete()
            }
            .create()
        dialog.setOnShowListener {
            // Tombol "Ambil Ulang" menutup dialog lalu membuka kamera lagi.
            dialog.getButton(android.content.DialogInterface.BUTTON_NEUTRAL)
                .setOnClickListener {
                    dialog.dismiss()
                    file.delete()
                    launchSelfie(type)
                }
        }
        dialog.show()
    }

    /** Throttle fetch GPS: terakhir kali lokasi diminta (epoch millis). */
    private var lastLocationRequestAt: Long = 0

    /**
     * Minta lokasi GPS. `force = true` melewati throttle 10 detik — dipakai
     * untuk buka pertama kali, retry saat lokasi null, dan pull-to-refresh.
     */
    private fun requestLocation(force: Boolean = false) {
        // Buka pertama kali: onCreate + observer Loaded memanggil berurutan
        // dalam <10 dtk sehingga panggilan kedua (yang paling penting, karena
        // data company sudah ada) dulu selalu dibuang throttle. Flag force
        // memastikan pemanggilan kedua tetap jalan.
        val now = System.currentTimeMillis()
        if (!force && now - lastLocationRequestAt < 10_000) return
        lastLocationRequestAt = now
        val fine = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
        val coarse = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION)
        if (fine == PackageManager.PERMISSION_GRANTED || coarse == PackageManager.PERMISSION_GRANTED) {
            fetchLocation()
        } else {
            permissionLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
        }
    }

    private fun fetchLocation() {
        try {
            val client = LocationServices.getFusedLocationProviderClient(this)
            client.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, null)
                .addOnSuccessListener { location ->
                    if (location != null) {
                        viewModel.updateLocation(location.latitude, location.longitude)
                    } else {
                        // Lokasi null (GPS dingin): coba lastLocation sebagai
                        // fallback agar radius tidak selamanya "memeriksa...".
                        client.lastLocation.addOnSuccessListener { last ->
                            if (last != null) {
                                viewModel.updateLocation(last.latitude, last.longitude)
                            }
                        }
                    }
                }
        } catch (e: SecurityException) {
            Toast.makeText(this, getString(R.string.location_denied), Toast.LENGTH_SHORT).show()
        }
    }
}
