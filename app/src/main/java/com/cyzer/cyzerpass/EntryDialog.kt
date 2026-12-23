package com.cyzer.cyzerpass

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.PopupProperties
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val OPTION_LOGINS = "logins"
private const val OPTION_CARDS = "cards"
private const val OPTION_CUSTOM = "custom"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EntryDialog(
    onDismiss: () -> Unit,
    onSave: (PasswordEntry) -> Unit,
    initialEntry: PasswordEntry? = null,
    existingTags: List<String> = emptyList()
) {
    var title by rememberSaveable { mutableStateOf(initialEntry?.title ?: "") }
    var username by rememberSaveable { mutableStateOf(initialEntry?.username ?: "") }
    var password by rememberSaveable { mutableStateOf(initialEntry?.password ?: "") }
    var notes by rememberSaveable { mutableStateOf(initialEntry?.notes ?: "") }
    var website by rememberSaveable { mutableStateOf(initialEntry?.website ?: "") }
    var option by rememberSaveable {
        mutableStateOf(
            when {
                initialEntry?.isCard == true -> OPTION_CARDS
                initialEntry?.customLabel?.isNotBlank() == true -> OPTION_CUSTOM
                else -> OPTION_LOGINS
            }
        )
    }
    var customLabel by rememberSaveable { mutableStateOf(initialEntry?.customLabel ?: "") }
    var isFavorite by rememberSaveable { mutableStateOf(initialEntry?.isFavorite ?: false) }
    var passwordVisible by rememberSaveable { mutableStateOf(false) }
    var cardHolder by rememberSaveable { mutableStateOf(initialEntry?.cardHolder ?: "") }
    var cardNumber by rememberSaveable { mutableStateOf(initialEntry?.cardNumber ?: "") }
    var cardExpiry by rememberSaveable { mutableStateOf(initialEntry?.cardExpiry ?: "") }
    var cardCvv by rememberSaveable { mutableStateOf(initialEntry?.cardCvv ?: "") }

    var categoryMenuExpanded by remember { mutableStateOf(false) }
    var tagMenuExpanded by remember { mutableStateOf(false) }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val keyboard = LocalSoftwareKeyboardController.current

    val titleFocus = remember { FocusRequester() }
    val usernameFocus = remember { FocusRequester() }
    val passwordFocus = remember { FocusRequester() }
    val cardHolderFocus = remember { FocusRequester() }
    val cardNumberFocus = remember { FocusRequester() }
    val cardExpiryFocus = remember { FocusRequester() }
    val cardCvvFocus = remember { FocusRequester() }
    val notesFocus = remember { FocusRequester() }

    val normalizedTag = VaultTags.normalize(customLabel)
    val tagTooLong = normalizedTag.length > VaultTags.MAX_LENGTH
    val customInvalid = option == OPTION_CUSTOM && !VaultTags.isValid(customLabel)

    val suggestions = remember(existingTags, normalizedTag) {
        if (normalizedTag.isEmpty()) {
            existingTags.take(8)
        } else {
            existingTags
                .filter { it.contains(normalizedTag, ignoreCase = true) && !it.equals(normalizedTag, ignoreCase = true) }
                .take(8)
        }
    }
    val exactMatch = existingTags.any { it.equals(normalizedTag, ignoreCase = true) }
    val hasTagSuggestions = suggestions.isNotEmpty() ||
        (normalizedTag.isNotEmpty() && !exactMatch && !tagTooLong)

    val canSave = title.isNotBlank() && !customInvalid && when (option) {
        OPTION_LOGINS -> username.isNotBlank() && password.isNotBlank()
        OPTION_CARDS -> true
        else -> VaultTags.isValid(customLabel)
    }

    val categoryLabel = when (option) {
        OPTION_CARDS -> stringResource(R.string.category_cards)
        OPTION_CUSTOM -> stringResource(R.string.category_custom_option)
        else -> stringResource(R.string.category_logins)
    }

    // Hide the sheet first so cancel/save feel continuous, then hand control
    // back to the caller (which drops this composable).
    fun hideThen(action: (() -> Unit)? = null) {
        scope.launch {
            runCatching { sheetState.hide() }
            action?.invoke()
            onDismiss()
        }
    }

    // Open focused on the title, like a native editor sheet.
    LaunchedEffect(Unit) {
        delay(180)
        titleFocus.requestFocus()
    }

    val favoriteScale by animateFloatAsState(
        targetValue = if (isFavorite) 1.12f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "favoriteScale"
    )

    ModalBottomSheet(
        onDismissRequest = { hideThen() },
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
        dragHandle = {
            BottomSheetDefaults.DragHandle(color = MaterialTheme.colorScheme.outline)
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .imePadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (initialEntry == null) stringResource(R.string.add_entry) else stringResource(R.string.edit_entry),
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.primary
                )
                IconButton(onClick = { isFavorite = !isFavorite }) {
                    Icon(
                        imageVector = if (isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                        contentDescription = stringResource(R.string.toggle_favorite),
                        tint = if (isFavorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.graphicsLayer {
                            scaleX = favoriteScale
                            scaleY = favoriteScale
                        }
                    )
                }
            }

            SectionLabel(stringResource(R.string.section_details))

            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                label = { Text(stringResource(R.string.title)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                keyboardActions = KeyboardActions(
                    onNext = {
                        if (option == OPTION_CARDS) cardHolderFocus.requestFocus() else usernameFocus.requestFocus()
                    }
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(titleFocus)
            )
            Spacer(modifier = Modifier.height(8.dp))

            Box(modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = categoryLabel,
                    onValueChange = {},
                    readOnly = true,
                    singleLine = true,
                    label = { Text(stringResource(R.string.category)) },
                    modifier = Modifier.fillMaxWidth(),
                    trailingIcon = {
                        IconButton(onClick = { categoryMenuExpanded = true }) {
                            Icon(Icons.Default.ArrowDropDown, contentDescription = null)
                        }
                    }
                )
                // Read-only text field still needs an explicit tap target.
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .padding(end = 48.dp)
                        .clickable { categoryMenuExpanded = true }
                )
                DropdownMenu(
                    expanded = categoryMenuExpanded,
                    onDismissRequest = { categoryMenuExpanded = false }
                ) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.category_logins)) },
                        onClick = { option = OPTION_LOGINS; customLabel = ""; categoryMenuExpanded = false }
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.category_cards)) },
                        onClick = { option = OPTION_CARDS; customLabel = ""; categoryMenuExpanded = false }
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.category_custom_option)) },
                        onClick = { option = OPTION_CUSTOM; tagMenuExpanded = true; categoryMenuExpanded = false }
                    )
                }
            }

            if (option == OPTION_CUSTOM) {
                Spacer(modifier = Modifier.height(8.dp))
                Box(modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = customLabel,
                        onValueChange = {
                            customLabel = it.take(VaultTags.MAX_LENGTH + 8)
                            tagMenuExpanded = true
                        },
                        label = { Text(stringResource(R.string.tag_name)) },
                        singleLine = true,
                        isError = tagTooLong,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                        keyboardActions = KeyboardActions(
                            onNext = {
                                if (option == OPTION_CARDS) cardHolderFocus.requestFocus() else usernameFocus.requestFocus()
                            }
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .onFocusChanged { focusState ->
                                // A non-focusable popup can't dismiss itself when
                                // focus moves elsewhere, so track focus: show
                                // suggestions while editing, hide them on blur.
                                tagMenuExpanded = focusState.isFocused
                            }
                    )
                    DropdownMenu(
                        expanded = tagMenuExpanded && hasTagSuggestions,
                        onDismissRequest = { tagMenuExpanded = false },
                        // Non-focusable: a focusable popup would steal focus
                        // from the text field on every keystroke and hide
                        // the keyboard.
                        properties = PopupProperties(focusable = false)
                    ) {
                        suggestions.forEach { tag ->
                            DropdownMenuItem(
                                text = { Text(tag) },
                                onClick = {
                                    customLabel = tag
                                    tagMenuExpanded = false
                                }
                            )
                        }
                        if (normalizedTag.isNotEmpty() && !exactMatch && !tagTooLong) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.tag_create, normalizedTag)) },
                                onClick = {
                                    customLabel = normalizedTag
                                    tagMenuExpanded = false
                                }
                            )
                        }
                    }
                }
                if (tagTooLong) {
                    Text(
                        text = stringResource(R.string.tag_too_long, VaultTags.MAX_LENGTH),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }

            HorizontalDivider(
                modifier = Modifier.padding(vertical = 14.dp),
                color = MaterialTheme.colorScheme.outline
            )
            SectionLabel(
                if (option == OPTION_CARDS) {
                    stringResource(R.string.section_card)
                } else {
                    stringResource(R.string.section_credentials)
                }
            )

            if (option == OPTION_CARDS) {
                OutlinedTextField(
                    value = cardHolder,
                    onValueChange = { cardHolder = it },
                    label = { Text(stringResource(R.string.card_holder)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                    keyboardActions = KeyboardActions(onNext = { cardNumberFocus.requestFocus() }),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(cardHolderFocus)
                )
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = cardNumber,
                    onValueChange = { cardNumber = it },
                    label = { Text(stringResource(R.string.card_number)) },
                    singleLine = true,
                    textStyle = LocalTextStyle.current.merge(MonoCredentialStyle),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Number,
                        imeAction = ImeAction.Next
                    ),
                    keyboardActions = KeyboardActions(onNext = { cardExpiryFocus.requestFocus() }),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(cardNumberFocus)
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = cardExpiry,
                        onValueChange = { cardExpiry = it },
                        label = { Text(stringResource(R.string.card_expiry)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                        keyboardActions = KeyboardActions(onNext = { cardCvvFocus.requestFocus() }),
                        modifier = Modifier
                            .weight(1f)
                            .focusRequester(cardExpiryFocus)
                    )
                    OutlinedTextField(
                        value = cardCvv,
                        onValueChange = { cardCvv = it },
                        label = { Text(stringResource(R.string.card_cvv)) },
                        singleLine = true,
                        visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.NumberPassword,
                            imeAction = ImeAction.Done
                        ),
                        keyboardActions = KeyboardActions(onDone = { keyboard?.hide() }),
                        modifier = Modifier
                            .weight(1f)
                            .focusRequester(cardCvvFocus)
                    )
                }
            } else {
                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = { Text(stringResource(R.string.username)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                    keyboardActions = KeyboardActions(onNext = { passwordFocus.requestFocus() }),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(usernameFocus)
                )
                Spacer(modifier = Modifier.height(8.dp))

                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text(stringResource(R.string.password)) },
                    singleLine = true,
                    textStyle = LocalTextStyle.current.merge(MonoCredentialStyle),
                    visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        imeAction = ImeAction.Done
                    ),
                    keyboardActions = KeyboardActions(onDone = { keyboard?.hide() }),
                    trailingIcon = {
                        IconButton(onClick = { passwordVisible = !passwordVisible }) {
                            Icon(
                                imageVector = if (passwordVisible) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                                contentDescription = if (passwordVisible) stringResource(R.string.hide_password) else stringResource(R.string.show_password)
                            )
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(passwordFocus)
                )
                if (password.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    PasswordStrengthIndicator(password)
                }
                Spacer(modifier = Modifier.height(8.dp))

                OutlinedTextField(
                    value = website,
                    onValueChange = { website = it.take(MAX_WEBSITE_LENGTH) },
                    label = { Text(stringResource(R.string.website_or_app)) },
                    supportingText = { Text(stringResource(R.string.website_or_app_hint)) },
                    singleLine = true,
                    textStyle = LocalTextStyle.current.merge(MonoCredentialStyle),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Uri,
                        imeAction = ImeAction.Done
                    ),
                    keyboardActions = KeyboardActions(onDone = { keyboard?.hide() }),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            HorizontalDivider(
                modifier = Modifier.padding(vertical = 14.dp),
                color = MaterialTheme.colorScheme.outline
            )

            OutlinedTextField(
                value = notes,
                onValueChange = { notes = it },
                label = { Text(stringResource(R.string.notes)) },
                minLines = 2,
                maxLines = 4,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { keyboard?.hide() }),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(notesFocus)
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)
            ) {
                TextButton(onClick = { hideThen() }) {
                    Text(stringResource(R.string.cancel))
                }
                Button(
                    onClick = {
                        if (!canSave) return@Button
                        val baseCategory = if (option == OPTION_CARDS) VaultCategories.CARDS else VaultCategories.LOGINS
                        val tag = if (option == OPTION_CUSTOM && VaultTags.isValid(customLabel)) {
                            VaultTags.normalize(customLabel)
                        } else {
                            null
                        }
                        val entry = (initialEntry ?: PasswordEntry(title = "", username = "", password = "")).copy(
                            title = title.trim(),
                            username = if (option == OPTION_CARDS) "" else username.trim(),
                            password = if (option == OPTION_CARDS) "" else password,
                            // Stored normalized (host or package id) so autofill compares like with like.
                            website = if (option == OPTION_CARDS) "" else AutofillMatcher.normalizeSite(website),
                            notes = notes,
                            category = baseCategory,
                            customLabel = tag,
                            isFavorite = isFavorite,
                            cardHolder = if (option == OPTION_CARDS) cardHolder.trim() else "",
                            cardNumber = if (option == OPTION_CARDS) cardNumber.trim() else "",
                            cardExpiry = if (option == OPTION_CARDS) cardExpiry.trim() else "",
                            cardCvv = if (option == OPTION_CARDS) cardCvv.trim() else "",
                            schemaVersion = VaultSchema.CURRENT
                        )
                        hideThen { onSave(entry) }
                    },
                    enabled = canSave
                ) {
                    Text(if (initialEntry == null) stringResource(R.string.save) else stringResource(R.string.update))
                }
            }
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 4.dp, bottom = 6.dp)
    )
}


private const val MAX_WEBSITE_LENGTH = 253
