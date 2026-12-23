package com.example.sixtern.ui.evaluation

import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.example.sixtern.R
import com.example.sixtern.data.model.Evaluation
import com.example.sixtern.data.model.gradeOf
import com.example.sixtern.data.model.predicateOf
import com.example.sixtern.data.model.prodiApprovedScore
import com.example.sixtern.data.model.systemAttendanceScore
import com.example.sixtern.databinding.ActivityEvaluationBinding
import com.example.sixtern.util.setupPullToRefresh
import com.example.sixtern.ui.auth.LoginActivity
import com.example.sixtern.ui.home.StudentNav
import java.util.Locale

class EvaluationActivity : AppCompatActivity() {
    private lateinit var binding: ActivityEvaluationBinding
    private val viewModel: EvaluationViewModel by viewModels()

    companion object {
        /** Ambang batas kelulusan prodi (lihat mockup evaluasi). */
        const val PASS_THRESHOLD = 80.0
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityEvaluationBinding.inflate(layoutInflater)
        setContentView(binding.root)
        val uid = intent.getStringExtra(LoginActivity.EXTRA_USER_ID).orEmpty()
        viewModel.load(uid)
<<<<<<< HEAD
        binding.evalNav.itemIconTintList = null
=======
>>>>>>> 031499244d3cc7cf41fb8b376d78aa6853a1e364
        StudentNav.setup(binding.evalNav, this, R.id.nav_evaluation, uid)
        viewModel.companyId.observe(this) { companyId ->
            StudentNav.setup(binding.evalNav, this, R.id.nav_evaluation, uid, companyId)
        }
        viewModel.evaluation.observe(this) {
            renderEvaluation()
            binding.swipeRefresh.isRefreshing = false
        }
        viewModel.digest.observe(this) { renderEvaluation() }
        viewModel.userName.observe(this) { name -> binding.nameText.text = name }
        viewModel.message.observe(this) { message ->
            if (message != null) {
                Toast.makeText(this, message, Toast.LENGTH_LONG).show()
                viewModel.clearMessage()
            }
        }
        binding.downloadButton.setOnClickListener { viewModel.downloadPdf(this, uid) }
        binding.shareButton.setOnClickListener { viewModel.sharePdf(this, uid) }
        binding.swipeRefresh.setupPullToRefresh {
            if (uid.isNotBlank()) viewModel.load(uid)
            else binding.swipeRefresh.isRefreshing = false
        }
    }

    /**
     * Render layar ala mockup evaluasi: kartu ringkasan (rata-rata, grade,
     * predikat, SKS, ambang batas) + 3 kartu tri-partit.
     * Total = 50% mentor + 30% prodi (Tafsir 1: nilai mentor bila finalized,
     * 0 bila belum) + 20% sistem presensi/logbook dari digest, kecuali
     * `totalScore` tersimpan manual (> 0) dipakai apa adanya (legacy).
     */
    private fun renderEvaluation() {
        val evaluation = viewModel.evaluation.value
        if (evaluation == null) {
            binding.summaryCard.visibility = View.GONE
            binding.triHeader.visibility = View.GONE
            binding.mentorCard.visibility = View.GONE
            binding.supervisorCard.visibility = View.GONE
            binding.attendanceCard.visibility = View.GONE
            binding.emptyCard.visibility = View.VISIBLE
            return
        }
        binding.emptyCard.visibility = View.GONE
        binding.summaryCard.visibility = View.VISIBLE
        binding.triHeader.visibility = View.VISIBLE
        binding.mentorCard.visibility = View.VISIBLE
        binding.supervisorCard.visibility = View.VISIBLE
        binding.attendanceCard.visibility = View.VISIBLE

        val digest = viewModel.digest.value
        val mentor = evaluation.mentorScore
        val prodi = prodiApprovedScore(evaluation)
        val attendance = systemAttendanceScore(
            digest?.validPercent ?: 0,
            digest?.logbookDays ?: 0,
            digest?.totalDays ?: 0
        )
        val total = if (evaluation.totalScore > 0) evaluation.totalScore
            else com.example.sixtern.data.model.weightedTotal(mentor, prodi, attendance)
        binding.totalText.text = formatScore(total, decimals = 2)
        binding.gradeText.text = getString(R.string.eval_grade_label, gradeOf(total))
        binding.predicateText.text = predicateOf(total)

        if (evaluation.status == Evaluation.STATUS_FINALIZED) {
            binding.validationBadgeText.text = getString(R.string.eval_validated)
            binding.validationBadgeText.setBackgroundResource(R.drawable.bg_eval_validated)
            binding.validationBadgeText.setTextColor(
                ContextCompat.getColor(this, R.color.sixtern_success_green)
            )
        } else {
            binding.validationBadgeText.text = getString(R.string.eval_draft_badge)
            binding.validationBadgeText.setBackgroundResource(R.drawable.bg_login_badge)
            binding.validationBadgeText.setTextColor(
                ContextCompat.getColor(this, R.color.login_badge_text)
            )
        }

        val sksPercent = total.toInt().coerceIn(0, 100)
        binding.sksProgressBar.progress = sksPercent
        val passed = total >= PASS_THRESHOLD
        binding.sksText.text = getString(
            if (passed) R.string.eval_sks_done else R.string.eval_sks_pending,
            sksPercent
        )
        binding.sksText.setTextColor(
            ContextCompat.getColor(
                this,
                if (passed) R.color.sixtern_success_green else R.color.sixtern_alert_red
            )
        )
        binding.thresholdText.text = getString(
            if (passed) R.string.eval_threshold_ok else R.string.eval_threshold_fail
        )

        binding.mentorScoreValue.text = formatScore(mentor)
        binding.mentorGradeText.text = getString(R.string.eval_grade_small, gradeOf(mentor))
        binding.mentorBullet1.text = getString(R.string.eval_bullet_mentor_1)
        binding.mentorBullet2.text = getString(R.string.eval_bullet_mentor_2)
        binding.mentorBullet3.text = getString(R.string.eval_bullet_mentor_3)
        renderMentorExtras(evaluation)

        // Kartu prodi: TANPA grade. Skor = nilai mentor bila finalized, "-" bila belum.
        binding.supervisorBullet2Row.visibility = View.GONE
        if (evaluation.status == Evaluation.STATUS_FINALIZED) {
            binding.supervisorScoreValue.text = formatScore(prodi)
            binding.supervisorBullet1.text = getString(R.string.eval_prodi_approved)
        } else {
            binding.supervisorScoreValue.text = "-"
            binding.supervisorBullet1.text = getString(
                if (evaluation.status == Evaluation.STATUS_SUBMITTED) R.string.eval_prodi_waiting
                else R.string.eval_prodi_draft
            )
            if (evaluation.prodiNotes.isNotBlank()) {
                binding.supervisorBullet2Row.visibility = View.VISIBLE
                binding.supervisorBullet2.text = getString(
                    R.string.eval_prodi_returned, evaluation.prodiNotes
                )
            }
        }

        binding.attendanceScoreValue.text = formatScore(attendance)
        binding.attendanceGradeText.text =
            getString(R.string.eval_grade_small, gradeOf(attendance))
        binding.attendanceBullet1.text = getString(
            R.string.eval_bullet_attendance_1, digest?.validPercent ?: 0
        )
        binding.attendanceBullet2.text = getString(
            R.string.eval_bullet_attendance_2,
            digest?.logbookDays ?: 0, digest?.totalDays ?: 0
        )
    }

    /** Format skor: rata-rata 2 desimal (94.45), komponen 1 desimal (94.5). */
    private fun formatScore(score: Double, decimals: Int = 1): String =
        String.format(Locale.US, "%." + decimals + "f", score)

    /**
     * Nilai plus + persen kompetensi + catatan mentor di kartu pembimbing.
     * Bullet statis mockup tetap; baris dinamis Firestore tampil di bawahnya
     * bila ada. Kompetensi memakai ProgressBar + persen (sesuai form mentor).
     */
    private fun renderMentorExtras(evaluation: Evaluation) {
        val box = binding.mentorDynamicBox
        box.removeAllViews()
        val plus = evaluation.plusPoints.map { it.trim() }.filter { it.isNotEmpty() }
        val scores = evaluation.competencyScores
        plus.forEach { point ->
            box.addView(bulletRow("Nilai plus: $point"))
        }
        scores.toSortedMap().forEach { (name, pct) ->
            val percent = pct.coerceIn(0.0, 100.0).toInt()
            box.addView(competencyRow(name, percent))
        }
        box.visibility = if (plus.isEmpty() && scores.isEmpty()) View.GONE
        else View.VISIBLE
        val notes = evaluation.mentorNotes.trim()
        if (notes.isBlank()) {
            binding.mentorNotesText.visibility = View.GONE
        } else {
            binding.mentorNotesText.visibility = View.VISIBLE
            binding.mentorNotesText.text = getString(
                R.string.applicant_logbook_note_label, notes
            )
        }
    }

    /** Baris bullet teks sederhana ala bullet statis kartu evaluasi. */
    private fun bulletRow(text: String): android.view.View {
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
        val dot = android.widget.TextView(this).apply {
            setText("•")
            setTextColor(getColor(R.color.login_button))
            textSize = 14f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            val p = android.widget.LinearLayout.LayoutParams(
                android.widget.LinearLayout.LayoutParams.WRAP_CONTENT,
                android.widget.LinearLayout.LayoutParams.WRAP_CONTENT
            )
            p.topMargin = (1 * resources.displayMetrics.density).toInt()
            layoutParams = p
        }
        val body = android.widget.TextView(this).apply {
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

    /** Baris kompetensi: nama + persen + ProgressBar (baca-saja). */
    private fun competencyRow(name: String, percent: Int): android.view.View {
        val box = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.bg_login_input)
            val pad = (12 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad, pad, pad)
            val p = android.widget.LinearLayout.LayoutParams(
                android.widget.LinearLayout.LayoutParams.MATCH_PARENT,
                android.widget.LinearLayout.LayoutParams.WRAP_CONTENT
            )
            p.topMargin = (6 * resources.displayMetrics.density).toInt()
            layoutParams = p
        }
        val top = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
        }
        val nameView = android.widget.TextView(this).apply {
            setText(name)
            setTextColor(getColor(R.color.login_text_primary))
            textSize = 13f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            layoutParams = android.widget.LinearLayout.LayoutParams(
                0, android.widget.LinearLayout.LayoutParams.WRAP_CONTENT, 1f
            )
        }
        val pctView = android.widget.TextView(this).apply {
            setText(getString(R.string.mentor_eval_competency_percent, percent))
            setTextColor(getColor(R.color.login_button))
            textSize = 13f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
        }
        top.addView(nameView)
        top.addView(pctView)
        val bar = android.widget.ProgressBar(
            this, null, android.R.attr.progressBarStyleHorizontal
        ).apply {
            max = 100
            progress = percent
            progressDrawable = getDrawable(R.drawable.progress_sks)
            val p = android.widget.LinearLayout.LayoutParams(
                android.widget.LinearLayout.LayoutParams.MATCH_PARENT,
                (8 * resources.displayMetrics.density).toInt()
            )
            p.topMargin = (8 * resources.displayMetrics.density).toInt()
            layoutParams = p
        }
        box.addView(top)
        box.addView(bar)
        return box
    }
}
