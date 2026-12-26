package com.cyzer.cyzerpass

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import javax.crypto.spec.SecretKeySpec

@Composable
fun LockScreen(
    onUnlocked: () -> Unit,
    viewModel: MainViewModel
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var password by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    val isFirstTime = remember { SecurePrefs.getSalt(context) == null }
    val isBiometricEnabled = remember { SecurePrefs.isBiometricEnabled(context) }
    var error by remember { mutableStateOf<String?>(null) }
    var isUnlocking by remember { mutableStateOf(false) }
    var passwordVisible by remember { mutableStateOf(false) }
    var lockoutRemaining by remember { mutableLongStateOf(LockoutManager.remainingMillis(context)) }

    val vaultError by viewModel.vaultError.collectAsStateWithLifecycle()

    val incorrectPasswordMsg = stringResource(R.string.incorrect_password)
    val vaultLoadErrorMsg = stringResource(R.string.vault_load_error)
    val bioDecryptionFailedMsg = stringResource(R.string.biometric_decryption_failed)
    val bioInitFailedMsg = stringResource(R.string.biometric_init_failed)
    val passwordsDoNotMatchMsg = stringResource(R.string.passwords_do_not_match)
    val passwordEmptyMsg = stringResource(R.string.password_empty)
    val passwordTooShortMsg = stringResource(R.string.password_too_short, PasswordPolicy.MIN_LENGTH)
    val lockoutWaitMsg = stringResource(R.string.lockout_wait)
    val lockoutLabel = remember(lockoutRemaining) {
        if (lockoutRemaining > 0) {
            lockoutWaitMsg.format(((lockoutRemaining + 999) / 1000).toInt())
        } else {
            null
        }
    }

    val bioPromptTitle = stringResource(R.string.biometric_prompt_title)
    val bioPromptSubtitle = stringResource(R.string.biometric_prompt_subtitle)
    val bioNegativeButton = stringResource(R.string.biometric_negative_button)

    val shownError = error ?: if (vaultError == VaultError.LOAD_FAILED) vaultLoadErrorMsg else lockoutLabel

    LaunchedEffect(Unit) {
        while (true) {
            lockoutRemaining = LockoutManager.remainingMillis(context)
            delay(1000)
        }
    }

    val glassEnabled = rememberGlassEnabled()
    val lockHazeState = rememberHazeState()
    val cardShape = RoundedCornerShape(26.dp)
    val cardModifier = if (glassEnabled) {
        Modifier
            .clip(cardShape)
            .hazeEffect(
                state = lockHazeState,
                style = HazeStyle(
                    backgroundColor = CyzerColors.GlassSheetFillBlurred,
                    blurRadius = 32.dp,
                    tint = HazeTint(CyzerColors.Background.copy(alpha = 0.35f))
                )
            )
            .cyzerGlass(cardShape, Color.Transparent)
    } else {
        Modifier.cyzerGlass(cardShape, CyzerColors.GlassCardFill)
    }

    Box(modifier = Modifier.fillMaxSize()) {
        // Backdrop captured by Haze: obsidian canvas + soft signal blooms behind the card.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(if (glassEnabled) Modifier.hazeSource(lockHazeState) else Modifier)
                .cyzerLockAmbientBackground()
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .imePadding()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
          Column(
            modifier = Modifier
                .fillMaxWidth()
                .then(cardModifier)
                .padding(horizontal = 22.dp, vertical = 26.dp),
            horizontalAlignment = Alignment.CenterHorizontally
          ) {
        Row {
            Text(
                text = "Cyzer",
                color = CyzerColors.TextPrimary,
                fontFamily = JetBrainsMonoFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 30.sp
            )
            Text(
                text = "Pass",
                color = CyzerColors.Accent,
                fontFamily = JetBrainsMonoFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 30.sp
            )
        }
        Spacer(modifier = Modifier.height(12.dp))

        Text(
            text = if (isFirstTime) stringResource(R.string.create_master_password) else stringResource(R.string.enter_master_password),
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(20.dp))

        OutlinedTextField(
            value = password,
            onValueChange = { password = it },
            label = { Text(stringResource(R.string.master_password)) },
            singleLine = true,
            textStyle = LocalTextStyle.current.merge(MonoCredentialStyle),
            shape = RoundedCornerShape(16.dp),
            visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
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
        if (isFirstTime && password.isNotEmpty()) {
            Spacer(modifier = Modifier.height(6.dp))
            PasswordStrengthIndicator(password)
        }
        Spacer(modifier = Modifier.height(8.dp))

        if (isFirstTime) {
            OutlinedTextField(
                value = confirmPassword,
                onValueChange = { confirmPassword = it },
                label = { Text(stringResource(R.string.confirm_master_password)) },
                singleLine = true,
                textStyle = LocalTextStyle.current.merge(MonoCredentialStyle),
                shape = RoundedCornerShape(16.dp),
                visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(modifier = Modifier.height(8.dp))
        }

        if (shownError != null) {
            Text(
                text = shownError,
                color = MaterialTheme.colorScheme.error,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )
            Spacer(modifier = Modifier.height(8.dp))
        }

        Button(
            onClick = {
                error = null
                if (!isFirstTime && LockoutManager.isLockedOut(context)) {
                    lockoutRemaining = LockoutManager.remainingMillis(context)
                    return@Button
                }
                if (isFirstTime) {
                    if (password.isBlank()) {
                        error = passwordEmptyMsg
                        return@Button
                    }
                    if (!PasswordPolicy.meetsMinimum(password)) {
                        error = passwordTooShortMsg
                        return@Button
                    }
                    if (password != confirmPassword) {
                        error = passwordsDoNotMatchMsg
                        return@Button
                    }
                }
                isUnlocking = true
                val passwordChars = password.toCharArray()
                scope.launch {
                    try {
                        if (isFirstTime) {
                            val salt = CryptoManager.generateSalt()
                            val keys = CryptoManager.deriveKeysSuspending(
                                passwordChars, salt, CryptoManager.ITERATIONS
                            )
                            SecurePrefs.saveSalt(context, salt)
                            SecurePrefs.saveIterations(context, CryptoManager.ITERATIONS)
                            SecurePrefs.saveVerifier(context, keys.verifier)
                            SecurePrefs.saveKdfVersion(context, CryptoManager.KDF_VERSION_CURRENT)
                            LockoutManager.clear(context)
                            viewModel.setEncryptionKey(keys.encryptionKey)
                            password = ""
                            confirmPassword = ""
                            onUnlocked()
                        } else {
                            val salt = SecurePrefs.getSalt(context)
                            val storedVerifier = SecurePrefs.getVerifier(context)
                            if (salt == null || storedVerifier == null) {
                                error = vaultLoadErrorMsg
                                return@launch
                            }
                            val iterations = SecurePrefs.getIterations(context)
                            val kdfVersion = SecurePrefs.getKdfVersion(context)
                            val keys = CryptoManager.deriveKeysSuspending(passwordChars, salt, iterations)

                            // Legacy v1 vaults stored the encryption key itself
                            // as the verifier. Detect that once, then rewrite the
                            // stored verifier to the separate v2 value. The AES
                            // key bytes are unchanged, so no re-encryption is needed.
                            val verifierMatches = if (kdfVersion <= CryptoManager.KDF_VERSION_LEGACY) {
                                keys.encryptionKey.encoded.contentEquals(storedVerifier)
                            } else {
                                keys.verifier.contentEquals(storedVerifier)
                            }

                            if (verifierMatches) {
                                if (kdfVersion <= CryptoManager.KDF_VERSION_LEGACY) {
                                    SecurePrefs.saveVerifier(context, keys.verifier)
                                    SecurePrefs.saveKdfVersion(context, CryptoManager.KDF_VERSION_CURRENT)
                                }
                                LockoutManager.clear(context)
                                viewModel.setEncryptionKey(keys.encryptionKey)
                                password = ""
                                onUnlocked()
                            } else {
                                LockoutManager.registerFailure(context)
                                lockoutRemaining = LockoutManager.remainingMillis(context)
                                error = if (lockoutRemaining > 0) {
                                    lockoutWaitMsg.format(((lockoutRemaining + 999) / 1000).toInt())
                                } else {
                                    incorrectPasswordMsg
                                }
                            }
                        }
                    } catch (_: Exception) {
                        error = vaultLoadErrorMsg
                    } finally {
                        passwordChars.fill('\u0000')
                        isUnlocking = false
                    }
                }
            },
            enabled = password.isNotBlank() && !isUnlocking && lockoutRemaining <= 0,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 52.dp)
        ) {
            if (isUnlocking) {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.onPrimary
                )
            } else {
                Text(if (isFirstTime) stringResource(R.string.create) else stringResource(R.string.unlock))
            }
        }

        if (!isFirstTime && isBiometricEnabled) {
            Spacer(modifier = Modifier.height(16.dp))
            OutlinedButton(
                onClick = {
                    val activity = findActivity(context)
                    val encryptedKey = SecurePrefs.getEncryptedKey(context)
                    if (activity != null && encryptedKey != null) {
                        try {
                            val iv = encryptedKey.sliceArray(0 until 12)
                            val cipher = SecurityManager.getDecryptCipher(iv)
                            BiometricAuthManager.showBiometricPrompt(
                                activity = activity,
                                title = bioPromptTitle,
                                subtitle = bioPromptSubtitle,
                                negativeButtonText = bioNegativeButton,
                                cryptoObject = androidx.biometric.BiometricPrompt.CryptoObject(cipher),
                                onSuccess = { result ->
                                    try {
                                        val authenticatedCipher = result.cryptoObject?.cipher
                                        if (authenticatedCipher != null) {
                                            val decryptedRawKey = authenticatedCipher.doFinal(
                                                encryptedKey, 12, encryptedKey.size - 12
                                            )
                                            val key = SecretKeySpec(decryptedRawKey, "AES")
                                            LockoutManager.clear(context)
                                            viewModel.setEncryptionKey(key)
                                            onUnlocked()
                                        }
                                    } catch (_: Exception) {
                                        error = bioDecryptionFailedMsg
                                    }
                                },
                                onError = { err -> error = err }
                            )
                        } catch (_: Exception) {
                            error = bioInitFailedMsg
                        }
                    }
                },
                enabled = !isUnlocking,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 52.dp)
            ) {
                Icon(Icons.Default.Fingerprint, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text(stringResource(R.string.unlock_with_biometrics))
            }
        }
      }
        }
    }
}
