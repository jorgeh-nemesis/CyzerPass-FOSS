package com.cyzer.cyzerpass

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.service.autofill.Dataset
import android.view.autofill.AutofillId
import android.view.autofill.AutofillManager
import android.view.autofill.AutofillValue
import androidx.activity.compose.setContent
import androidx.annotation.RequiresApi
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.IntentCompat
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Launched via the autofill authentication PendingIntent when the vault is
 * locked. Prompts for the master password, decrypts the vault in-process,
 * lets the user pick which saved entry to use, then returns it as the
 * dataset for the field(s) the requesting app/browser asked to fill.
 */
@RequiresApi(Build.VERSION_CODES.O)
class AutofillUnlockActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        applySecureWindowFlag()

        val usernameId = IntentCompat.getParcelableExtra(intent, EXTRA_USERNAME_ID, AutofillId::class.java)
        val passwordId = IntentCompat.getParcelableExtra(intent, EXTRA_PASSWORD_ID, AutofillId::class.java)
        val webDomain = intent.getStringExtra(EXTRA_WEB_DOMAIN)
        val appPackage = intent.getStringExtra(EXTRA_APP_PACKAGE)

        setContent {
            CyzerPassTheme {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .cyzerAmbientBackground()
                ) {
                    AutofillUnlockScreen(
                        webDomain = webDomain,
                        appPackage = appPackage,
                        onEntrySelected = { entry -> finishWithDataset(entry, usernameId, passwordId) },
                        onCancelled = {
                            setResult(Activity.RESULT_CANCELED)
                            finish()
                        }
                    )
                }
            }
        }
    }

    private fun finishWithDataset(entry: PasswordEntry, usernameId: AutofillId?, passwordId: AutofillId?) {
        lifecycleScope.launch {
            val key = VaultSession.currentKey() ?: return@launch
            runCatching { markVaultEntriesUsed(applicationContext, key, listOf(entry.id)) }
        }
        val builder = Dataset.Builder()
        usernameId?.let { builder.setValue(it, AutofillValue.forText(entry.username)) }
        passwordId?.let { builder.setValue(it, AutofillValue.forText(entry.password)) }
        val result = Intent().putExtra(AutofillManager.EXTRA_AUTHENTICATION_RESULT, builder.build())
        setResult(Activity.RESULT_OK, result)
        finish()
    }

    companion object {
        private const val EXTRA_USERNAME_ID = "extra_username_id"
        private const val EXTRA_PASSWORD_ID = "extra_password_id"
        private const val EXTRA_WEB_DOMAIN = "extra_web_domain"
        private const val EXTRA_APP_PACKAGE = "extra_app_package"

        fun createIntent(context: Context, target: AutofillTarget): Intent {
            return Intent(context, AutofillUnlockActivity::class.java).apply {
                putExtra(EXTRA_USERNAME_ID, target.usernameId)
                putExtra(EXTRA_PASSWORD_ID, target.passwordId)
                putExtra(EXTRA_WEB_DOMAIN, target.webDomain)
                putExtra(EXTRA_APP_PACKAGE, target.appPackage)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
    }
}

@Composable
private fun AutofillUnlockScreen(
    webDomain: String?,
    appPackage: String?,
    onEntrySelected: (PasswordEntry) -> Unit,
    onCancelled: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var password by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var matches by remember { mutableStateOf<List<PasswordEntry>?>(null) }
    var isUnlocking by remember { mutableStateOf(false) }
    var lockoutRemaining by remember { mutableLongStateOf(LockoutManager.remainingMillis(context)) }

    val incorrectPasswordMsg = stringResource(R.string.incorrect_password)
    val vaultLoadErrorMsg = stringResource(R.string.vault_load_error)
    val lockoutWaitMsg = stringResource(R.string.lockout_wait)
    val noMatchesMsg = stringResource(R.string.autofill_no_matches)

    LaunchedEffect(Unit) {
        while (true) {
            lockoutRemaining = LockoutManager.remainingMillis(context)
            delay(1000)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .imePadding()
            .padding(24.dp),
        verticalArrangement = if (matches == null) Arrangement.Center else Arrangement.Top
    ) {
        val entryMatches = matches
        if (entryMatches == null) {
            Text(
                text = stringResource(R.string.autofill_unlock_title),
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(modifier = Modifier.height(16.dp))
            OutlinedTextField(
                value = password,
                onValueChange = { password = it },
                label = { Text(stringResource(R.string.master_password)) },
                singleLine = true,
                visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                textStyle = LocalTextStyle.current.merge(MonoCredentialStyle),
                trailingIcon = {
                    IconButton(onClick = { passwordVisible = !passwordVisible }) {
                        Icon(
                            imageVector = if (passwordVisible) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                            contentDescription = if (passwordVisible) stringResource(R.string.hide_password) else stringResource(R.string.show_password)
                        )
                    }
                },
                modifier = Modifier.fillMaxWidth()
            )
            if (error != null) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(error!!, color = MaterialTheme.colorScheme.error)
            }
            if (lockoutRemaining > 0) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = lockoutWaitMsg.format(((lockoutRemaining + 999) / 1000).toInt()),
                    color = MaterialTheme.colorScheme.error
                )
            }
            Spacer(modifier = Modifier.height(16.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onCancelled, enabled = !isUnlocking) {
                    Text(stringResource(R.string.cancel))
                }
                Spacer(modifier = Modifier.width(8.dp))
                Button(
                    enabled = password.isNotBlank() && !isUnlocking && lockoutRemaining <= 0,
                    onClick = {
                        if (LockoutManager.isLockedOut(context)) {
                            lockoutRemaining = LockoutManager.remainingMillis(context)
                            return@Button
                        }
                        isUnlocking = true
                        scope.launch {
                            val salt = SecurePrefs.getSalt(context)
                            val verifier = SecurePrefs.getVerifier(context)
                            if (salt == null || verifier == null) {
                                error = incorrectPasswordMsg
                                isUnlocking = false
                                return@launch
                            }
                            val iterations = SecurePrefs.getIterations(context)
                            val kdfVersion = SecurePrefs.getKdfVersion(context)
                            val passwordChars = password.toCharArray()
                            try {
                                val keys = CryptoManager.deriveKeysSuspending(
                                    passwordChars, salt, iterations
                                )
                                val verifierMatches = if (kdfVersion <= CryptoManager.KDF_VERSION_LEGACY) {
                                    keys.encryptionKey.encoded.contentEquals(verifier)
                                } else {
                                    keys.verifier.contentEquals(verifier)
                                }
                                if (!verifierMatches) {
                                    LockoutManager.registerFailure(context)
                                    lockoutRemaining = LockoutManager.remainingMillis(context)
                                    error = if (lockoutRemaining > 0) {
                                        lockoutWaitMsg.format(((lockoutRemaining + 999) / 1000).toInt())
                                    } else {
                                        incorrectPasswordMsg
                                    }
                                    isUnlocking = false
                                    return@launch
                                }
                                if (kdfVersion <= CryptoManager.KDF_VERSION_LEGACY) {
                                    SecurePrefs.saveVerifier(context, keys.verifier)
                                    SecurePrefs.saveKdfVersion(context, CryptoManager.KDF_VERSION_CURRENT)
                                }
                                LockoutManager.clear(context)
                                VaultSession.setKey(keys.encryptionKey)
                                val repo = PasswordRepository(context)
                                repo.setEncryptionKey(keys.encryptionKey)
                                when (val result = repo.loadEntries()) {
                                    is LoadResult.Success -> {
                                        val entries = result.entries
                                        val needle = (webDomain ?: appLabelFor(context, appPackage))?.lowercase()
                                        // No domain/app hint means we cannot safely
                                        // guess which credential belongs here, and
                                        // falling back to "all entries" risks the user
                                        // picking the wrong account. Show no match.
                                        matches = if (needle.isNullOrBlank()) {
                                            emptyList()
                                        } else {
                                            entries.filter {
                                                it.title.lowercase().contains(needle) || needle.contains(it.title.lowercase())
                                            }
                                        }
                                    }
                                    is LoadResult.Failure -> {
                                        error = vaultLoadErrorMsg
                                    }
                                }
                            } catch (_: Exception) {
                                error = vaultLoadErrorMsg
                            } finally {
                                passwordChars.fill('\u0000')
                                isUnlocking = false
                            }
                        }
                    }
                ) {
                    Text(stringResource(R.string.unlock))
                }
            }
        } else {
            Text(
                text = stringResource(R.string.autofill_pick_entry),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(modifier = Modifier.height(8.dp))
            if (entryMatches.isEmpty()) {
                Text(
                    text = noMatchesMsg,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(16.dp))
                TextButton(onClick = onCancelled) {
                    Text(stringResource(R.string.cancel))
                }
            } else {
                LazyColumn {
                    items(entryMatches, key = { it.id }) { entry ->
                        ListItem(
                            headlineContent = { Text(entry.title) },
                            supportingContent = { Text(entry.username) },
                            modifier = Modifier.clickable { onEntrySelected(entry) }
                        )
                        HorizontalDivider()
                    }
                }
            }
        }
    }
}

private fun appLabelFor(context: Context, packageName: String?): String? {
    if (packageName == null) return null
    return try {
        val pm = context.packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(packageName, 0)).toString()
    } catch (_: Exception) {
        packageName
    }
}
