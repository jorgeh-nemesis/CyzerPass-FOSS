package com.cyzer.cyzerpass

import android.app.Activity
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Security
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
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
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
import java.text.DateFormat
import java.util.Date

private const val OPTION_LOGINS = "logins"
private const val OPTION_CARDS = "cards"
private const val OPTION_IDENTITIES = "identities"
private const val OPTION_CUSTOM = "custom"

// Glass surface shared by the two overflow-menu dialogs so they match the QR
// card and the sheets instead of falling back to the flat Material surface.
private val GlassDialogShape = RoundedCornerShape(24.dp)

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
    val websites = remember { mutableStateListOf<String>().apply { addAll(initialEntry?.websites.orEmpty()) } }
    var siteInput by rememberSaveable { mutableStateOf("") }
    var hideFromAutofill by rememberSaveable { mutableStateOf(initialEntry?.hideFromAutofill ?: false) }
    val customFields = remember { mutableStateListOf<CustomField>().apply { addAll(initialEntry?.customFields.orEmpty()) } }
    val passwordHistory = remember { mutableStateListOf<PasswordHistoryItem>().apply { addAll(initialEntry?.passwordHistory.orEmpty()) } }
    // Identity fields
    var fullName by rememberSaveable { mutableStateOf(initialEntry?.fullName ?: "") }
    var email by rememberSaveable { mutableStateOf(initialEntry?.email ?: "") }
    var phone by rememberSaveable { mutableStateOf(initialEntry?.phone ?: "") }
    var company by rememberSaveable { mutableStateOf(initialEntry?.company ?: "") }
    var addressLine1 by rememberSaveable { mutableStateOf(initialEntry?.addressLine1 ?: "") }
    var addressLine2 by rememberSaveable { mutableStateOf(initialEntry?.addressLine2 ?: "") }
    var city by rememberSaveable { mutableStateOf(initialEntry?.city ?: "") }
    var state by rememberSaveable { mutableStateOf(initialEntry?.state ?: "") }
    var postalCode by rememberSaveable { mutableStateOf(initialEntry?.postalCode ?: "") }
    var country by rememberSaveable { mutableStateOf(initialEntry?.country ?: "") }
    var option by rememberSaveable {
        mutableStateOf(
            when {
                initialEntry?.isCard == true -> OPTION_CARDS
                initialEntry?.isIdentity == true -> OPTION_IDENTITIES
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
    var totpSecret by rememberSaveable { mutableStateOf(initialEntry?.totpSecret ?: "") }
    var showTotpDialog by rememberSaveable { mutableStateOf(false) }
    var showGenMissing by rememberSaveable { mutableStateOf(false) }

    var categoryMenuExpanded by remember { mutableStateOf(false) }
    var tagMenuExpanded by remember { mutableStateOf(false) }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val keyboard = LocalSoftwareKeyboardController.current
    val context = LocalContext.current

    // Password requests go to Cyzer Gen (verified package + signing certificate) and come back
    // through the activity result. The vault stays unlocked for the bounded grace period while
    // the editor is behind Gen, just like with the document pickers.
    val generateLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        AppLockManager.resumeLocking()
        val data = result.data
        when {
            result.resultCode == Activity.RESULT_OK -> {
                val generated = PasswordGeneratorClient.extractPassword(result.resultCode, data)
                if (generated != null) {
                    password = generated
                    passwordVisible = true
                } else {
                    Toast.makeText(context, R.string.gen_failed, Toast.LENGTH_SHORT).show()
                }
            }
            PasswordGeneratorClient.errorFor(data) == PasswordGeneratorClient.ERROR_UNSUPPORTED_VERSION ->
                Toast.makeText(context, R.string.gen_update_required, Toast.LENGTH_SHORT).show()
            PasswordGeneratorClient.errorFor(data) != null ->
                Toast.makeText(context, R.string.gen_failed, Toast.LENGTH_SHORT).show()
            // Plain cancellation (back or close) leaves the field untouched.
        }
    }

    fun requestGeneratedPassword() {
        if (!PasswordGeneratorClient.isAvailable(context)) {
            showGenMissing = true
            return
        }
        AppLockManager.pauseLocking()
        runCatching { generateLauncher.launch(PasswordGeneratorClient.requestIntent()) }
            .onFailure {
                AppLockManager.resumeLocking()
                showGenMissing = true
            }
    }

    fun applyFallbackPassword() {
        password = FallbackPasswordGenerator.generate()
        passwordVisible = true
        showGenMissing = false
    }

    val titleFocus = remember { FocusRequester() }
    val fullNameFocus = remember { FocusRequester() }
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

    // Autofill and TOTP are edited in their own dialogs, which only commit valid
    // values, so the sheet itself only has to validate its visible fields.
    val canSave = title.isNotBlank() && !customInvalid && when (option) {
        OPTION_LOGINS -> username.isNotBlank() && password.isNotBlank()
        OPTION_CARDS, OPTION_IDENTITIES -> true
        else -> VaultTags.isValid(customLabel)
    }

    val categoryLabel = when (option) {
        OPTION_CARDS -> stringResource(R.string.category_cards)
        OPTION_IDENTITIES -> stringResource(R.string.category_identities)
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
    val sheetFill = rememberGlassSheetFill()
    // The sheet is its own window; blur its content while a nested overflow menu or
    // setup dialog is open so those glass surfaces have a real backdrop to show.
    val blurSheetContent = rememberGlassEnabled() && (showTotpDialog || showGenMissing)

    ModalBottomSheet(
        onDismissRequest = { hideThen() },
        sheetState = sheetState,
        shape = CyzerSheetShape,
        containerColor = sheetFill,
        contentColor = MaterialTheme.colorScheme.onSurface,
        dragHandle = {
            BottomSheetDefaults.DragHandle(color = CyzerColors.GlassHighlight)
        }
    ) {
        GlassWindowBackdrop()
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (blurSheetContent) {
                        Modifier.blur(GlassWindowBlurRadius, GlassWindowBlurRadius)
                    } else {
                        Modifier
                    }
                )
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
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f)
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
                if (option != OPTION_CARDS && option != OPTION_IDENTITIES) {
                    IconButton(onClick = { showTotpDialog = true }) {
                        Icon(
                            Icons.Default.Security,
                            contentDescription = stringResource(R.string.totp_dialog_title),
                            tint = if (totpSecret.isNotBlank()) {
                                CyzerColors.Accent
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    }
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
                        when (option) {
                            OPTION_CARDS -> cardHolderFocus.requestFocus()
                            OPTION_IDENTITIES -> fullNameFocus.requestFocus()
                            else -> usernameFocus.requestFocus()
                        }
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
                        text = { Text(stringResource(R.string.category_identities)) },
                        onClick = { option = OPTION_IDENTITIES; customLabel = ""; categoryMenuExpanded = false }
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
                                when (option) {
                                    OPTION_CARDS -> cardHolderFocus.requestFocus()
                                    OPTION_IDENTITIES -> fullNameFocus.requestFocus()
                                    else -> usernameFocus.requestFocus()
                                }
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
                when (option) {
                    OPTION_CARDS -> stringResource(R.string.section_card)
                    OPTION_IDENTITIES -> stringResource(R.string.section_identity)
                    else -> stringResource(R.string.section_credentials)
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
            } else if (option == OPTION_IDENTITIES) {
                OutlinedTextField(
                    value = fullName,
                    onValueChange = { fullName = it },
                    label = { Text(stringResource(R.string.full_name)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(fullNameFocus)
                )
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = email,
                    onValueChange = { email = it },
                    label = { Text(stringResource(R.string.email)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Email,
                        imeAction = ImeAction.Next
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = phone,
                    onValueChange = { phone = it },
                    label = { Text(stringResource(R.string.phone)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Phone,
                        imeAction = ImeAction.Next
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = company,
                    onValueChange = { company = it },
                    label = { Text(stringResource(R.string.company)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = addressLine1,
                    onValueChange = { addressLine1 = it },
                    label = { Text(stringResource(R.string.address_line1)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = addressLine2,
                    onValueChange = { addressLine2 = it },
                    label = { Text(stringResource(R.string.address_line2)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = city,
                        onValueChange = { city = it },
                        label = { Text(stringResource(R.string.city)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                        modifier = Modifier.weight(1.4f)
                    )
                    OutlinedTextField(
                        value = state,
                        onValueChange = { state = it },
                        label = { Text(stringResource(R.string.state)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = postalCode,
                        onValueChange = { postalCode = it },
                        label = { Text(stringResource(R.string.postal_code)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = country,
                        onValueChange = { country = it },
                        label = { Text(stringResource(R.string.country)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                        modifier = Modifier.weight(1.4f)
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
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = { requestGeneratedPassword() }) {
                                Icon(
                                    imageVector = Icons.Default.AutoAwesome,
                                    contentDescription = stringResource(R.string.generate_password),
                                    tint = CyzerColors.Accent
                                )
                            }
                            IconButton(onClick = { passwordVisible = !passwordVisible }) {
                                Icon(
                                    imageVector = if (passwordVisible) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                                    contentDescription = if (passwordVisible) stringResource(R.string.hide_password) else stringResource(R.string.show_password)
                                )
                            }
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

                if (passwordHistory.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = stringResource(R.string.section_password_history),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    val historyFormat = remember {
                        DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
                    }
                    passwordHistory.forEachIndexed { index, item ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "\u2022\u2022\u2022\u2022\u2022\u2022\u2022\u2022",
                                    style = MonoCredentialStyle,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1
                                )
                                Text(
                                    text = stringResource(
                                        R.string.password_history_from,
                                        historyFormat.format(Date(item.replacedAt))
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            TextButton(onClick = {
                                val current = (initialEntry ?: PasswordEntry(title = "")).copy(
                                    password = password,
                                    passwordHistory = passwordHistory.toList()
                                )
                                val restored = PasswordHistory.restore(current, index)
                                password = restored.password
                                passwordHistory.clear()
                                passwordHistory.addAll(restored.passwordHistory)
                            }) {
                                Text(stringResource(R.string.password_history_restore))
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                }
            }

            if (option != OPTION_CARDS && option != OPTION_IDENTITIES) {
                HorizontalDivider(
                    modifier = Modifier.padding(vertical = 14.dp),
                    color = MaterialTheme.colorScheme.outline
                )

                val normalizedSite = AutofillMatcher.normalizeSite(siteInput)
                val siteUsable = normalizedSite.isNotEmpty() && AutofillMatcher.isUsableSite(normalizedSite)
                val siteDuplicate = websites.any { it.equals(normalizedSite, ignoreCase = true) }
                val siteInvalid = siteInput.isNotBlank() && (!siteUsable || siteDuplicate)

                SectionLabel(stringResource(R.string.autofill_label))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.hide_from_autofill),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = stringResource(R.string.hide_from_autofill_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = hideFromAutofill,
                        onCheckedChange = { hideFromAutofill = it }
                    )
                }

                if (websites.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    websites.forEachIndexed { index, site ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = CyzerColors.SurfaceHighlight,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 6.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(start = 12.dp, end = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = site,
                                    style = MonoCredentialStyle,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(onClick = { websites.removeAt(index) }) {
                                    Icon(
                                        Icons.Default.Close,
                                        contentDescription = stringResource(R.string.remove_site),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))
                OutlinedTextField(
                    value = siteInput,
                    onValueChange = { siteInput = it.take(MAX_WEBSITE_LENGTH) },
                    label = { Text(stringResource(R.string.website_or_app)) },
                    supportingText = {
                        Text(
                            stringResource(
                                when {
                                    siteInvalid && siteDuplicate -> R.string.autofill_site_duplicate
                                    siteInvalid -> R.string.autofill_invalid
                                    else -> R.string.website_or_app_hint
                                }
                            )
                        )
                    },
                    isError = siteInvalid,
                    singleLine = true,
                    textStyle = LocalTextStyle.current.merge(MonoCredentialStyle),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Uri,
                        imeAction = ImeAction.Done
                    ),
                    keyboardActions = KeyboardActions(onDone = {
                        if (!siteInvalid && siteUsable) {
                            websites.add(normalizedSite)
                            siteInput = ""
                        }
                    }),
                    trailingIcon = {
                        IconButton(
                            onClick = {
                                if (siteUsable && !siteDuplicate) {
                                    websites.add(normalizedSite)
                                    siteInput = ""
                                }
                            },
                            enabled = siteUsable && !siteDuplicate
                        ) {
                            Icon(
                                Icons.Default.Add,
                                contentDescription = stringResource(R.string.add_site)
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }

            HorizontalDivider(
                modifier = Modifier.padding(vertical = 14.dp),
                color = MaterialTheme.colorScheme.outline
            )

            SectionLabel(stringResource(R.string.section_custom_fields))
            customFields.forEachIndexed { index, field ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        OutlinedTextField(
                            value = field.label,
                            onValueChange = { customFields[index] = field.copy(label = it) },
                            label = { Text(stringResource(R.string.field_name)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = field.value,
                            onValueChange = { customFields[index] = field.copy(value = it) },
                            label = { Text(stringResource(R.string.field_value)) },
                            singleLine = true,
                            visualTransformation = if (field.isSecret) {
                                PasswordVisualTransformation()
                            } else {
                                VisualTransformation.None
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    Column {
                        IconButton(onClick = {
                            customFields[index] = field.copy(isSecret = !field.isSecret)
                        }) {
                            Icon(
                                imageVector = if (field.isSecret) Icons.Default.Lock else Icons.Default.LockOpen,
                                contentDescription = if (field.isSecret) {
                                    stringResource(R.string.field_is_secret)
                                } else {
                                    stringResource(R.string.field_is_public)
                                },
                                tint = if (field.isSecret) CyzerColors.Accent else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(onClick = { customFields.removeAt(index) }) {
                            Icon(
                                Icons.Default.Delete,
                                contentDescription = stringResource(R.string.remove_field),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
            TextButton(onClick = { customFields.add(CustomField("", "", false)) }) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(stringResource(R.string.add_custom_field))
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
                        val isCard = option == OPTION_CARDS
                        val isIdentity = option == OPTION_IDENTITIES
                        val isLoginLike = !isCard && !isIdentity
                        val baseCategory = when {
                            isCard -> VaultCategories.CARDS
                            isIdentity -> VaultCategories.IDENTITIES
                            else -> VaultCategories.LOGINS
                        }
                        val tag = if (option == OPTION_CUSTOM && VaultTags.isValid(customLabel)) {
                            VaultTags.normalize(customLabel)
                        } else {
                            null
                        }
                        val entry = (initialEntry ?: PasswordEntry(title = "", username = "", password = "")).copy(
                            title = title.trim(),
                            username = if (isLoginLike) username.trim() else "",
                            password = if (isLoginLike) password else "",
                            // Stored normalized (host or package id) so autofill compares like with like.
                            websites = if (isLoginLike) AutofillMatcher.normalizeSites(websites.toList()) else emptyList(),
                            hideFromAutofill = isLoginLike && hideFromAutofill,
                            notes = notes,
                            category = baseCategory,
                            customLabel = tag,
                            isFavorite = isFavorite,
                            cardHolder = if (isCard) cardHolder.trim() else "",
                            cardNumber = if (isCard) cardNumber.trim() else "",
                            cardExpiry = if (isCard) cardExpiry.trim() else "",
                            cardCvv = if (isCard) cardCvv.trim() else "",
                            totpSecret = if (isLoginLike) {
                                if (totpSecret.isNotBlank() && Totp.isValid(totpSecret)) {
                                    Totp.normalizeForStorage(totpSecret)
                                } else {
                                    ""
                                }
                            } else {
                                ""
                            },
                            customFields = customFields
                                .map { it.copy(label = it.label.trim()) }
                                .filter { it.label.isNotEmpty() },
                            passwordHistory = if (isLoginLike) {
                                PasswordHistory.capped(passwordHistory.toList())
                            } else {
                                emptyList()
                            },
                            fullName = if (isIdentity) fullName.trim() else "",
                            email = if (isIdentity) email.trim() else "",
                            phone = if (isIdentity) phone.trim() else "",
                            company = if (isIdentity) company.trim() else "",
                            addressLine1 = if (isIdentity) addressLine1.trim() else "",
                            addressLine2 = if (isIdentity) addressLine2.trim() else "",
                            city = if (isIdentity) city.trim() else "",
                            state = if (isIdentity) state.trim() else "",
                            postalCode = if (isIdentity) postalCode.trim() else "",
                            country = if (isIdentity) country.trim() else "",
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

    if (showGenMissing) {
        val dialogFill = rememberGlassCardFill()
        AlertDialog(
            onDismissRequest = { showGenMissing = false },
            modifier = Modifier.cyzerGlass(GlassDialogShape, dialogFill),
            shape = GlassDialogShape,
            containerColor = Color.Transparent,
            tonalElevation = 0.dp,
            title = { Text(stringResource(R.string.gen_missing_title)) },
            text = {
                Column {
                    GlassWindowBackdrop()
                    Text(
                        text = stringResource(R.string.gen_missing_body),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { applyFallbackPassword() }) {
                    Text(stringResource(R.string.generate_here))
                }
            },
            dismissButton = {
                TextButton(onClick = { showGenMissing = false }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }

    if (showTotpDialog) {
        TotpSetupDialog(
            initialSecret = totpSecret,
            onDismiss = { showTotpDialog = false },
            onDone = { normalized ->
                totpSecret = normalized
                showTotpDialog = false
            }
        )
    }
}

/**
 * Nested dialog behind the sheet's overflow menu for TOTP setup. The input is
 * validated before it is handed back to the sheet, and the QR scanner sits on top
 * of this dialog so non-TOTP codes can be rejected without losing what was typed.
 */
@Composable
private fun TotpSetupDialog(
    initialSecret: String,
    onDismiss: () -> Unit,
    onDone: (String) -> Unit
) {
    var value by rememberSaveable { mutableStateOf(initialSecret) }
    var showScanner by rememberSaveable { mutableStateOf(false) }
    var qrRejected by rememberSaveable { mutableStateOf(false) }
    val keyboard = LocalSoftwareKeyboardController.current
    val notTotpMsg = stringResource(R.string.qr_not_totp)
    val dialogFill = rememberGlassCardFill()

    val config = remember(value) { if (value.isNotBlank()) Totp.parse(value) else null }
    val invalid = value.isNotBlank() && config == null
    val status = config?.let { parsed ->
        when {
            parsed.issuer.isNotBlank() && parsed.account.isNotBlank() ->
                stringResource(R.string.totp_valid_issuer_account, parsed.issuer, parsed.account)
            parsed.account.isNotBlank() ->
                stringResource(R.string.totp_valid_account, parsed.account)
            else -> stringResource(R.string.totp_valid)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.cyzerGlass(GlassDialogShape, dialogFill),
        shape = GlassDialogShape,
        containerColor = Color.Transparent,
        tonalElevation = 0.dp,
        title = { Text(stringResource(R.string.totp_dialog_title)) },
        text = {
            Column {
                GlassWindowBackdrop()
                Text(
                    text = stringResource(R.string.totp_dialog_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedTextField(
                    value = value,
                    onValueChange = {
                        value = it
                        qrRejected = false
                    },
                    label = { Text(stringResource(R.string.totp_secret)) },
                    supportingText = {
                        Text(
                            stringResource(
                                if (invalid) R.string.totp_secret_invalid
                                else R.string.totp_secret_hint
                            )
                        )
                    },
                    isError = invalid,
                    singleLine = true,
                    textStyle = LocalTextStyle.current.merge(MonoCredentialStyle),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { keyboard?.hide() }),
                    trailingIcon = {
                        if (value.isNotEmpty()) {
                            IconButton(onClick = {
                                value = ""
                                qrRejected = false
                            }) {
                                Icon(
                                    Icons.Default.Clear,
                                    contentDescription = stringResource(R.string.totp_clear)
                                )
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
                if (status != null) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = status,
                        style = MaterialTheme.typography.bodySmall,
                        color = CyzerColors.Accent
                    )
                }
                if (qrRejected) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = notTotpMsg,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedButton(
                    onClick = { showScanner = true },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(
                        Icons.Default.QrCodeScanner,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.totp_scan_qr))
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onDone(
                        if (value.isBlank() || config == null) "" else Totp.normalizeForStorage(value)
                    )
                },
                enabled = !invalid
            ) {
                Text(stringResource(R.string.done_action))
            }
        },
        dismissButton = {
            Row {
                if (initialSecret.isNotBlank()) {
                    TextButton(onClick = { onDone("") }) {
                        Text(stringResource(R.string.totp_remove), color = MaterialTheme.colorScheme.error)
                    }
                }
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.cancel))
                }
            }
        }
    )

    if (showScanner) {
        QrScannerDialog(
            onDismiss = { showScanner = false },
            onScanned = { payload ->
                showScanner = false
                if (Totp.isValid(payload)) {
                    value = Totp.normalizeForStorage(payload)
                    qrRejected = false
                } else {
                    qrRejected = true
                }
            }
        )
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
