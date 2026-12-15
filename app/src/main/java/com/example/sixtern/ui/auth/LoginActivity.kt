package com.example.sixtern.ui.auth

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import com.example.sixtern.R
import com.example.sixtern.data.model.SixternUser
import com.example.sixtern.databinding.ActivityLoginBinding
import com.example.sixtern.ui.home.StudentHomeActivity

class LoginActivity : AppCompatActivity() {

    private lateinit var binding: ActivityLoginBinding
    private val viewModel: AuthViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityLoginBinding.inflate(layoutInflater)
        setContentView(binding.root)

        // Satu pintu: role TIDAK dipilih di login, ikut data Firestore user saat signIn.

        binding.loginButton.setOnClickListener {
            validateAndSignIn()
        }

        binding.registerLink.setOnClickListener {
            startActivity(Intent(this, StudentRegisterActivity::class.java))
        }

        binding.mentorRegisterLink.setOnClickListener {
            startActivity(Intent(this, MentorRegisterActivity::class.java))
        }

        // Lupa kata sandi: verifikasi OTP ke email (semua peran) sebelum
        // mengatur kata sandi baru lewat tautan resmi Firebase.
        binding.forgotLink.setOnClickListener {
            startActivity(Intent(this, ForgotPasswordActivity::class.java))
        }

        viewModel.state.observe(this) { state ->
            when (state) {
                is AuthUiState.Idle -> showLoading(false)
                is AuthUiState.Loading -> showLoading(true)
                is AuthUiState.Success -> {
                    showLoading(false)
                    openHome(state.user)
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
     * Validasi login tampil di field masing-masing (bukan toast), sama seperti
     * form pendaftaran mahasiswa: email wajib berformat valid dan kata sandi
     * terisi minimal 6 karakter. Pesan error muncul di bawah field yang salah
     * dan field tersebut langsung difokuskan.
     */
    private fun validateAndSignIn() {
        binding.emailInput.error = null
        binding.passwordLayout.error = null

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

        viewModel.signIn(email, password)
    }

    private fun showLoading(loading: Boolean) {
        binding.loadingBar.visibility = if (loading) View.VISIBLE else View.GONE
        binding.loginButton.isEnabled = !loading
    }

    private fun openHome(user: SixternUser) {
        Toast.makeText(this, getString(R.string.login_welcome, user.name), Toast.LENGTH_SHORT).show()
        val intent = when (user.role) {
            SixternUser.ROLE_MENTOR -> Intent(this, MentorHomeActivity::class.java)
            SixternUser.ROLE_PRODI ->
                Intent(this, com.example.sixtern.ui.prodi.ProdiHomeActivity::class.java)
            else -> Intent(this, StudentHomeActivity::class.java)
        }
        intent.putExtra(EXTRA_USER_NAME, user.name)
        intent.putExtra(EXTRA_USER_ID, user.uid)
        startActivity(intent)
        finish()
    }

    companion object {
        const val EXTRA_USER_NAME = "extra_user_name"
        const val EXTRA_USER_ID = "extra_user_id"
    }
}
