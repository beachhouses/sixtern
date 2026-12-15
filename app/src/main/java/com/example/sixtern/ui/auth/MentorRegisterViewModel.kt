package com.example.sixtern.ui.auth

import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.sixtern.data.model.SixternUser
import com.example.sixtern.data.repository.AuthRepository
import kotlinx.coroutines.launch

class MentorRegisterViewModel(
    private val repository: AuthRepository = AuthRepository()
) : ViewModel() {

    private val _state = MutableLiveData<AuthUiState>(AuthUiState.Idle)
    val state: LiveData<AuthUiState> = _state

    fun signUpMentor(
        email: String,
        password: String,
        name: String
    ) {
        // Aturan validasi sama dengan daftar mahasiswa (tanpa NIM):
        // nama minimal 5 karakter, email berformat valid, kata sandi >= 6.
        val nameError = SixternUser.nameError(name)
        if (nameError != null) {
            _state.value = AuthUiState.Error(nameError)
            return
        }
        val emailError = SixternUser.emailError(email)
        if (emailError != null) {
            _state.value = AuthUiState.Error(emailError)
            return
        }
        val passwordError = SixternUser.passwordError(password)
        if (passwordError != null) {
            _state.value = AuthUiState.Error(passwordError)
            return
        }
        _state.value = AuthUiState.Loading
        viewModelScope.launch {
            try {
                val user = repository.signUpMentorBasic(
                    email.trim(), password, name.trim()
                )
                // Akun langsung verified — tidak perlu sign-out, langsung masuk.
                _state.value = AuthUiState.Success(user)
            } catch (e: Exception) {
                _state.value = AuthUiState.Error(e.message ?: "Pendaftaran gagal, coba lagi")
            }
        }
    }

    fun resetState() {
        _state.value = AuthUiState.Idle
    }
}
