package com.example.ui.home.tabs

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.BrightnessAuto
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.TempleHindu
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.TextUnitType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.BuildConfig
import com.example.R
import com.example.auth.SigningCertificateValidator
import com.example.auth.UserProfile
import com.example.sync.DriveOperationResult
import com.example.sync.SyncState
import com.example.ui.viewmodel.BackupPreview
import com.example.ui.viewmodel.TempleViewModel
import com.example.ui.viewmodel.ThemeMode
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private tailrec fun Context?.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private enum class PendingDriveAction {
    BACKUP,
    RESTORE
}

@Composable
fun YouTab(
    user: UserProfile,
    viewModel: TempleViewModel,
    onUpdateUser: ((String, String, String?) -> Unit)? = null,
    onRequestSignOut: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val scrollState = rememberScrollState()

    val currentThemeMode by viewModel.themeMode.collectAsStateWithLifecycle()
    val visitedCount by viewModel.visitedCount.collectAsStateWithLifecycle()
    val placesCount by viewModel.placesCount.collectAsStateWithLifecycle()
    val mediaCount by viewModel.mediaCount.collectAsStateWithLifecycle()
    val syncState by viewModel.syncState.collectAsStateWithLifecycle()

    var showClearDataDialog by remember { mutableStateOf(false) }
    var pendingImportPreview by remember { mutableStateOf<BackupPreview?>(null) }
    var showDebugDialog by remember { mutableStateOf(false) }
    var showEditProfileDialog by remember { mutableStateOf(false) }
    var pendingDriveAction by remember { mutableStateOf<PendingDriveAction?>(null) }

    val driveAuthLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        val act = activity ?: return@rememberLauncherForActivityResult
        val action = pendingDriveAction
        pendingDriveAction = null
        if (result.resultCode != Activity.RESULT_OK) {
            Toast.makeText(context, "Google Drive authorization cancelled", Toast.LENGTH_SHORT).show()
            return@rememberLauncherForActivityResult
        }
        val token = viewModel.extractDriveTokenFromIntent(act, result.data)
        if (token.isNullOrBlank()) {
            Toast.makeText(context, "Could not obtain Google Drive permission", Toast.LENGTH_SHORT).show()
            return@rememberLauncherForActivityResult
        }
        when (action) {
            PendingDriveAction.BACKUP -> {
                viewModel.backupToGoogleDrive(act, user.email, preAuthorizedToken = token) { opRes ->
                    when (opRes) {
                        is DriveOperationResult.Success ->
                            Toast.makeText(context, opRes.message, Toast.LENGTH_SHORT).show()
                        is DriveOperationResult.Error ->
                            Toast.makeText(context, opRes.message, Toast.LENGTH_LONG).show()
                        else -> {}
                    }
                }
            }
            PendingDriveAction.RESTORE -> {
                viewModel.restoreFromGoogleDrive(act, preAuthorizedToken = token) { opRes ->
                    when (opRes) {
                        is DriveOperationResult.RestoreReady -> {
                            pendingImportPreview = BackupPreview(
                                visitsCount = opRes.visitsCount,
                                photosCount = opRes.photosCount,
                                placesCount = opRes.placesCount,
                                jsonString = opRes.jsonString
                            )
                        }
                        is DriveOperationResult.Error ->
                            Toast.makeText(context, opRes.message, Toast.LENGTH_LONG).show()
                        else -> {}
                    }
                }
            }
            null -> {}
        }
    }

    val exportDocLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            viewModel.exportBackupToUri(context, uri) { result ->
                if (result.isSuccess) Toast.makeText(context, "Exported successfully", Toast.LENGTH_SHORT).show()
                else Toast.makeText(context, "Export error", Toast.LENGTH_SHORT).show()
            }
        }
    }

    val openDocLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.loadBackupPreviewFromUri(context, uri) { result ->
                if (result.isSuccess) {
                    pendingImportPreview = result.getOrNull()
                } else {
                    Toast.makeText(context, result.exceptionOrNull()?.message ?: "Invalid backup", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    if (showEditProfileDialog) {
        var editName by remember { mutableStateOf(user.displayName) }
        var editEmail by remember { mutableStateOf(user.email) }
        var editPhotoUrl by remember { mutableStateOf(user.photoUrl ?: "") }

        AlertDialog(
            onDismissRequest = { showEditProfileDialog = false },
            shape = RoundedCornerShape(24.dp),
            title = { Text("Edit Profile Details", style = MaterialTheme.typography.headlineSmall) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        value = editName,
                        onValueChange = { editName = it },
                        label = { Text("Display Name") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = editEmail,
                        onValueChange = { editEmail = it },
                        label = { Text("Email") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = editPhotoUrl,
                        onValueChange = { editPhotoUrl = it },
                        label = { Text("Avatar Photo URL (Optional)") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onUpdateUser?.invoke(editName, editEmail, editPhotoUrl.ifBlank { null })
                        showEditProfileDialog = false
                        Toast.makeText(context, "Profile updated", Toast.LENGTH_SHORT).show()
                    },
                    shape = RoundedCornerShape(12.dp)
                ) { Text(stringResource(R.string.save)) }
            },
            dismissButton = {
                TextButton(onClick = { showEditProfileDialog = false }) { Text(stringResource(R.string.cancel)) }
            }
        )
    }

    pendingImportPreview?.let { preview ->
        AlertDialog(
            onDismissRequest = { pendingImportPreview = null },
            shape = RoundedCornerShape(24.dp),
            title = { Text("Import Backup", style = MaterialTheme.typography.headlineSmall) },
            text = {
                Text(
                    "Restore ${preview.visitsCount} visits (${preview.placesCount} temples, ${preview.photosCount} photos) from this backup?"
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val p = preview
                        pendingImportPreview = null
                        viewModel.importFromPreview(p) { result ->
                            if (result.isSuccess) {
                                Toast.makeText(context, "Restored ${result.getOrNull()} visits", Toast.LENGTH_SHORT).show()
                            } else {
                                Toast.makeText(context, "Restore failed: ${result.exceptionOrNull()?.message}", Toast.LENGTH_SHORT).show()
                            }
                        }
                    },
                    shape = RoundedCornerShape(12.dp)
                ) { Text(stringResource(R.string.confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { pendingImportPreview = null }) { Text(stringResource(R.string.cancel)) }
            }
        )
    }

    if (showClearDataDialog) {
        AlertDialog(
            onDismissRequest = { showClearDataDialog = false },
            shape = RoundedCornerShape(24.dp),
            title = { Text("Clear data", style = MaterialTheme.typography.headlineSmall) },
            text = { Text("Delete all locally saved temples, visits, and photos from this device?") },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.clearAllUserData()
                        showClearDataDialog = false
                        Toast.makeText(context, "Data cleared", Toast.LENGTH_SHORT).show()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    shape = RoundedCornerShape(12.dp)
                ) { Text(stringResource(R.string.delete)) }
            },
            dismissButton = {
                TextButton(onClick = { showClearDataDialog = false }) { Text(stringResource(R.string.cancel)) }
            }
        )
    }

    if (showDebugDialog && BuildConfig.DEBUG) {
        val signingInfo = remember { SigningCertificateValidator.getSigningInfo(context) }
        val clipboardManager = LocalClipboardManager.current
        AlertDialog(
            onDismissRequest = { showDebugDialog = false },
            shape = RoundedCornerShape(24.dp),
            title = { Text(stringResource(R.string.debug_about), style = MaterialTheme.typography.headlineSmall) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Package: ${signingInfo.packageName}", style = MaterialTheme.typography.bodySmall)
                    Text("SHA-1: ${signingInfo.currentSha1}", style = MaterialTheme.typography.labelSmall)
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        clipboardManager.setText(AnnotatedString(signingInfo.currentSha1))
                        Toast.makeText(context, "SHA-1 copied", Toast.LENGTH_SHORT).show()
                    },
                    shape = RoundedCornerShape(12.dp)
                ) { Text(stringResource(R.string.copy_sha1)) }
            },
            dismissButton = {
                TextButton(onClick = { showDebugDialog = false }) { Text(stringResource(R.string.close)) }
            }
        )
    }

    val isSyncing = syncState is SyncState.Syncing
    val driveSubtitle = when (val s = syncState) {
        is SyncState.Syncing -> stringResource(R.string.drive_syncing)
        is SyncState.Success -> s.message
        is SyncState.Offline -> s.message
        is SyncState.Error -> s.error
        SyncState.Idle -> viewModel.getLastSyncTimeString()
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 640.dp)
                .fillMaxSize()
                .verticalScroll(scrollState)
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            // Header with Account Chip on the right
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.profile_title),
                    style = MaterialTheme.typography.headlineLarge,
                    color = MaterialTheme.colorScheme.onBackground
                )

                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)),
                    shadowElevation = 1.dp,
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable(onClick = onRequestSignOut)
                ) {
                    Row(
                        modifier = Modifier.padding(start = 6.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (!user.photoUrl.isNullOrBlank()) {
                            AsyncImage(
                                model = user.photoUrl,
                                contentDescription = "Avatar",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(CircleShape)
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primary),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = user.displayName.take(1).uppercase(),
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        color = MaterialTheme.colorScheme.onPrimary,
                                        fontWeight = FontWeight.Bold
                                    )
                                )
                            }
                        }
                        Text(
                            text = user.displayName.substringBefore(" "),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ExitToApp,
                            contentDescription = stringResource(R.string.sign_out),
                            modifier = Modifier.size(16.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Hero Profile Card with warm sandstone gradient
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.65f)),
                shadowElevation = 2.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.linearGradient(
                                colors = listOf(
                                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                                    MaterialTheme.colorScheme.surface
                                )
                            )
                        )
                ) {
                    Row(
                        modifier = Modifier.padding(18.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(64.dp)
                                .clip(CircleShape)
                                .border(2.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f), CircleShape)
                                .background(MaterialTheme.colorScheme.primary),
                            contentAlignment = Alignment.Center
                        ) {
                            if (!user.photoUrl.isNullOrBlank()) {
                                AsyncImage(
                                    model = user.photoUrl,
                                    contentDescription = "Avatar",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                Text(
                                    text = user.displayName.take(1).uppercase(),
                                    style = MaterialTheme.typography.headlineMedium,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                            }
                        }

                        Spacer(modifier = Modifier.width(16.dp))

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = user.displayName,
                                style = MaterialTheme.typography.headlineSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.surfaceVariant
                            ) {
                                Text(
                                    text = user.email.ifBlank { "Local Profile" },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }

                        IconButton(onClick = { showEditProfileDialog = true }) {
                            Icon(
                                imageVector = Icons.Default.Edit,
                                contentDescription = "Edit Profile",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }

            // Editorial Stat Strip
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                StatCard(
                    count = visitedCount,
                    label = stringResource(R.string.stat_visited),
                    icon = Icons.Default.TempleHindu,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f)
                )
                StatCard(
                    count = placesCount,
                    label = stringResource(R.string.stat_places),
                    icon = Icons.Default.Place,
                    tint = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.weight(1f)
                )
                StatCard(
                    count = mediaCount,
                    label = stringResource(R.string.stat_photos),
                    icon = Icons.Default.PhotoLibrary,
                    tint = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier.weight(1f)
                )
            }

            // Group 1: Appearance
            val themeLabel = when (currentThemeMode) {
                ThemeMode.LIGHT -> stringResource(R.string.theme_light)
                ThemeMode.DARK -> stringResource(R.string.theme_dark)
                ThemeMode.SYSTEM -> stringResource(R.string.theme_system)
            }
            val themeIcon = when (currentThemeMode) {
                ThemeMode.LIGHT -> Icons.Default.LightMode
                ThemeMode.DARK -> Icons.Default.DarkMode
                ThemeMode.SYSTEM -> Icons.Default.BrightnessAuto
            }
            SettingsSectionHeader("Preferences")
            SettingsGroupCard {
                SettingsRow(
                    icon = themeIcon,
                    iconTint = MaterialTheme.colorScheme.secondary,
                    title = stringResource(R.string.theme_setting),
                    trailingBadge = themeLabel,
                    onClick = {
                        val nextMode = when (currentThemeMode) {
                            ThemeMode.DARK -> ThemeMode.LIGHT
                            ThemeMode.LIGHT -> ThemeMode.SYSTEM
                            ThemeMode.SYSTEM -> ThemeMode.DARK
                        }
                        viewModel.setThemeMode(nextMode)
                    }
                )
            }

            // Group 2: Google Drive & Local Backup
            SettingsSectionHeader("Google Drive & Backup")
            SettingsGroupCard {
                SettingsRow(
                    icon = if (syncState is SyncState.Success) Icons.Default.CloudDone else Icons.Default.CloudUpload,
                    iconTint = MaterialTheme.colorScheme.primary,
                    title = stringResource(R.string.drive_backup_title),
                    subtitle = driveSubtitle,
                    isBusy = isSyncing,
                    onClick = {
                        val act = activity ?: return@SettingsRow
                        viewModel.backupToGoogleDrive(act, user.email) { res ->
                            when (res) {
                                is DriveOperationResult.NeedsResolution -> {
                                    pendingDriveAction = PendingDriveAction.BACKUP
                                    driveAuthLauncher.launch(IntentSenderRequest.Builder(res.intentSender).build())
                                }
                                is DriveOperationResult.Success ->
                                    Toast.makeText(context, res.message, Toast.LENGTH_SHORT).show()
                                is DriveOperationResult.Error ->
                                    Toast.makeText(context, res.message, Toast.LENGTH_LONG).show()
                                else -> {}
                            }
                        }
                    }
                )
                SettingsDivider()
                SettingsRow(
                    icon = Icons.Default.CloudDownload,
                    iconTint = MaterialTheme.colorScheme.tertiary,
                    title = stringResource(R.string.drive_restore_title),
                    subtitle = "Download your saved temples from Google Drive",
                    onClick = {
                        val act = activity ?: return@SettingsRow
                        viewModel.restoreFromGoogleDrive(act) { res ->
                            when (res) {
                                is DriveOperationResult.NeedsResolution -> {
                                    pendingDriveAction = PendingDriveAction.RESTORE
                                    driveAuthLauncher.launch(IntentSenderRequest.Builder(res.intentSender).build())
                                }
                                is DriveOperationResult.RestoreReady -> {
                                    pendingImportPreview = BackupPreview(
                                        visitsCount = res.visitsCount,
                                        photosCount = res.photosCount,
                                        placesCount = res.placesCount,
                                        jsonString = res.jsonString
                                    )
                                }
                                is DriveOperationResult.Error ->
                                    Toast.makeText(context, res.message, Toast.LENGTH_LONG).show()
                                else -> {}
                            }
                        }
                    }
                )
                SettingsDivider()
                SettingsRow(
                    icon = Icons.Default.Sync,
                    iconTint = MaterialTheme.colorScheme.secondary,
                    title = stringResource(R.string.save_backup_now),
                    subtitle = "Save a local snapshot on device",
                    onClick = {
                        viewModel.triggerDriveSyncManual(user.email)
                        Toast.makeText(context, "Local backup saved", Toast.LENGTH_SHORT).show()
                    }
                )
                SettingsDivider()
                SettingsRow(
                    icon = Icons.Default.Upload,
                    iconTint = MaterialTheme.colorScheme.primary,
                    title = stringResource(R.string.export_json),
                    subtitle = "Save your temple archive to a file",
                    onClick = {
                        val ts = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())
                        exportDocLauncher.launch("temple_map_$ts.json")
                    }
                )
                SettingsDivider()
                SettingsRow(
                    icon = Icons.Default.Download,
                    iconTint = MaterialTheme.colorScheme.primary,
                    title = stringResource(R.string.import_json),
                    subtitle = "Restore from a saved backup file",
                    onClick = {
                        openDocLauncher.launch(arrayOf("application/json"))
                    }
                )
            }

            // Group 3: Account & System
            SettingsSectionHeader("Account")
            SettingsGroupCard {
                SettingsRow(
                    icon = Icons.Default.DeleteOutline,
                    iconTint = MaterialTheme.colorScheme.error,
                    title = "Clear local data",
                    titleColor = MaterialTheme.colorScheme.error,
                    onClick = { showClearDataDialog = true }
                )
                if (BuildConfig.DEBUG) {
                    SettingsDivider()
                    SettingsRow(
                        icon = Icons.Default.Info,
                        iconTint = MaterialTheme.colorScheme.onSurfaceVariant,
                        title = stringResource(R.string.debug_about),
                        onClick = { showDebugDialog = true }
                    )
                }
                SettingsDivider()
                SettingsRow(
                    icon = Icons.AutoMirrored.Filled.ExitToApp,
                    iconTint = MaterialTheme.colorScheme.onSurfaceVariant,
                    title = stringResource(R.string.sign_out),
                    onClick = onRequestSignOut
                )
            }

            // OpenStreetMap attribution footer
            Row(
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .padding(top = 4.dp, bottom = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Map,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = stringResource(R.string.map_source_attribution),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun StatCard(
    count: Int,
    label: String,
    icon: ImageVector,
    tint: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.65f)),
        shadowElevation = 1.dp,
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(vertical = 14.dp, horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = count.toString(),
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun SettingsSectionHeader(text: String) {
    Text(
        text = text.uppercase(),
        style = MaterialTheme.typography.labelSmall.copy(
            fontWeight = FontWeight.SemiBold,
            letterSpacing = TextUnit(0.9f, TextUnitType.Sp)
        ),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 6.dp, bottom = 0.dp)
    )
}

@Composable
private fun SettingsGroupCard(content: @Composable () -> Unit) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.65f)),
        shadowElevation = 1.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            content()
        }
    }
}

@Composable
private fun SettingsDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(start = 60.dp, end = 16.dp),
        thickness = 0.5.dp,
        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)
    )
}

@Composable
private fun SettingsRow(
    icon: ImageVector,
    iconTint: Color,
    title: String,
    subtitle: String? = null,
    trailingBadge: String? = null,
    isBusy: Boolean = false,
    titleColor: Color = MaterialTheme.colorScheme.onSurface,
    onClick: () -> Unit
) {
    Surface(
        color = Color.Transparent,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = !isBusy, onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(iconTint.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center
            ) {
                if (isBusy) {
                    CircularProgressIndicator(
                        strokeWidth = 2.dp,
                        color = iconTint,
                        modifier = Modifier.size(16.dp)
                    )
                } else {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = iconTint,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Medium),
                    color = titleColor
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (trailingBadge != null) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceVariant
                ) {
                    Text(
                        text = trailingBadge,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
                Spacer(modifier = Modifier.width(4.dp))
            }
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                modifier = Modifier.size(18.dp)
            )
        }
    }
}
