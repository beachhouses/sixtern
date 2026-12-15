package com.example.sixtern.ui.auth

import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.sixtern.R
import com.example.sixtern.data.model.PasswordReset
import com.example.sixtern.data.model.SixternUser
import com.example.sixtern.data.repository.AuthRepository
import com.example.sixtern.databinding.ActivityForgotPasswordBinding
import com.example.sixtern.util.EmailOtpSender
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.random.Random

/** Tahap layar lupa sandi: input email -> input OTP -> verifikasi berhasil. */
sealed class ForgotUiState {
    data object Email : ForgotUiState()
    data object Loading : ForgotUiState()
    data class OtpSent(val email: String) : ForgotUiState()
    data class Verified(val email: String) : ForgotUiState()
}

class ForgotPasswordViewModel(
    private val repository: AuthRepository = AuthRepository()
) : ViewModel() {

    private val _state = MutableLiveData<ForgotUiState>(ForgotUiState.Email)
    val state: LiveData<ForgotUiState> = _state

    /** Pesan berkode (mis. "EMAIL_NOT_FOUND") agar ViewModel bebas Context. */
    private val _message = MutableLiveData<String?>(null)
    val message: LiveData<String?> = _message

    /** Sisa detik sebelum boleh minta kode baru (0 = boleh). */
    private val _cooldown = MutableLiveData(0)
    val cooldown: LiveData<Int> = _cooldown

    private var cooldownJob: Job? = null

    /** Kirim OTP ke email akun (mahasiswa, mentor, maupun prodi). */
    fun sendOtp(email: String) {
        val target = email.trim()
        // Format email divalidasi dengan aturan yang sama seperti login &
        // registrasi (SixternUser.isValidEmail).
        if (!SixternUser.isValidEmail(target)) {
            _message.value = "INVALID_EMAIL"
            return
        }
        if (_state.value == ForgotUiState.Loading) return
        if ((_cooldown.value ?: 0) > 0) {
            _message.value = "COOLDOWN:" + _cooldown.value
            return
        }
        _state.value = ForgotUiState.Loading
        viewModelScope.launch {
            var accountEmail = target
            try {
                val user = repository.findUserByEmail(target)
                if (user == null) {
                    _state.value = ForgotUiState.Email
                    _message.value = "EMAIL_NOT_FOUND"
                    return@launch
                }
                accountEmail = user.email
                if (!EmailOtpSender.isConfigured()) {
                    _state.value = ForgotUiState.Email
                    _message.value = "CONFIG_MISSING"
                    return@launch
                }
                val code = generateCode()
                val waitMillis = repository.savePasswordResetOtp(accountEmail, code)
                if (waitMillis > 0) {
                    _state.value = ForgotUiState.Email
                    _message.value = "COOLDOWN:" + ((waitMillis / 1000).toInt().coerceAtLeast(1))
                    return@launch
                }
                EmailOtpSender.sendOtp(
                    accountEmail, user.name.ifBlank { "Pengguna SixTern" }, code
                )
                _state.value = ForgotUiState.OtpSent(accountEmail)
                startCooldown()
            } catch (e: Exception) {
                repository.clearPasswordReset(accountEmail)
                _state.value = ForgotUiState.Email
                val raw = e.message.orEmpty()
                _message.value = when {
                    raw == "EMAILJS_NOT_CONFIGURED" -> "CONFIG_MISSING"
                    raw.contains("Private Key", ignoreCase = true) -> "NEED_PRIVATE_KEY"
                    else -> "SEND_FAILED:" + raw
                }
            }
        }
    }

    /** Verifikasi OTP lalu kirim tautan resmi reset sandi dari Firebase. */
    fun verifyOtp(email: String, code: String) {
        val digits = code.trim()
        if (digits.length != PasswordReset.OTP_LENGTH || digits.any { !it.isDigit() }) {
            _message.value = "OTP_FORMAT"
            return
        }
        if (_state.value == ForgotUiState.Loading) return
        _state.value = ForgotUiState.Loading
        viewModelScope.launch {
            try {
                val ok = repository.verifyPasswordResetOtp(email, digits)
                if (!ok) {
                    _state.value = ForgotUiState.OtpSent(email)
                    _message.value = "OTP_INVALID"
                    return@launch
                }
                repository.sendPasswordResetEmail(email)
                repository.clearPasswordReset(email)
                _state.value = ForgotUiState.Verified(email)
            } catch (e: Exception) {
                _state.value = ForgotUiState.OtpSent(email)
                _message.value = "RESET_EMAIL_FAILED:" + e.message.orEmpty()
            }
        }
    }

    /** Kembali ke langkah input email (tombol "Ganti email"). */
    fun resetToEmailStep() {
        cooldownJob?.cancel()
        _cooldown.value = 0
        _state.value = ForgotUiState.Email
    }

    fun clearMessage() {
        _message.value = null
    }

    private fun startCooldown() {
        cooldownJob?.cancel()
        cooldownJob = viewModelScope.launch {
            var seconds = (PasswordReset.RESEND_COOLDOWN_MILLIS / 1000).toInt()
            while (seconds > 0) {
                _cooldown.value = seconds
                delay(1000)
                seconds--
            }
            _cooldown.value = 0
        }
    }

    private fun generateCode(): String =
        Random.nextInt(100000, 1000000).toString()
}

/**
 * Layar Lupa Kata Sandi untuk semua peran (mahasiswa, mentor, prodi):
 * email -> kode OTP ke email -> verifikasi -> tautan resmi Firebase untuk
 * mengatur kata sandi baru (Firebase client tidak mengizinkan ganti sandi
 * akun yang belum login, sehingga langkah akhir memakai fitur resmi mereka).
 */
class ForgotPasswordActivity : AppCompatActivity() {

    private lateinit var binding: ActivityForgotPasswordBinding
    private val viewModel: ForgotPasswordViewModel by viewModels()

    /** Email yang sudah dikirimi kode; dipakai saat verifikasi & kirim ulang. */
    private var activeEmail: String = ""

    /** Langkah terakhir agar layar tidak kosong saat proses loading. */
    private var lastStep: ForgotUiState = ForgotUiState.Email

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityForgotPasswordBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.header.backButton.setOnClickListener { finish() }
        binding.sendOtpButton.setOnClickListener {
            viewModel.sendOtp(binding.emailInput.text?.toString().orEmpty())
        }
        binding.verifyButton.setOnClickListener {
            viewModel.verifyOtp(activeEmail, binding.otpInput.text?.toString().orEmpty())
        }
        binding.resendText.setOnClickListener {
            val wait = viewModel.cooldown.value ?: 0
            if (wait > 0) {
                Toast.makeText(
                    this, getString(R.string.forgot_cooldown, wait), Toast.LENGTH_SHORT
                ).show()
            } else {
                viewModel.sendOtp(activeEmail)
            }
        }
        binding.changeEmailText.setOnClickListener {
            binding.otpInput.setText("")
            activeEmail = ""
            viewModel.resetToEmailStep()
        }
        binding.backToLoginButton.setOnClickListener { finish() }

        viewModel.state.observe(this) { render(it) }
        viewModel.cooldown.observe(this) { renderResend(it) }
        viewModel.message.observe(this) { raw ->
            if (raw != null) {
                Toast.makeText(this, translate(raw), Toast.LENGTH_LONG).show()
                viewModel.clearMessage()
            }
        }
    }

    private fun render(state: ForgotUiState) {
        val loading = state == ForgotUiState.Loading
        if (!loading) lastStep = state
        val step = lastStep
        binding.loadingBar.visibility = if (loading) View.VISIBLE else View.GONE
        binding.emailCard.visibility = if (step is ForgotUiState.Email) View.VISIBLE else View.GONE
        binding.otpCard.visibility = if (step is ForgotUiState.OtpSent) View.VISIBLE else View.GONE
        binding.doneCard.visibility = if (step is ForgotUiState.Verified) View.VISIBLE else View.GONE
        binding.sendOtpButton.isEnabled = !loading
        binding.verifyButton.isEnabled = !loading
        when (step) {
            is ForgotUiState.OtpSent -> {
                activeEmail = step.email
                if (binding.emailInput.text?.toString() != step.email) {
                    binding.emailInput.setText(step.email)
                }
                binding.otpSentText.text = getString(
                    R.string.forgot_sent_to, step.email, EmailOtpSender.VALID_MINUTES
                )
            }
            is ForgotUiState.Verified -> {
                binding.doneText.text = getString(R.string.forgot_success_msg, step.email)
            }
            else -> Unit
        }
    }

    private fun renderResend(seconds: Int) {
        binding.resendText.isEnabled = seconds <= 0
        binding.resendText.text = if (seconds > 0) {
            getString(R.string.forgot_resend_wait, seconds)
        } else {
            getString(R.string.forgot_resend)
        }
    }

    /** Terjemahkan kode pesan ViewModel menjadi teks Indonesia siap tampil. */
    private fun translate(raw: String): String {
        val key = raw.substringBefore(":")
        val detail = raw.substringAfter(":", "")
        return when (key) {
            "INVALID_EMAIL" -> getString(R.string.forgot_email_invalid)
            "EMAIL_NOT_FOUND" -> getString(R.string.forgot_email_not_found)
            "CONFIG_MISSING" -> getString(R.string.forgot_config_missing)
            "NEED_PRIVATE_KEY" -> getString(R.string.forgot_need_private_key)
            "OTP_FORMAT" -> getString(R.string.forgot_otp_format)
            "OTP_INVALID" -> getString(R.string.forgot_otp_invalid)
            "SEND_FAILED" -> getString(R.string.forgot_send_failed, detail)
            "RESET_EMAIL_FAILED" -> getString(R.string.forgot_reset_email_failed, detail)
            "COOLDOWN" -> getString(R.string.forgot_cooldown, detail.toIntOrNull() ?: 60)
            else -> raw
        }
    }
}
