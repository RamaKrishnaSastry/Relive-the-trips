package com.example.sync

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.content.SharedPreferences
import android.util.Log
import com.example.data.network.NetworkResult
import com.example.data.repository.TempleRepository
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

sealed interface SyncState {
    data object Idle : SyncState
    data object Syncing : SyncState
    data class Success(val message: String, val timestamp: Long) : SyncState
    data class Offline(val message: String) : SyncState
    data class Error(val error: String) : SyncState
}

sealed interface DriveOperationResult {
    data class Success(val message: String, val timestamp: Long) : DriveOperationResult
    data class RestoreReady(
        val jsonString: String,
        val visitsCount: Int,
        val placesCount: Int,
        val photosCount: Int
    ) : DriveOperationResult
    data class NeedsResolution(val intentSender: IntentSender) : DriveOperationResult
    data class Error(val message: String) : DriveOperationResult
}

class DriveSyncManager(
    private val context: Context,
    private val repository: TempleRepository
) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("temple_map_drive_sync_prefs", Context.MODE_PRIVATE)

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .writeTimeout(25, TimeUnit.SECONDS)
        .build()

    private val _syncState = MutableStateFlow<SyncState>(SyncState.Idle)
    val syncState: StateFlow<SyncState> = _syncState.asStateFlow()

    private var hasSyncedThisSession = false

    fun getLastSyncTimeString(): String {
        val lastSync = prefs.getLong(KEY_LAST_SYNC, 0L)
        if (lastSync == 0L) return "Not backed up yet"
        val sdf = SimpleDateFormat("MMM d, h:mm a", Locale.getDefault())
        return "Backup saved ${sdf.format(Date(lastSync))}"
    }

    suspend fun syncOnceOnAppLaunch(userEmail: String?, ownerId: String = ""): NetworkResult<Unit> {
        if (hasSyncedThisSession) {
            return NetworkResult.Success(Unit)
        }
        return performSync(userEmail = userEmail, isAppLaunch = true, ownerId = ownerId)
    }

    suspend fun performSync(
        userEmail: String?,
        isAppLaunch: Boolean = false,
        ownerId: String = ""
    ): NetworkResult<Unit> = withContext(Dispatchers.IO) {
        _syncState.value = SyncState.Syncing
        try {
            val places = repository.getAllPlaces(ownerId).first()
            val visits = repository.getAllVisits(ownerId).first()
            val categories = repository.allCategories.first()
            val trips = repository.getAllTrips(ownerId).first()
            val mediaLinks = repository.getAllMediaLinks(ownerId).first()

            val jsonPayload = TempleRepository.serializeBackupPayload(
                ownerId = ownerId,
                places = places,
                visits = visits,
                categories = categories,
                trips = trips,
                mediaLinks = mediaLinks,
                userEmail = userEmail
            )

            val syncFile = File(context.filesDir, LOCAL_AUTOSAVE_FILENAME)
            syncFile.writeText(jsonPayload, Charsets.UTF_8)

            val now = System.currentTimeMillis()
            prefs.edit()
                .putLong(KEY_LAST_SYNC, now)
                .putString(KEY_LAST_SYNC_USER, userEmail ?: "")
                .apply()

            hasSyncedThisSession = true
            val successMsg = if (isAppLaunch) {
                "Local backup saved on launch (${visits.size} visits, ${mediaLinks.size} photos)"
            } else {
                "Local backup saved (${visits.size} visits, ${mediaLinks.size} photos)"
            }
            _syncState.value = SyncState.Success(successMsg, now)
            NetworkResult.Success(Unit)
        } catch (e: IOException) {
            Log.e(TAG, "Backup sync IO error", e)
            _syncState.value = SyncState.Offline("Working offline with local Room DB")
            NetworkResult.Offline
        } catch (e: Exception) {
            Log.e(TAG, "Backup sync error", e)
            _syncState.value = SyncState.Error(e.message ?: "Unknown sync error")
            NetworkResult.Error(e.message ?: "Sync failed")
        }
    }

    suspend fun authorizeDrive(activity: Activity): AuthorizationResult {
        val request = AuthorizationRequest.Builder()
            .setRequestedScopes(
                listOf(
                    Scope(SCOPE_DRIVE_APPDATA),
                    Scope(SCOPE_DRIVE_FILE)
                )
            )
            .build()

        return suspendCancellableCoroutine { cont ->
            Identity.getAuthorizationClient(activity)
                .authorize(request)
                .addOnSuccessListener { result ->
                    if (cont.isActive) cont.resume(result)
                }
                .addOnFailureListener { exception ->
                    if (cont.isActive) cont.resumeWithException(exception)
                }
        }
    }

    fun extractAccessTokenFromIntent(activity: Activity, data: Intent?): String? {
        if (data == null) return null
        return try {
            Identity.getAuthorizationClient(activity)
                .getAuthorizationResultFromIntent(data)
                .accessToken
        } catch (e: Exception) {
            Log.e(TAG, "Failed to extract Drive token from resolution intent: ${e.message}", e)
            null
        }
    }

    suspend fun backupToGoogleDrive(
        activity: Activity,
        userEmail: String?,
        ownerId: String,
        preAuthorizedToken: String? = null
    ): DriveOperationResult = withContext(Dispatchers.IO) {
        _syncState.value = SyncState.Syncing
        try {
            val accessToken = preAuthorizedToken ?: run {
                val authResult = authorizeDrive(activity)
                if (authResult.hasResolution()) {
                    val pendingIntent = authResult.pendingIntent
                    if (pendingIntent != null) {
                        _syncState.value = SyncState.Idle
                        return@withContext DriveOperationResult.NeedsResolution(pendingIntent.intentSender)
                    }
                }
                authResult.accessToken
            }

            if (accessToken.isNullOrBlank()) {
                val err = "Google Drive authorization did not return an access token."
                _syncState.value = SyncState.Error(err)
                return@withContext DriveOperationResult.Error(err)
            }

            val places = repository.getAllPlaces(ownerId).first()
            val visits = repository.getAllVisits(ownerId).first()
            val categories = repository.allCategories.first()
            val trips = repository.getAllTrips(ownerId).first()
            val mediaLinks = repository.getAllMediaLinks(ownerId).first()

            val jsonPayload = TempleRepository.serializeBackupPayload(
                ownerId = ownerId,
                places = places,
                visits = visits,
                categories = categories,
                trips = trips,
                mediaLinks = mediaLinks,
                userEmail = userEmail
            )

            // Always mirror locally too
            File(context.filesDir, LOCAL_AUTOSAVE_FILENAME).writeText(jsonPayload, Charsets.UTF_8)

            val existingFileId = findBackupFileId(accessToken)
            val uploaded = if (existingFileId != null) {
                updateDriveBackupFile(accessToken, existingFileId, jsonPayload)
            } else {
                createDriveBackupFile(accessToken, jsonPayload)
            }

            if (!uploaded) {
                val err = "Unable to upload backup to Google Drive. Check connection and try again."
                _syncState.value = SyncState.Error(err)
                return@withContext DriveOperationResult.Error(err)
            }

            val now = System.currentTimeMillis()
            prefs.edit()
                .putLong(KEY_LAST_SYNC, now)
                .putString(KEY_LAST_SYNC_USER, userEmail ?: "")
                .apply()

            val msg = "Backed up ${visits.size} visits to Google Drive"
            _syncState.value = SyncState.Success(msg, now)
            DriveOperationResult.Success(msg, now)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Google Drive backup failed: ${e.message}", e)
            val msg = e.localizedMessage ?: "Google Drive backup failed"
            _syncState.value = SyncState.Error(msg)
            DriveOperationResult.Error(msg)
        }
    }

    suspend fun restoreFromGoogleDrive(
        activity: Activity,
        preAuthorizedToken: String? = null
    ): DriveOperationResult = withContext(Dispatchers.IO) {
        _syncState.value = SyncState.Syncing
        try {
            val accessToken = preAuthorizedToken ?: run {
                val authResult = authorizeDrive(activity)
                if (authResult.hasResolution()) {
                    val pendingIntent = authResult.pendingIntent
                    if (pendingIntent != null) {
                        _syncState.value = SyncState.Idle
                        return@withContext DriveOperationResult.NeedsResolution(pendingIntent.intentSender)
                    }
                }
                authResult.accessToken
            }

            if (accessToken.isNullOrBlank()) {
                val err = "Google Drive authorization required to restore."
                _syncState.value = SyncState.Error(err)
                return@withContext DriveOperationResult.Error(err)
            }

            val fileId = findBackupFileId(accessToken)
            if (fileId == null) {
                _syncState.value = SyncState.Idle
                return@withContext DriveOperationResult.Error("No backup file found in Google Drive yet")
            }

            val jsonString = downloadDriveFile(accessToken, fileId)
            if (jsonString.isNullOrBlank()) {
                val err = "Unable to read backup file from Google Drive."
                _syncState.value = SyncState.Error(err)
                return@withContext DriveOperationResult.Error(err)
            }

            val root = JSONObject(jsonString)
            val visitsCount = root.optJSONArray("visits")?.length() ?: 0
            val placesCount = root.optJSONArray("places")?.length() ?: 0
            val photosCount = (root.optJSONArray("mediaLinks") ?: root.optJSONArray("media_links"))?.length() ?: 0

            _syncState.value = SyncState.Idle
            DriveOperationResult.RestoreReady(
                jsonString = jsonString,
                visitsCount = visitsCount,
                placesCount = placesCount,
                photosCount = photosCount
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Google Drive restore failed: ${e.message}", e)
            val msg = e.localizedMessage ?: "Google Drive restore failed"
            _syncState.value = SyncState.Error(msg)
            DriveOperationResult.Error(msg)
        }
    }

    private fun findBackupFileId(accessToken: String): String? {
        val url = "https://www.googleapis.com/drive/v3/files" +
            "?spaces=appDataFolder" +
            "&q=name%3D%27$DRIVE_BACKUP_FILENAME%27%20and%20trashed%3Dfalse" +
            "&fields=files(id,name,modifiedTime)" +
            "&pageSize=1"

        val request = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $accessToken")
            .get()
            .build()

        httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                Log.w(TAG, "Drive list files failed: ${response.code}")
                return null
            }
            val body = response.body?.string() ?: return null
            val files = JSONObject(body).optJSONArray("files") ?: return null
            if (files.length() == 0) return null
            return files.getJSONObject(0).optString("id").takeIf { it.isNotBlank() }
        }
    }

    private fun createDriveBackupFile(accessToken: String, jsonPayload: String): Boolean {
        val metadataJson = JSONObject().apply {
            put("name", DRIVE_BACKUP_FILENAME)
            put("parents", JSONArray(listOf("appDataFolder")))
            put("mimeType", "application/json")
        }.toString()

        val jsonMediaType = "application/json; charset=utf-8".toMediaType()
        val multipartBody = MultipartBody.Builder()
            .setType(MultipartBody.MIXED)
            .addPart(metadataJson.toRequestBody(jsonMediaType))
            .addPart(jsonPayload.toRequestBody(jsonMediaType))
            .build()

        val request = Request.Builder()
            .url("https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart&fields=id")
            .header("Authorization", "Bearer $accessToken")
            .post(multipartBody)
            .build()

        httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                Log.e(TAG, "Drive create file failed: ${response.code} ${response.body?.string()}")
            }
            return response.isSuccessful
        }
    }

    private fun updateDriveBackupFile(accessToken: String, fileId: String, jsonPayload: String): Boolean {
        val jsonMediaType = "application/json; charset=utf-8".toMediaType()
        val request = Request.Builder()
            .url("https://www.googleapis.com/upload/drive/v3/files/$fileId?uploadType=media")
            .header("Authorization", "Bearer $accessToken")
            .patch(jsonPayload.toRequestBody(jsonMediaType))
            .build()

        httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                Log.e(TAG, "Drive update file failed: ${response.code} ${response.body?.string()}")
            }
            return response.isSuccessful
        }
    }

    private fun downloadDriveFile(accessToken: String, fileId: String): String? {
        val request = Request.Builder()
            .url("https://www.googleapis.com/drive/v3/files/$fileId?alt=media")
            .header("Authorization", "Bearer $accessToken")
            .get()
            .build()

        httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                Log.e(TAG, "Drive download failed: ${response.code}")
                return null
            }
            return response.body?.string()
        }
    }

    companion object {
        private const val TAG = "DriveSyncManager"
        private const val KEY_LAST_SYNC = "key_last_sync_timestamp"
        private const val KEY_LAST_SYNC_USER = "key_last_sync_user"
        private const val LOCAL_AUTOSAVE_FILENAME = "travel_diary_autosave.json"
        private const val DRIVE_BACKUP_FILENAME = "temple_map_backup.json"
        const val SCOPE_DRIVE_APPDATA = "https://www.googleapis.com/auth/drive.appdata"
        const val SCOPE_DRIVE_FILE = "https://www.googleapis.com/auth/drive.file"
    }
}
