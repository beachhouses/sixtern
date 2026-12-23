package com.example.sixtern.ui.prodi

import android.content.Intent
import android.graphics.BitmapFactory
import android.os.Bundle
import android.util.Base64
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import android.widget.Toast
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.example.sixtern.R
import com.example.sixtern.data.model.Company
import com.example.sixtern.data.model.Evaluation
import com.example.sixtern.data.model.SixternUser
import com.example.sixtern.data.model.StudentVerification
import com.example.sixtern.data.model.studentVerifications
import com.example.sixtern.data.repository.AuthRepository
import com.example.sixtern.databinding.ActivityProdiVerificationBinding
import com.example.sixtern.databinding.ItemVerifyMentorBinding
import com.example.sixtern.databinding.ItemVerifyUserBinding
import com.example.sixtern.ui.auth.LoginActivity
import com.example.sixtern.util.StatusBadge
import com.example.sixtern.util.setupPullToRefresh
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

// ===================== Adapter: verifikasi user (klik -> detail) =====================

class VerifyUserAdapter(
    private val onAccept: (StudentVerification) -> Unit,
    private val onReject: (StudentVerification) -> Unit,
    private val onItemClick: (StudentVerification) -> Unit = {}
) : ListAdapter<StudentVerification, VerifyUserAdapter.ViewHolder>(DIFF) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = ViewHolder(
        ItemVerifyUserBinding.inflate(LayoutInflater.from(parent.context), parent, false)
    )

    override fun onBindViewHolder(holder: ViewHolder, position: Int) =
        holder.bind(getItem(position), onAccept, onReject, onItemClick)

    class ViewHolder(private val binding: ItemVerifyUserBinding) :
        RecyclerView.ViewHolder(binding.root) {

        fun bind(
            item: StudentVerification,
            onAccept: (StudentVerification) -> Unit,
            onReject: (StudentVerification) -> Unit,
            onItemClick: (StudentVerification) -> Unit
        ) {
            val user = item.user
            binding.verifyAvatar.text = user.name.firstOrNull()?.uppercase() ?: "?"
            binding.verifyName.text = user.name.ifBlank { "-" }
            val nim = user.nim?.takeIf { it.isNotBlank() }
            binding.verifyDetail.text = listOfNotNull(nim, user.email.takeIf { it.isNotBlank() })
                .joinToString(" \u2022 ").ifBlank { "-" }

            val context = binding.root.context
            // Tempat magang hanya tampil bila mahasiswa sudah memilikinya;
            // mahasiswa tanpa perusahaan tidak menampilkan baris kosong.
            val companyName = item.companyName.trim()
            if (companyName.isEmpty()) {
                binding.verifyCompany.visibility = View.GONE
            } else {
                binding.verifyCompany.visibility = View.VISIBLE
                binding.verifyCompany.text =
                    context.getString(R.string.prodi_student_company, companyName)
            }

            val (label, colorRes) = when (user.accountStatus) {
                SixternUser.ACCOUNT_VERIFIED ->
                    context.getString(R.string.prodi_status_verified) to R.color.chip_accepted_bg
                SixternUser.ACCOUNT_REJECTED ->
                    context.getString(R.string.prodi_status_rejected) to R.color.chip_rejected_bg
                else ->
                    context.getString(R.string.prodi_status_pending) to R.color.chip_pending_bg
            }
            binding.verifyStatus.text = label
            // Latar biru muda (pending) memakai teks navy; hijau/merah memakai putih.
            StatusBadge.apply(context, binding.verifyStatus, colorRes)

            when (user.accountStatus) {
                SixternUser.ACCOUNT_PENDING -> {
                    binding.verifyActions.visibility = View.VISIBLE
                    binding.acceptButton.visibility = View.VISIBLE
                    binding.rejectButton.visibility = View.VISIBLE
                }
                SixternUser.ACCOUNT_REJECTED -> {
                    binding.verifyActions.visibility = View.VISIBLE
                    binding.acceptButton.visibility = View.VISIBLE
                    binding.rejectButton.visibility = View.GONE
                }
                else -> {
                    binding.verifyActions.visibility = View.GONE
                }
            }
            binding.acceptButton.setOnClickListener { onAccept(item) }
            binding.rejectButton.setOnClickListener { onReject(item) }
            binding.root.setOnClickListener { onItemClick(item) }
        }
    }

    companion object {
        private val DIFF = object : DiffUtil.ItemCallback<StudentVerification>() {
            override fun areItemsTheSame(old: StudentVerification, new: StudentVerification) =
                old.user.uid == new.user.uid
            override fun areContentsTheSame(old: StudentVerification, new: StudentVerification) =
                old == new
        }
    }
}

// ===================== Model gabungan: mentor + perusahaan =====================

/**
 * Satu baris persetujuan mentor-perusahaan: akun mentor digabung dengan
 * perusahaan yang dikelolanya (companies.mentorId). Perusahaan pada dasarnya
 * adalah milik mentor, jadi satu kartu mewakili satu persetujuan.
 * Mentor tanpa perusahaan (company == null) tampil dengan catatan, begitu
 * pula perusahaan tanpa mentor terdaftar.
 */
data class MentorApproval(
    val mentor: SixternUser,
    val company: Company?,
    val taken: Int = 0
) {
    /** Menunggu bila akun mentor pending ATAU perusahaan belum diverifikasi. */
    val isPending: Boolean
        get() = mentor.accountStatus == SixternUser.ACCOUNT_PENDING ||
            (company != null && !company.verified)
}

// ===================== Adapter: mentor + perusahaan (klik -> detail) =====================

class VerifyMentorAdapter(
    private val onAccept: (MentorApproval) -> Unit,
    private val onReject: (MentorApproval) -> Unit,
    private val onItemClick: (MentorApproval) -> Unit = {},
    private val onTogglePartnership: (MentorApproval) -> Unit = {}
) : ListAdapter<MentorApproval, VerifyMentorAdapter.ViewHolder>(DIFF) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = ViewHolder(
        ItemVerifyMentorBinding.inflate(LayoutInflater.from(parent.context), parent, false)
    )

    override fun onBindViewHolder(holder: ViewHolder, position: Int) =
        holder.bind(getItem(position), onAccept, onReject, onItemClick, onTogglePartnership)

    class ViewHolder(private val binding: ItemVerifyMentorBinding) :
        RecyclerView.ViewHolder(binding.root) {

        fun bind(
            item: MentorApproval,
            onAccept: (MentorApproval) -> Unit,
            onReject: (MentorApproval) -> Unit,
            onItemClick: (MentorApproval) -> Unit,
            onTogglePartnership: (MentorApproval) -> Unit
        ) {
            val context = binding.root.context
            val mentor = item.mentor
            val company = item.company
            binding.mentorCompanyName.text =
                company?.name?.takeIf { it.isNotBlank() } ?: mentor.name.ifBlank { "-" }
            val mentorLine = mentor.name.ifBlank { "-" } +
                if (mentor.email.isNotBlank()) " \u2022 " + mentor.email else ""
            binding.mentorName.text = mentorLine
            val accountLabel = when (mentor.accountStatus) {
                SixternUser.ACCOUNT_VERIFIED -> context.getString(R.string.prodi_status_verified)
                SixternUser.ACCOUNT_REJECTED -> context.getString(R.string.prodi_status_rejected)
                else -> context.getString(R.string.prodi_status_pending)
            }
            val companyLabel = if (company == null) {
                context.getString(R.string.prodi_detail_company_missing)
            } else if (company.verified) {
                context.getString(R.string.prodi_status_verified)
            } else {
                context.getString(R.string.prodi_status_pending)
            }
            binding.mentorDetail.text = listOfNotNull(
                "Akun: $accountLabel",
                "Perusahaan: $companyLabel",
                if (company == null || !company.canManagePartnership) null else context.getString(
                    if (company.partnershipActive) R.string.prodi_partnership_active
                    else R.string.prodi_partnership_inactive
                )
            ).joinToString(" \u2022 ")

            val pending = item.isPending
            val badgeLabel = if (pending) {
                context.getString(R.string.prodi_status_pending)
            } else if (mentor.accountStatus == SixternUser.ACCOUNT_REJECTED) {
                context.getString(R.string.prodi_status_rejected)
            } else {
                context.getString(R.string.prodi_status_verified)
            }
            binding.mentorStatus.text = badgeLabel
            val badgeColor = when {
                pending -> R.color.chip_pending_bg
                mentor.accountStatus == SixternUser.ACCOUNT_REJECTED -> R.color.chip_rejected_bg
                else -> R.color.chip_accepted_bg
            }
            StatusBadge.apply(context, binding.mentorStatus, badgeColor)

            val logo = decodeLogo(company?.logoUrl.orEmpty())
            if (logo != null) {
                binding.mentorCompanyLogo.setImageBitmap(logo)
                binding.mentorCompanyLogo.setPadding(0, 0, 0, 0)
            } else {
                binding.mentorCompanyLogo.setImageResource(R.drawable.ic_nav_company)
                val p = (10 * binding.root.resources.displayMetrics.density).toInt()
                binding.mentorCompanyLogo.setPadding(p, p, p, p)
            }

            // Aksi cepat: setujui keduanya sekaligus bila masih ada yang menunggu;
            // tolak hanya menolak akun mentor (perusahaan ikut nonaktif karena tanpa mentor).
            if (pending) {
                binding.mentorActions.visibility = View.VISIBLE
                binding.acceptButton.visibility = View.VISIBLE
                binding.rejectButton.visibility =
                    if (mentor.accountStatus == SixternUser.ACCOUNT_PENDING) View.VISIBLE else View.GONE
            } else {
                binding.mentorActions.visibility = View.GONE
            }
            binding.acceptButton.setOnClickListener { onAccept(item) }
            binding.rejectButton.setOnClickListener { onReject(item) }
            binding.root.setOnClickListener { onItemClick(item) }

            // Aksi kerja sama hanya untuk perusahaan yang SUDAH diverifikasi
            // prodi; perusahaan yang masih menunggu verifikasi belum punya
            // kerja sama berjalan sehingga tidak bisa dihentikan.
            if (company == null || !company.canManagePartnership) {
                binding.partnershipActions.visibility = View.GONE
            } else {
                binding.partnershipActions.visibility = View.VISIBLE
                val active = company.partnershipActive
                binding.partnershipButton.text = context.getString(
                    if (active) R.string.prodi_partnership_remove
                    else R.string.prodi_partnership_restore
                )
                binding.partnershipButton.setBackgroundResource(
                    if (active) R.drawable.bg_button_outline_red
                    else R.drawable.bg_button_outline_plum
                )
                binding.partnershipButton.setTextColor(
                    ContextCompat.getColor(
                        context,
                        if (active) R.color.chip_rejected_text else R.color.login_button
                    )
                )
                binding.partnershipButton.setOnClickListener { onTogglePartnership(item) }
            }
        }

        private fun decodeLogo(dataUri: String): android.graphics.Bitmap? = try {
            val base64 = dataUri.substringAfter("base64,", "")
            if (base64.isBlank()) null
            else {
                val bytes = Base64.decode(base64, Base64.DEFAULT)
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            }
        } catch (e: Exception) {
            null
        }
    }

    companion object {
        private val DIFF = object : DiffUtil.ItemCallback<MentorApproval>() {
            override fun areItemsTheSame(old: MentorApproval, new: MentorApproval) =
                old.mentor.uid == new.mentor.uid
            override fun areContentsTheSame(old: MentorApproval, new: MentorApproval) = old == new
        }
    }
}

// ===================== Adapter: verifikasi penilaian (klik -> detail) =====================

/** Satu baris antrean: gabungan evaluasi + nama/NIM mahasiswa + perusahaan. */
data class PendingEvaluation(
    val evaluation: Evaluation,
    val studentName: String,
    val studentDetail: String,
    val companyName: String
)

class VerifyEvaluationAdapter(
    private val onApprove: (PendingEvaluation) -> Unit,
    private val onReturn: (PendingEvaluation) -> Unit,
    private val onItemClick: (PendingEvaluation) -> Unit = {}
) : ListAdapter<PendingEvaluation, VerifyEvaluationAdapter.ViewHolder>(DIFF) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = ViewHolder(
        com.example.sixtern.databinding.ItemVerifyEvaluationBinding.inflate(
            LayoutInflater.from(parent.context), parent, false
        )
    )

    override fun onBindViewHolder(holder: ViewHolder, position: Int) =
        holder.bind(getItem(position), onApprove, onReturn, onItemClick)

    class ViewHolder(
        private val binding: com.example.sixtern.databinding.ItemVerifyEvaluationBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(
            item: PendingEvaluation,
            onApprove: (PendingEvaluation) -> Unit,
            onReturn: (PendingEvaluation) -> Unit,
            onItemClick: (PendingEvaluation) -> Unit
        ) {
            binding.evalAvatar.text =
                item.studentName.firstOrNull()?.uppercase() ?: "?"
            binding.evalStudentName.text = item.studentName.ifBlank { "-" }
            binding.evalStudentDetail.text = listOf(
                item.studentDetail.takeIf { it.isNotBlank() },
                item.companyName.takeIf { it.isNotBlank() }
            ).filterNotNull().joinToString(" \u2022 ").ifBlank { "-" }
            binding.evalMentorScore.text = if (item.evaluation.mentorScore % 1.0 == 0.0) {
                item.evaluation.mentorScore.toInt().toString()
            } else {
                item.evaluation.mentorScore.toString()
            }
            binding.approveButton.setOnClickListener { onApprove(item) }
            binding.returnButton.setOnClickListener { onReturn(item) }
            binding.root.setOnClickListener { onItemClick(item) }
        }
    }

    companion object {
        private val DIFF = object : DiffUtil.ItemCallback<PendingEvaluation>() {
            override fun areItemsTheSame(old: PendingEvaluation, new: PendingEvaluation) =
                old.evaluation.studentId == new.evaluation.studentId
            override fun areContentsTheSame(old: PendingEvaluation, new: PendingEvaluation) =
                old == new
        }
    }
}

// ===================== ViewModel =====================

/** Kategori daftar verifikasi yang sedang aktif. */
enum class VerifyTab { STUDENTS, MENTORS, EVALUATIONS }

class ProdiVerificationViewModel(
    private val repository: AuthRepository = AuthRepository(),
    private val internshipRepository: com.example.sixtern.data.repository.InternshipRepository =
        com.example.sixtern.data.repository.InternshipRepository()
) : ViewModel() {

    val students = MutableLiveData<List<SixternUser>>(emptyList())
    val mentors = MutableLiveData<List<SixternUser>>(emptyList())
    val companies = MutableLiveData<List<Company>>(emptyList())

    /**
     * Baris tab Mahasiswa: akun mahasiswa + nama tempat magang yang sudah
     * dimiliki (users.companyId -> companies.name). Diperbarui setiap daftar
     * mahasiswa atau perusahaan berubah (realtime).
     */
    val studentRows = MutableLiveData<List<StudentVerification>>(emptyList())

    /** Gabungan mentor + perusahaannya (satu baris = satu persetujuan). */
    val mentorApprovals = MutableLiveData<List<MentorApproval>>(emptyList())

    /** Antrean penilaian mentor menunggu persetujuan (join tampilan). */
    val pendingEvaluations = MutableLiveData<List<PendingEvaluation>>(emptyList())

    private val _result = MutableLiveData<String?>()
    val result: LiveData<String?> = _result

    private var studentsJob: Job? = null
    private var mentorsJob: Job? = null
    private var companiesJob: Job? = null

    fun load() {
        studentsJob?.cancel()
        mentorsJob?.cancel()
        companiesJob?.cancel()
        studentsJob = viewModelScope.launch {
            repository.observeUsersByRole(SixternUser.ROLE_MAHASISWA)
                .collectLatest {
                    students.value = it
                    rebuildStudentRows()
                    refreshPendingEvaluations()
                }
        }
        mentorsJob = viewModelScope.launch {
            repository.observeUsersByRole(SixternUser.ROLE_MENTOR)
                .collectLatest {
                    mentors.value = it
                    rebuildMentorApprovals()
                }
        }
        companiesJob = viewModelScope.launch {
            repository.observeCompaniesRealtime().collectLatest {
                companies.value = it
                rebuildStudentRows()
                rebuildMentorApprovals()
                refreshPendingEvaluations()
            }
        }
        viewModelScope.launch { refreshPendingEvaluations() }
    }

    /**
     * Gabungkan tiap mahasiswa dengan nama perusahaannya (users.companyId ->
     * companies.name). Mahasiswa yang belum punya tempat magang tetap tampil
     * tanpa baris perusahaan; mahasiswa yang sudah punya menampilkan nama
     * tempat magangnya di kartu verifikasi.
     */
    private fun rebuildStudentRows() {
        studentRows.postValue(
            students.value.orEmpty().studentVerifications(companies.value.orEmpty())
        )
    }

    /**
     * Gabungkan tiap mentor dengan perusahaannya (companies.mentorId).
     * Perusahaan yatim (mentorId tak dikenal) ikut tampil sebagai baris
     * dengan mentor placeholder agar tetap bisa diverifikasi prodi.
     */
    private suspend fun rebuildMentorApprovals() {
        val mentorList = mentors.value.orEmpty()
        val companyList = companies.value.orEmpty()
        val byMentor = companyList.groupBy { it.mentorId }
        val rows = mentorList.map { mentor ->
            MentorApproval(mentor = mentor, company = byMentor[mentor.uid]?.firstOrNull())
        }.toMutableList()
        val knownMentorIds = mentorList.map { it.uid }.toSet()
        // Perusahaan tanpa mentor terdaftar (mentorId kosong / tidak dikenal)
        // tetap tampil sebagai baris placeholder agar prodi bisa
        // memverifikasinya. id sintetis dipakai saat mentorId kosong.
        companyList.filter { it.mentorId.isBlank() || it.mentorId !in knownMentorIds }
            .forEach { orphan ->
                rows.add(
                    MentorApproval(
                        mentor = SixternUser(
                            uid = orphan.mentorId.ifBlank { "company:" + orphan.id },
                            role = SixternUser.ROLE_MENTOR,
                            name = orphan.name,
                            email = ""
                        ),
                        company = orphan
                    )
                )
            }
        // Isi jumlah pengaju per perusahaan agar kartu gabungan informatif.
        try {
            val counts = repository.countStudentsByCompany(
                rows.mapNotNull { it.company?.id }.distinct()
            )
            mentorApprovals.postValue(
                rows.map { row ->
                    val id = row.company?.id.orEmpty()
                    if (id.isBlank()) row else row.copy(taken = counts[id] ?: 0)
                }.sortedWith(
                    compareByDescending<MentorApproval> { it.isPending }
                        .thenBy { it.mentor.name.lowercase() }
                )
            )
        } catch (e: Exception) {
            mentorApprovals.postValue(
                rows.sortedWith(
                    compareByDescending<MentorApproval> { it.isPending }
                        .thenBy { it.mentor.name.lowercase() }
                )
            )
        }
    }
    /**
     * Bangun antrean tampilan: evaluasi `submitted` + nama/NIM mahasiswa +
     * nama perusahaan (join di memori; data mahasiswa/perusahaan diambil
     * dari state listener yang sudah ada).
     */
    private suspend fun refreshPendingEvaluations() {
        try {
            val submitted = internshipRepository.getSubmittedEvaluations()
            if (submitted.isEmpty()) {
                pendingEvaluations.postValue(emptyList())
                return
            }
            val users = students.value.orEmpty().associateBy { it.uid }
            val missing = submitted.map { it.studentId }.filter { it !in users }
            val fetched = missing.mapNotNull {
                try { repository.getUser(it) } catch (e: Exception) { null }
            }.associateBy { it.uid }
            val allUsers = users + fetched
            val companyNames = companies.value.orEmpty().associate { it.id to it.name }
            val companyCache = companyNames.toMutableMap()
            pendingEvaluations.postValue(submitted.map { evaluation ->
                val user = allUsers[evaluation.studentId]
                val companyId = user?.companyId.orEmpty()
                if (companyId.isNotBlank() && companyId !in companyCache) {
                    try {
                        repository.getCompanies().firstOrNull { it.id == companyId }
                            ?.let { companyCache[companyId] = it.name }
                    } catch (e: Exception) { /* abaikan */ }
                }
                PendingEvaluation(
                    evaluation = evaluation,
                    studentName = user?.name.orEmpty(),
                    studentDetail = user?.nim?.takeIf { it.isNotBlank() }
                        ?: user?.email.orEmpty(),
                    companyName = companyCache[companyId].orEmpty()
                )
            })
        } catch (e: Exception) {
            _result.postValue(e.message ?: "Gagal memuat antrean penilaian")
        }
    }

    fun acceptUser(uid: String) {
        viewModelScope.launch {
            try {
                repository.updateAccountStatus(uid, SixternUser.ACCOUNT_VERIFIED)
                _result.value = "USER_VERIFIED"
            } catch (e: Exception) {
                _result.value = e.message ?: "Gagal memverifikasi akun"
            }
        }
    }

    fun rejectUser(uid: String) {
        viewModelScope.launch {
            try {
                repository.updateAccountStatus(uid, SixternUser.ACCOUNT_REJECTED)
                _result.value = "USER_REJECTED"
            } catch (e: Exception) {
                _result.value = e.message ?: "Gagal menolak akun"
            }
        }
    }

    /**
     * Setujui satu baris gabungan sekaligus: akun mentor diverifikasi +
     * perusahaannya diverifikasi. Mentor tanpa perusahaan hanya akunnya.
     *
     * Verifikasi perusahaan dijalankan TERPISAH dari verifikasi akun: baris
     * perusahaan yatim (mentor belum punya dokumen users) tidak boleh membuat
     * verifikasi perusahaan ikut gagal dan hilang dari beranda mahasiswa.
     */
    fun acceptMentorApproval(item: MentorApproval) {
        viewModelScope.launch {
            var error: Exception? = null
            val uid = item.mentor.uid
            // Baris perusahaan yatim memakai uid mentor yang tidak punya dokumen
            // users; lewati update akun agar verifikasi perusahaan tetap jalan.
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
            val companyId = item.company?.id.orEmpty()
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
        }
    }

    fun verifyCompany(companyId: String) {
        viewModelScope.launch {
            try {
                repository.updateCompanyVerified(companyId, true)
                _result.value = "COMPANY_VERIFIED"
            } catch (e: Exception) {
                _result.value = e.message ?: "Gagal memverifikasi perusahaan"
            }
        }
    }

    /**
     * Hentikan / aktifkan kembali kerja sama prodi dengan perusahaan.
     * Saat dihentikan, perusahaan tidak tampil di beranda mahasiswa dan
     * pengajuan baru ditutup (peserta yang sudah berjalan tidak diubah).
     */
    fun setPartnership(item: MentorApproval, active: Boolean) {
        val companyId = item.company?.id.orEmpty()
        if (companyId.isBlank()) return
        viewModelScope.launch {
            try {
                repository.updateCompanyPartnership(companyId, active)
                _result.value =
                    if (active) "PARTNERSHIP_RESTORED" else "PARTNERSHIP_REMOVED"
            } catch (e: Exception) {
                _result.value = e.message ?: "Gagal mengubah status kerja sama"
            }
        }
    }

    /** Prodi menyetujui penilaian: status -> finalized (komponen 30 persen aktif). */
    fun approveEvaluation(item: PendingEvaluation) {
        viewModelScope.launch {
            try {
                internshipRepository.approveEvaluation(item.evaluation.studentId)
                _result.value = "EVAL_APPROVED"
                refreshPendingEvaluations()
            } catch (e: Exception) {
                _result.value = e.message ?: "Gagal menyetujui penilaian"
            }
        }
    }

    /** Prodi mengembalikan penilaian ke mentor beserta alasan. */
    fun returnEvaluation(item: PendingEvaluation, notes: String) {
        viewModelScope.launch {
            try {
                internshipRepository.returnEvaluation(item.evaluation.studentId, notes)
                _result.value = "EVAL_RETURNED"
                refreshPendingEvaluations()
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
 * Verifikasi pendaftaran mahasiswa, mentor + perusahaan, dan penilaian.
 * Tab Mentor dan Perusahaan digabung: perusahaan adalah milik mentor
 * (companies.mentorId), jadi satu baris mewakili satu persetujuan.
 * Ketuk baris mana pun untuk melihat detail lengkap sebelum memutuskan.
 */
class ProdiVerificationActivity : AppCompatActivity() {

    private lateinit var binding: ActivityProdiVerificationBinding
    private val viewModel: ProdiVerificationViewModel by viewModels()

    private lateinit var userAdapter: VerifyUserAdapter
    private lateinit var mentorAdapter: VerifyMentorAdapter
    private lateinit var evaluationAdapter: VerifyEvaluationAdapter

    private var activeTab: VerifyTab = VerifyTab.STUDENTS

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityProdiVerificationBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val uid = intent.getStringExtra(LoginActivity.EXTRA_USER_ID).orEmpty()
        val name = intent.getStringExtra(LoginActivity.EXTRA_USER_NAME).orEmpty()

        userAdapter = VerifyUserAdapter(
            onAccept = { viewModel.acceptUser(it.user.uid) },
            onReject = { showRejectConfirm(it) },
            onItemClick = { openStudentDetail(it.user) }
        )
        mentorAdapter = VerifyMentorAdapter(
            onAccept = { viewModel.acceptMentorApproval(it) },
            onReject = { showRejectMentorConfirm(it) },
            onItemClick = { openMentorDetail(it) },
            onTogglePartnership = { showPartnershipConfirm(it) }
        )
        evaluationAdapter = VerifyEvaluationAdapter(
            onApprove = { showApproveConfirm(it) },
            onReturn = { showReturnDialog(it) },
            onItemClick = { openEvaluationDetail(it) }
        )
        binding.verifyRecycler.layoutManager = LinearLayoutManager(this)

<<<<<<< HEAD
        binding.prodiNav.itemIconTintList = null
=======
>>>>>>> 031499244d3cc7cf41fb8b376d78aa6853a1e364
        ProdiNav.setup(binding.prodiNav, this, R.id.nav_verify, uid, name)

        binding.chipStudents.setOnClickListener { activeTab = VerifyTab.STUDENTS; render() }
        binding.chipMentors.setOnClickListener { activeTab = VerifyTab.MENTORS; render() }
        binding.chipEvaluations.setOnClickListener { activeTab = VerifyTab.EVALUATIONS; render() }

        viewModel.result.observe(this) { msg ->
            if (msg != null) {
                val text = when (msg) {
                    "USER_VERIFIED" -> getString(R.string.prodi_verify_user_success)
                    "USER_REJECTED" -> getString(R.string.prodi_verify_user_rejected)
                    "MENTOR_VERIFIED" -> getString(R.string.prodi_verify_mentor_success)
                    "COMPANY_VERIFIED" -> getString(R.string.prodi_verify_company_success)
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

        viewModel.students.observe(this) { render() }
        viewModel.studentRows.observe(this) { render() }
        viewModel.mentorApprovals.observe(this) { render() }
        viewModel.pendingEvaluations.observe(this) { render() }

        viewModel.load()

        binding.swipeRefresh.setupPullToRefresh { viewModel.load() }
        viewModel.students.observe(this) { binding.swipeRefresh.isRefreshing = false }
    }

    override fun onResume() {
        super.onResume()
        viewModel.load()
    }

    private fun render() {
        val students = viewModel.students.value.orEmpty()
        val studentRows = viewModel.studentRows.value.orEmpty()
        val mentorRows = viewModel.mentorApprovals.value.orEmpty()
        val pendingEvals = viewModel.pendingEvaluations.value.orEmpty()

        fun style(chip: TextView, label: String, pendingCount: Int, active: Boolean) {
            chip.text = "$label ($pendingCount)"
            chip.setBackgroundResource(
                if (active) R.drawable.bg_login_button else R.drawable.bg_login_input
            )
            chip.setTextColor(
                ContextCompat.getColor(
                    this,
                    if (active) R.color.login_button_text else R.color.login_text_secondary
                )
            )
        }
        style(
            binding.chipStudents, getString(R.string.prodi_filter_students),
            students.count { it.accountStatus == SixternUser.ACCOUNT_PENDING },
            activeTab == VerifyTab.STUDENTS
        )
        style(
            binding.chipMentors, getString(R.string.prodi_filter_mentors_companies),
            mentorRows.count { it.isPending },
            activeTab == VerifyTab.MENTORS
        )
        style(
            binding.chipEvaluations, getString(R.string.prodi_filter_evaluations),
            pendingEvals.size,
            activeTab == VerifyTab.EVALUATIONS
        )

        when (activeTab) {
            VerifyTab.STUDENTS -> {
                binding.verifyRecycler.adapter = userAdapter
                userAdapter.submitList(
                    studentRows.sortedBy {
                        it.user.accountStatus != SixternUser.ACCOUNT_PENDING
                    }
                )
            }
            VerifyTab.MENTORS -> {
                binding.verifyRecycler.adapter = mentorAdapter
                mentorAdapter.submitList(mentorRows)
            }
            VerifyTab.EVALUATIONS -> {
                binding.verifyRecycler.adapter = evaluationAdapter
                evaluationAdapter.submitList(pendingEvals)
            }
        }

        val empty = when (activeTab) {
            VerifyTab.STUDENTS -> students.isEmpty()
            VerifyTab.MENTORS -> mentorRows.isEmpty()
            VerifyTab.EVALUATIONS -> pendingEvals.isEmpty()
        }
        binding.emptyState.visibility = if (empty) View.VISIBLE else View.GONE
        binding.verifyRecycler.visibility = if (empty) View.GONE else View.VISIBLE
        if (empty && activeTab == VerifyTab.EVALUATIONS) {
            binding.emptyState.findViewById<TextView>(
                com.example.sixtern.R.id.emptyMessageText
            )?.text = getString(R.string.prodi_eval_empty)
        }
    }

    /** Ketuk baris mahasiswa -> detail akun mahasiswa. */
    private fun openStudentDetail(user: SixternUser) {
        val intent = Intent(this, ProdiVerifyDetailActivity::class.java).apply {
            putExtra(ProdiVerifyDetailActivity.EXTRA_MODE, ProdiVerifyDetailActivity.MODE_STUDENT)
            putExtra(ProdiVerifyDetailActivity.EXTRA_UID, user.uid)
            putExtra(LoginActivity.EXTRA_USER_ID, intentUid())
            putExtra(LoginActivity.EXTRA_USER_NAME, intentName())
        }
        startActivity(intent)
    }

    /** Ketuk baris gabungan -> detail mentor + perusahaannya. */
    private fun openMentorDetail(item: MentorApproval) {
        val intent = Intent(this, ProdiVerifyDetailActivity::class.java).apply {
            putExtra(ProdiVerifyDetailActivity.EXTRA_MODE, ProdiVerifyDetailActivity.MODE_MENTOR)
            putExtra(ProdiVerifyDetailActivity.EXTRA_UID, item.mentor.uid)
            putExtra(ProdiVerifyDetailActivity.EXTRA_COMPANY_ID, item.company?.id.orEmpty())
            putExtra(LoginActivity.EXTRA_USER_ID, intentUid())
            putExtra(LoginActivity.EXTRA_USER_NAME, intentName())
        }
        startActivity(intent)
    }

    /** Ketuk baris penilaian -> detail penilaian mahasiswa. */
    private fun openEvaluationDetail(item: PendingEvaluation) {
        val intent = Intent(this, ProdiVerifyDetailActivity::class.java).apply {
            putExtra(ProdiVerifyDetailActivity.EXTRA_MODE, ProdiVerifyDetailActivity.MODE_EVALUATION)
            putExtra(ProdiVerifyDetailActivity.EXTRA_UID, item.evaluation.studentId)
            putExtra(LoginActivity.EXTRA_USER_ID, intentUid())
            putExtra(LoginActivity.EXTRA_USER_NAME, intentName())
        }
        startActivity(intent)
    }

    private fun intentUid(): String =
        intent.getStringExtra(LoginActivity.EXTRA_USER_ID).orEmpty()

    private fun intentName(): String =
        intent.getStringExtra(LoginActivity.EXTRA_USER_NAME).orEmpty()

    private fun showRejectConfirm(item: StudentVerification) {
        val user = item.user
        com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
            .setTitle(getString(R.string.participants_reject_title))
            .setMessage(getString(R.string.prodi_reject_user_msg, user.name))
            .setPositiveButton(getString(R.string.participants_reject)) { _, _ ->
                viewModel.rejectUser(user.uid)
            }
            .setNegativeButton(getString(R.string.cancel), null)
            .show()
    }

    private fun showRejectMentorConfirm(item: MentorApproval) {
        com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
            .setTitle(getString(R.string.participants_reject_title))
            .setMessage(getString(R.string.prodi_reject_mentor_msg, item.mentor.name))
            .setPositiveButton(getString(R.string.participants_reject)) { _, _ ->
                viewModel.rejectUser(item.mentor.uid)
            }
            .setNegativeButton(getString(R.string.cancel), null)
            .show()
    }

    /**
     * Konfirmasi menghentikan / mengaktifkan kembali kerja sama perusahaan.
     * Saat dihentikan, perusahaan hilang dari beranda mahasiswa dan pengajuan
     * baru ditutup; data peserta yang sudah berjalan tetap aman.
     */
    private fun showPartnershipConfirm(item: MentorApproval) {
        val company = item.company ?: return
        val name = company.name.ifBlank { item.mentor.name }
        val active = company.partnershipActive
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
            ) { _, _ ->
                viewModel.setPartnership(item, !active)
            }
            .setNegativeButton(getString(R.string.cancel), null)
            .show()
    }

    /** Konfirmasi Setujui: nilai mentor difinalisasi, komponen 30 persen aktif. */
    private fun showApproveConfirm(item: PendingEvaluation) {
        val label = if (item.evaluation.mentorScore % 1.0 == 0.0) {
            item.evaluation.mentorScore.toInt().toString()
        } else {
            item.evaluation.mentorScore.toString()
        }
        com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
            .setTitle(getString(R.string.prodi_eval_approve))
            .setMessage(
                getString(R.string.prodi_eval_approve_msg, item.studentName, label)
            )
            .setPositiveButton(getString(R.string.prodi_eval_approve)) { _, _ ->
                viewModel.approveEvaluation(item)
            }
            .setNegativeButton(getString(R.string.cancel), null)
            .show()
    }

    /** Dialog Kembalikan: wajib isi alasan (tersimpan di evaluations.prodiNotes). */
    private fun showReturnDialog(item: PendingEvaluation) {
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
                        this, getString(R.string.prodi_eval_return_empty),
                        Toast.LENGTH_SHORT
                    ).show()
                } else {
                    viewModel.returnEvaluation(item, reason)
                }
            }
            .setNegativeButton(getString(R.string.cancel), null)
            .show()
    }
}
