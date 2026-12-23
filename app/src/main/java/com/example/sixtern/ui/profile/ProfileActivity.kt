package com.example.sixtern.ui.profile

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.sixtern.data.model.Company
import com.example.sixtern.data.model.SixternUser
import com.example.sixtern.data.repository.AuthRepository
import com.example.sixtern.R
import com.example.sixtern.databinding.ActivityProfileBinding
import com.example.sixtern.ui.auth.LoginActivity
import com.example.sixtern.ui.home.StudentNav
import com.example.sixtern.util.StatusBadge
import com.example.sixtern.util.setupPullToRefresh
import kotlinx.coroutines.launch

/** State profil: akun (mahasiswa/mentor) + perusahaan tempat magang bila ada. */
data class ProfileState(
    val user: SixternUser? = null,
    val company: Company? = null
)

class ProfileViewModel(
    private val repository: AuthRepository = AuthRepository()
) : ViewModel() {
    private val _state = MutableLiveData(ProfileState())
    val state: LiveData<ProfileState> = _state

    fun load(uid: String) {
        viewModelScope.launch {
            val user = try { repository.getUser(uid) } catch (e: Exception) { null }
            val companyId = user?.companyId?.takeIf { it.isNotBlank() }
            val company = if (companyId == null) {
                null
            } else {
                try {
                    repository.getCompanies().firstOrNull { it.id == companyId }
                } catch (e: Exception) {
                    null
                }
            }
            _state.value = ProfileState(user, company)
        }
    }

    fun logout() = repository.signOut()
}

class ProfileActivity : AppCompatActivity() {
    private lateinit var binding: ActivityProfileBinding
    private val viewModel: ProfileViewModel by viewModels()
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityProfileBinding.inflate(layoutInflater)
        setContentView(binding.root)
        val uid = intent.getStringExtra(LoginActivity.EXTRA_USER_ID).orEmpty()
        viewModel.load(uid)
<<<<<<< HEAD
        binding.profileNav.itemIconTintList = null
=======
>>>>>>> 031499244d3cc7cf41fb8b376d78aa6853a1e364
        StudentNav.setup(binding.profileNav, this, R.id.nav_profile, uid)
        viewModel.state.observe(this) { state ->
            binding.swipeRefresh.isRefreshing = false
            val user = state.user ?: return@observe
            renderProfile(user, state.company)
            // Akun yang belum disetujui prodi (menunggu atau ditolak) masih
            // boleh membuka Profil, tetapi nav lain tetap terkunci sama
            // seperti aturan di beranda.
            StudentNav.setup(
                binding.profileNav, this, R.id.nav_profile, uid,
                accountLimited = user.hasLimitedAccess
            )
        }
        binding.editProfileButton.setOnClickListener {
            val intent = Intent(this, StudentProfileEditActivity::class.java)
            intent.putExtra(LoginActivity.EXTRA_USER_ID, uid)
            startActivity(intent)
        }

        binding.logoutButton.setOnClickListener {
            viewModel.logout()
            val intent = Intent(this, LoginActivity::class.java)
            intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            startActivity(intent)
            finish()
        }
        binding.swipeRefresh.setupPullToRefresh {
            if (uid.isNotBlank()) viewModel.load(uid)
            else binding.swipeRefresh.isRefreshing = false
        }
    }

    /** Isi kartu identitas, Data Diri, dan Data Magang dengan semua data user. */
    private fun renderProfile(user: SixternUser, company: Company?) {
        // Kartu identitas (atas).
        binding.avatarText.text = user.name.firstOrNull()?.uppercase() ?: "S"
        binding.nameText.text = user.name.trim().ifBlank { "-" }
        binding.emailText.text = user.email.trim().ifBlank { "-" }
        binding.roleText.text = roleLabel(user.role)
        renderAccountBadge(user.accountStatus)
        // Akun yang belum disetujui prodi (menunggu ATAU ditolak) tetap bisa
        // memperbarui profil, jadi keduanya menampilkan keterangan yang sama
        // dengan teks berbeda sesuai statusnya.
        binding.accountPendingText.visibility =
            if (user.hasLimitedAccess) View.VISIBLE else View.GONE
        if (user.hasLimitedAccess) {
            val rejected = user.accountStatus == SixternUser.ACCOUNT_REJECTED
            binding.accountPendingText.setText(
                if (rejected) R.string.student_rejected_profile_notice
                else R.string.student_pending_profile_notice
            )
            binding.accountPendingText.setTextColor(
                ContextCompat.getColor(
                    this,
                    if (rejected) R.color.sixtern_alert_red else R.color.login_button
                )
            )
        }

        // Data Diri: identitas pendaftaran + semua field yang bisa diubah lewat
        // form Edit Profil (usia, nomor HP, bio, keahlian, portofolio, CV).
        // Nama & email tidak diulang di sini karena sudah ada di kartu identitas.
        binding.identityBox.removeAllViews()
        addRow(binding.identityBox, R.string.nim_hint, user.nim)
        addRow(
            binding.identityBox, R.string.profile_label_university,
            user.university.ifBlank { SixternUser.DEFAULT_UNIVERSITY }
        )
        addRow(
            binding.identityBox, R.string.profile_label_major,
            user.major.ifBlank { SixternUser.DEFAULT_MAJOR }
        )
        addRow(binding.identityBox, R.string.applicant_label_age, user.age)
        addRow(binding.identityBox, R.string.applicant_label_phone, user.phone)
        addRow(binding.identityBox, R.string.profile_label_bio, user.bio)
        addRow(
            binding.identityBox, R.string.profile_label_skills,
            user.skills.filter { it.isNotBlank() }.joinToString(", ")
        )
        addRow(binding.identityBox, R.string.profile_label_portfolio, user.portfolioUrl)
        addRow(binding.identityBox, R.string.profile_label_linkedin, user.linkedinUrl)
        addRow(
            binding.identityBox, R.string.profile_label_cv,
            getString(
                if (user.cvUrl.isBlank()) R.string.profile_value_missing
                else R.string.profile_value_uploaded
            )
        )

        // Data Magang: perusahaan, periode, status pengajuan, surat, alasan tolak.
        binding.internshipBox.removeAllViews()
        addRow(
            binding.internshipBox, R.string.profile_label_company,
            company?.name?.takeIf { it.isNotBlank() } ?: getString(R.string.no_company)
        )
        addRow(
            binding.internshipBox, R.string.profile_label_period,
            SixternUser.formatInternshipPeriod(user.internshipStartDate, user.internshipEndDate)
        )
        addRow(
            binding.internshipBox, R.string.profile_label_intern_status,
            internshipStatusLabel(user.internshipStatus)
        )
        addRow(
            binding.internshipBox, R.string.profile_label_letter,
            getString(
                if (user.applicationLetterUrl.isBlank()) R.string.profile_value_missing
                else R.string.profile_value_uploaded
            )
        )
        if (user.rejectionReason.isNotBlank()) {
            addRow(
                binding.internshipBox, R.string.applicant_rejection_reason_label,
                user.rejectionReason
            )
        }
    }

    /** Tambah satu baris label + nilai ke kartu data profil (kosong = "-"). */
    private fun addRow(container: LinearLayout, labelRes: Int, value: String?) {
        val row = layoutInflater.inflate(R.layout.item_profile_row, container, false)
        row.findViewById<TextView>(R.id.rowLabel).text = getString(labelRes)
        row.findViewById<TextView>(R.id.rowValue).text =
            value?.trim()?.takeIf { it.isNotBlank() } ?: "-"
        container.addView(row)
    }

    /** Badge status akun: terverifikasi (hijau), menunggu (navy), ditolak (merah). */
    private fun renderAccountBadge(status: String) {
        val textRes: Int
        val colorRes: Int
        when (status) {
            SixternUser.ACCOUNT_VERIFIED -> {
                textRes = R.string.profile_status_verified
                colorRes = R.color.sixtern_success_green
            }
            SixternUser.ACCOUNT_REJECTED -> {
                textRes = R.string.profile_status_rejected
                colorRes = R.color.sixtern_alert_red
            }
            else -> {
                textRes = R.string.profile_status_pending
                colorRes = R.color.login_button
            }
        }
        binding.accountStatusBadge.text = getString(textRes)
        // Latar gelap (hijau/navy/merah) memakai teks putih yang kontras.
        StatusBadge.apply(this, binding.accountStatusBadge, colorRes)
    }

    /** Nama peran untuk badge: Mahasiswa / Mentor / Prodi. */
    private fun roleLabel(role: String): String = when (role) {
        SixternUser.ROLE_MENTOR -> getString(R.string.profile_role_mentor)
        SixternUser.ROLE_PRODI -> getString(R.string.profile_role_prodi)
        else -> getString(R.string.profile_role_student)
    }

    /** Status pengajuan magang dengan bahasa mahasiswa. */
    private fun internshipStatusLabel(status: String): String = when (status) {
        SixternUser.STATUS_ACCEPTED -> getString(R.string.profile_status_accepted)
        SixternUser.STATUS_REJECTED -> getString(R.string.profile_status_rejected)
        else -> getString(R.string.profile_status_applied)
    }
}
