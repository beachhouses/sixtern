package com.example.sixtern.ui.auth

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import com.example.sixtern.R
import com.example.sixtern.databinding.ActivityStudentRegisterBinding

class StudentRegisterActivity : AppCompatActivity() {

    private lateinit var binding: ActivityStudentRegisterBinding
    private val viewModel: AuthViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityStudentRegisterBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.registerButton.setOnClickListener {
            // companyId dikosongkan: tempat magang dipilih nanti di dashboard.
            if (binding.nameInput.text.toString().trim().length < 5) {
                binding.nameInput.error = "Nama lengkap minimal 5 karakter"
                return@setOnClickListener
            }
            viewModel.signUpStudent(
                email = binding.emailInput.text.toString(),
                password = binding.passwordInput.text.toString(),
                name = binding.nameInput.text.toString(),
                nim = binding.nimInput.text.toString(),
                companyId = ""
            )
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
