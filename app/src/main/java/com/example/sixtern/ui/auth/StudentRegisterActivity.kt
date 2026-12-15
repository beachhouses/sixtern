package com.example.sixtern.ui.auth

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import com.example.sixtern.R
import com.example.sixtern.data.model.SixternUser
import com.example.sixtern.databinding.ActivityStudentRegisterBinding

class StudentRegisterActivity : AppCompatActivity() {

    private lateinit var binding: ActivityStudentRegisterBinding
    private val viewModel: AuthViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityStudentRegisterBinding.inflate(layoutInflater)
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
                    // Pendaftar baru pending — arahkan ke login agar masuk
                    // dalam mode terbatas (lengkapi profil dulu).
                    Toast.makeText(this, getString(R.string.register_student_pending_toast), Toast.LENGTH_LONG).show()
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
     * Validasi form di field masing-masing (gaya yang sama dengan kolom nama):
     * nama minimal 5 karakter, NIM tepat 9 digit angka, email berformat valid,
     * dan kata sandi minimal 6 karakter. Field pertama yang salah difokuskan.
     */
    private fun validateAndRegister() {
        binding.nameInput.error = null
        binding.nimInput.error = null
        binding.emailInput.error = null
        binding.passwordLayout.error = null

        val name = binding.nameInput.text.toString()
        val nameError = SixternUser.nameError(name)
        if (nameError != null) {
            binding.nameInput.error = nameError
            binding.nameInput.requestFocus()
            return
        }

        val nim = binding.nimInput.text.toString()
        if (!SixternUser.isValidNim(nim)) {
            binding.nimInput.error = getString(R.string.nim_format_hint)
            binding.nimInput.requestFocus()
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

        // companyId dikosongkan: tempat magang dipilih nanti di dashboard.
        viewModel.signUpStudent(
            email = email,
            password = password,
            name = name,
            nim = nim,
            companyId = ""
        )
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
