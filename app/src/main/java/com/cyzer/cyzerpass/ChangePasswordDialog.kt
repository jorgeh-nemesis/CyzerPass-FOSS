package com.cyzer.cyzerpass

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog

@Composable
fun ChangePasswordDialog(
    onDismiss: () -> Unit,
    onSuccess: () -> Unit,
    viewModel: MainViewModel
) {
    val context = LocalContext.current
    var oldPassword by rememberSaveable { mutableStateOf("") }
    var newPassword by rememberSaveable { mutableStateOf("") }
    var confirmPassword by rememberSaveable { mutableStateOf("") }
    var passwordVisible by rememberSaveable { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var isProcessing by remember { mutableStateOf(false) }

    val passwordsDoNotMatchMsg = stringResource(R.string.passwords_do_not_match)
    val passwordEmptyMsg = stringResource(R.string.password_empty)
    val passwordTooShortMsg = stringResource(R.string.password_too_short, PasswordPolicy.MIN_LENGTH)
    val incorrectPasswordMsg = stringResource(R.string.incorrect_password)

    @Composable
    fun passwordField(
        value: String,
        onValueChange: (String) -> Unit,
        label: String
    ) {
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            label = { Text(label) },
            singleLine = true,
            textStyle = LocalTextStyle.current.merge(MonoCredentialStyle),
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
    }

    val dialogFill = rememberGlassCardFill()
    val dialogShape = RoundedCornerShape(24.dp)

    Dialog(onDismissRequest = onDismiss) {
        GlassWindowBackdrop()
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
                .cyzerGlass(dialogShape, dialogFill),
            shape = dialogShape,
            colors = CardDefaults.cardColors(containerColor = Color.Transparent),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .imePadding()
                    .padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = stringResource(R.string.change_master_password),
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.height(16.dp))

                passwordField(oldPassword, { oldPassword = it }, stringResource(R.string.current_password))
                Spacer(modifier = Modifier.height(8.dp))

                passwordField(newPassword, { newPassword = it }, stringResource(R.string.new_password))
                if (newPassword.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    PasswordStrengthIndicator(newPassword)
                }
                Spacer(modifier = Modifier.height(8.dp))

                passwordField(confirmPassword, { confirmPassword = it }, stringResource(R.string.confirm_new_password))
                Spacer(modifier = Modifier.height(8.dp))

                if (error != null) {
                    Text(error!!, color = MaterialTheme.colorScheme.error)
                    Spacer(modifier = Modifier.height(8.dp))
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = onDismiss, enabled = !isProcessing) {
                        Text(stringResource(R.string.cancel))
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = {
                            if (newPassword != confirmPassword) {
                                error = passwordsDoNotMatchMsg
                                return@Button
                            }
                            if (newPassword.isBlank()) {
                                error = passwordEmptyMsg
                                return@Button
                            }
                            if (!PasswordPolicy.meetsMinimum(newPassword)) {
                                error = passwordTooShortMsg
                                return@Button
                            }
                            isProcessing = true
                            viewModel.changeMasterPassword(
                                context,
                                oldPassword,
                                newPassword,
                                onResult = { success ->
                                    isProcessing = false
                                    if (success) {
                                        onSuccess()
                                        onDismiss()
                                    } else {
                                        error = incorrectPasswordMsg
                                    }
                                }
                            )
                        },
                        enabled = oldPassword.isNotBlank() && newPassword.isNotBlank() && confirmPassword.isNotBlank() && !isProcessing
                    ) {
                        Text(if (isProcessing) stringResource(R.string.changing) else stringResource(R.string.change))
                    }
                }
            }
        }
    }
}
