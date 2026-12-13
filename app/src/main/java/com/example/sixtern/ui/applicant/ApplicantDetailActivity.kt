package com.example.sixtern.ui.applicant

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.activity.viewModels
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.sixtern.R
import com.example.sixtern.data.model.Evaluation
import com.example.sixtern.data.model.Logbook
import com.example.sixtern.data.model.SixternUser
import com.example.sixtern.data.repository.AuthRepository
import com.example.sixtern.data.repository.InternshipRepository
import com.example.sixtern.databinding.ActivityApplicantDetailBinding
import com.example.sixtern.util.StatusBadge
import com.example.sixtern.util.setupPullToRefresh
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.textfield.TextInputEditText
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class ApplicantDetailViewModel(
    private val repository: AuthRepository = AuthRepository(),
    private val internshipRepository: InternshipRepository = InternshipRepository()
) : ViewModel() {

    private val _user = MutableLiveData<SixternUser?>()
    val user: LiveData<SixternUser?> = _user

    private val _loading = MutableLiveData(false)
    val loading: LiveData<Boolean> = _loading

    private val _result = MutableLiveData<String?>()
    val result: LiveData<String?> = _result

    /** Logbook peserta (realtime) untuk kartu log penilaian. */
    private val _logbooks = MutableLiveData<List<Logbook>>(emptyList())
    val logbooks: LiveData<List<Logbook>> = _logbooks

    /** Penilaian mentor yang tersimpan (utk prefill form). */
    private val _evaluation = MutableLiveData<Evaluation?>()
    val evaluation: LiveData<Evaluation?> = _evaluation

    /** Standar kompetensi dari prodi (`campus/info.competencies`). */
    private val _competencies = MutableLiveData<List<String>>(emptyList())
    val competencies: LiveData<List<String>> = _competencies

    /** Status simpan penilaian mentor. */
    private val _savingEval = MutableLiveData(false)
    val savingEval: LiveData<Boolean> = _savingEval

    private var logbooksJob: Job? = null

    fun load(uid: String) {
        viewModelScope.launch {
            _loading.value = true
            _user.value = try { repository.getUser(uid) } catch (e: Exception) { null }
            _evaluation.value = try {
                internshipRepository.getEvaluation(uid)
            } catch (e: Exception) { null }
            _competencies.value = try {
                repository.getCampusInfo()?.competencies.orEmpty()
            } catch (e: Exception) { emptyList() }
            _loading.value = false
        }
        // Listener realtime: penilaian baru (setujui/revisi) langsung tampil
        // di kartu log penilaian tanpa keluar-masuk halaman.
        logbooksJob?.cancel()
        logbooksJob = viewModelScope.launch {
            internshipRepository.observeLogbooksByStudent(uid)
                .collectLatest { list -> _logbooks.value = list }
        }
    }

    fun accept(uid: String) {
        viewModelScope.launch {
            _loading.value = true
            try {
                repository.updateInternshipStatus(uid, SixternUser.STATUS_ACCEPTED, "")
                _user.value = _user.value?.copy(internshipStatus = SixternUser.STATUS_ACCEPTED)
                _result.value = "Peserta berhasil diterima"
            } catch (e: Exception) {
                _result.value = "Gagal menerima peserta: ${e.message}"
            }
            _loading.value = false
        }
    }

    /**
     * Simpan form penilaian mentor: validasi nilai 0-100 dulu, sisanya
     * dibersihkan di repository (baris kosong dibuang, persen di-clamp).
     */
    fun saveMentorEvaluation(
        uid: String,
        scoreText: String,
        plusPoints: List<String>,
        competencyScores: Map<String, Double>,
        notes: String
    ) {
        val score = scoreText.trim().replace(',', '.').toDoubleOrNull()
        if (score == null || score !in 0.0..100.0) {
            _result.value = "Nilai mentor harus angka 0 sampai 100"
            return
        }
        viewModelScope.launch {
            _savingEval.value = true
            try {
                _evaluation.value = internshipRepository.saveMentorEvaluation(
                    studentId = uid,
                    mentorScore = score,
                    plusPoints = plusPoints,
                    competencyScores = competencyScores,
                    mentorNotes = notes
                )
                _result.value = "SAVED_EVAL"
            } catch (e: Exception) {
                _result.value = e.message ?: "Gagal menyimpan penilaian"
            }
            _savingEval.value = false
        }
    }

    fun reject(uid: String, reason: String) {
        viewModelScope.launch {
            _loading.value = true
            try {
                repository.updateInternshipStatus(uid, SixternUser.STATUS_REJECTED, reason)
                _user.value = _user.value?.copy(
                    internshipStatus = SixternUser.STATUS_REJECTED,
                    rejectionReason = reason
                )
                _result.value = "Peserta ditolak"
            } catch (e: Exception) {
                _result.value = "Gagal menolak peserta: ${e.message}"
            }
            _loading.value = false
        }
    }

    fun clearResult() { _result.value = null }
}

class ApplicantDetailActivity : AppCompatActivity() {

    private lateinit var binding: ActivityApplicantDetailBinding
    private val viewModel: ApplicantDetailViewModel by viewModels()
    private lateinit var logbookAdapter: ApplicantLogbookAdapter

    /** Baris input nilai plus (dinamis) + prefill guard agar data lama sekali isi. */
    private val plusInputs = mutableListOf<android.widget.EditText>()
    private var evalPrefilled = false

    /** Baris kompetensi: nama -> (input persen, progress, label). */
    private val competencyRows = mutableMapOf<String, CompetencyRow>()

    private data class CompetencyRow(
        val input: android.widget.EditText,
        val progress: android.widget.ProgressBar,
        val label: android.widget.TextView
    )

    companion object {
        const val EXTRA_APPLICANT_UID = "extra_applicant_uid"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityApplicantDetailBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val applicantUid = intent.getStringExtra(EXTRA_APPLICANT_UID).orEmpty()

        binding.header.backButton.setOnClickListener { finish() }

        // Pull-to-refresh: muat ulang profil peserta.
        binding.swipeRefresh.setupPullToRefresh {
            if (applicantUid.isNotBlank()) viewModel.load(applicantUid)
            else binding.swipeRefresh.isRefreshing = false
        }
        viewModel.user.observe(this) { binding.swipeRefresh.isRefreshing = false }

        logbookAdapter = ApplicantLogbookAdapter { logbook ->
            // Klik baris -> riwayat penilaian (mode mentor: ada tombol ke review).
            val intent = android.content.Intent(
                this, com.example.sixtern.ui.logbook.LogbookHistoryActivity::class.java
            )
            intent.putExtra(
                com.example.sixtern.ui.logbook.LogbookHistoryActivity.EXTRA_LOGBOOK_ID,
                logbook.id
            )
            intent.putExtra(
                com.example.sixtern.ui.logbook.LogbookHistoryActivity.EXTRA_FROM_MENTOR, true
            )
            startActivity(intent)
        }
        binding.logbookRecycler.layoutManager = LinearLayoutManager(this)
        binding.logbookRecycler.adapter = logbookAdapter

        // Form penilaian mentor: grade realtime + baris dinamis + simpan.
        ensurePlusRow("")
        binding.addPlusButton.setOnClickListener {
            if (plusInputs.size >= com.example.sixtern.data.model.MAX_PLUS_POINTS) {
                Toast.makeText(
                    this,
                    getString(
                        R.string.mentor_eval_plus_max,
                        com.example.sixtern.data.model.MAX_PLUS_POINTS
                    ),
                    Toast.LENGTH_SHORT
                ).show()
            } else ensurePlusRow("")
        }
        binding.mentorScoreInput.addTextChangedListener(
            object : android.text.TextWatcher {
                override fun beforeTextChanged(
                    s: CharSequence?, start: Int, count: Int, after: Int
                ) = Unit
                override fun onTextChanged(
                    s: CharSequence?, start: Int, before: Int, count: Int
                ) = Unit
                override fun afterTextChanged(s: android.text.Editable?) {
                    renderMentorGrade(s?.toString().orEmpty())
                }
            }
        )
        binding.saveMentorEvalButton.setOnClickListener {
            val scores = competencyRows.mapValues { (_, row) ->
                row.input.text?.toString()?.trim()
                    ?.replace(',', '.')?.toDoubleOrNull()
                    ?.coerceIn(0.0, 100.0) ?: 0.0
            }
            viewModel.saveMentorEvaluation(
                uid = applicantUid,
                scoreText = binding.mentorScoreInput.text?.toString().orEmpty(),
                plusPoints = plusInputs.map {
                    it.text?.toString().orEmpty()
                },
                competencyScores = scores,
                notes = binding.mentorNotesInput.text?.toString().orEmpty()
            )
        }
        viewModel.savingEval.observe(this) { saving ->
            binding.mentorEvalLoading.visibility =
                if (saving) View.VISIBLE else View.GONE
            binding.saveMentorEvalButton.isEnabled = !saving
        }
        viewModel.evaluation.observe(this) { maybePrefillEval() }
        viewModel.competencies.observe(this) { buildCompetencyRows() }
        viewModel.result.observe(this) { msg ->
            if (msg != null) {
                val text = if (msg == "SAVED_EVAL") {
                    getString(R.string.mentor_eval_saved)
                } else msg
                Toast.makeText(this, text, Toast.LENGTH_SHORT).show()
                viewModel.clearResult()
            }
        }

        viewModel.loading.observe(this) { loading ->
            binding.loadingIndicator.visibility = if (loading) View.VISIBLE else View.GONE
            binding.acceptButton.isEnabled = !loading
            binding.rejectButton.isEnabled = !loading
        }

        viewModel.user.observe(this) { user ->
            if (user == null) return@observe
            renderProfile(user)
            renderMentorEvalCard(user)
        }

        // Log penilaian logbook (realtime): ringkasan + daftar berubah otomatis
        // setiap mentor memberi penilaian (termasuk dari layar ini via review).
        viewModel.logbooks.observe(this) { logbooks ->
            renderLogbookLog(logbooks.orEmpty())
        }

        if (applicantUid.isNotBlank()) viewModel.load(applicantUid)
    }

    private fun renderProfile(user: SixternUser) {
        // Avatar & header
        binding.avatarText.text = user.name.firstOrNull()?.uppercase() ?: "M"
        binding.nameText.text = user.name.ifBlank { "-" }
        binding.nimText.text = user.nim?.takeIf { it.isNotBlank() } ?: "-"
        binding.universityText.text = "${user.university} · ${user.major}"
        binding.emailText.text = user.email.ifBlank { "-" }
        binding.phoneText.text = user.phone.ifBlank { "-" }
        binding.ageText.text = if (user.age.isBlank()) "-" else "${user.age} tahun"

        // Bio
        binding.bioText.text = user.bio.ifBlank { getString(R.string.applicant_bio_empty) }

        // Keahlian
        if (user.skills.isEmpty()) {
            binding.skillsText.text = getString(R.string.applicant_skills_empty)
        } else {
            binding.skillsText.text = user.skills.joinToString(" · ")
        }

        // Periode magang yang diajukan: tanggal masuk & tanggal selesai
        // masing-masing satu baris agar mudah dibaca sebelum Terima/Tolak.
        binding.startDateValueText.text =
            SixternUser.formatInternshipDate(user.internshipStartDate)
        binding.endDateValueText.text =
            SixternUser.formatInternshipDate(user.internshipEndDate)

        // Surat permohonan magang (Base64 data URI) — dibuka via viewer PDF.
        val hasLetter = user.applicationLetterUrl.isNotBlank()
        binding.viewLetterButton.isEnabled = hasLetter
        binding.viewLetterButton.alpha = if (hasLetter) 1f else 0.4f
        binding.letterEmptyText.visibility = if (hasLetter) View.GONE else View.VISIBLE
        binding.viewLetterButton.setOnClickListener {
            if (!hasLetter) return@setOnClickListener
            openApplicationLetter(user.applicationLetterUrl)
        }

        // Portfolio
        val hasPortfolio = user.portfolioUrl.isNotBlank()
        binding.portfolioText.text =
            if (hasPortfolio) user.portfolioUrl else getString(R.string.applicant_portfolio_empty)
        binding.portfolioText.alpha = if (hasPortfolio) 1f else 0.5f

        // LinkedIn (link terpisah dari portfolio, opsional)
        val hasLinkedin = user.linkedinUrl.isNotBlank()
        binding.linkedinText.text =
            if (hasLinkedin) user.linkedinUrl else getString(R.string.applicant_linkedin_empty)
        binding.linkedinText.alpha = if (hasLinkedin) 1f else 0.5f

        // CV
        val hasCv = user.cvUrl.isNotBlank()
        binding.viewCvButton.isEnabled = hasCv
        binding.viewCvButton.alpha = if (hasCv) 1f else 0.4f
        binding.viewCvButton.setOnClickListener {
            if (!hasCv) return@setOnClickListener
            try {
                val intent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(Uri.parse(user.cvUrl), "application/pdf")
                    addFlags(Intent.FLAG_ACTIVITY_NO_HISTORY)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                startActivity(intent)
            } catch (e: Exception) {
                Toast.makeText(this, getString(R.string.cv_no_app), Toast.LENGTH_SHORT).show()
            }
        }

        // Status pengajuan
        val status = user.internshipStatus
        val statusLabel = when (status) {
            SixternUser.STATUS_ACCEPTED -> getString(R.string.applicant_status_accepted)
            SixternUser.STATUS_REJECTED -> getString(R.string.applicant_status_rejected)
            else -> getString(R.string.applicant_status_pending)
        }
        binding.statusChip.text = statusLabel
        val statusBgRes = when (status) {
            SixternUser.STATUS_ACCEPTED -> R.color.chip_accepted_bg
            SixternUser.STATUS_REJECTED -> R.color.chip_rejected_bg
            else -> R.color.chip_pending_bg
        }
        binding.statusChip.setChipBackgroundColorResource(statusBgRes)
        // Kontras: latar biru muda (pending) -> teks navy, latar gelap -> putih.
        binding.statusChip.setTextColor(
            androidx.core.content.ContextCompat.getColor(
                this, StatusBadge.textColorRes(statusBgRes)
            )
        )

        // Alasan penolakan
        if (status == SixternUser.STATUS_REJECTED && user.rejectionReason.isNotBlank()) {
            binding.rejectionCard.visibility = View.VISIBLE
            binding.rejectionReasonText.text = user.rejectionReason
        } else {
            binding.rejectionCard.visibility = View.GONE
        }

        // Tombol aksi — hanya tampil jika masih pending
        val isPending = status == SixternUser.STATUS_PENDING
        binding.actionButtons.visibility = if (isPending) View.VISIBLE else View.GONE

        binding.acceptButton.setOnClickListener {
            MaterialAlertDialogBuilder(this)
                .setTitle(getString(R.string.applicant_accept_confirm_title))
                .setMessage(getString(R.string.applicant_accept_confirm_msg, user.name))
                .setPositiveButton(getString(R.string.applicant_accept_yes)) { _, _ ->
                    viewModel.accept(user.uid)
                }
                .setNegativeButton(getString(R.string.cancel), null)
                .show()
        }

        binding.rejectButton.setOnClickListener {
            showRejectDialog(user)
        }
    }

    /**
     * Kartu log penilaian logbook: ringkasan angka + daftar per logbook
     * (judul, tanggal, status, catatan mentor). Realtime dari Firestore,
     * jadi penilaian baru langsung tampil tanpa reload.
     */
    private fun renderLogbookLog(logbooks: List<Logbook>) {
        val approved = logbooks.count { it.status == Logbook.STATUS_APPROVED }
        val revision = logbooks.count { it.status == Logbook.STATUS_REVISION }
        binding.logbookSummaryText.text = getString(
            R.string.applicant_logbook_summary, logbooks.size, approved, revision
        )
        binding.logbookEmptyText.visibility =
            if (logbooks.isEmpty()) View.VISIBLE else View.GONE
        binding.logbookRecycler.visibility =
            if (logbooks.isEmpty()) View.GONE else View.VISIBLE
        logbookAdapter.submitList(logbooks)
    }

    /**
     * Kartu penilaian mentor: hanya peserta diterima yang bisa dinilai.
     * Data lama (nilai/plus/kompetensi/catatan) tampil otomatis bila ada.
     */
    private fun renderMentorEvalCard(user: SixternUser) {
        val accepted = user.internshipStatus == SixternUser.STATUS_ACCEPTED
        binding.mentorEvalCard.visibility = if (accepted) View.VISIBLE else View.GONE
        if (accepted) maybePrefillEval()
    }

    /** Grade A/B/C/D realtime: hanya tampil setelah nilai valid terisi. */
    private fun renderMentorGrade(raw: String) {
        val score = raw.trim().replace(',', '.').toDoubleOrNull()
        if (score == null || score !in 0.0..100.0) {
            binding.mentorGradeText.visibility = View.GONE
            return
        }
        binding.mentorGradeText.visibility = View.VISIBLE
        binding.mentorGradeText.text = getString(
            R.string.mentor_eval_grade_label,
            com.example.sixtern.data.model.mentorGradeOf(score)
        )
    }

    /** Tambah satu baris input nilai plus (hint dinamis per nomor). */
    private fun ensurePlusRow(fill: String) {
        val row = layoutInflater.inflate(
            R.layout.item_mentor_plus, binding.plusPointsBox, false
        )
        val input: android.widget.EditText = row.findViewById(R.id.plusInput)
        val del: android.widget.ImageButton = row.findViewById(R.id.plusDeleteButton)
        input.hint = getString(R.string.mentor_eval_plus_item_hint, plusInputs.size + 1)
        input.filters = arrayOf(
            android.text.InputFilter.LengthFilter(
                com.example.sixtern.data.model.MAX_PLUS_POINT_LEN
            )
        )
        input.setText(fill)
        del.setOnClickListener {
            if (plusInputs.size <= 1) {
                input.setText("")
                Toast.makeText(
                    this, getString(R.string.mentor_eval_plus_min), Toast.LENGTH_SHORT
                ).show()
            } else {
                binding.plusPointsBox.removeView(row)
                plusInputs.remove(input)
                renumberPlusRows()
            }
        }
        binding.plusPointsBox.addView(row)
        plusInputs.add(input)
    }

    /**
     * Bangun baris kompetensi dari standar prodi + prefill persen lama.
     * ProgressBar + label persen update realtime saat mengetik.
     */
    private fun buildCompetencyRows() {
        val standards = viewModel.competencies.value.orEmpty()
            .map { it.trim() }.filter { it.isNotEmpty() }
        val saved = viewModel.evaluation.value?.competencyScores.orEmpty()
        binding.competencyBox.removeAllViews()
        competencyRows.clear()
        binding.competencyEmptyText.visibility =
            if (standards.isEmpty()) View.VISIBLE else View.GONE
        standards.forEach { name ->
            val row = layoutInflater.inflate(
                R.layout.item_mentor_competency, binding.competencyBox, false
            )
            val nameText: android.widget.TextView = row.findViewById(R.id.competencyName)
            val input: android.widget.EditText = row.findViewById(R.id.competencyInput)
            val progress: android.widget.ProgressBar =
                row.findViewById(R.id.competencyProgress)
            val label: android.widget.TextView =
                row.findViewById(R.id.competencyPercentLabel)
            nameText.text = name
            input.hint = getString(R.string.mentor_eval_competency_percent_hint)
            val initial = saved[name]?.toInt()?.coerceIn(0, 100) ?: 0
            if (initial > 0) input.setText(initial.toString())
            progress.progress = initial
            label.text = getString(R.string.mentor_eval_competency_percent, initial)
            input.addTextChangedListener(object : android.text.TextWatcher {
                override fun beforeTextChanged(
                    s: CharSequence?, start: Int, count: Int, after: Int
                ) = Unit
                override fun onTextChanged(
                    s: CharSequence?, start: Int, before: Int, count: Int
                ) = Unit
                override fun afterTextChanged(s: android.text.Editable?) {
                    val pct = com.example.sixtern.data.model
                        .competencyPercentOrNull(s?.toString().orEmpty()) ?: 0
                    progress.progress = pct
                    label.text = getString(
                        R.string.mentor_eval_competency_percent, pct
                    )
                }
            })
            binding.competencyBox.addView(row)
            competencyRows[name] = CompetencyRow(input, progress, label)
        }
    }

    private fun renumberPlusRows() {
        plusInputs.forEachIndexed { i, input ->
            input.hint = getString(R.string.mentor_eval_plus_item_hint, i + 1)
        }
    }

    /**
     * Prefill form dari dokumen evaluasi lama: nilai + grade, baris plus,
     * persen kompetensi, dan catatan. Dijaga sekali isi agar ketikan mentor
     * tidak tertimpa observer.
     */
    private fun maybePrefillEval() {
        if (evalPrefilled) return
        val eval = viewModel.evaluation.value ?: return
        if (binding.mentorEvalCard.visibility != View.VISIBLE) return
        if (viewModel.competencies.value == null) return
        evalPrefilled = true
        if (eval.mentorScore > 0) {
            val text = if (eval.mentorScore % 1.0 == 0.0) {
                eval.mentorScore.toInt().toString()
            } else eval.mentorScore.toString()
            binding.mentorScoreInput.setText(text)
            renderMentorGrade(text)
        }
        binding.plusPointsBox.removeAllViews()
        plusInputs.clear()
        if (eval.plusPoints.isEmpty()) ensurePlusRow("")
        else eval.plusPoints.forEach { ensurePlusRow(it) }
        buildCompetencyRows()
        if (eval.mentorNotes.isNotBlank()) {
            binding.mentorNotesInput.setText(eval.mentorNotes)
        }
        // Alasan pengembalian prodi: tampil bila ada + belum finalized.
        if (eval.prodiNotes.isNotBlank() &&
            eval.status != com.example.sixtern.data.model.Evaluation.STATUS_FINALIZED
        ) {
            binding.prodiReturnNote.visibility = View.VISIBLE
            binding.prodiReturnNote.text = getString(
                R.string.mentor_eval_returned, eval.prodiNotes
            )
        } else {
            binding.prodiReturnNote.visibility = View.GONE
        }
    }

    private fun showRejectDialog(user: SixternUser) {
        val dialogView = layoutInflater.inflate(R.layout.dialog_reject_reason, null)
        val reasonInput = dialogView.findViewById<TextInputEditText>(R.id.rejectReasonInput)

        MaterialAlertDialogBuilder(this)
            .setTitle(getString(R.string.applicant_reject_title))
            .setView(dialogView)
            .setPositiveButton(getString(R.string.applicant_reject_confirm)) { _, _ ->
                val reason = reasonInput.text?.toString()?.trim().orEmpty()
                viewModel.reject(user.uid, reason)
            }
            .setNegativeButton(getString(R.string.cancel), null)
            .show()
    }

    /**
     * Buka surat permohonan (data URI Base64 PDF): tulis ke cache lalu buka
     * via FileProvider agar bisa dibaca viewer PDF eksternal.
     */
    private fun openApplicationLetter(dataUri: String) {
        try {
            val base64 = dataUri.substringAfter("base64,", "")
            if (base64.isBlank()) throw IllegalArgumentException("empty")
            val bytes = android.util.Base64.decode(base64, android.util.Base64.DEFAULT)
            val file = java.io.File(cacheDir, "surat_permohonan_${System.currentTimeMillis()}.pdf")
            file.writeBytes(bytes)
            val uri = androidx.core.content.FileProvider.getUriForFile(
                this, "$packageName.fileprovider", file
            )
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/pdf")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NO_HISTORY)
            }
            startActivity(intent)
        } catch (e: Exception) {
            Toast.makeText(
                this,
                getString(R.string.applicant_letter_open_error, e.message.orEmpty()),
                Toast.LENGTH_LONG
            ).show()
        }
    }
}

/**
 * Daftar ringkas logbook di kartu log penilaian: judul + tanggal +
 * chip status + catatan mentor bila ada.
 */
class ApplicantLogbookAdapter(
    private val onItemClick: (Logbook) -> Unit = {}
) : androidx.recyclerview.widget.ListAdapter<Logbook, ApplicantLogbookAdapter.ViewHolder>(DIFF) {

    override fun onCreateViewHolder(parent: android.view.ViewGroup, viewType: Int): ViewHolder {
        val view = android.view.LayoutInflater.from(parent.context)
            .inflate(R.layout.item_applicant_logbook, parent, false)
        return ViewHolder(view, onItemClick)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) =
        holder.bind(getItem(position))

    class ViewHolder(
        view: android.view.View,
        private val onItemClick: (Logbook) -> Unit
    ) : androidx.recyclerview.widget.RecyclerView.ViewHolder(view) {
        private val titleText: android.widget.TextView = view.findViewById(R.id.logTitleText)
        private val dateText: android.widget.TextView = view.findViewById(R.id.logDateText)
        private val statusText: android.widget.TextView = view.findViewById(R.id.logStatusText)
        private val noteText: android.widget.TextView = view.findViewById(R.id.logNoteText)
        private val dateFormat =
            java.text.SimpleDateFormat("dd MMM yyyy", java.util.Locale("id"))

        fun bind(item: Logbook) {
            val context = itemView.context
            titleText.text = item.title.ifBlank { "-" }
            val date = item.createdAt?.toDate()
            dateText.text = if (date != null) dateFormat.format(date) else "-"
            val (label, bgRes, textRes) = when (item.status) {
                Logbook.STATUS_APPROVED -> Triple(
                    context.getString(R.string.status_approved),
                    R.drawable.bg_chip_accepted, R.color.chip_accepted_bg
                )
                Logbook.STATUS_REVISION -> Triple(
                    context.getString(R.string.status_revision),
                    R.drawable.bg_chip_rejected, R.color.chip_rejected_text
                )
                else -> Triple(
                    context.getString(R.string.status_pending),
                    R.drawable.bg_chip_status, R.color.login_text_secondary
                )
            }
            statusText.text = label
            statusText.setBackgroundResource(bgRes)
            statusText.setTextColor(
                androidx.core.content.ContextCompat.getColor(context, textRes)
            )
            if (item.mentorNotes.isNullOrBlank()) {
                noteText.visibility = android.view.View.GONE
            } else {
                noteText.visibility = android.view.View.VISIBLE
                noteText.text = context.getString(
                    R.string.applicant_logbook_note_label, item.mentorNotes
                )
            }
            // Klik baris -> riwayat penilaian logbook ini (mode mentor).
            itemView.setOnClickListener { onItemClick(item) }
        }
    }

    companion object {
        private val DIFF = object :
            androidx.recyclerview.widget.DiffUtil.ItemCallback<Logbook>() {
            override fun areItemsTheSame(old: Logbook, new: Logbook) = old.id == new.id
            override fun areContentsTheSame(old: Logbook, new: Logbook) = old == new
        }
    }
}
