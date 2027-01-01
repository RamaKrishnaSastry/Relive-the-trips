package com.example.auth

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialProviderConfigurationException
import androidx.credentials.exceptions.GetCredentialUnsupportedException
import androidx.credentials.exceptions.NoCredentialException
import com.example.BuildConfig
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import java.io.IOException
import java.security.MessageDigest

/**
 * Validates the runtime app signing certificate (SHA-1 / SHA-256) and Google Play Services
 * status for Google Sign-In with Credential Manager.
 */
object SigningCertificateValidator {

    private const val TAG = "SigningValidator"

    val EXPECTED_DEBUG_SHA1: String = BuildConfig.EXPECTED_DEBUG_SHA1.ifBlank {
        "83:D7:48:9A:3C:E4:0B:B5:33:AA:0F:EB:81:5C:50:38:AD:CC:7E:52"
    }

    data class SigningValidationInfo(
        val packageName: String,
        val currentSha1: String,
        val currentSha256: String,
        val expectedSha1: String,
        val isSha1Matched: Boolean,
        val oAuthClientId: String,
        val isClientIdConfigured: Boolean,
        val diagnosticSummary: String
    )

    fun isPlayServicesAvailable(context: Context): Boolean {
        return try {
            GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(context) == ConnectionResult.SUCCESS
        } catch (_: Exception) {
            true
        }
    }

    fun getSigningInfo(context: Context): SigningValidationInfo {
        val packageName = context.packageName
        val oAuthClientId = FirebaseConfigLoader.getWebClientId(context)
        val currentSha1 = calculateCertFingerprint(context, "SHA-1") ?: "UNAVAILABLE"
        val currentSha256 = calculateCertFingerprint(context, "SHA-256") ?: "UNAVAILABLE"

        val isSha1Matched = currentSha1.equals(EXPECTED_DEBUG_SHA1, ignoreCase = true)
        val isClientIdConfigured = oAuthClientId.isNotBlank() && !oAuthClientId.contains("placeholder", ignoreCase = true)

        val summary = when {
            !isClientIdConfigured ->
                "Web Client ID is not configured in firebase-applet-config.json."
            isSha1Matched ->
                "SHA-1 fingerprint validated successfully: matches development keystore."
            currentSha1 != "UNAVAILABLE" ->
                "App is signed with certificate $currentSha1. Ensure this fingerprint is registered in Google Cloud Console."
            else ->
                "Could not extract signing certificate from package manager."
        }

        return SigningValidationInfo(
            packageName = packageName,
            currentSha1 = currentSha1,
            currentSha256 = currentSha256,
            expectedSha1 = EXPECTED_DEBUG_SHA1,
            isSha1Matched = isSha1Matched,
            oAuthClientId = oAuthClientId,
            isClientIdConfigured = isClientIdConfigured,
            diagnosticSummary = summary
        )
    }

    private fun calculateCertFingerprint(context: Context, algorithm: String): String? {
        return try {
            val signatures = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val packageInfo = context.packageManager.getPackageInfo(
                    context.packageName,
                    PackageManager.GET_SIGNING_CERTIFICATES
                )
                packageInfo.signingInfo?.apkContentsSigners
            } else {
                @Suppress("DEPRECATION")
                val packageInfo = context.packageManager.getPackageInfo(
                    context.packageName,
                    PackageManager.GET_SIGNATURES
                )
                @Suppress("DEPRECATION")
                packageInfo.signatures
            }

            val cert = signatures?.firstOrNull()?.toByteArray() ?: return null
            val md = MessageDigest.getInstance(algorithm)
            val digest = md.digest(cert)
            digest.joinToString(":") { "%02X".format(it) }
        } catch (e: Exception) {
            Log.e(TAG, "Error calculating $algorithm for ${context.packageName}: ${e.message}", e)
            null
        }
    }

    fun isConfigurationIssue(exception: Throwable): Boolean {
        val msg = exception.message.orEmpty()
        return exception is GetCredentialCancellationException ||
            exception is GetCredentialProviderConfigurationException ||
            exception is SecurityException ||
            msg.contains("10:", ignoreCase = true) ||
            msg.contains("DEVELOPER_ERROR", ignoreCase = true) ||
            msg.contains("UNREGISTERED_ON_API_CONSOLE", ignoreCase = true)
    }

    /**
     * Returns an actionable, human-readable diagnostic message for Credential Manager / Google Sign-In failures.
     */
    fun diagnoseSignInException(context: Context, exception: Throwable): String {
        val msg = exception.message.orEmpty()
        val info = getSigningInfo(context)

        return when {
            msg.contains("10:", ignoreCase = true) ||
                msg.contains("DEVELOPER_ERROR", ignoreCase = true) ||
                msg.contains("UNREGISTERED_ON_API_CONSOLE", ignoreCase = true) ||
                exception is SecurityException -> {
                "Google Play Services: DEVELOPER_ERROR (Status 10).\n" +
                    "Register Android package (${info.packageName}) and SHA-1 (${info.currentSha1}) in Google Cloud Console for OAuth Client ${info.oAuthClientId}, or tap Proceed locally."
            }
            exception is GetCredentialCancellationException || msg.contains("cancel", ignoreCase = true) -> {
                "Sign-in prompt was cancelled or blocked by Play Services.\n" +
                    "Ensure a Google account is active on this device and SHA-1 (${info.currentSha1}) is authorized, or tap Proceed locally."
            }
            exception is NoCredentialException ||
                msg.contains("16:", ignoreCase = true) ||
                msg.contains("NoCredentialException", ignoreCase = true) ||
                msg.contains("No credentials available", ignoreCase = true) -> {
                "No Google account is signed in on this device/emulator.\n" +
                    "Add a Google account in Android Settings, or tap Proceed locally to start immediately."
            }
            exception is GetCredentialUnsupportedException ||
                exception is GetCredentialProviderConfigurationException -> {
                "Google Credential Manager is unavailable or outdated on this device.\n" +
                    "Update Google Play Services or tap Proceed locally."
            }
            exception is IOException ||
                msg.contains("NetworkException", ignoreCase = true) ||
                msg.contains("network", ignoreCase = true) ||
                msg.contains("timeout", ignoreCase = true) ||
                msg.contains("UnknownHost", ignoreCase = true) -> {
                "Network error contacting Google Sign-In. Check your internet connection or tap Proceed locally."
            }
            else -> {
                "Sign-in failed: ${exception.localizedMessage ?: "Unknown error"}. You can retry or tap Proceed locally."
            }
        }
    }
}
