package com.cyzer.cyzerpass

import android.util.Log
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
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

private const val TAG = "SettingsBottomSheet"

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
    var pendingRestore by rememberSaveable { mutableStateOf(false) }
    var pendingCsvExport by rememberSaveable { mutableStateOf(false) }
    var csvPreview by remember { mutableStateOf(CsvImportPreview(emptyList(), 0, emptySet())) }
    var showCsvPreview by remember { mutableStateOf(false) }
    var isWorking by remember { mutableStateOf(false) }
    var workingLabel by remember { mutableStateOf<String?>(null) }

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
            workingLabel = restoringLabel
            val success = withContext(Dispatchers.IO) {
                VaultWriteLock.mutex.withLock {
                    try {
                        val tooLarge = runCatching {
                            context.contentResolver.openFileDescriptor(uri, "r")?.use { it.statSize }
                        }.getOrNull()?.let { it > MAX_RESTORE_FILE_BYTES } == true
                        if (tooLarge) {
                            Log.e(TAG, "Restore rejected: file exceeds size cap")
                            false
                        } else {
                            val bytes = context.contentResolver.openInputStream(uri)?.use { input ->
                                readWithCap(input, MAX_RESTORE_FILE_BYTES)
                            }
                            if (bytes != null && BackupManager.restoreBackup(context, bytes)) {
                                // The vault's key/salt just changed underneath the
                                // current session, so force re-authentication.
                                true
                            } else {
                                false
                            }
                        }
                    } catch (e: Exception) {
                        Log.e(TAG, "Restore failed (${e.javaClass.simpleName})")
                        false
                    }
                }
            }
            isWorking = false
            workingLabel = null
            if (success) {
                viewModel.lock()
            }
            onRestoreComplete(success)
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

    if (pendingRestore) {
        AlertDialog(
            onDismissRequest = { pendingRestore = false },
            title = { Text(stringResource(R.string.restore_confirm_title)) },
            text = { Text(stringResource(R.string.restore_confirm_msg)) },
            confirmButton = {
                Button(
                    onClick = {
                        pendingRestore = false
                        AppLockManager.pauseLocking()
                        restoreLauncher.launch("application/octet-stream")
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text(stringResource(R.string.continue_action))
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingRestore = false }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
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
            onClick = { pendingRestore = true }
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

        SectionHeader(stringResource(R.string.section_security))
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
