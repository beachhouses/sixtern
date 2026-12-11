package com.example.sixtern.ui.logbook

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import com.example.sixtern.R
import com.example.sixtern.data.model.Logbook
import com.example.sixtern.util.LogbookAttachment
import java.text.SimpleDateFormat
import java.util.Locale

class LogbookAdapter(
    private val onFixClick: (Logbook) -> Unit,
    private val onItemClick: (Logbook) -> Unit = {},
    /** Ubah isi logbook yang belum direview mentor. */
    private val onEditClick: (Logbook) -> Unit = {},
    /** Hapus logbook yang belum direview mentor. */
    private val onDeleteClick: (Logbook) -> Unit = {},
    /** Ketuk info lampiran -> pratinjau gambar/PDF. */
    private val onAttachmentClick: (Logbook) -> Unit = {}
) : RecyclerView.Adapter<LogbookAdapter.ViewHolder>() {

    private val items = mutableListOf<Logbook>()

    fun submit(list: List<Logbook>) {
        items.clear()
        items.addAll(list)
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_logbook, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.bind(items[position])
    }

    override fun getItemCount(): Int = items.size

    inner class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        private val dayText: TextView = view.findViewById(R.id.dayText)
        private val monthText: TextView = view.findViewById(R.id.monthText)
        private val titleText: TextView = view.findViewById(R.id.titleText)
        private val statusText: TextView = view.findViewById(R.id.statusText)
        private val notesBox: LinearLayout = view.findViewById(R.id.notesBox)
        private val notesText: TextView = view.findViewById(R.id.notesText)
        private val descText: TextView = view.findViewById(R.id.descText)
        private val attachmentIcon: ImageView = view.findViewById(R.id.attachmentIcon)
        private val attachmentInfoText: TextView = view.findViewById(R.id.attachmentInfoText)
        private val fixButton: Button = view.findViewById(R.id.fixButton)
        /** Baris aksi khusus logbook yang belum direview (Edit + Hapus). */
        private val pendingActions: LinearLayout = view.findViewById(R.id.pendingActions)
        private val editButton: Button = view.findViewById(R.id.editButton)
        private val deleteButton: Button = view.findViewById(R.id.deleteButton)
        private val dayFormat = SimpleDateFormat("dd", Locale("id"))
        private val monthFormat = SimpleDateFormat("MMM", Locale("id"))

        fun bind(item: Logbook) {
            val context = itemView.context
            titleText.text = item.title.ifBlank { "-" }
            // Lingkaran tanggal: tanggal + bulan singkat (mis. "12" / "Nov").
            val date = item.createdAt?.toDate()
            if (date != null) {
                dayText.text = dayFormat.format(date)
                monthText.text = monthFormat.format(date).replaceFirstChar { it.uppercase() }
            } else {
                dayText.text = "--"
                monthText.text = "---"
            }
            // Deskripsi: potong 140 karakter agar kartu tetap ramping.
            descText.text = RichTextEditor.fromHtml(stripForCard(item.description))
            // Info lampiran: nama file (baru) / label tipe / segmen URI (lama).
            val attachment = item.attachmentUrl.orEmpty()
            if (attachment.isBlank()) {
                attachmentIcon.visibility = View.GONE
                attachmentInfoText.visibility = View.GONE
            } else {
                val label = LogbookAttachment.displayName(
                    attachment,
                    item.attachmentName,
                    context.getString(R.string.logbook_attachment_image),
                    context.getString(R.string.logbook_attachment_pdf)
                )
                attachmentIcon.visibility = View.VISIBLE
                attachmentInfoText.visibility = View.VISIBLE
                attachmentInfoText.text = context.getString(
                    R.string.logbook_card_attachment, label
                )
                // Ketuk ikon/teks lampiran -> pratinjau gambar atau PDF.
                val openPreview = View.OnClickListener { onAttachmentClick(item) }
                attachmentIcon.setOnClickListener(openPreview)
                attachmentInfoText.setOnClickListener(openPreview)
            }
            // Chip status: background + teks berwarna sesuai status.
            val (label, bgRes, textColor) = when (item.status) {
                Logbook.STATUS_APPROVED -> Triple(
                    context.getString(R.string.status_approved),
                    R.drawable.bg_login_badge, R.color.chip_logbook_approved_text
                )
                Logbook.STATUS_REVISION -> Triple(
                    context.getString(R.string.status_revision),
                    R.drawable.bg_chip_revision, R.color.chip_logbook_revision_text
                )
                else -> Triple(
                    context.getString(R.string.status_pending),
                    R.drawable.bg_chip_pending, R.color.chip_logbook_pending_text
                )
            }
            statusText.text = label
            statusText.setBackgroundResource(bgRes)
            statusText.setTextColor(ContextCompat.getColor(context, textColor))
            if (item.mentorNotes.isNullOrBlank()) {
                notesBox.visibility = View.GONE
            } else {
                notesBox.visibility = View.VISIBLE
                notesText.text = item.mentorNotes
            }
            if (item.status == Logbook.STATUS_REVISION) {
                fixButton.visibility = View.VISIBLE
                fixButton.setOnClickListener { onFixClick(item) }
            } else {
                fixButton.visibility = View.GONE
            }
            // Logbook yang belum direview mentor masih bisa diubah / dihapus.
            if (item.canStudentModify) {
                pendingActions.visibility = View.VISIBLE
                editButton.setOnClickListener { onEditClick(item) }
                deleteButton.setOnClickListener { onDeleteClick(item) }
            } else {
                pendingActions.visibility = View.GONE
            }
            // Klik kartu (di luar tombol revisi) -> riwayat penilaian.
            // Klik tombol tetap ke tombolnya sendiri, tidak memicu klik kartu.
            itemView.setOnClickListener { onItemClick(item) }
        }

        /**
         * Siapkan deskripsi untuk kartu: dari HTML -> teks polos, potong
         * 140 karakter agar kartu ramping (detail penuh ada di form revisi).
         */
        private fun stripForCard(html: String): String {
            if (html.isBlank()) return ""
            val plain = try {
                @Suppress("DEPRECATION")
                android.text.Html.fromHtml(html).toString().trim()
            } catch (e: Exception) {
                html
            }.replace(Regex("\\s+"), " ")
            return if (plain.length > 140) plain.take(137).trimEnd() + "..." else plain
        }
    }
}
