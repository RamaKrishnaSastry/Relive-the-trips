package com.example.auth

import android.content.Context
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class AuthViewModel(private val repository: AuthRepository) : ViewModel() {

    val authState: StateFlow<AuthState> = repository.authState

    private val _isSigningIn = MutableStateFlow(false)
    val isSigningIn: StateFlow<Boolean> = _isSigningIn.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    private val _showConfigHelper = MutableStateFlow(false)
    val showConfigHelper: StateFlow<Boolean> = _showConfigHelper.asStateFlow()

    suspend fun signInWithGoogle(context: Context, serverClientId: String? = null): Result<UserProfile> {
        _isSigningIn.value = true
        _errorMessage.value = null
        _showConfigHelper.value = false
        return try {
            val result = repository.signInWithGoogle(context, serverClientId)
            result.onFailure { exception ->
                Log.e(TAG, "Google Sign-In failed: ${exception.message}", exception)
                _showConfigHelper.value = SigningCertificateValidator.isConfigurationIssue(exception)
                _errorMessage.value = SigningCertificateValidator.diagnoseSignInException(context, exception)
            }
            _isSigningIn.value = false
            result
        } catch (e: CancellationException) {
            _isSigningIn.value = false
            throw e
        }
    }

    fun signInLocally(displayName: String = "Pilgrim Explorer", email: String = "local.user@templemap.app") {
        _isSigningIn.value = true
        _errorMessage.value = null
        _showConfigHelper.value = false
        repository.signInLocally(displayName, email)
        _isSigningIn.value = false
    }

    fun signInAsDemo(displayName: String = "Explorer Pilgrim") {
        _isSigningIn.value = true
        _errorMessage.value = null
        _showConfigHelper.value = false
        repository.signInAsDemo(displayName)
        _isSigningIn.value = false
    }

    fun updateUserProfile(displayName: String, email: String, photoUrl: String?) {
        repository.updateUserProfile(displayName, email, photoUrl)
    }

    fun signOut(context: Context? = null) {
        _errorMessage.value = null
        _showConfigHelper.value = false
        if (context != null) {
            viewModelScope.launch {
                repository.signOutAndClearCredentials(context)
            }
        } else {
            repository.signOut()
        }
    }

    fun clearError() {
        _errorMessage.value = null
        _showConfigHelper.value = false
    }

    companion object {
        private const val TAG = "AuthViewModel"
    }

    class Factory(private val repository: AuthRepository) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return AuthViewModel(repository) as T
        }
    }
}
