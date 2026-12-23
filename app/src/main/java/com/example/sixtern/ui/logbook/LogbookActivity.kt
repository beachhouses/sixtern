package com.example.sixtern.ui.logbook

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.sixtern.R
import com.example.sixtern.data.model.Logbook
import com.example.sixtern.databinding.ActivityLogbookBinding
import com.example.sixtern.ui.auth.LoginActivity
import com.example.sixtern.ui.home.StudentNav
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.tabs.TabLayout

class LogbookActivity : AppCompatActivity() {

    private lateinit var binding: ActivityLogbookBinding
    private val viewModel: LogbookViewModel by viewModels()
    private lateinit var adapter: LogbookAdapter
    private var studentId: String = ""
    private var companyId: String = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityLogbookBinding.inflate(layoutInflater)
        setContentView(binding.root)
        studentId = intent.getStringExtra(LoginActivity.EXTRA_USER_ID).orEmpty()
        companyId = intent.getStringExtra(EXTRA_COMPANY_ID).orEmpty()
        adapter = LogbookAdapter(
            // Revisi: form diisi data lama + catatan mentor (baca saja).
            onFixClick = { logbook -> openForm(logbook, Logbook.STATUS_REVISION) },
            onItemClick = { logbook ->
                // Klik kartu -> riwayat penilaian logbook ini.
                val intent = Intent(this, LogbookHistoryActivity::class.java)
                intent.putExtra(LogbookHistoryActivity.EXTRA_LOGBOOK_ID, logbook.id)
                startActivity(intent)
            },
            // Belum direview mentor: isi boleh diubah lalu dihapus.
            onEditClick = { logbook -> openForm(logbook, Logbook.STATUS_PENDING) },
            onDeleteClick = { logbook -> confirmDelete(logbook) },
            // Ketuk info lampiran di kartu -> pratinjau gambar/PDF.
            onAttachmentClick = { logbook ->
                LogbookAttachmentPreview.show(
                    this, logbook.attachmentUrl.orEmpty(), logbook.attachmentName
                )
            }
        )
        binding.recyclerView.layoutManager = LinearLayoutManager(this)
        binding.recyclerView.adapter = adapter
<<<<<<< HEAD
        binding.logbookNav.itemIconTintList = null
=======
>>>>>>> 031499244d3cc7cf41fb8b376d78aa6853a1e364
        StudentNav.setup(binding.logbookNav, this, R.id.nav_logbook, studentId, companyId)
        viewModel.init(studentId, companyId)
        setupTabs()
        binding.addButton.setOnClickListener {
            // Wajib membawa uid + companyId: tanpa ini form menganggap
            // mahasiswa belum punya tempat magang dan simpan ditolak.
            val intent = Intent(this, LogbookFormActivity::class.java)
            intent.putExtra(LoginActivity.EXTRA_USER_ID, studentId)
            intent.putExtra(EXTRA_COMPANY_ID, viewModel.currentCompanyId())
            // Penanda: form dibuka dari daftar logbook. Setelah simpan berhasil
            // form cukup ditutup dan pengguna kembali ke daftar ini.
            intent.putExtra(LogbookFormActivity.EXTRA_FROM_LOGBOOK_LIST, true)
            startActivity(intent)
        }
        binding.swipeRefresh.setOnRefreshListener { viewModel.refresh() }
        viewModel.logbooks.observe(this) { render() }
        viewModel.filter.observe(this) { render() }
        // Belum punya tempat magang -> kartu pesan; daftar/tab/FAB disembunyikan.
        viewModel.companyReady.observe(this) { ready ->
            if (ready == null) return@observe
            binding.noCompanyCard.visibility = if (ready) View.GONE else View.VISIBLE
            binding.tabLayout.visibility = if (ready) View.VISIBLE else View.GONE
            binding.swipeRefresh.visibility = if (ready) View.VISIBLE else View.GONE
            binding.addButton.visibility = if (ready) View.VISIBLE else View.GONE
            // Nav di-set ulang dengan companyId segar hasil cek Firestore.
            StudentNav.setup(
                binding.logbookNav, this, R.id.nav_logbook, studentId,
                viewModel.currentCompanyId()
            )
        }
        viewModel.message.observe(this) { message ->
            if (message != null) {
                Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
                viewModel.clearMessage()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.refresh()
    }

    private fun setupTabs() {
        val tabs = binding.tabLayout
        tabs.addTab(tabs.newTab().setText("Semua"))
        tabs.addTab(tabs.newTab().setText("Disetujui"))
        tabs.addTab(tabs.newTab().setText("Revisi"))
        tabs.addOnTabSelectedListener(object : TabLayout.OnTabSelectedListener {
            override fun onTabSelected(tab: TabLayout.Tab) {
                viewModel.setFilter(
                    when (tab.position) {
                        1 -> LogbookViewModel.FILTER_APPROVED
                        2 -> LogbookViewModel.FILTER_REVISION
                        else -> LogbookViewModel.FILTER_ALL
                    }
                )
            }
            override fun onTabUnselected(tab: TabLayout.Tab) = Unit
            override fun onTabReselected(tab: TabLayout.Tab) = Unit
        })
    }

    private fun render() {
        binding.swipeRefresh.isRefreshing = false
        val list = viewModel.filtered()
        adapter.submit(list)
        binding.emptyText.visibility = if (list.isEmpty()) View.VISIBLE else View.GONE
        val tabs = binding.tabLayout
        tabs.getTabAt(0)?.text = "Semua"
        tabs.getTabAt(1)?.text = "Disetujui (" + viewModel.countApproved() + ")"
        tabs.getTabAt(2)?.text = "Revisi (" + viewModel.countRevision() + ")"
    }

    /**
     * Buka form logbook dengan data lama terisi.
     * `status` menentukan mode form: [Logbook.STATUS_REVISION] = perbaiki hasil
     * review mentor, [Logbook.STATUS_PENDING] = ubah logbook yang belum direview.
     */
    private fun openForm(logbook: Logbook, status: String) {
        val intent = Intent(this, LogbookFormActivity::class.java)
        intent.putExtra(LoginActivity.EXTRA_USER_ID, studentId)
        intent.putExtra(EXTRA_COMPANY_ID, viewModel.currentCompanyId())
        intent.putExtra(LogbookFormActivity.EXTRA_ID, logbook.id)
        intent.putExtra(LogbookFormActivity.EXTRA_TITLE, logbook.title)
        intent.putExtra(LogbookFormActivity.EXTRA_DESC, logbook.description)
        intent.putExtra(LogbookFormActivity.EXTRA_STATUS, status)
        // Form dibuka dari daftar: setelah simpan berhasil cukup ditutup
        // supaya kembali ke daftar logbook ini.
        intent.putExtra(LogbookFormActivity.EXTRA_FROM_LOGBOOK_LIST, true)
        // Catatan mentor terakhir ikut dibawa agar form menampilkannya (read-only).
        intent.putExtra(LogbookFormActivity.EXTRA_NOTES, logbook.mentorNotes.orEmpty())
        startActivity(intent)
    }

    /** Konfirmasi sebelum logbook yang belum direview mentor dihapus permanen. */
    private fun confirmDelete(logbook: Logbook) {
        MaterialAlertDialogBuilder(this)
            .setTitle(getString(R.string.logbook_delete_confirm_title))
            .setMessage(
                getString(R.string.logbook_delete_confirm_msg, logbook.title.ifBlank { "-" })
            )
            .setNegativeButton(getString(R.string.cancel), null)
            .setPositiveButton(getString(R.string.logbook_delete)) { _, _ ->
                viewModel.delete(logbook.id)
            }
            .show()
    }

    companion object {
        const val EXTRA_COMPANY_ID = "extra_company_id"
    }
}
