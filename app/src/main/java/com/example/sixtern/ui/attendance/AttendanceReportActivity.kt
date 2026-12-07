package com.example.sixtern.ui.attendance

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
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
import com.example.sixtern.data.model.Attendance
import com.example.sixtern.data.repository.InternshipRepository
import com.example.sixtern.databinding.ActivityAttendanceReportBinding
import com.example.sixtern.util.SelfieImage
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// ===================== ViewModel =====================

sealed class AttendanceReportState {
    data object Loading : AttendanceReportState()
    data class Loaded(val records: List<Attendance>) : AttendanceReportState()
    data class Error(val message: String) : AttendanceReportState()
}

class AttendanceReportViewModel(
    private val repo: InternshipRepository = InternshipRepository()
) : ViewModel() {

    private val _state = MutableLiveData<AttendanceReportState>(AttendanceReportState.Loading)
    val state: LiveData<AttendanceReportState> = _state

    /**
     * @param fromRefresh true saat dipicu pull-to-refresh: paksa baca server
     * (hindari cache basi) dan jangan ganti ke Loading agar konten lama tetap
     * tampil — spinner SwipeRefreshLayout sudah cukup sebagai indikator.
     */
    fun load(studentId: String, fromRefresh: Boolean = false) {
        if (!fromRefresh) _state.value = AttendanceReportState.Loading
        viewModelScope.launch {
            try {
                val records = repo.getAttendanceByStudent(studentId, forceServer = fromRefresh)
                _state.value = AttendanceReportState.Loaded(records)
            } catch (e: Exception) {
                _state.value = AttendanceReportState.Error(
                    e.message ?: "Gagal memuat data absensi"
                )
            }
        }
    }
}

// ===================== Adapter =====================

class AttendanceReportAdapter : ListAdapter<Attendance, AttendanceReportAdapter.VH>(
    object : DiffUtil.ItemCallback<Attendance>() {
        override fun areItemsTheSame(a: Attendance, b: Attendance) = a.id == b.id
        override fun areContentsTheSame(a: Attendance, b: Attendance) = a == b
    }
) {
    private val sdf = SimpleDateFormat("dd MMM yyyy, HH:mm", Locale("id", "ID"))

    /** 272 -> "4 jam 32 menit"; 45 -> "45 menit"; 60 -> "1 jam". */
    private fun formatDuration(totalMinutes: Int): String {
        val hours = totalMinutes / 60
        val minutes = totalMinutes % 60
        return when {
            hours > 0 && minutes > 0 -> "$hours jam $minutes menit"
            hours > 0 -> "$hours jam"
            else -> "$minutes menit"
        }
    }

    inner class VH(view: View) : RecyclerView.ViewHolder(view) {
        val typeBadge: TextView = view.findViewById(R.id.attendanceTypeBadge)
        val timeText: TextView = view.findViewById(R.id.attendanceTime)
        val lateText: TextView = view.findViewById(R.id.attendanceLateStatus)
        val radiusText: TextView = view.findViewById(R.id.attendanceRadiusStatus)
        val selfie: ImageView = view.findViewById(R.id.attendanceSelfie)
        val selfieHint: TextView = view.findViewById(R.id.attendanceSelfieHint)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val v = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_attendance_report, parent, false)
        // Sudut thumbnail selfie mengikuti bentuk background (rounded 12dp).
        v.findViewById<ImageView>(R.id.attendanceSelfie).clipToOutline = true
        return VH(v)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        val item = getItem(position)
        val ctx = holder.itemView.context

        // Tipe absen
        if (item.type == Attendance.TYPE_IN) {
            holder.typeBadge.text = ctx.getString(R.string.attendance_type_in)
            holder.typeBadge.setBackgroundResource(R.drawable.bg_button_green)
        } else {
            holder.typeBadge.text = ctx.getString(R.string.attendance_type_out)
            holder.typeBadge.setBackgroundResource(R.drawable.bg_login_button)
        }

        // Waktu
        val ts = item.timestamp?.toDate() ?: Date(0)
        holder.timeText.text = sdf.format(ts)

        // Status telat (hanya relevan untuk absen masuk)
        if (item.type == Attendance.TYPE_IN) {
            if (item.isLate) {
                holder.lateText.text = ctx.getString(R.string.attendance_late, formatDuration(item.lateMinutes))
                holder.lateText.setTextColor(
                    ContextCompat.getColor(ctx, R.color.chip_rejected_bg)
                )
            } else {
                holder.lateText.text = ctx.getString(R.string.attendance_ontime)
                holder.lateText.setTextColor(
                    ContextCompat.getColor(ctx, R.color.sixtern_success_green)
                )
            }
            holder.lateText.visibility = View.VISIBLE
        } else {
            holder.lateText.visibility = View.GONE
        }

        // Status radius
        if (item.isValid) {
            holder.radiusText.text = ctx.getString(R.string.attendance_in_radius)
            holder.radiusText.setTextColor(
                ContextCompat.getColor(ctx, R.color.sixtern_success_green)
            )
        } else {
            holder.radiusText.text = ctx.getString(R.string.attendance_out_radius)
            holder.radiusText.setTextColor(
                ContextCompat.getColor(ctx, R.color.chip_rejected_bg)
            )
        }

        // Selfie absensi: thumbnail dari Base64 (data:image...), ketuk = perbesar.
        val typeLabel = ctx.getString(
            if (item.type == Attendance.TYPE_IN) R.string.attendance_type_in
            else R.string.attendance_type_out
        )
        if (SelfieImage.hasSelfie(item.photoUrl)) {
            val px = (72 * ctx.resources.displayMetrics.density).toInt()
            val thumb = SelfieImage.decodeThumb(item.photoUrl, px)
            if (thumb != null) {
                holder.selfie.setPadding(0, 0, 0, 0)
                holder.selfie.scaleType = ImageView.ScaleType.CENTER_CROP
                holder.selfie.setImageBitmap(thumb)
            } else {
                holder.selfie.setPadding(0, 0, 0, 0)
                holder.selfie.scaleType = ImageView.ScaleType.CENTER_INSIDE
                holder.selfie.setImageResource(R.drawable.ic_nav_profile)
            }
            holder.selfieHint.text = ctx.getString(R.string.attendance_selfie_tap_hint)
            val timeLabel = sdf.format(ts)
            holder.selfie.setOnClickListener { showSelfie(ctx, item, typeLabel, timeLabel) }
            holder.itemView.setOnClickListener { showSelfie(ctx, item, typeLabel, timeLabel) }
        } else {
            holder.selfie.setPadding(
                (18 * ctx.resources.displayMetrics.density).toInt(),
                (18 * ctx.resources.displayMetrics.density).toInt(),
                (18 * ctx.resources.displayMetrics.density).toInt(),
                (18 * ctx.resources.displayMetrics.density).toInt()
            )
            holder.selfie.scaleType = ImageView.ScaleType.CENTER_INSIDE
            holder.selfie.setImageResource(R.drawable.ic_nav_profile)
            holder.selfieHint.text = ctx.getString(R.string.attendance_selfie_none)
            holder.selfie.setOnClickListener(null)
            holder.itemView.setOnClickListener(null)
        }
    }

    /** Dialog selfie ukuran besar untuk memeriksa keaslian foto absensi. */
    private fun showSelfie(
        ctx: android.content.Context,
        item: Attendance,
        typeLabel: String,
        timeLabel: String
    ) {
        val bitmap = SelfieImage.decode(item.photoUrl)
        if (bitmap == null) {
            Toast.makeText(ctx, R.string.attendance_selfie_failed, Toast.LENGTH_SHORT).show()
            return
        }
        val view = LayoutInflater.from(ctx).inflate(R.layout.dialog_selfie_view, null)
        view.findViewById<ImageView>(R.id.selfieFull).setImageBitmap(bitmap)
        view.findViewById<TextView>(R.id.selfieCaption).text =
            ctx.getString(R.string.attendance_selfie_dialog_caption, typeLabel, timeLabel)
        com.google.android.material.dialog.MaterialAlertDialogBuilder(ctx)
            .setTitle(ctx.getString(R.string.attendance_selfie_label))
            .setView(view)
            .setPositiveButton(android.R.string.ok, null)
            .show()
    }
}

// ===================== Activity =====================

/**
 * Laporan absensi satu mahasiswa — dibuka dari tab Peserta mentor dan dari
 * detail verifikasi mahasiswa sisi prodi. Menampilkan tiap record: tipe
 * (masuk/pulang), waktu, status telat, radius, dan selfie absensinya.
 */
class AttendanceReportActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_STUDENT_ID = "extra_student_id"
        const val EXTRA_STUDENT_NAME = "extra_student_name"
    }

    private lateinit var binding: ActivityAttendanceReportBinding
    private val viewModel: AttendanceReportViewModel by viewModels()
    private lateinit var adapter: AttendanceReportAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityAttendanceReportBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val studentId = intent.getStringExtra(EXTRA_STUDENT_ID).orEmpty()
        val studentName = intent.getStringExtra(EXTRA_STUDENT_NAME).orEmpty()

        binding.reportTitle.text = getString(R.string.attendance_report_title)
        binding.reportStudentName.text = studentName.ifBlank { "-" }

        binding.header.backButton.setOnClickListener { finish() }

        binding.swipeRefresh.setColorSchemeResources(R.color.login_button, R.color.sixtern_success_green)
        binding.swipeRefresh.setOnRefreshListener {
            if (studentId.isNotBlank()) viewModel.load(studentId, fromRefresh = true)
        }

        adapter = AttendanceReportAdapter()
        binding.attendanceRecycler.layoutManager = LinearLayoutManager(this)
        binding.attendanceRecycler.adapter = adapter

        viewModel.state.observe(this) { state ->
            when (state) {
                is AttendanceReportState.Loading -> {
                    binding.loadingBar.visibility = View.VISIBLE
                    binding.emptyState.visibility = View.GONE
                    binding.attendanceRecycler.visibility = View.GONE
                }
                is AttendanceReportState.Loaded -> {
                    binding.loadingBar.visibility = View.GONE
                    binding.swipeRefresh.isRefreshing = false
                    if (state.records.isEmpty()) {
                        binding.emptyState.visibility = View.VISIBLE
                        binding.attendanceRecycler.visibility = View.GONE
                        binding.summaryCard.visibility = View.GONE
                    } else {
                        binding.emptyState.visibility = View.GONE
                        binding.attendanceRecycler.visibility = View.VISIBLE
                        adapter.submitList(state.records)
                        // Hitung ringkasan
                        val inRecords = state.records.filter { it.type == Attendance.TYPE_IN }
                        val outRecords = state.records.filter { it.type == Attendance.TYPE_OUT }
                        val lateCount = inRecords.count { it.isLate }
                        val invalidCount = state.records.count { !it.isValid }
                        binding.summaryIn.text = getString(R.string.attendance_summary_in, inRecords.size)
                        binding.summaryOut.text = getString(R.string.attendance_summary_out, outRecords.size)
                        binding.summaryLate.text = getString(R.string.attendance_summary_late, lateCount)
                        binding.summaryInvalid.text = getString(R.string.attendance_summary_invalid, invalidCount)
                        binding.summaryCard.visibility = View.VISIBLE
                    }
                }
                is AttendanceReportState.Error -> {
                    binding.loadingBar.visibility = View.GONE
                    binding.swipeRefresh.isRefreshing = false
                    binding.emptyState.visibility = View.VISIBLE
                    binding.attendanceRecycler.visibility = View.GONE
                    Toast.makeText(this, state.message, Toast.LENGTH_LONG).show()
                }
            }
        }

        if (studentId.isNotBlank()) viewModel.load(studentId)
    }
}
