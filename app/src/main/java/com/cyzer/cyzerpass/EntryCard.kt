package com.cyzer.cyzerpass

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun EntryCard(
    entry: PasswordEntry,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onCopy: () -> Unit,
    onCopyUsername: () -> Unit,
    onCopyCardNumber: () -> Unit,
    onCopyCardExpiry: () -> Unit,
    onCopyCardCvv: () -> Unit,
    onShare: () -> Unit,
    modifier: Modifier = Modifier,
    showDragHandle: Boolean = false,
    dragHandleModifier: Modifier = Modifier
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = SurfaceTone
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                // Whole-card tap edits, except while reordering where the same
                // gesture is reserved for dragging.
                .clickable(enabled = !showDragHandle) { onEdit() }
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (showDragHandle) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .then(dragHandleModifier),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.DragHandle,
                        contentDescription = stringResource(R.string.drag_to_reorder),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            LeadingIconTile(entry)
            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = entry.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (entry.isFavorite) {
                        Icon(
                            Icons.Default.Favorite,
                            contentDescription = stringResource(R.string.favorite),
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .padding(start = 6.dp)
                                .size(16.dp)
                        )
                    }
                }
                Text(
                    text = categoryDisplayName(entry),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.secondary
                )
                Spacer(modifier = Modifier.height(4.dp))

                if (entry.isCard) {
                    Text(
                        text = if (entry.cardHolder.isNotBlank()) entry.cardHolder else maskedCardNumber(entry.cardNumber),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (entry.cardHolder.isNotBlank() && entry.cardNumber.isNotBlank()) {
                        Text(
                            text = maskedCardNumber(entry.cardNumber),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (entry.cardExpiry.isNotBlank()) {
                        Text(
                            text = entry.cardExpiry,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    Text(
                        text = entry.username,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(modifier = Modifier.width(4.dp))

            if (entry.isCard) {
                var menuExpanded by remember { mutableStateOf(false) }
                Box {
                    IconButton(onClick = { menuExpanded = true }) {
                        Icon(
                            Icons.Default.MoreVert,
                            contentDescription = stringResource(R.string.more_actions)
                        )
                    }
                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false }
                    ) {
                        if (entry.cardNumber.isNotBlank()) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.copy_card_number)) },
                                onClick = { menuExpanded = false; onCopyCardNumber() }
                            )
                        }
                        if (entry.cardExpiry.isNotBlank()) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.copy_card_expiry)) },
                                onClick = { menuExpanded = false; onCopyCardExpiry() }
                            )
                        }
                        if (entry.cardCvv.isNotBlank()) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.copy_card_cvv)) },
                                onClick = { menuExpanded = false; onCopyCardCvv() }
                            )
                        }
                        HorizontalDivider()
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.edit)) },
                            onClick = { menuExpanded = false; onEdit() }
                        )
                        DropdownMenuItem(
                            text = {
                                Text(
                                    stringResource(R.string.delete),
                                    color = MaterialTheme.colorScheme.error
                                )
                            },
                            onClick = { menuExpanded = false; onDelete() }
                        )
                    }
                }
            } else {
                if (entry.username.isNotBlank()) {
                    CopyActionButton(
                        icon = Icons.Default.Person,
                        description = stringResource(R.string.copy_username),
                        onClick = onCopyUsername
                    )
                }
                CopyActionButton(
                    icon = Icons.Default.VpnKey,
                    description = stringResource(R.string.copy_password),
                    onClick = onCopy
                )
                var menuExpanded by remember { mutableStateOf(false) }
                Box {
                    IconButton(onClick = { menuExpanded = true }) {
                        Icon(
                            Icons.Default.MoreVert,
                            contentDescription = stringResource(R.string.more_actions)
                        )
                    }
                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.show_qr)) },
                            onClick = { menuExpanded = false; onShare() }
                        )
                        HorizontalDivider()
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.edit)) },
                            onClick = { menuExpanded = false; onEdit() }
                        )
                        DropdownMenuItem(
                            text = {
                                Text(
                                    stringResource(R.string.delete),
                                    color = MaterialTheme.colorScheme.error
                                )
                            },
                            onClick = { menuExpanded = false; onDelete() }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LeadingIconTile(entry: PasswordEntry) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (entry.isFavorite) CyzerColors.AccentSoft else CyzerColors.SurfaceHighlight,
        modifier = Modifier.size(44.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = if (entry.isCard) Icons.Default.CreditCard else Icons.Default.Key,
                contentDescription = null,
                tint = if (entry.isFavorite) CyzerColors.Accent else CyzerColors.TextSecondary,
                modifier = Modifier.size(22.dp)
            )
        }
    }
}

@Composable
private fun CopyActionButton(
    icon: ImageVector,
    description: String,
    onClick: () -> Unit
) {
    var copied by remember { mutableStateOf(false) }
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

    IconButton(
        onClick = {
            onClick()
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            copied = true
            scope.launch {
                delay(1200)
                copied = false
            }
        }
    ) {
        Icon(
            imageVector = if (copied) Icons.Default.Check else icon,
            contentDescription = description,
            tint = if (copied) CyzerColors.Accent else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun categoryDisplayName(entry: PasswordEntry): String {
    val tag = entry.customLabel
    if (!tag.isNullOrBlank()) return tag
    return if (entry.isCard) stringResource(R.string.category_cards) else stringResource(R.string.category_logins)
}

private fun maskedCardNumber(number: String): String {
    val digits = number.filter { it.isDigit() }
    return if (digits.length >= 4) "•••• ${digits.takeLast(4)}" else number
}
