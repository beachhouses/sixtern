package com.example.sixtern.ui.profile

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.view.View
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.sixtern.R
import com.example.sixtern.data.model.SixternUser
import com.example.sixtern.data.repository.AuthRepository
import com.example.sixtern.databinding.ActivityStudentProfileEditBinding
import com.example.sixtern.ui.auth.LoginActivity
import kotlinx.coroutines.launch

class StudentProfileEditViewModel(
    private val repository: AuthRepository = AuthRepository()
) : ViewModel() {

    private val _user = MutableLiveData<SixternUser?>()
    val user: LiveData<SixternUser?> = _user

    private val _saving = MutableLiveData(false)
    val saving: LiveData<Boolean> = _saving

    private val _message = MutableLiveData<String?>()
    val message: LiveData<String?> = _message

    fun load(uid: String) {
        viewModelScope.launch {
            _user.value = try { repository.getUser(uid) } catch (e: Exception) { null }
        }
    }

    fun save(
        uid: String,
        bio: String,
        age: String,
        phone: String,
        skillsRaw: String,
        portfolioUrl: String,
        linkedinUrl: String = "",
        cvUrl: String = ""
    ) {
        // CV wajib ada (file baru dipilih atau CV lama tersimpan). Profil
        // mahasiswa tidak boleh disimpan tanpa CV.
        val cleanCvUrl = cvUrl.trim()
        if (cleanCvUrl.isEmpty()) {
            _message.value = "CV wajib diunggah (PDF) sebelum profil disimpan"
            return
        }
        // Usia opsional, tetapi bila diisi harus angka dan maksimal 25 tahun.
        val cleanAge = age.trim()
        if (cleanAge.isNotEmpty()) {
            val ageValue = cleanAge.toIntOrNull()
            if (ageValue == null) {
                _message.value = "Usia harus berupa angka"
                return
            }
            if (ageValue <= 0) {
                _message.value = "Usia harus lebih dari 0 tahun"
                return
            }
            if (ageValue > MAX_AGE) {
                _message.value = "Usia tidak boleh lebih dari $MAX_AGE tahun"
                return
            }
        }
        val skills = skillsRaw.split(",", ";", "\n")
            .map { it.trim() }.filter { it.isNotEmpty() }
        viewModelScope.launch {
            _saving.value = true
            try {
                repository.updateStudentProfile(
                    uid = uid,
                    bio = bio.trim(),
                    age = cleanAge,
                    phone = phone.trim(),
                    skills = skills,
                    portfolioUrl = portfolioUrl.trim(),
                    linkedinUrl = linkedinUrl.trim(),
                    cvUrl = cleanCvUrl
                )
                _message.value = "Profil berhasil disimpan"
            } catch (e: Exception) {
                _message.value = "Gagal menyimpan: ${e.message}"
            }
            _saving.value = false
        }
    }

    fun clearMessage() { _message.value = null }

    companion object {
        /** Batas usia maksimal yang boleh diisi pada profil mahasiswa. */
        const val MAX_AGE = 25

        /**
         * Gabungkan CV yang baru dipilih dengan CV yang sudah tersimpan:
         * file baru selalu menang, selain itu CV lama dipertahankan.
         * Hasil kosong berarti CV belum ada sehingga simpan ditolak di [save].
         */
        fun resolveCvUrl(selectedCvUrl: String?, savedCvUrl: String?): String {
            val selected = selectedCvUrl?.trim().orEmpty()
            return selected.ifBlank { savedCvUrl?.trim().orEmpty() }
        }
    }
}

class StudentProfileEditActivity : AppCompatActivity() {

    private lateinit var binding: ActivityStudentProfileEditBinding
    private val viewModel: StudentProfileEditViewModel by viewModels()
    /** URI file PDF yang dipilih user (belum disimpan ke Firestore). */
    private var selectedCvUri: Uri? = null

    private val pickPdf = registerForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri == null) return@registerForActivityResult
        selectedCvUri = uri
        // Tampilkan nama file sebagai konfirmasi
        val name = getFileName(uri)
        binding.cvFileNameText.text = name
        binding.cvFileNameText.visibility = View.VISIBLE
        // CV siap disimpan: status berubah hijau tanpa menunggu simpan.
        binding.cvStatusText.text = getString(R.string.cv_uploaded)
        binding.cvStatusText.setTextColor(
            ContextCompat.getColor(this, R.color.sixtern_green_deep)
        )
        binding.cvStatusText.visibility = View.VISIBLE
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityStudentProfileEditBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val uid = intent.getStringExtra(LoginActivity.EXTRA_USER_ID).orEmpty()

        binding.header.backButton.setOnClickListener { finish() }

        viewModel.message.observe(this) { msg ->
            if (msg != null) {
                Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
                viewModel.clearMessage()
                if (msg.contains("berhasil")) finish()
            }
        }

        viewModel.saving.observe(this) { saving ->
            binding.saveButton.isEnabled = !saving
            binding.loadingIndicator.visibility = if (saving) View.VISIBLE else View.GONE
        }

        viewModel.user.observe(this) { user ->
            if (user == null) return@observe
            binding.bioInput.setText(user.bio)
            binding.ageInput.setText(user.age)
            binding.phoneInput.setText(user.phone)
            binding.skillsInput.setText(user.skills.joinToString(", "))
            binding.portfolioInput.setText(user.portfolioUrl)
            binding.linkedinInput.setText(user.linkedinUrl)
            // Tampilkan status CV yang sudah ada: hijau bila sudah diunggah,
            // merah bila belum (CV wajib sebelum profil bisa disimpan).
            binding.cvStatusText.visibility = View.VISIBLE
            if (user.cvUrl.isNotBlank()) {
                binding.cvStatusText.text = getString(R.string.cv_uploaded)
                binding.cvStatusText.setTextColor(
                    ContextCompat.getColor(this, R.color.sixtern_green_deep)
                )
            } else {
                binding.cvStatusText.text = getString(R.string.cv_not_uploaded)
                binding.cvStatusText.setTextColor(
                    ContextCompat.getColor(this, R.color.chip_rejected_text)
                )
            }
        }

        binding.cvUploadButton.setOnClickListener {
            pickPdf.launch("application/pdf")
        }

        binding.saveButton.setOnClickListener {
            // cvUrl: file baru yang dipilih selalu menang; bila tidak memilih
            // file, CV lama dari Firestore dipertahankan. CV wajib ada —
            // validasi (tolak simpan bila kosong) ada di ViewModel.
            val cvUrl = StudentProfileEditViewModel.resolveCvUrl(
                selectedCvUri?.toString(),
                viewModel.user.value?.cvUrl
            )
            viewModel.save(
                uid = uid,
                bio = binding.bioInput.text?.toString().orEmpty(),
                age = binding.ageInput.text?.toString().orEmpty(),
                phone = binding.phoneInput.text?.toString().orEmpty(),
                skillsRaw = binding.skillsInput.text?.toString().orEmpty(),
                portfolioUrl = binding.portfolioInput.text?.toString().orEmpty(),
                linkedinUrl = binding.linkedinInput.text?.toString().orEmpty(),
                cvUrl = cvUrl
            )
        }

        if (uid.isNotBlank()) viewModel.load(uid)
    }

    private fun getFileName(uri: Uri): String {
        var name = "cv.pdf"
        try {
            contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0 && cursor.moveToFirst()) name = cursor.getString(idx)
            }
        } catch (_: Exception) {}
        return name
    }
}
