package com.cyzer.cyzerpass

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * Offline "password health" view. Every check runs on-device over the already-decrypted
 * vault (weak/common/reused passwords, missing 2FA). Nothing leaves the phone.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HealthSheet(
    entries: List<PasswordEntry>,
    onDismiss: () -> Unit,
    onEditEntry: (PasswordEntry) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val report = remember(entries) { HealthAudit.analyze(entries) }

    val sheetFill = rememberGlassSheetFill()
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = CyzerSheetShape,
        containerColor = sheetFill,
        dragHandle = {
            BottomSheetDefaults.DragHandle(color = CyzerColors.GlassHighlight)
        }
    ) {
        GlassWindowBackdrop()
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    Icons.Default.Shield,
                    contentDescription = null,
                    tint = CyzerColors.Accent,
                    modifier = Modifier.size(24.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.health_title),
                        style = MaterialTheme.typography.headlineSmall,
                        color = CyzerColors.Accent,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = stringResource(R.string.health_offline_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = CyzerColors.TextSecondary
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(
                        Icons.Default.Close,
                        contentDescription = stringResource(R.string.cancel),
                        tint = CyzerColors.TextPrimary
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                HealthStat(
                    count = report.weakCount,
                    label = stringResource(R.string.health_weak),
                    modifier = Modifier.weight(1f)
                )
                HealthStat(
                    count = report.commonCount,
                    label = stringResource(R.string.health_common),
                    modifier = Modifier.weight(1f)
                )
                HealthStat(
                    count = report.reusedCount,
                    label = stringResource(R.string.health_reused),
                    modifier = Modifier.weight(1f)
                )
                HealthStat(
                    count = report.missing2faCount,
                    label = stringResource(R.string.health_no_2fa),
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            if (report.totalLogins == 0) {
                HealthMessage(stringResource(R.string.health_no_logins))
            } else if (report.isClean) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 24.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Default.CheckCircle,
                        contentDescription = null,
                        tint = CyzerColors.Accent
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        text = stringResource(R.string.health_all_good),
                        color = CyzerColors.TextPrimary,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f, fill = false)
                ) {
                    items(report.findings, key = { it.entry.id }) { finding ->
                        HealthFindingRow(
                            finding = finding,
                            onClick = { onEditEntry(finding.entry) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HealthStat(
    count: Int,
    label: String,
    modifier: Modifier = Modifier
) {
    val highlight = count > 0
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = if (highlight) CyzerColors.WarningSoft else CyzerColors.Surface,
        border = androidx.compose.foundation.BorderStroke(
            1.dp,
            if (highlight) CyzerColors.Warning.copy(alpha = 0.35f) else CyzerColors.Outline
        )
    ) {
        Column(
            modifier = Modifier.padding(vertical = 12.dp, horizontal = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = count.toString(),
                style = MaterialTheme.typography.titleLarge,
                color = if (highlight) CyzerColors.Warning else CyzerColors.Accent,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = CyzerColors.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun HealthMessage(message: String) {
    Text(
        text = message,
        color = CyzerColors.TextSecondary,
        style = MaterialTheme.typography.bodyMedium,
        modifier = Modifier.padding(horizontal = 20.dp, vertical = 24.dp)
    )
}

@Composable
private fun HealthFindingRow(
    finding: HealthFinding,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = CyzerColors.Surface,
        border = androidx.compose.foundation.BorderStroke(1.dp, CyzerColors.Outline)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = finding.entry.title,
                        style = MaterialTheme.typography.titleSmall,
                        color = CyzerColors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (finding.entry.username.isNotBlank()) {
                        Text(
                            text = finding.entry.username,
                            style = MaterialTheme.typography.bodySmall,
                            color = CyzerColors.TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                finding.issues.forEach { issue ->
                    HealthIssueChip(issue)
                }
            }
        }
    }
}

@Composable
private fun HealthIssueChip(issue: HealthIssue) {
    val (labelRes, color) = when (issue) {
        HealthIssue.WEAK -> R.string.health_weak to CyzerColors.Danger
        HealthIssue.COMMON -> R.string.health_common_password to CyzerColors.Danger
        HealthIssue.REUSED -> R.string.health_reused_password to CyzerColors.Warning
        HealthIssue.MISSING_2FA -> R.string.health_missing_2fa to CyzerColors.TextSecondary
    }
    Surface(
        shape = RoundedCornerShape(50),
        color = color.copy(alpha = 0.14f)
    ) {
        Text(
            text = stringResource(labelRes),
            style = MaterialTheme.typography.labelSmall,
            color = color,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            maxLines = 1
        )
    }
}
