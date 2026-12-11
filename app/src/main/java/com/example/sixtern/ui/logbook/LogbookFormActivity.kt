package com.example.sixtern.ui.logbook

import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.example.sixtern.R
import com.example.sixtern.data.model.Logbook
import com.example.sixtern.databinding.ActivityLogbookFormBinding
import com.example.sixtern.ui.auth.LoginActivity
import com.example.sixtern.util.LogbookAttachment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class LogbookFormActivity : AppCompatActivity() {

    private lateinit var binding: ActivityLogbookFormBinding
    private val viewModel: LogbookViewModel by viewModels()
    private var editingId: String? = null

    /** Status logbook yang diubah: "pending" (belum direview) atau "revision". */
    private var editingStatus: String? = null

    /** URI lampiran yang baru dipilih (gambar/PDF, opsional, belum disimpan). */
    private var selectedAttachmentUri: Uri? = null

    /** Nama file lampiran yang dipilih (label + nama di dialog pratinjau). */
    private var selectedAttachmentName: String? = null

    /** True bila form dibuka dari layar daftar logbook (tombol +, Edit, Revisi). */
    private var openedFromLogbookList: Boolean = false

    /** Pilih gambar atau PDF dari penyimpanan. */
    private val pickFile = registerForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri == null) return@registerForActivityResult
        selectedAttachmentUri = uri
        val name = queryFileName(uri)
        selectedAttachmentName = name
        binding.attachmentNameText.text = getString(R.string.logbook_attachment_name, name)
        binding.attachmentNameText.visibility = View.VISIBLE
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityLogbookFormBinding.inflate(layoutInflater)
        setContentView(binding.root)
        val uid = intent.getStringExtra(LoginActivity.EXTRA_USER_ID).orEmpty()
        val companyId = intent.getStringExtra(LogbookActivity.EXTRA_COMPANY_ID).orEmpty()
        editingId = intent.getStringExtra(EXTRA_ID)
        editingStatus = intent.getStringExtra(EXTRA_STATUS)
        openedFromLogbookList = intent.getBooleanExtra(EXTRA_FROM_LOGBOOK_LIST, false)
        // Judul form mengikuti mode: ubah logbook (belum direview) / perbaiki revisi.
        if (!editingId.isNullOrBlank()) {
            binding.formTitleText.setText(
                if (editingStatus == Logbook.STATUS_REVISION) R.string.logbook_revision_title
                else R.string.logbook_edit_title
            )
        }
        binding.titleInput.setText(intent.getStringExtra(EXTRA_TITLE).orEmpty())
        // Deskripsi tersimpan sebagai HTML: tampilkan sebagai teks berformat
        // (Spannable ala Word).
        val descHtml = intent.getStringExtra(EXTRA_DESC).orEmpty()
        binding.descInput.setText(RichTextEditor.fromHtml(descHtml))

        // Catatan mentor terakhir (read-only) — tampil saat membuka revisi.
        val mentorNotes = intent.getStringExtra(EXTRA_NOTES).orEmpty()
        if (mentorNotes.isNotBlank()) {
            binding.mentorNotesLabel.visibility = View.VISIBLE
            binding.mentorNotesText.visibility = View.VISIBLE
            binding.mentorNotesText.text = mentorNotes
        }

        viewModel.init(uid, companyId)

        binding.header.backButton.setOnClickListener { finish() }

        // Toolbar format teks TERPILIH: tebal, miring, garis bawah, daftar
        // berbutir. Fitur warna teks & hapus format dihapus (11 Des 2026).
        binding.boldButton.setOnClickListener { RichTextEditor.toggleBold(binding.descInput) }
        binding.italicButton.setOnClickListener { RichTextEditor.toggleItalic(binding.descInput) }
        binding.underlineButton.setOnClickListener { RichTextEditor.toggleUnderline(binding.descInput) }
        binding.bulletButton.setOnClickListener { RichTextEditor.toggleBullets(binding.descInput) }

        binding.attachmentButton.setOnClickListener { pickFile.launch("*/*") }
        binding.saveButton.setOnClickListener { saveLogbook() }
        viewModel.saving.observe(this) { saving ->
            binding.loadingBar.visibility = if (saving) View.VISIBLE else View.GONE
            binding.saveButton.isEnabled = !saving
        }
        viewModel.message.observe(this) { message ->
            // Hanya menampilkan pesan; form TIDAK ditutup di sini supaya
            // kesalahan validasi (judul/keterangan kosong) bisa diperbaiki.
            if (message != null) {
                Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
                viewModel.clearMessage()
            }
        }
        // Simpan berhasil (logbook baru, ubah, atau perbaikan revisi):
        // form otomatis tertutup dan masuk ke layar daftar logbook.
        viewModel.saved.observe(this) { saved ->
            if (saved == true) {
                viewModel.consumeSaved()
                openLogbookList(uid, companyId)
            }
        }
    }

    /**
     * Setelah logbook BERHASIL disimpan, form otomatis ditutup dan pengguna
     * kembali ke layar daftar logbook.
     *
     * - Dibuka dari layar daftar (tombol +, Edit, Perbaiki Revisi): cukup
     *   `finish()`, layar daftar di belakangnya tampil lagi lalu menyegarkan
     *   diri lewat `onResume` + listener realtime.
     * - Dibuka dari tempat lain (badge Logbook Harian di beranda): layar daftar
     *   dibuka dengan CLEAR_TOP + SINGLE_TOP agar tidak menumpuk layar daftar
     *   bila ternyata sudah ada di back stack.
     */
    private fun openLogbookList(uid: String, companyId: String) {
        if (openedFromLogbookList) {
            finish()
            return
        }
        val intent = android.content.Intent(this, LogbookActivity::class.java)
        intent.putExtra(LoginActivity.EXTRA_USER_ID, uid)
        intent.putExtra(
            LogbookActivity.EXTRA_COMPANY_ID,
            viewModel.currentCompanyId().ifBlank { companyId }
        )
        intent.addFlags(
            android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP or
                android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP
        )
        startActivity(intent)
        finish()
    }

    /**
     * Simpan logbook. Lampiran yang dipilih dibaca + dikompres di background
     * menjadi data URI Base64 (gambar/PDF) agar mentor di perangkat lain bisa
     * membukanya. Tanpa lampiran baru, lampiran lama dipertahankan.
     */
    private fun saveLogbook() {
        val title = binding.titleInput.text.toString()
        // Spannable kolom disimpan sebagai HTML agar format tampil di daftar
        // & halaman review mentor.
        val description = RichTextEditor.toHtml(binding.descInput.text)
        val uri = selectedAttachmentUri
        val name = selectedAttachmentName
        if (uri == null) {
            viewModel.save(title, description, editingId, null, null, editingStatus)
            return
        }
        binding.loadingBar.visibility = View.VISIBLE
        binding.saveButton.isEnabled = false
        lifecycleScope.launch {
            val encoded = withContext(Dispatchers.IO) {
                try {
                    Result.success(
                        LogbookAttachment.encode(this@LogbookFormActivity, uri, name)
                    )
                } catch (e: Exception) {
                    Result.failure(e)
                }
            }
            binding.loadingBar.visibility = View.GONE
            binding.saveButton.isEnabled = true
            encoded.onSuccess { dataUri ->
                viewModel.save(title, description, editingId, dataUri, name, editingStatus)
            }.onFailure { error ->
                Toast.makeText(
                    this@LogbookFormActivity,
                    attachmentErrorMessage(error),
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    /** Pesan ramah saat lampiran gagal dibaca / tidak didukung. */
    private fun attachmentErrorMessage(error: Throwable): String {
        val reason = (error as? LogbookAttachment.AttachmentException)?.reason
        return when (reason) {
            LogbookAttachment.Reason.TOO_LARGE ->
                getString(R.string.logbook_attachment_pdf_too_large)
            LogbookAttachment.Reason.UNSUPPORTED_TYPE ->
                getString(R.string.logbook_attachment_invalid_type)
            else -> getString(R.string.logbook_attachment_read_error)
        }
    }

    private fun queryFileName(uri: Uri): String {
        var name = "lampiran"
        try {
            contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) name = cursor.getString(idx)
                }
            }
        } catch (e: Exception) {
            // Biarkan nama default.
        }
        return name
    }

    companion object {
        const val EXTRA_ID = "extra_id"
        const val EXTRA_TITLE = "extra_title"
        const val EXTRA_DESC = "extra_desc"
        const val EXTRA_NOTES = "extra_notes"

        /** Status logbook yang diubah: [Logbook.STATUS_PENDING] atau [Logbook.STATUS_REVISION]. */
        const val EXTRA_STATUS = "extra_status"

        /**
         * True bila form dibuka dari layar daftar logbook. Dipakai agar setelah
         * simpan berhasil cukup `finish()` (kembali ke daftar yang sudah ada).
         */
        const val EXTRA_FROM_LOGBOOK_LIST = "extra_from_logbook_list"

        /** Alias lama (kompatibel test): delegasi ke RichTextEditor. */
        fun fromHtml(html: String): android.text.Spanned = RichTextEditor.fromHtml(html)

        fun toHtml(raw: String): String {
            if (raw.isBlank()) return ""
            if (RichTextEditor.containsHtmlTag(raw)) return raw
            return RichTextEditor.toHtml(android.text.SpannedString(raw))
        }

        fun containsHtmlTag(raw: String): Boolean = RichTextEditor.containsHtmlTag(raw)
    }
}
