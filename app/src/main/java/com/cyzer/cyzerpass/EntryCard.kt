package com.cyzer.cyzerpass

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import android.widget.Toast
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalFoundationApi::class)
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
    onCopyEmail: () -> Unit,
    onCopyPhone: () -> Unit,
    onCopyCustomField: (CustomField) -> Unit,
    onShare: () -> Unit,
    onUsed: () -> Unit = {},
    onToggleReorder: () -> Unit = {},
    modifier: Modifier = Modifier,
    showDragHandle: Boolean = false,
    dragHandleModifier: Modifier = Modifier
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = SurfaceTone
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        border = BorderStroke(1.dp, CyzerColors.Outline)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                // Tap edits; long-press toggles manual reorder mode. While reordering
                // the drag handle owns dragging and taps no longer open the editor.
                .combinedClickable(
                    onClick = { if (!showDragHandle) onEdit() },
                    onLongClick = onToggleReorder,
                    onLongClickLabel = stringResource(R.string.toggle_reorder_mode)
                )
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
                } else if (entry.isIdentity) {
                    val primary = entry.fullName.ifBlank { entry.email }
                    if (primary.isNotBlank()) {
                        Text(
                            text = primary,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    val secondary = listOf(
                        entry.email.takeIf { it.isNotBlank() && it != primary },
                        entry.phone.takeIf { it.isNotBlank() },
                        entry.company.takeIf { it.isNotBlank() }
                    ).filterNotNull().joinToString(" · ")
                    if (secondary.isNotBlank()) {
                        Text(
                            text = secondary,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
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
                    if (entry.hideFromAutofill) {
                        Text(
                            text = stringResource(R.string.autofill_hidden_badge),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.secondary
                        )
                    }
                    if (entry.totpSecret.isNotBlank()) {
                        Spacer(modifier = Modifier.height(4.dp))
                        TotpCodeRow(secret = entry.totpSecret, onCopied = onUsed)
                    }
                }
                entry.customFields
                    .filter { !it.isSecret && it.value.isNotBlank() }
                    .take(2)
                    .forEach { field ->
                        Text(
                            text = "${field.label}: ${field.value}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
            }

            Spacer(modifier = Modifier.width(4.dp))

            when {
                entry.isCard -> {
                    var menuExpanded by remember { mutableStateOf(false) }
                    Box {
                        IconButton(onClick = { menuExpanded = true }) {
                            Icon(
                                Icons.Default.MoreVert,
                                contentDescription = stringResource(R.string.more_actions)
                            )
                        }
                        GlassDropdownMenu(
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
                            entry.customFields.filter { it.value.isNotBlank() }.forEach { field ->
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.copy_field, field.label)) },
                                    onClick = { menuExpanded = false; onCopyCustomField(field) }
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
                }
                entry.isIdentity -> {
                    var menuExpanded by remember { mutableStateOf(false) }
                    Box {
                        IconButton(onClick = { menuExpanded = true }) {
                            Icon(
                                Icons.Default.MoreVert,
                                contentDescription = stringResource(R.string.more_actions)
                            )
                        }
                        GlassDropdownMenu(
                            expanded = menuExpanded,
                            onDismissRequest = { menuExpanded = false }
                        ) {
                            if (entry.email.isNotBlank()) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.copy_email)) },
                                    onClick = { menuExpanded = false; onCopyEmail() }
                                )
                            }
                            if (entry.phone.isNotBlank()) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.copy_phone)) },
                                    onClick = { menuExpanded = false; onCopyPhone() }
                                )
                            }
                            entry.customFields.filter { it.value.isNotBlank() }.forEach { field ->
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.copy_field, field.label)) },
                                    onClick = { menuExpanded = false; onCopyCustomField(field) }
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
                }
                else -> {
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
                        GlassDropdownMenu(
                            expanded = menuExpanded,
                            onDismissRequest = { menuExpanded = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.show_qr)) },
                                onClick = { menuExpanded = false; onShare() }
                            )
                            entry.customFields.filter { it.value.isNotBlank() }.forEach { field ->
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.copy_field, field.label)) },
                                    onClick = { menuExpanded = false; onCopyCustomField(field) }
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
                }
            }
        }
    }
}

/**
 * Live RFC 6238 code for an entry with a TOTP seed. Ticks locally only while the
 * row is on screen; tapping copies the current code through ClipboardGuard.
 */
@Composable
private fun TotpCodeRow(secret: String, onCopied: () -> Unit = {}) {
    val context = LocalContext.current
    var now by remember(secret) { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(secret) {
        while (true) {
            now = System.currentTimeMillis()
            delay(250)
        }
    }
    val totp = remember(secret, now) { Totp.current(secret, now) } ?: return
    val copiedMsg = stringResource(R.string.totp_copied)
    val warning = totp.remainingSeconds <= 5
    val progressColor = if (warning) CyzerColors.Warning else CyzerColors.Accent

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable {
                ClipboardGuard.copySensitive(
                    context = context,
                    label = "totp",
                    text = totp.code
                )
                onCopied()
                Toast.makeText(context, copiedMsg, Toast.LENGTH_SHORT).show()
            }
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Icon(
            imageVector = Icons.Default.Timer,
            contentDescription = stringResource(R.string.totp_code),
            tint = progressColor,
            modifier = Modifier.size(16.dp)
        )
        Text(
            text = totp.display,
            style = MonoCredentialStyle,
            color = progressColor,
            fontWeight = FontWeight.Bold,
            fontSize = 15.sp,
            maxLines = 1
        )
        Spacer(modifier = Modifier.weight(1f))
        Box(
            modifier = Modifier
                .width(34.dp)
                .height(4.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(CyzerColors.Outline)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(
                        (totp.remainingSeconds.toFloat() / totp.periodSeconds.coerceAtLeast(1))
                            .coerceIn(0f, 1f)
                    )
                    .background(progressColor)
            )
        }
        Text(
            text = "${totp.remainingSeconds}s",
            style = MaterialTheme.typography.labelSmall,
            color = CyzerColors.TextSecondary
        )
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
                imageVector = when {
                    entry.isCard -> Icons.Default.CreditCard
                    entry.isIdentity -> Icons.Default.Badge
                    else -> Icons.Default.Key
                },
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
    return when {
        entry.isCard -> stringResource(R.string.category_cards)
        entry.isIdentity -> stringResource(R.string.category_identities)
        else -> stringResource(R.string.category_logins)
    }
}

private fun maskedCardNumber(number: String): String {
    val digits = number.filter { it.isDigit() }
    return if (digits.length >= 4) "•••• ${digits.takeLast(4)}" else number
}
