package com.cyzer.cyzerpass

import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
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
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun PasswordApp(viewModel: MainViewModel) {
    val entries by viewModel.entries.collectAsStateWithLifecycle()
    val allEntries by viewModel.allEntries.collectAsStateWithLifecycle()
    val customTags by viewModel.customTags.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val categoryFilter by viewModel.categoryFilter.collectAsStateWithLifecycle()
    val sortMode by viewModel.sortMode.collectAsStateWithLifecycle()
    val vaultError by viewModel.vaultError.collectAsStateWithLifecycle()

    var showAddDialog by rememberSaveable { mutableStateOf(false) }
    var showSettings by rememberSaveable { mutableStateOf(false) }
    var isReorderMode by rememberSaveable { mutableStateOf(false) }
    var isSearching by rememberSaveable { mutableStateOf(false) }
    var showHealth by rememberSaveable { mutableStateOf(false) }
    var managingTag by remember { mutableStateOf<CustomTag?>(null) }
    var topMenuExpanded by remember { mutableStateOf(false) }
    var backupRefresh by remember { mutableStateOf(0) }

    val context = LocalContext.current
    val backupOverdue = remember(backupRefresh, showSettings) { AppSettings.isBackupOverdue(context) }
    val searchFocusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current
    val editingEntry = remember { mutableStateOf<PasswordEntry?>(null) }
    val sharingEntry = remember { mutableStateOf<PasswordEntry?>(null) }
    val entryToDelete = remember { mutableStateOf<PasswordEntry?>(null) }
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    LaunchedEffect(isSearching) {
        if (isSearching) {
            delay(120)
            searchFocusRequester.requestFocus()
        } else {
            keyboardController?.hide()
        }
    }

    val passwordCopiedMsg = stringResource(R.string.password_copied)
    val usernameCopiedMsg = stringResource(R.string.username_copied)
    val cardNumberCopiedMsg = stringResource(R.string.card_number_copied)
    val cardExpiryCopiedMsg = stringResource(R.string.card_expiry_copied)
    val cardCvvCopiedMsg = stringResource(R.string.card_cvv_copied)
    val emailCopiedMsg = stringResource(R.string.email_copied)
    val phoneCopiedMsg = stringResource(R.string.phone_copied)
    val backupSuccessMsg = stringResource(R.string.backup_successful)
    val backupFailedMsg = stringResource(R.string.backup_failed)
    val restoreSuccessMsg = stringResource(R.string.restore_successful)
    val restoreFailedMsg = stringResource(R.string.restore_failed)
    val vaultLoadErrorMsg = stringResource(R.string.vault_load_error)
    val vaultSaveErrorMsg = stringResource(R.string.vault_save_error)
    val entryDeletedMsg = stringResource(R.string.entry_deleted)
    val undoMsg = stringResource(R.string.undo)

    LaunchedEffect(vaultError) {
        val message = when (vaultError) {
            VaultError.LOAD_FAILED -> vaultLoadErrorMsg
            VaultError.SAVE_FAILED -> vaultSaveErrorMsg
            null -> null
        }
        if (message != null) {
            snackbarHostState.showSnackbar(message)
            viewModel.clearVaultError()
        }
    }

    val lazyListState = rememberLazyListState()
    val currentEntries by rememberUpdatedState(entries)
    val reorderableLazyListState = rememberReorderableLazyListState(lazyListState) { from, to ->
        // Indices refer to the *visible* (possibly filtered) list, so resolve
        // them to stable entry ids before touching the full vault.
        val fromEntry = currentEntries.getOrNull(from.index)
        val toEntry = currentEntries.getOrNull(to.index)
        if (fromEntry != null && toEntry != null) {
            viewModel.moveEntry(fromEntry.id, toEntry.id)
        }
    }

    val glassEnabled = rememberGlassEnabled()
    val listHazeState = rememberHazeState()

    Scaffold(
        containerColor = if (glassEnabled) Color.Transparent else CyzerColors.Background,
        topBar = {
            Column(
                modifier = if (glassEnabled) {
                    Modifier.hazeEffect(
                        state = listHazeState,
                        style = HazeStyle(
                            backgroundColor = CyzerColors.GlassBarFill,
                            blurRadius = 24.dp,
                            tint = HazeTint(CyzerColors.Background.copy(alpha = 0.45f))
                        )
                    )
                } else {
                    Modifier
                }
            ) {
                TopAppBar(
                    title = {
                        AnimatedContent(
                            targetState = isSearching,
                            transitionSpec = {
                                fadeIn(tween(180)) togetherWith fadeOut(tween(120))
                            },
                            label = "searchTransition"
                        ) { searching ->
                            if (searching) {
                                TextField(
                                    value = searchQuery,
                                    onValueChange = { viewModel.setSearchQuery(it) },
                                    placeholder = {
                                        Text(
                                            stringResource(R.string.search),
                                            color = CyzerColors.TextPrimary.copy(alpha = 0.7f)
                                        )
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .focusRequester(searchFocusRequester),
                                    singleLine = true,
                                    colors = TextFieldDefaults.colors(
                                        focusedContainerColor = Color.Transparent,
                                        unfocusedContainerColor = Color.Transparent,
                                        disabledContainerColor = Color.Transparent,
                                        focusedTextColor = CyzerColors.TextPrimary,
                                        unfocusedTextColor = CyzerColors.TextPrimary,
                                        cursorColor = CyzerColors.Accent,
                                        focusedIndicatorColor = Color.Transparent,
                                        unfocusedIndicatorColor = Color.Transparent
                                    )
                                )
                            } else {
                                Row {
                                    Text(
                                        text = "Cyzer",
                                        style = TextStyle(
                                            color = CyzerColors.TextPrimary,
                                            fontFamily = JetBrainsMonoFontFamily,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 20.sp
                                        )
                                    )
                                    Text(
                                        text = "Pass",
                                        style = TextStyle(
                                            color = CyzerColors.Accent,
                                            fontFamily = JetBrainsMonoFontFamily,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 20.sp
                                        )
                                    )
                                }
                            }
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = if (glassEnabled) Color.Transparent else CyzerColors.Background,
                        titleContentColor = CyzerColors.TextPrimary
                    ),
                    actions = {
                        IconButton(onClick = {
                            isSearching = !isSearching
                            if (!isSearching) viewModel.setSearchQuery("")
                        }) {
                            Icon(
                                if (isSearching) Icons.Default.Close else Icons.Default.Search,
                                contentDescription = stringResource(R.string.search),
                                tint = CyzerColors.TextPrimary
                            )
                        }
                        IconButton(onClick = { viewModel.lock() }) {
                            Icon(
                                Icons.Default.Lock,
                                contentDescription = stringResource(R.string.lock_now),
                                tint = CyzerColors.TextPrimary
                            )
                        }
                        Box {
                            IconButton(onClick = { topMenuExpanded = true }) {
                                Icon(
                                    Icons.Default.MoreVert,
                                    contentDescription = stringResource(R.string.more_actions),
                                    tint = CyzerColors.TextPrimary
                                )
                            }
                            GlassDropdownMenu(
                                expanded = topMenuExpanded,
                                onDismissRequest = { topMenuExpanded = false }
                            ) {
                                SortMenuItems(
                                    selected = sortMode,
                                    onSelect = {
                                        viewModel.setSortMode(it)
                                        topMenuExpanded = false
                                    }
                                )
                                HorizontalDivider()
                                DropdownMenuItem(
                                    leadingIcon = {
                                        Icon(Icons.Default.Shield, contentDescription = null)
                                    },
                                    text = { Text(stringResource(R.string.health_title)) },
                                    onClick = {
                                        topMenuExpanded = false
                                        showHealth = true
                                    }
                                )
                                DropdownMenuItem(
                                    leadingIcon = {
                                        Icon(
                                            Icons.Default.Reorder,
                                            contentDescription = null,
                                            tint = if (isReorderMode) CyzerColors.Accent else LocalContentColor.current
                                        )
                                    },
                                    text = { Text(stringResource(R.string.toggle_reorder_mode)) },
                                    onClick = {
                                        topMenuExpanded = false
                                        isReorderMode = !isReorderMode
                                    }
                                )
                            }
                        }
                        IconButton(onClick = { showSettings = true }) {
                            Icon(
                                Icons.Default.Settings,
                                contentDescription = stringResource(R.string.settings),
                                tint = CyzerColors.TextPrimary
                            )
                        }
                    }
                )
                CategoryFilterRow(
                    selected = categoryFilter,
                    customTags = customTags,
                    onSelected = { viewModel.setCategoryFilter(it) },
                    onManageTag = { managingTag = it }
                )
                if (backupOverdue) {
                    val days = AppSettings.daysSinceLastBackup(context)
                    val bannerText = if (days == null) {
                        stringResource(R.string.backup_reminder_banner_never)
                    } else {
                        stringResource(R.string.backup_reminder_banner_days, days.toInt())
                    }
                    Surface(
                        onClick = { showSettings = true },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 2.dp),
                        shape = RoundedCornerShape(12.dp),
                        color = CyzerColors.AccentSoft,
                        border = androidx.compose.foundation.BorderStroke(1.dp, CyzerColors.AccentBorder)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                Icons.Default.Backup,
                                contentDescription = null,
                                tint = CyzerColors.Accent,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = bannerText,
                                style = MaterialTheme.typography.bodySmall,
                                color = CyzerColors.TextPrimary
                            )
                        }
                    }
                }
            }
        },
        snackbarHost = {
            SnackbarHost(
                snackbarHostState,
                modifier = Modifier.navigationBarsPadding()
            ) { data ->
                Snackbar(
                    snackbarData = data,
                    modifier = if (glassEnabled) {
                        Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .hazeEffect(
                                state = listHazeState,
                                style = HazeStyle(
                                    backgroundColor = CyzerColors.GlassCardFill,
                                    blurRadius = 22.dp,
                                    tint = HazeTint(CyzerColors.Background.copy(alpha = 0.4f))
                                )
                            )
                            .border(1.dp, CyzerColors.GlassLayerBorder, RoundedCornerShape(14.dp))
                    } else {
                        Modifier
                    },
                    shape = RoundedCornerShape(14.dp),
                    containerColor = if (glassEnabled) Color.Transparent else CyzerColors.SurfaceHighlight,
                    contentColor = CyzerColors.TextPrimary,
                    actionColor = CyzerColors.Accent
                )
            }
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = { showAddDialog = true },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.navigationBarsPadding()
            ) {
                Icon(Icons.Default.Add, contentDescription = stringResource(R.string.add_entry))
            }
        }
    ) { padding: PaddingValues ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(if (glassEnabled) Modifier.hazeSource(listHazeState) else Modifier)
        ) {
        AnimatedContent(
            targetState = entries.isEmpty(),
            transitionSpec = {
                fadeIn(tween(180)) togetherWith fadeOut(tween(120))
            },
            label = "emptyStateTransition"
        ) { isEmpty ->
            if (isEmpty) {
                EmptyState(
                    isFiltered = allEntries.isNotEmpty(),
                    padding = padding,
                    onAdd = { showAddDialog = true },
                    onClearFilters = {
                        isSearching = false
                        viewModel.setSearchQuery("")
                        viewModel.setCategoryFilter(CategoryFilter.All)
                    },
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                LazyColumn(
                    state = lazyListState,
                    // Entries scroll under the frosted top bar; the top inset keeps the
                    // first card clear of it at rest.
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        top = padding.calculateTopPadding() + 8.dp,
                        end = 16.dp,
                        bottom = padding.calculateBottomPadding() + 88.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    itemsIndexed(entries, key = { _, item -> item.id }) { _, entry ->
                        // Skip placement animation while dragging so it doesn't
                        // fight the reorder library.
                        val itemModifier = if (isReorderMode) Modifier else Modifier.animateItem()
                        ReorderableItem(reorderableLazyListState, key = entry.id) { isDragging ->
                            val elevation by animateDpAsState(if (isDragging) 8.dp else 0.dp)
                            EntryCard(
                                entry = entry,
                                onEdit = { editingEntry.value = entry },
                                onDelete = { entryToDelete.value = entry },
                                onUsed = { viewModel.markUsed(entry.id) },
                                onCopy = {
                                    ClipboardGuard.copySensitive(
                                        context = context,
                                        label = "password",
                                        text = entry.password
                                    )
                                    viewModel.markUsed(entry.id)
                                    Toast.makeText(context, passwordCopiedMsg, Toast.LENGTH_SHORT).show()
                                },
                                onCopyUsername = {
                                    ClipboardGuard.copySensitive(
                                        context = context,
                                        label = "username",
                                        text = entry.username
                                    )
                                    viewModel.markUsed(entry.id)
                                    Toast.makeText(context, usernameCopiedMsg, Toast.LENGTH_SHORT).show()
                                },
                                onCopyCardNumber = {
                                    ClipboardGuard.copySensitive(
                                        context = context,
                                        label = "card number",
                                        text = entry.cardNumber
                                    )
                                    viewModel.markUsed(entry.id)
                                    Toast.makeText(context, cardNumberCopiedMsg, Toast.LENGTH_SHORT).show()
                                },
                                onCopyCardExpiry = {
                                    ClipboardGuard.copySensitive(
                                        context = context,
                                        label = "card expiry",
                                        text = entry.cardExpiry
                                    )
                                    viewModel.markUsed(entry.id)
                                    Toast.makeText(context, cardExpiryCopiedMsg, Toast.LENGTH_SHORT).show()
                                },
                                onCopyCardCvv = {
                                    ClipboardGuard.copySensitive(
                                        context = context,
                                        label = "card cvv",
                                        text = entry.cardCvv
                                    )
                                    viewModel.markUsed(entry.id)
                                    Toast.makeText(context, cardCvvCopiedMsg, Toast.LENGTH_SHORT).show()
                                },
                                onCopyEmail = {
                                    ClipboardGuard.copySensitive(
                                        context = context,
                                        label = "email",
                                        text = entry.email
                                    )
                                    viewModel.markUsed(entry.id)
                                    Toast.makeText(context, emailCopiedMsg, Toast.LENGTH_SHORT).show()
                                },
                                onCopyPhone = {
                                    ClipboardGuard.copySensitive(
                                        context = context,
                                        label = "phone",
                                        text = entry.phone
                                    )
                                    viewModel.markUsed(entry.id)
                                    Toast.makeText(context, phoneCopiedMsg, Toast.LENGTH_SHORT).show()
                                },
                                onCopyCustomField = { field ->
                                    ClipboardGuard.copySensitive(
                                        context = context,
                                        label = field.label,
                                        text = field.value
                                    )
                                    viewModel.markUsed(entry.id)
                                    Toast.makeText(
                                        context,
                                        context.getString(R.string.field_copied, field.label),
                                        Toast.LENGTH_SHORT
                                    ).show()
                                },
                                onShare = { sharingEntry.value = entry },
                                showDragHandle = isReorderMode,
                                dragHandleModifier = if (isReorderMode) Modifier.draggableHandle() else Modifier,
                                modifier = itemModifier.shadow(elevation)
                            )
                        }
                    }
                }
            }
        }
        }
    }

    if (showAddDialog) {
        EntryDialog(
            onDismiss = { showAddDialog = false },
            existingTags = customTags.map { it.label },
            onSave = { entry ->
                viewModel.addEntry(entry)
                showAddDialog = false
            }
        )
    }

    if (editingEntry.value != null) {
        EntryDialog(
            onDismiss = { editingEntry.value = null },
            initialEntry = editingEntry.value,
            existingTags = customTags.map { it.label },
            onSave = { entry ->
                viewModel.updateEntry(entry)
                editingEntry.value = null
            }
        )
    }

    if (showHealth) {
        HealthSheet(
            entries = allEntries,
            onDismiss = { showHealth = false },
            onEditEntry = { entry ->
                showHealth = false
                editingEntry.value = entry
            }
        )
    }

    if (showSettings) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val sheetFill = rememberGlassSheetFill()
        ModalBottomSheet(
            onDismissRequest = {
                showSettings = false
                backupRefresh++
            },
            sheetState = sheetState,
            shape = CyzerSheetShape,
            containerColor = sheetFill
        ) {
            GlassWindowBackdrop()
            SettingsBottomSheet(
                viewModel = viewModel,
                onBackupComplete = { success: Boolean ->
                    showSettings = false
                    backupRefresh++
                    scope.launch {
                        snackbarHostState.showSnackbar(if (success) backupSuccessMsg else backupFailedMsg)
                    }
                },
                onRestoreComplete = { success: Boolean ->
                    showSettings = false
                    backupRefresh++
                    scope.launch {
                        snackbarHostState.showSnackbar(if (success) restoreSuccessMsg else restoreFailedMsg)
                    }
                }
            )
        }
    }

    if (sharingEntry.value != null) {
        QrShareDialog(
            entry = sharingEntry.value!!,
            onDismiss = { sharingEntry.value = null }
        )
    }

    managingTag?.let { tag ->
        TagManagementDialog(
            tag = tag,
            onDismiss = { managingTag = null },
            onRename = { newLabel ->
                viewModel.renameTag(tag.label, newLabel)
                managingTag = null
            },
            onDelete = {
                viewModel.deleteTag(tag.label)
                managingTag = null
            }
        )
    }

    if (entryToDelete.value != null) {
        AlertDialog(
            onDismissRequest = { entryToDelete.value = null },
            title = { Text(stringResource(R.string.delete_confirmation_title)) },
            text = { Text(stringResource(R.string.delete_confirmation_msg)) },
            confirmButton = {
                Button(
                    onClick = {
                        entryToDelete.value?.let { entry ->
                            val previousIndex = allEntries.indexOfFirst { it.id == entry.id }
                            viewModel.deleteEntry(entry)
                            entryToDelete.value = null
                            scope.launch {
                                val result = snackbarHostState.showSnackbar(
                                    message = entryDeletedMsg,
                                    actionLabel = undoMsg,
                                    duration = SnackbarDuration.Short
                                )
                                if (result == SnackbarResult.ActionPerformed) {
                                    viewModel.insertEntryAt(entry, previousIndex.coerceAtLeast(0))
                                }
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text(stringResource(R.string.confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { entryToDelete.value = null }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }
}

@Composable
private fun SortMenuItems(
    selected: EntrySort,
    onSelect: (EntrySort) -> Unit
) {
    val options = listOf(
        EntrySort.MANUAL to stringResource(R.string.sort_manual),
        EntrySort.NAME_AZ to stringResource(R.string.sort_name_az),
        EntrySort.RECENTLY_USED to stringResource(R.string.sort_recently_used),
        EntrySort.RECENTLY_EDITED to stringResource(R.string.sort_recently_edited)
    )
    Text(
        text = stringResource(R.string.sort),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
    )
    options.forEach { (mode, label) ->
        DropdownMenuItem(
            leadingIcon = {
                if (mode == selected) {
                    Icon(
                        Icons.Default.Check,
                        contentDescription = null,
                        tint = CyzerColors.Accent
                    )
                } else {
                    Spacer(modifier = Modifier.size(24.dp))
                }
            },
            text = {
                Text(
                    text = label,
                    color = if (mode == selected) CyzerColors.Accent else LocalContentColor.current
                )
            },
            onClick = { onSelect(mode) }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CategoryFilterRow(
    selected: CategoryFilter,
    customTags: List<CustomTag>,
    onSelected: (CategoryFilter) -> Unit,
    onManageTag: (CustomTag) -> Unit
) {
    val listState = rememberLazyListState()
    // Keep the active chip in view when the tag row grows past the screen.
    val selectedIndex = remember(selected, customTags) {
        when (selected) {
            CategoryFilter.All -> 0
            CategoryFilter.Logins -> 1
            CategoryFilter.Cards -> 2
            CategoryFilter.Identities -> 3
            CategoryFilter.Favorites -> 4
            is CategoryFilter.Custom -> {
                val index = customTags.indexOfFirst {
                    it.label.equals(selected.label, ignoreCase = true)
                }
                if (index >= 0) index + 5 else null
            }
        }
    }
    LaunchedEffect(selectedIndex) {
        selectedIndex?.let { listState.animateScrollToItem(it) }
    }

    LazyRow(
        state = listState,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item {
            CategoryChip(
                label = stringResource(R.string.category_all),
                selected = selected == CategoryFilter.All,
                onClick = { onSelected(CategoryFilter.All) }
            )
        }
        item {
            CategoryChip(
                label = stringResource(R.string.category_logins),
                selected = selected == CategoryFilter.Logins,
                onClick = { onSelected(CategoryFilter.Logins) }
            )
        }
        item {
            CategoryChip(
                label = stringResource(R.string.category_cards),
                selected = selected == CategoryFilter.Cards,
                onClick = { onSelected(CategoryFilter.Cards) }
            )
        }
        item {
            CategoryChip(
                label = stringResource(R.string.category_identities),
                selected = selected == CategoryFilter.Identities,
                onClick = { onSelected(CategoryFilter.Identities) }
            )
        }
        item {
            CategoryChip(
                label = stringResource(R.string.category_favorites),
                selected = selected == CategoryFilter.Favorites,
                onClick = { onSelected(CategoryFilter.Favorites) }
            )
        }
        items(customTags, key = { it.label.lowercase() }) { tag ->
            val isSelected = selected is CategoryFilter.Custom &&
                selected.label.equals(tag.label, ignoreCase = true)
            CategoryChip(
                label = tag.label,
                selected = isSelected,
                count = tag.count,
                onClick = { onSelected(CategoryFilter.Custom(tag.label)) },
                onLongClick = { onManageTag(tag) }
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CategoryChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    count: Int? = null
) {
    val containerColor by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.primary else CyzerColors.Surface,
        animationSpec = tween(180),
        label = "chipContainerColor"
    )
    val contentColor by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.onPrimary else CyzerColors.TextPrimary,
        animationSpec = tween(180),
        label = "chipContentColor"
    )
    val chipScale by animateFloatAsState(
        targetValue = if (selected) 1.04f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "chipScale"
    )

    Surface(
        modifier = Modifier
            .graphicsLayer {
                scaleX = chipScale
                scaleY = chipScale
            }
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            ),
        shape = RoundedCornerShape(50),
        color = containerColor,
        contentColor = contentColor
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (count != null) {
                Text(
                    text = count.toString(),
                    style = MaterialTheme.typography.labelSmall,
                    color = contentColor.copy(alpha = 0.75f)
                )
            }
        }
    }
}

@Composable
private fun TagManagementDialog(
    tag: CustomTag,
    onDismiss: () -> Unit,
    onRename: (String) -> Unit,
    onDelete: () -> Unit
) {
    var label by rememberSaveable(tag.label) { mutableStateOf(tag.label) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    val normalized = VaultTags.normalize(label)
    val canRename = VaultTags.isValid(normalized)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.manage_tag)) },
        text = {
            Column {
                OutlinedTextField(
                    value = label,
                    onValueChange = { label = it },
                    label = { Text(stringResource(R.string.tag_name)) },
                    singleLine = true,
                    isError = normalized.length > VaultTags.MAX_LENGTH,
                    modifier = Modifier.fillMaxWidth()
                )
                if (confirmDelete) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = stringResource(R.string.delete_tag_msg, tag.label),
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            if (confirmDelete) {
                Button(
                    onClick = onDelete,
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text(stringResource(R.string.delete_tag))
                }
            } else {
                Button(
                    onClick = { onRename(normalized) },
                    enabled = canRename
                ) {
                    Text(stringResource(R.string.rename_tag))
                }
            }
        },
        dismissButton = {
            Row {
                if (!confirmDelete) {
                    TextButton(onClick = { confirmDelete = true }) {
                        Text(stringResource(R.string.delete_tag), color = MaterialTheme.colorScheme.error)
                    }
                }
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.cancel))
                }
            }
        }
    )
}

@Composable
private fun EmptyState(
    isFiltered: Boolean,
    padding: PaddingValues,
    onAdd: () -> Unit,
    onClearFilters: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .padding(padding)
            .padding(horizontal = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = if (isFiltered) Icons.Default.SearchOff else Icons.Default.Lock,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(52.dp)
        )
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = if (isFiltered) {
                stringResource(R.string.no_results_found)
            } else {
                stringResource(R.string.no_passwords_yet)
            },
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
            textAlign = TextAlign.Center
        )
        if (isFiltered) {
            Spacer(modifier = Modifier.height(20.dp))
            OutlinedButton(onClick = onClearFilters) {
                Text(stringResource(R.string.clear_filters))
            }
        } else {
            Spacer(modifier = Modifier.height(20.dp))
            Button(onClick = onAdd) {
                Icon(
                    Icons.Default.Add,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(stringResource(R.string.add_entry))
            }
        }
    }
}
