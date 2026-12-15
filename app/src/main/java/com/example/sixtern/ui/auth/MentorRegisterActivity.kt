package com.example.sixtern.ui.auth

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import com.example.sixtern.R
import com.example.sixtern.data.model.SixternUser
import com.example.sixtern.databinding.ActivityMentorRegisterBinding

class MentorRegisterActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMentorRegisterBinding
    private val viewModel: MentorRegisterViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMentorRegisterBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.registerButton.setOnClickListener {
            validateAndRegister()
        }

        // Tautan "Sudah punya akun? Masuk" harus benar-benar membuka halaman
        // login (sebelumnya teks pasif sehingga tidak merespons ketukan).
        binding.loginPrompt.setOnClickListener { openLogin() }

        viewModel.state.observe(this) { state ->
            when (state) {
                is AuthUiState.Idle -> showLoading(false)
                is AuthUiState.Loading -> showLoading(true)
                is AuthUiState.Success -> {
                    showLoading(false)
                    // Pendaftar baru menunggu verifikasi prodi — arahkan ke
                    // login; mentor tetap bisa masuk dalam mode terbatas
                    // (Beranda, Notifikasi, Akun) sambil menunggu disetujui.
                    Toast.makeText(this, getString(R.string.register_mentor_pending_toast), Toast.LENGTH_LONG).show()
                    startActivity(Intent(this, LoginActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
                    viewModel.resetState()
                }
                is AuthUiState.Error -> {
                    showLoading(false)
                    Toast.makeText(this, state.message, Toast.LENGTH_LONG).show()
                    viewModel.resetState()
                }
            }
        }
    }

    /**
     * Validasi form di field masing-masing (sama seperti daftar mahasiswa):
     * nama lengkap minimal 5 karakter, email berformat valid, dan kata sandi
     * minimal 6 karakter. Field pertama yang salah langsung difokuskan.
     */
    private fun validateAndRegister() {
        binding.nameInput.error = null
        binding.emailInput.error = null
        binding.passwordLayout.error = null

        val name = binding.nameInput.text.toString()
        val nameError = SixternUser.nameError(name)
        if (nameError != null) {
            binding.nameInput.error = nameError
            binding.nameInput.requestFocus()
            return
        }

        val email = binding.emailInput.text.toString()
        val emailError = SixternUser.emailError(email)
        if (emailError != null) {
            binding.emailInput.error = emailError
            binding.emailInput.requestFocus()
            return
        }

        val password = binding.passwordInput.text.toString()
        val passwordError = SixternUser.passwordError(password)
        if (passwordError != null) {
            binding.passwordLayout.error = passwordError
            binding.passwordInput.requestFocus()
            return
        }

        viewModel.signUpMentor(email = email, password = password, name = name)
    }

    private fun showLoading(loading: Boolean) {
        binding.loadingBar.visibility = if (loading) View.VISIBLE else View.GONE
        binding.registerButton.isEnabled = !loading
    }

    /**
     * Kembali ke halaman login. Memakai CLEAR_TOP + SINGLE_TOP agar instance
     * LoginActivity yang sudah ada di stack dipakai ulang (tidak menumpuk),
     * dan tetap aman bila layar daftar dibuka tanpa login di bawahnya.
     */
    private fun openLogin() {
        startActivity(
            Intent(this, LoginActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        )
        finish()
    }
}
