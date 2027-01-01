package com.example.auth

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import android.util.Base64
import android.util.Log
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.GetCredentialUnsupportedException
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.security.MessageDigest
import java.util.UUID

private tailrec fun Context?.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private fun JSONObject.optNonBlank(key: String): String? {
    if (!has(key) || isNull(key)) return null
    val raw = optString(key, "").trim()
    return raw.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
}

class AuthRepository(private val context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences("temple_map_auth_prefs", Context.MODE_PRIVATE)

    private val _authState = MutableStateFlow<AuthState>(AuthState.Loading)
    val authState: StateFlow<AuthState> = _authState.asStateFlow()

    init {
        restoreSession()
    }

    private fun restoreSession() {
        val isLoggedIn = prefs.getBoolean(KEY_IS_LOGGED_IN, false)
        if (isLoggedIn) {
            val user = UserProfile(
                id = prefs.getString(KEY_USER_ID, "") ?: "",
                email = prefs.getString(KEY_USER_EMAIL, "") ?: "",
                displayName = prefs.getString(KEY_USER_NAME, "Temple Pilgrim") ?: "Temple Pilgrim",
                photoUrl = prefs.getString(KEY_USER_PHOTO, null)?.takeIf { it.isNotBlank() },
                idToken = null,
                signedInAtMillis = prefs.getLong(KEY_SIGNED_IN_AT, System.currentTimeMillis()),
                isDemoSession = prefs.getBoolean(KEY_IS_DEMO, false)
            )
            _authState.value = AuthState.Authenticated(user)
        } else {
            _authState.value = AuthState.Unauthenticated
        }
    }

    suspend fun signInWithGoogle(contextInput: Context, serverClientId: String? = null): Result<UserProfile> {
        val activity = contextInput.findActivity()
            ?: return Result.failure(IllegalStateException("Unable to launch Google Sign-In without an Activity context."))

        if (!SigningCertificateValidator.isPlayServicesAvailable(activity)) {
            return Result.failure(
                IllegalStateException("Google Play Services is unavailable or needs updating on this device.")
            )
        }

        return try {
            val credentialManager = CredentialManager.create(activity)

            // Nonce + SHA-256 hash for replay protection
            val rawNonce = UUID.randomUUID().toString()
            val md = MessageDigest.getInstance("SHA-256")
            val digest = md.digest(rawNonce.toByteArray(Charsets.UTF_8))
            val hashedNonce = digest.joinToString("") { "%02x".format(it) }

            val effectiveClientId = if (!serverClientId.isNullOrBlank()) {
                serverClientId.trim()
            } else {
                FirebaseConfigLoader.getWebClientId(activity).ifBlank {
                    DEFAULT_OAUTH_CLIENT_ID
                }
            }

            // Primary interactive sign-in request (strictly 1 option per request for API 36 compatibility)
            val signInOption = GetSignInWithGoogleOption.Builder(effectiveClientId)
                .setNonce(hashedNonce)
                .build()

            val primaryRequest = GetCredentialRequest.Builder()
                .addCredentialOption(signInOption)
                .build()

            val response = try {
                credentialManager.getCredential(
                    request = primaryRequest,
                    context = activity
                )
            } catch (primaryEx: GetCredentialException) {
                // Only fall back to GetGoogleIdOption if interactive button flow has no cached/supported provider
                if (primaryEx is NoCredentialException || primaryEx is GetCredentialUnsupportedException) {
                    Log.w(TAG, "Primary GetSignInWithGoogleOption failed (${primaryEx.type}); trying GetGoogleIdOption fallback.")
                    val googleIdOption = GetGoogleIdOption.Builder()
                        .setFilterByAuthorizedAccounts(false)
                        .setAutoSelectEnabled(false)
                        .setServerClientId(effectiveClientId)
                        .setNonce(hashedNonce)
                        .build()
                    val fallbackRequest = GetCredentialRequest.Builder()
                        .addCredentialOption(googleIdOption)
                        .build()
                    credentialManager.getCredential(
                        request = fallbackRequest,
                        context = activity
                    )
                } else {
                    throw primaryEx
                }
            }

            val credential = response.credential
            if (credential is CustomCredential &&
                credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
            ) {
                val googleIdTokenCredential = GoogleIdTokenCredential.createFrom(credential.data)
                val idToken = googleIdTokenCredential.idToken

                // Decode & verify JWT claims safely
                val parts = idToken.split(".")
                if (parts.size < 2) {
                    throw SecurityException("Malformed Google ID token payload structure.")
                }

                val payloadJson = String(
                    Base64.decode(
                        parts[1],
                        Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING
                    ),
                    Charsets.UTF_8
                )
                val payload = JSONObject(payloadJson)

                // 1. Verify audience matches our configured Web Client ID
                val aud = payload.optNonBlank("aud") ?: ""
                if (aud != effectiveClientId) {
                    Log.e(TAG, "Audience check failed. Expected: $effectiveClientId, found: $aud")
                    throw SecurityException("Sign-in verification failed: Token audience mismatch.")
                }

                // 2. Verify expiration timestamp
                val expSeconds = payload.optLong("exp", 0L)
                val currentSeconds = System.currentTimeMillis() / 1000
                if (expSeconds <= currentSeconds) {
                    Log.e(TAG, "Token expired. exp=$expSeconds, now=$currentSeconds")
                    throw SecurityException("Sign-in verification failed: Google ID token has expired.")
                }

                // 3. Verify cryptographic nonce (some providers echo raw or hashed; match against hashedNonce)
                val tokenNonce = payload.optNonBlank("nonce")
                if (tokenNonce != null && tokenNonce != hashedNonce && tokenNonce != rawNonce) {
                    Log.e(TAG, "Nonce check failed. Expected: $hashedNonce, found: $tokenNonce")
                    throw SecurityException("Sign-in verification failed: Cryptographic nonce mismatch.")
                }

                // 4. Stable 'sub' subject claim as user ID
                val sub = payload.optNonBlank("sub")
                    ?: throw SecurityException("Sign-in verification failed: Missing stable user identifier.")

                val email = payload.optNonBlank("email") ?: googleIdTokenCredential.id
                val displayName = payload.optNonBlank("name")
                    ?: googleIdTokenCredential.displayName?.takeIf { it.isNotBlank() }
                    ?: email.substringBefore("@").ifBlank { "Temple Pilgrim" }
                val photoUrl = payload.optNonBlank("picture")
                    ?: googleIdTokenCredential.profilePictureUri?.toString()?.takeIf { it.isNotBlank() }

                val user = UserProfile(
                    id = sub,
                    email = email,
                    displayName = displayName,
                    photoUrl = photoUrl,
                    idToken = null,
                    signedInAtMillis = System.currentTimeMillis(),
                    isDemoSession = false
                )
                saveSession(user)
                _authState.value = AuthState.Authenticated(user)
                Result.success(user)
            } else {
                val msg = "Unexpected credential returned: ${credential::class.java.simpleName}"
                Log.e(TAG, msg)
                Result.failure(IllegalStateException(msg))
            }
        } catch (e: GetCredentialCancellationException) {
            Log.w(TAG, "Google Sign-In cancelled/dismissed: ${e.message}", e)
            Result.failure(e)
        } catch (e: GetCredentialException) {
            Log.e(TAG, "Google CredentialManager error (${e.type}): ${e.message}", e)
            Result.failure(e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Google Sign-In exception: ${e.message}", e)
            Result.failure(e)
        }
    }

    fun signInLocally(
        displayName: String = "Pilgrim Explorer",
        email: String = "local.user@templemap.app"
    ): UserProfile {
        val existingId = prefs.getString(KEY_LOCAL_USER_ID, null)
        val userId = existingId ?: "local_${UUID.randomUUID().toString().take(8)}".also {
            prefs.edit().putString(KEY_LOCAL_USER_ID, it).apply()
        }
        val user = UserProfile(
            id = userId,
            email = email,
            displayName = displayName.ifBlank { "Pilgrim Explorer" },
            photoUrl = prefs.getString(KEY_USER_PHOTO, null)?.takeIf { it.isNotBlank() },
            idToken = null,
            signedInAtMillis = System.currentTimeMillis(),
            isDemoSession = true
        )
        saveSession(user)
        _authState.value = AuthState.Authenticated(user)
        return user
    }

    fun signInAsDemo(
        displayName: String = "Explorer Pilgrim"
    ): UserProfile {
        return signInLocally(
            displayName = displayName,
            email = "demo.pilgrim@templemap.app"
        )
    }

    fun updateUserProfile(displayName: String, email: String, photoUrl: String?): UserProfile? {
        val current = (_authState.value as? AuthState.Authenticated)?.user ?: return null
        val updated = current.copy(
            displayName = displayName.ifBlank { current.displayName },
            email = email.ifBlank { current.email },
            photoUrl = photoUrl?.trim()?.takeIf { it.isNotBlank() }
        )
        saveSession(updated)
        _authState.value = AuthState.Authenticated(updated)
        return updated
    }

    fun signOut() {
        val preservedLocalId = prefs.getString(KEY_LOCAL_USER_ID, null)
        prefs.edit().clear().apply()
        if (preservedLocalId != null) {
            prefs.edit().putString(KEY_LOCAL_USER_ID, preservedLocalId).apply()
        }
        _authState.value = AuthState.Unauthenticated
    }

    suspend fun signOutAndClearCredentials(contextInput: Context) {
        withContext(NonCancellable + Dispatchers.Main) {
            try {
                CredentialManager.create(contextInput).clearCredentialState(ClearCredentialStateRequest())
            } catch (e: Exception) {
                Log.w(TAG, "Unable to clear Credential Manager state: ${e.message}")
            } finally {
                signOut()
            }
        }
    }

    private fun saveSession(user: UserProfile) {
        prefs.edit()
            .putBoolean(KEY_IS_LOGGED_IN, true)
            .putString(KEY_USER_ID, user.id)
            .putString(KEY_USER_EMAIL, user.email)
            .putString(KEY_USER_NAME, user.displayName)
            .putString(KEY_USER_PHOTO, user.photoUrl)
            .putLong(KEY_SIGNED_IN_AT, user.signedInAtMillis)
            .putBoolean(KEY_IS_DEMO, user.isDemoSession)
            .apply()
    }

    companion object {
        private const val TAG = "AuthRepository"
        const val DEFAULT_OAUTH_CLIENT_ID = "82787875875-b0o013ddqhnoj0m43g3gbnfgq0vputap.apps.googleusercontent.com"

        private const val KEY_IS_LOGGED_IN = "is_logged_in"
        private const val KEY_USER_ID = "user_id"
        private const val KEY_LOCAL_USER_ID = "persistent_local_user_id"
        private const val KEY_USER_EMAIL = "user_email"
        private const val KEY_USER_NAME = "user_name"
        private const val KEY_USER_PHOTO = "user_photo"
        private const val KEY_SIGNED_IN_AT = "signed_in_at"
        private const val KEY_IS_DEMO = "is_demo"
    }
}
