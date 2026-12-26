package com.cyzer.cyzerpass

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.util.Log
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.activity.compose.rememberLauncherForActivityResult
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricPrompt
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date

private const val TAG = "SettingsBottomSheet"
private const val RESTORE_NONE = 0
private const val RESTORE_PASSWORD = 1
private const val RESTORE_PREVIEW = 2

// Hard ceiling for a backup we are willing to read into memory. The on-disk
// vault is capped at 64 MB payload by BackupManager; allow header overhead.
private const val MAX_RESTORE_FILE_BYTES = 80L * 1024L * 1024L
// CSV migrations are small; refuse anything that isn't a text export.
private const val MAX_CSV_IMPORT_BYTES = 8L * 1024L * 1024L

@Composable
fun SectionHeader(label: String) {
    Column(modifier = Modifier.padding(vertical = 8.dp)) {
        Text(
            text = label.uppercase(),
            style = TextStyle(
                color = Color(0xFF9E9E9E),
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
            ),
            modifier = Modifier.padding(bottom = 4.dp),
        )
        HorizontalDivider(color = Color(0xFF333333))
    }
}

@Composable
fun SettingsItem(
    label: String,
    sublabel: String? = null,
    icon: ImageVector,
    onClick: () -> Unit,
    trailingContent: @Composable (() -> Unit)? = null
) {
    Surface(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        shape = RoundedCornerShape(14.dp),
        color = CyzerColors.GlassLayerFill,
        border = BorderStroke(1.dp, CyzerColors.GlassLayerBorder)
    ) {
        Row(
            modifier = Modifier
                .padding(12.dp)
                .fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0x1A000000))
                    .border(1.dp, CyzerColors.GlassLayerBorder, RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = CyzerColors.Accent,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = label,
                    style = TextStyle(
                        color = Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium
                    )
                )
                if (!sublabel.isNullOrBlank()) {
                    Text(
                        text = sublabel,
                        style = TextStyle(
                            color = Color(0xFFAAAAAA),
                            fontSize = 11.sp
                        )
                    )
                }
            }
            trailingContent?.invoke()
        }
    }
}

@Composable
fun <T> ChipSelector(
    options: List<Pair<T, String>>,
    selectedOption: T,
    onOptionSelected: (T) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        options.forEach { (value, label) ->
            val isSelected = value == selectedOption
            Surface(
                onClick = { onOptionSelected(value) },
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(10.dp),
                color = if (isSelected) CyzerColors.AccentSoft else CyzerColors.GlassLayerFill,
                border = BorderStroke(
                    1.dp,
                    if (isSelected) CyzerColors.AccentBorder else CyzerColors.GlassLayerBorder
                )
            ) {
                Box(
                    modifier = Modifier.padding(vertical = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        style = TextStyle(
                            color = if (isSelected) CyzerColors.Accent else Color(0xFFB0B0B0),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = JetBrainsMonoFontFamily
                        ),
                        overflow = TextOverflow.Ellipsis,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsBottomSheet(
    viewModel: MainViewModel,
    onBackupComplete: (Boolean) -> Unit,
    onRestoreComplete: (Boolean) -> Unit
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val glassEnabled = rememberGlassEnabled()
    var showChangePasswordDialog by rememberSaveable { mutableStateOf(false) }
    var pendingBackup by rememberSaveable { mutableStateOf(false) }
    var pendingCsvExport by rememberSaveable { mutableStateOf(false) }
    var csvPreview by remember { mutableStateOf(CsvImportPreview(emptyList(), 0, emptySet())) }
    var showCsvPreview by remember { mutableStateOf(false) }
    var isWorking by remember { mutableStateOf(false) }
    var workingLabel by remember { mutableStateOf<String?>(null) }

    // Phase 3 settings state
    var autoLock by remember { mutableStateOf(AppSettings.getAutoLockTimeout(context)) }
    var lockOnScreenOff by remember { mutableStateOf(AppSettings.isLockOnScreenOff(context)) }
    var showAutoLockDialog by remember { mutableStateOf(false) }
    var backupReminder by remember { mutableStateOf(AppSettings.isBackupReminderEnabled(context)) }
    var autoBackupEnabled by remember { mutableStateOf(AppSettings.isAutoBackupEnabled(context)) }
    var autoBackupUri by remember { mutableStateOf(AppSettings.getAutoBackupUri(context)) }
    var lastBackupAt by remember { mutableStateOf(AppSettings.getLastBackupAt(context)) }
    var autoBackupError by remember { mutableStateOf(AppSettings.getAutoBackupLastError(context)) }

    // Restore preview state
    var restoreStage by remember { mutableStateOf(RESTORE_NONE) }
    var restoreBytes by remember { mutableStateOf<ByteArray?>(null) }
    var restoreInfo by remember { mutableStateOf<BackupManager.BackupInfo?>(null) }
    var restoreEntries by remember { mutableStateOf<List<PasswordEntry>?>(null) }
    var restoreTimestampMillis by remember { mutableStateOf<Long?>(null) }
    var restorePassword by remember { mutableStateOf("") }
    var restorePasswordError by remember { mutableStateOf(false) }

    fun closeRestore() {
        restoreStage = RESTORE_NONE
        restoreBytes = null
        restoreInfo = null
        restoreEntries = null
        restoreTimestampMillis = null
        restorePassword = ""
        restorePasswordError = false
    }

    val allEntries by viewModel.allEntries.collectAsStateWithLifecycle()

    val biometricEnabled = remember { mutableStateOf(SecurePrefs.isBiometricEnabled(context)) }

    val bioPromptTitle = stringResource(R.string.biometric_prompt_title)
    val bioPromptSubtitle = stringResource(R.string.biometric_prompt_subtitle)
    val bioNegativeButton = stringResource(R.string.biometric_negative_button)

    val biometricNotAvailableMsg = stringResource(R.string.biometric_not_available)
    val encryptionKeyNotFoundMsg = stringResource(R.string.encryption_key_not_found)
    val biometricEnabledSuccessMsg = stringResource(R.string.biometric_enabled_success)
    val biometricEncryptKeyFailedMsg = stringResource(R.string.biometric_encrypt_key_failed)
    val biometricCipherNotAuthenticatedMsg = stringResource(R.string.biometric_cipher_not_authenticated)
    val biometricErrorMsg = stringResource(R.string.biometric_error)
    val biometricInitErrorMsg = stringResource(R.string.biometric_init_error)
    val biometricDisabledMsg = stringResource(R.string.biometric_disabled)
    val activityNotFoundMsg = stringResource(R.string.activity_not_found)
    val backingUpLabel = stringResource(R.string.backing_up)
    val restoringLabel = stringResource(R.string.restoring)
    val csvExportSuccessMsg = stringResource(R.string.csv_export_success)
    val csvExportFailedMsg = stringResource(R.string.csv_export_failed)
    val csvImportEmptyMsg = stringResource(R.string.csv_import_empty)
    val csvImportWorkingMsg = stringResource(R.string.csv_import_working)
    val restoreFailedMsg = stringResource(R.string.restore_failed)
    val restoreCheckingMsg = stringResource(R.string.restore_checking)
    val restoreMergeNoneMsg = stringResource(R.string.restore_merge_none)
    val folderPickerErrorMsg = stringResource(R.string.backup_folder_picker_error)

    fun toggleBiometric(enabled: Boolean) {
        if (enabled) {
            val authStatus = BiometricAuthManager.canAuthenticate(context)
            if (authStatus != androidx.biometric.BiometricManager.BIOMETRIC_SUCCESS) {
                Toast.makeText(context, biometricNotAvailableMsg, Toast.LENGTH_LONG).show()
                return
            }

            val activity = findActivity(context) ?: run {
                Toast.makeText(context, activityNotFoundMsg, Toast.LENGTH_SHORT).show()
                return
            }
            val key = viewModel.getEncryptionKey() ?: run {
                Toast.makeText(context, encryptionKeyNotFoundMsg, Toast.LENGTH_SHORT).show()
                return
            }

            try {
                SecurityManager.createBiometricKey()
                val cipher = try {
                    SecurityManager.getEncryptCipher()
                } catch (_: android.security.keystore.KeyPermanentlyInvalidatedException) {
                    SecurityManager.deleteBiometricKey()
                    SecurityManager.createBiometricKey()
                    SecurityManager.getEncryptCipher()
                }

                BiometricAuthManager.showBiometricPrompt(
                    activity = activity,
                    title = bioPromptTitle,
                    subtitle = bioPromptSubtitle,
                    negativeButtonText = bioNegativeButton,
                    cryptoObject = BiometricPrompt.CryptoObject(cipher),
                    onSuccess = { result ->
                        val authenticatedCipher = result.cryptoObject?.cipher
                        if (authenticatedCipher != null) {
                            try {
                                val iv = authenticatedCipher.iv
                                val encrypted = authenticatedCipher.doFinal(key.encoded)
                                SecurePrefs.saveEncryptedKey(context, iv + encrypted)
                                SecurePrefs.setBiometricEnabled(context, true)
                                biometricEnabled.value = true
                                Toast.makeText(context, biometricEnabledSuccessMsg, Toast.LENGTH_SHORT).show()
                            } catch (e: Exception) {
                                Log.e(TAG, "Failed to encrypt biometric key (${e.javaClass.simpleName})")
                                Toast.makeText(context, biometricEncryptKeyFailedMsg.format(e.javaClass.simpleName), Toast.LENGTH_SHORT).show()
                            }
                        } else {
                            Toast.makeText(context, biometricCipherNotAuthenticatedMsg, Toast.LENGTH_SHORT).show()
                        }
                    },
                    onError = { err ->
                        coroutineScope.launch {
                            Toast.makeText(context, biometricErrorMsg.format(err), Toast.LENGTH_SHORT).show()
                        }
                    }
                )
            } catch (e: Exception) {
                Log.e(TAG, "Failed to initialize biometric prompt (${e.javaClass.simpleName})")
                Toast.makeText(context, biometricInitErrorMsg.format(e.javaClass.simpleName), Toast.LENGTH_SHORT).show()
            }
        } else {
            // Drop both the Keystore key and the wrapped vault key. Leaving
            // either behind keeps a stale unlock path around.
            SecurePrefs.setBiometricEnabled(context, false)
            SecurePrefs.saveEncryptedKey(context, ByteArray(0))
            runCatching { SecurityManager.deleteBiometricKey() }
                .onFailure { Log.e(TAG, "Failed to delete biometric key (${it.javaClass.simpleName})") }
            biometricEnabled.value = false
            Toast.makeText(context, biometricDisabledMsg, Toast.LENGTH_SHORT).show()
        }
    }

    val languageFlow = LanguageManager.getLanguageFlow(context)
    val currentLanguage by languageFlow.collectAsState(initial = LanguageManager.LANGUAGE_DEFAULT)

    if (showChangePasswordDialog) {
        ChangePasswordDialog(
            onDismiss = { showChangePasswordDialog = false },
            onSuccess = {
                // changeMasterPassword disables biometrics (the wrapped key no
                // longer matches), so reflect that immediately in the switch.
                biometricEnabled.value = false
            },
            viewModel = viewModel
        )
    }

    val backupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        AppLockManager.resumeLocking()
        if (uri == null) {
            // User backed out of the picker: not a failure.
            return@rememberLauncherForActivityResult
        }
        coroutineScope.launch {
            isWorking = true
            workingLabel = backingUpLabel
            val success = withContext(Dispatchers.IO) {
                VaultWriteLock.mutex.withLock {
                    try {
                        val backup = BackupManager.createBackup(context)
                        if (backup == null) {
                            false
                        } else {
                            context.contentResolver.openOutputStream(uri)?.use { out ->
                                out.write(backup)
                                out.flush()
                                true
                            } ?: false
                        }
                    } catch (e: Exception) {
                        Log.e(TAG, "Backup failed (${e.javaClass.simpleName})")
                        false
                    }
                }
            }
            isWorking = false
            workingLabel = null
            if (success) {
                AppSettings.setLastBackupAt(context)
                lastBackupAt = AppSettings.getLastBackupAt(context)
            }
            onBackupComplete(success)
        }
    }

    val restoreLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        AppLockManager.resumeLocking()
        if (uri == null) {
            return@rememberLauncherForActivityResult
        }
        coroutineScope.launch {
            isWorking = true
            workingLabel = restoreCheckingMsg
            val parsed = withContext(Dispatchers.IO) {
                try {
                    val tooLarge = runCatching {
                        context.contentResolver.openFileDescriptor(uri, "r")?.use { it.statSize }
                    }.getOrNull()?.let { it > MAX_RESTORE_FILE_BYTES } == true
                    if (tooLarge) {
                        Log.e(TAG, "Restore rejected: file exceeds size cap")
                        null
                    } else {
                        val bytes = context.contentResolver.openInputStream(uri)?.use { input ->
                            readWithCap(input, MAX_RESTORE_FILE_BYTES)
                        }
                        if (bytes == null) {
                            null
                        } else {
                            val info = BackupManager.parseBackup(bytes)
                            RestoreCandidate(bytes, info, info.createdAt ?: readLastModified(context, uri))
                        }
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Restore file rejected (${e.javaClass.simpleName})")
                    null
                }
            }
            if (parsed == null) {
                isWorking = false
                workingLabel = null
                Toast.makeText(context, restoreFailedMsg, Toast.LENGTH_SHORT).show()
                return@launch
            }
            restoreBytes = parsed.bytes
            restoreInfo = parsed.info
            restoreTimestampMillis = parsed.timestamp
            restorePassword = ""
            restorePasswordError = false
            if (!parsed.info.requiresPassword) {
                // Legacy v1 backups embed the key, so no password prompt is needed.
                val entries = withContext(Dispatchers.Default) {
                    BackupManager.decryptEntries(parsed.info, null)
                }
                isWorking = false
                workingLabel = null
                if (entries == null) {
                    closeRestore()
                    Toast.makeText(context, restoreFailedMsg, Toast.LENGTH_SHORT).show()
                } else {
                    restoreEntries = entries
                    restoreStage = RESTORE_PREVIEW
                }
            } else {
                isWorking = false
                workingLabel = null
                restoreStage = RESTORE_PASSWORD
            }
        }
    }

    val autoBackupFolderLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        AppLockManager.resumeLocking()
        if (uri == null) return@rememberLauncherForActivityResult
        try {
            context.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )
            AppSettings.setAutoBackupUri(context, uri.toString())
            AppSettings.setAutoBackupEnabled(context, true)
            AppSettings.setAutoBackupLastError(context, null)
            autoBackupUri = uri.toString()
            autoBackupEnabled = true
            autoBackupError = null
            AutoBackupScheduler.sync(context)
        } catch (e: Exception) {
            Log.e(TAG, "Auto-backup folder rejected (${e.javaClass.simpleName})")
            Toast.makeText(context, folderPickerErrorMsg, Toast.LENGTH_SHORT).show()
        }
    }

    fun setAutoBackupEnabled(enabled: Boolean) {
        if (enabled) {
            if (AppSettings.getAutoBackupUri(context) == null) {
                AppLockManager.pauseLocking()
                autoBackupFolderLauncher.launch(null)
                return
            }
            AppSettings.setAutoBackupEnabled(context, true)
            autoBackupEnabled = true
            AutoBackupScheduler.sync(context)
        } else {
            AppSettings.setAutoBackupEnabled(context, false)
            autoBackupEnabled = false
            AutoBackupScheduler.sync(context)
        }
    }

    val exportCsvLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        AppLockManager.resumeLocking()
        if (uri == null) {
            return@rememberLauncherForActivityResult
        }
        coroutineScope.launch {
            val success = withContext(Dispatchers.IO) {
                try {
                    val csv = CsvManager.export(viewModel.allEntries.value)
                    context.contentResolver.openOutputStream(uri, "wt")?.use { out ->
                        out.write(csv.toByteArray(Charsets.UTF_8))
                        out.flush()
                        true
                    } ?: false
                } catch (e: Exception) {
                    Log.e(TAG, "CSV export failed (${e.javaClass.simpleName})")
                    false
                }
            }
            Toast.makeText(
                context,
                if (success) csvExportSuccessMsg else csvExportFailedMsg,
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    val importCsvLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        AppLockManager.resumeLocking()
        if (uri == null) {
            return@rememberLauncherForActivityResult
        }
        coroutineScope.launch {
            isWorking = true
            workingLabel = csvImportWorkingMsg
            val preview = withContext(Dispatchers.IO) {
                try {
                    val bytes = context.contentResolver.openInputStream(uri)?.use { input ->
                        readWithCap(input, MAX_CSV_IMPORT_BYTES)
                    }
                    if (bytes == null) {
                        null
                    } else {
                        CsvManager.parseImport(
                            text = String(bytes, Charsets.UTF_8),
                            existing = viewModel.allEntries.value
                        )
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "CSV import parse failed (${e.javaClass.simpleName})")
                    null
                }
            }
            isWorking = false
            workingLabel = null
            if (preview == null || preview.total == 0) {
                Toast.makeText(
                    context,
                    if (preview == null) csvExportFailedMsg else csvImportEmptyMsg,
                    Toast.LENGTH_LONG
                ).show()
            } else {
                csvPreview = preview
                showCsvPreview = true
            }
        }
    }

    if (isWorking) {
        AlertDialog(
            onDismissRequest = {},
            confirmButton = {},
            text = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
                    Spacer(modifier = Modifier.width(16.dp))
                    Text(workingLabel ?: "")
                }
            }
        )
    }

    if (showCsvPreview) {
        val preview = csvPreview
        val duplicateCount = preview.duplicateIndices.size
        val skipped = preview.skippedRows
        AlertDialog(
            onDismissRequest = { showCsvPreview = false },
            title = { Text(stringResource(R.string.csv_import_preview_title)) },
            text = {
                Text(
                    stringResource(
                        R.string.csv_import_preview_msg,
                        preview.total,
                        duplicateCount,
                        skipped
                    )
                )
            },
            confirmButton = {
                if (duplicateCount > 0) {
                    TextButton(onClick = {
                        val selected = preview.uniqueIndices.map { preview.entries[it] }
                        viewModel.importEntries(selected)
                        showCsvPreview = false
                        Toast.makeText(
                            context,
                            context.getString(R.string.csv_import_success, selected.size),
                            Toast.LENGTH_SHORT
                        ).show()
                    }) {
                        Text(stringResource(R.string.csv_import_skip_duplicates))
                    }
                }
                Button(onClick = {
                    viewModel.importEntries(preview.entries)
                    showCsvPreview = false
                    Toast.makeText(
                        context,
                        context.getString(R.string.csv_import_success, preview.total),
                        Toast.LENGTH_SHORT
                    ).show()
                }) {
                    Text(
                        if (duplicateCount > 0) stringResource(R.string.csv_import_all)
                        else stringResource(R.string.csv_import_confirm)
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showCsvPreview = false }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }

    if (pendingCsvExport) {
        AlertDialog(
            onDismissRequest = { pendingCsvExport = false },
            title = { Text(stringResource(R.string.csv_export_warning_title)) },
            text = { Text(stringResource(R.string.csv_export_warning_msg)) },
            confirmButton = {
                Button(
                    onClick = {
                        pendingCsvExport = false
                        AppLockManager.pauseLocking()
                        exportCsvLauncher.launch(CsvManager.suggestedFileName())
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text(stringResource(R.string.csv_export_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingCsvExport = false }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }

    if (pendingBackup) {
        AlertDialog(
            onDismissRequest = { pendingBackup = false },
            title = { Text(stringResource(R.string.backup_warning_title)) },
            text = { Text(stringResource(R.string.backup_warning_msg)) },
            confirmButton = {
                Button(onClick = {
                    pendingBackup = false
                    AppLockManager.pauseLocking()
                    backupLauncher.launch("cyzerpass_backup.enc")
                }) {
                    Text(stringResource(R.string.continue_action))
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingBackup = false }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }

    if (showAutoLockDialog) {
        AlertDialog(
            onDismissRequest = { showAutoLockDialog = false },
            title = { Text(stringResource(R.string.auto_lock)) },
            text = {
                Column {
                    AutoLockTimeout.entries.forEach { option ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    AppSettings.setAutoLockTimeout(context, option)
                                    autoLock = option
                                    showAutoLockDialog = false
                                    AppLockManager.notifyUserInteraction()
                                }
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = autoLock == option,
                                onClick = {
                                    AppSettings.setAutoLockTimeout(context, option)
                                    autoLock = option
                                    showAutoLockDialog = false
                                    AppLockManager.notifyUserInteraction()
                                }
                            )
                            Text(autoLockTimeoutLabel(option))
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { showAutoLockDialog = false }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }

    if (restoreStage != RESTORE_NONE && restoreInfo != null) {
        val info = restoreInfo!!
        val entries = restoreEntries
        if (restoreStage == RESTORE_PASSWORD) {
            AlertDialog(
                onDismissRequest = { closeRestore() },
                title = { Text(stringResource(R.string.restore_preview_title)) },
                text = {
                    Column {
                        Text(stringResource(R.string.restore_password_prompt))
                        Spacer(modifier = Modifier.height(12.dp))
                        OutlinedTextField(
                            value = restorePassword,
                            onValueChange = {
                                restorePassword = it
                                restorePasswordError = false
                            },
                            label = { Text(stringResource(R.string.master_password)) },
                            singleLine = true,
                            isError = restorePasswordError,
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                            modifier = Modifier.fillMaxWidth()
                        )
                        if (restorePasswordError) {
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = stringResource(R.string.restore_password_wrong),
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                },
                confirmButton = {
                    Button(
                        enabled = restorePassword.isNotBlank() && !isWorking,
                        onClick = {
                            val chars = restorePassword.toCharArray()
                            coroutineScope.launch {
                                isWorking = true
                                workingLabel = restoreCheckingMsg
                                val decrypted = withContext(Dispatchers.Default) {
                                    try {
                                        BackupManager.decryptEntries(info, chars)
                                    } finally {
                                        chars.fill('\u0000')
                                    }
                                }
                                isWorking = false
                                workingLabel = null
                                if (decrypted == null) {
                                    LockoutManager.registerFailure(context)
                                    restorePasswordError = true
                                } else {
                                    LockoutManager.clear(context)
                                    restorePassword = ""
                                    restoreEntries = decrypted
                                    restoreStage = RESTORE_PREVIEW
                                }
                            }
                        }
                    ) {
                        Text(stringResource(R.string.continue_action))
                    }
                },
                dismissButton = {
                    TextButton(onClick = { closeRestore() }) {
                        Text(stringResource(R.string.cancel))
                    }
                }
            )
        } else if (restoreStage == RESTORE_PREVIEW && entries != null) {
            val logins = entries.count { it.isLogin }
            val cards = entries.count { it.isCard }
            val identities = entries.count { it.isIdentity }
            val missing = EntryOrganization.entriesMissingFrom(allEntries, entries)
            val timestamp = restoreTimestampMillis
            val dateLabel = if (timestamp != null && timestamp > 0L) {
                stringResource(
                    R.string.restore_preview_date,
                    DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
                        .format(Date(timestamp))
                )
            } else {
                stringResource(R.string.restore_preview_date_unknown)
            }
            AlertDialog(
                onDismissRequest = { closeRestore() },
                title = { Text(stringResource(R.string.restore_preview_title)) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = dateLabel,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(stringResource(R.string.restore_preview_summary, entries.size, logins, cards, identities))
                        if (info.version == 1) {
                            Text(
                                text = stringResource(R.string.restore_legacy_warning),
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        Text(stringResource(R.string.restore_preview_merge_count, missing.size))
                        Text(
                            text = stringResource(R.string.restore_preview_replace_warning),
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Button(
                            enabled = missing.isNotEmpty() && !isWorking,
                            onClick = {
                                closeRestore()
                                viewModel.importEntries(missing)
                                Toast.makeText(
                                    context,
                                    context.getString(R.string.restore_merged_toast, missing.size),
                                    Toast.LENGTH_SHORT
                                ).show()
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(stringResource(R.string.restore_merge))
                        }
                        OutlinedButton(
                            enabled = !isWorking,
                            onClick = {
                                val bytes = restoreBytes ?: return@OutlinedButton
                                coroutineScope.launch {
                                    isWorking = true
                                    workingLabel = restoringLabel
                                    val success = withContext(Dispatchers.IO) {
                                        VaultWriteLock.mutex.withLock {
                                            BackupManager.restoreBackup(context, bytes)
                                        }
                                    }
                                    isWorking = false
                                    workingLabel = null
                                    closeRestore()
                                    if (success) {
                                        viewModel.lock()
                                    }
                                    onRestoreComplete(success)
                                }
                            },
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = MaterialTheme.colorScheme.error
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(stringResource(R.string.restore_replace))
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { closeRestore() }) {
                        Text(stringResource(R.string.cancel))
                    }
                }
            )
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            // The change-password dialog is its own window, so the activity-root blur
            // cannot reach this sheet. Blur the sheet's own content while that glass
            // dialog is open so the card has a real frosted backdrop instead of
            // showing the settings list through it.
            .then(
                if (glassEnabled && showChangePasswordDialog) {
                    Modifier.blur(GlassWindowBlurRadius, GlassWindowBlurRadius)
                } else {
                    Modifier
                }
            )
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .padding(16.dp)
    ) {
        Text(
            text = stringResource(R.string.settings),
            style = MaterialTheme.typography.headlineSmall,
            color = CyzerColors.Accent,
            fontWeight = FontWeight.Bold
        )
        Spacer(modifier = Modifier.height(16.dp))

        SectionHeader(stringResource(R.string.section_data))
        SettingsItem(
            label = stringResource(R.string.backup_database),
            sublabel = stringResource(R.string.export_data_sublabel),
            icon = Icons.Default.Save,
            onClick = { pendingBackup = true }
        )
        SettingsItem(
            label = stringResource(R.string.restore_database),
            sublabel = stringResource(R.string.import_data_sublabel),
            icon = Icons.Default.Restore,
            onClick = {
                AppLockManager.pauseLocking()
                restoreLauncher.launch("application/octet-stream")
            }
        )
        SettingsItem(
            label = stringResource(R.string.csv_import_label),
            sublabel = stringResource(R.string.csv_import_sublabel),
            icon = Icons.Default.FileUpload,
            onClick = {
                AppLockManager.pauseLocking()
                importCsvLauncher.launch(
                    arrayOf(
                        "text/csv",
                        "text/comma-separated-values",
                        "text/plain",
                        "application/csv",
                        "application/vnd.ms-excel",
                        "*/*"
                    )
                )
            }
        )
        SettingsItem(
            label = stringResource(R.string.csv_export_label),
            sublabel = stringResource(R.string.csv_export_sublabel),
            icon = Icons.Default.FileDownload,
            onClick = { pendingCsvExport = true }
        )
        SettingsItem(
            label = stringResource(R.string.change_master_password),
            icon = Icons.Default.Lock,
            onClick = { showChangePasswordDialog = true }
        )

        Spacer(modifier = Modifier.height(16.dp))

        SectionHeader(stringResource(R.string.section_backup))
        SettingsItem(
            label = stringResource(R.string.backup_last),
            sublabel = lastBackupLabel(lastBackupAt),
            icon = Icons.Default.History,
            onClick = { pendingBackup = true }
        )
        SettingsItem(
            label = stringResource(R.string.backup_reminder),
            sublabel = stringResource(R.string.backup_reminder_sublabel),
            icon = Icons.Default.Notifications,
            onClick = {
                val next = !backupReminder
                AppSettings.setBackupReminderEnabled(context, next)
                backupReminder = next
            },
            trailingContent = {
                AppSwitch(checked = backupReminder) {
                    AppSettings.setBackupReminderEnabled(context, it)
                    backupReminder = it
                }
            }
        )
        SettingsItem(
            label = stringResource(R.string.auto_backup),
            sublabel = when {
                autoBackupError != null -> stringResource(R.string.auto_backup_last_error, autoBackupError!!)
                autoBackupUri != null && autoBackupEnabled ->
                    stringResource(
                        R.string.auto_backup_folder,
                        AppSettings.backupFolderLabel(autoBackupUri).orEmpty()
                    )
                else -> stringResource(R.string.auto_backup_sublabel)
            },
            icon = Icons.Default.CloudUpload,
            onClick = {
                if (autoBackupEnabled) {
                    // Tap the row while enabled to pick a different folder.
                    AppLockManager.pauseLocking()
                    autoBackupFolderLauncher.launch(null)
                } else {
                    setAutoBackupEnabled(true)
                }
            },
            trailingContent = {
                AppSwitch(checked = autoBackupEnabled) { setAutoBackupEnabled(it) }
            }
        )

        Spacer(modifier = Modifier.height(16.dp))

        SectionHeader(stringResource(R.string.section_security))
        SettingsItem(
            label = stringResource(R.string.auto_lock),
            sublabel = stringResource(R.string.auto_lock_sublabel, autoLockTimeoutLabel(autoLock)),
            icon = Icons.Default.Timer,
            onClick = { showAutoLockDialog = true }
        )
        SettingsItem(
            label = stringResource(R.string.lock_on_screen_off),
            sublabel = stringResource(R.string.lock_on_screen_off_sublabel),
            icon = Icons.Default.ScreenLockPortrait,
            onClick = {
                val next = !lockOnScreenOff
                AppSettings.setLockOnScreenOff(context, next)
                lockOnScreenOff = next
            },
            trailingContent = {
                AppSwitch(checked = lockOnScreenOff) {
                    AppSettings.setLockOnScreenOff(context, it)
                    lockOnScreenOff = it
                }
            }
        )
        SettingsItem(
            label = stringResource(R.string.biometric_unlock),
            sublabel = stringResource(R.string.biometric_sublabel),
            icon = Icons.Default.Fingerprint,
            onClick = { toggleBiometric(!biometricEnabled.value) },
            trailingContent = {
                Switch(
                    checked = biometricEnabled.value,
                    onCheckedChange = { toggleBiometric(it) },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = CyzerColors.Accent,
                        checkedTrackColor = CyzerColors.AccentTrack,
                        uncheckedThumbColor = Color(0xFF888888),
                        uncheckedTrackColor = Color(0xFF333333)
                    )
                )
            }
        )

        Spacer(modifier = Modifier.height(16.dp))

        SectionHeader(stringResource(R.string.section_language))
        ChipSelector(
            options = listOf(
                LanguageManager.LANGUAGE_DEFAULT to "🇺🇸 ${stringResource(R.string.language_english)}",
                LanguageManager.LANGUAGE_PORTUGUESE to "🇧🇷 ${stringResource(R.string.language_portuguese)}"
            ),
            selectedOption = currentLanguage,
            onOptionSelected = { lang ->
                coroutineScope.launch {
                    LanguageManager.setLanguage(context, lang)
                    LanguageManager.applyLanguage(lang)
                }
            }
        )

        Spacer(modifier = Modifier.height(32.dp))
    }
}

@Composable
private fun AppSwitch(checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        colors = SwitchDefaults.colors(
            checkedThumbColor = CyzerColors.Accent,
            checkedTrackColor = CyzerColors.AccentTrack,
            uncheckedThumbColor = Color(0xFF888888),
            uncheckedTrackColor = Color(0xFF333333)
        )
    )
}

@Composable
private fun autoLockTimeoutLabel(timeout: AutoLockTimeout): String = stringResource(
    when (timeout) {
        AutoLockTimeout.FIFTEEN_SECONDS -> R.string.timeout_15s
        AutoLockTimeout.THIRTY_SECONDS -> R.string.timeout_30s
        AutoLockTimeout.ONE_MINUTE -> R.string.timeout_1m
        AutoLockTimeout.FIVE_MINUTES -> R.string.timeout_5m
        AutoLockTimeout.FIFTEEN_MINUTES -> R.string.timeout_15m
        AutoLockTimeout.NEVER -> R.string.timeout_never
    }
)

@Composable
private fun lastBackupLabel(lastBackupAt: Long): String {
    if (lastBackupAt <= 0L) return stringResource(R.string.backup_never)
    val days = ((System.currentTimeMillis() - lastBackupAt).coerceAtLeast(0L)) / (24 * 60 * 60 * 1000L)
    return when {
        days <= 0L -> stringResource(R.string.backup_today)
        days == 1L -> stringResource(R.string.backup_yesterday)
        else -> stringResource(R.string.backup_days_ago, days.toInt())
    }
}

private data class RestoreCandidate(
    val bytes: ByteArray,
    val info: BackupManager.BackupInfo,
    val timestamp: Long?
)

private fun readLastModified(context: Context, uri: Uri): Long? = runCatching {
    context.contentResolver.query(
        uri,
        arrayOf(DocumentsContract.Document.COLUMN_LAST_MODIFIED),
        null,
        null,
        null
    )?.use { cursor ->
        if (cursor.moveToFirst() && !cursor.isNull(0)) cursor.getLong(0) else null
    }
}.getOrNull()

/** Reads at most [cap] bytes, returning null if the stream is larger. */
private fun readWithCap(input: java.io.InputStream, cap: Long): ByteArray? {
    val out = java.io.ByteArrayOutputStream()
    val buffer = ByteArray(8 * 1024)
    var total = 0L
    while (true) {
        val read = input.read(buffer)
        if (read < 0) break
        total += read
        if (total > cap) return null
        out.write(buffer, 0, read)
    }
    return out.toByteArray()
}
