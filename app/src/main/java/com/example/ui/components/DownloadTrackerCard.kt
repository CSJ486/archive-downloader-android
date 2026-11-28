package com.example.ui.components

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DriveFileRenameOutline
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.HourglassTop
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ui.DownloadTaskItem
import com.example.ui.DownloadTaskStatus
import com.example.ui.DownloadUiState
import java.util.UUID

@Composable
fun DownloadTrackerCard(
    downloadState: DownloadUiState,
    downloadTasks: List<DownloadTaskItem>,
    onCancelJob: (UUID) -> Unit,
    onDismissTask: (String) -> Unit,
    onClearFinished: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val hasTasks = downloadTasks.isNotEmpty()
    val hasActiveStatus = hasTasks ||
        downloadState.isDownloading ||
        downloadState.isScheduled ||
        downloadState.completedPath != null ||
        downloadState.errorMessage != null

    AnimatedVisibility(
        visible = hasActiveStatus,
        enter = slideInVertically(initialOffsetY = { -it }) + fadeIn(),
        exit = slideOutVertically(targetOffsetY = { -it }) + fadeOut(),
        modifier = modifier
    ) {
        val activeCount = downloadTasks.count {
            it.status == DownloadTaskStatus.DOWNLOADING ||
                it.status == DownloadTaskStatus.QUEUED ||
                it.status == DownloadTaskStatus.SCHEDULED ||
                it.status == DownloadTaskStatus.BUNDLING_ZIP
        }
        val completedCount = downloadTasks.count { it.status == DownloadTaskStatus.COMPLETED }
        val hasCompleted = completedCount > 0 || downloadState.completedPath != null

        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .testTag("download_tracker_card"),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
            ),
            elevation = CardDefaults.cardElevation(defaultElevation = 4.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                // Header row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = when {
                                activeCount > 0 -> Icons.Default.CloudDownload
                                downloadState.errorMessage != null && downloadTasks.all { it.status == DownloadTaskStatus.FAILED } -> Icons.Default.Error
                                else -> Icons.Default.CheckCircle
                            },
                            contentDescription = null,
                            tint = when {
                                activeCount > 0 -> MaterialTheme.colorScheme.primary
                                downloadState.errorMessage != null && downloadTasks.all { it.status == DownloadTaskStatus.FAILED } -> MaterialTheme.colorScheme.error
                                else -> MaterialTheme.colorScheme.primary
                            }
                        )
                        Column {
                            Text(
                                text = when {
                                    activeCount > 0 -> "Download Tasks ($activeCount active)"
                                    hasTasks -> "Downloads ($completedCount/${downloadTasks.size} finished)"
                                    downloadState.errorMessage != null -> "Download Failed"
                                    else -> "Download Complete"
                                },
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            if (downloadState.completedPath != null && activeCount == 0) {
                                Text(
                                    text = "Saved to ${downloadState.completedPath}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (downloadTasks.any {
                                it.status == DownloadTaskStatus.COMPLETED ||
                                    it.status == DownloadTaskStatus.FAILED ||
                                    it.status == DownloadTaskStatus.CANCELLED
                            }
                        ) {
                            TextButton(
                                onClick = {
                                    onClearFinished()
                                    if (activeCount == 0) onDismiss()
                                },
                                modifier = Modifier.testTag("clear_finished_downloads_button")
                            ) {
                                Text("Clear")
                            }
                        } else if (activeCount == 0) {
                            IconButton(
                                onClick = onDismiss,
                                modifier = Modifier.testTag("dismiss_download_banner_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Dismiss",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                // Ongoing & recent download tasks list view
                if (hasTasks) {
                    Spacer(modifier = Modifier.height(6.dp))
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    Spacer(modifier = Modifier.height(6.dp))

                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 200.dp)
                            .testTag("download_tasks_list"),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(downloadTasks, key = { it.id }) { task ->
                            DownloadTaskRow(
                                task = task,
                                onCancel = { onCancelJob(task.workId) },
                                onDismiss = { onDismissTask(task.id) }
                            )
                        }
                    }
                } else if (downloadState.errorMessage != null) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = downloadState.errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }

                // Open Downloads action when any task/bundle completed
                if (hasCompleted) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        FilledTonalButton(
                            onClick = { openDownloadsFolder(context) },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.testTag("open_downloads_folder_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Folder,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Open Downloads")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DownloadTaskRow(
    task: DownloadTaskItem,
    onCancel: () -> Unit,
    onDismiss: () -> Unit
) {
    val isActive = task.status == DownloadTaskStatus.DOWNLOADING ||
        task.status == DownloadTaskStatus.QUEUED ||
        task.status == DownloadTaskStatus.SCHEDULED ||
        task.status == DownloadTaskStatus.BUNDLING_ZIP

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("download_task_item_${task.fileName}")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    val statusIcon = when (task.status) {
                        DownloadTaskStatus.COMPLETED -> Icons.Default.CheckCircle
                        DownloadTaskStatus.FAILED, DownloadTaskStatus.CANCELLED -> Icons.Default.Error
                        DownloadTaskStatus.SCHEDULED -> Icons.Default.Schedule
                        DownloadTaskStatus.QUEUED -> Icons.Default.HourglassTop
                        DownloadTaskStatus.BUNDLING_ZIP -> Icons.Default.FolderZip
                        DownloadTaskStatus.DOWNLOADING -> Icons.Default.CloudDownload
                    }
                    val statusTint = when (task.status) {
                        DownloadTaskStatus.COMPLETED -> MaterialTheme.colorScheme.primary
                        DownloadTaskStatus.FAILED, DownloadTaskStatus.CANCELLED -> MaterialTheme.colorScheme.error
                        else -> MaterialTheme.colorScheme.secondary
                    }

                    Icon(
                        imageVector = statusIcon,
                        contentDescription = task.status.label,
                        tint = statusTint,
                        modifier = Modifier.size(18.dp)
                    )

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = task.fileName,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testTag("download_task_name_${task.fileName}")
                        )
                        val statusDetail = task.errorMessage ?: when (task.status) {
                            DownloadTaskStatus.COMPLETED -> if (task.isZipBundle) {
                                "Saved ZIP to ${task.storageLocationLabel}"
                            } else {
                                "Saved to ${task.outputPath ?: task.storageLocationLabel}"
                            }
                            else -> "${task.status.label} • ${task.storageLocationLabel}"
                        }
                        Text(
                            text = statusDetail,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (task.status == DownloadTaskStatus.FAILED) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "${task.progressPercent}%",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = if (task.status == DownloadTaskStatus.FAILED) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.primary
                        },
                        modifier = Modifier.testTag("download_task_percent_${task.fileName}")
                    )

                    if (isActive) {
                        TextButton(
                            onClick = onCancel,
                            modifier = Modifier.testTag("cancel_task_button_${task.fileName}")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Cancel,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "Cancel",
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    } else {
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.testTag("dismiss_task_${task.fileName}")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Dismiss ${task.fileName}",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            LinearProgressIndicator(
                progress = { (task.progressPercent / 100f).coerceIn(0f, 1f) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .testTag("download_task_progress_${task.fileName}"),
                color = when (task.status) {
                    DownloadTaskStatus.FAILED, DownloadTaskStatus.CANCELLED -> MaterialTheme.colorScheme.error
                    else -> MaterialTheme.colorScheme.primary
                },
                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                strokeCap = StrokeCap.Round
            )
        }
    }
}

@Composable
fun DownloadBottomActionBar(
    selectedCount: Int,
    totalSelectedBytesFormatted: String,
    isDownloading: Boolean,
    customNamesCount: Int = 0,
    onOpenBatchRename: () -> Unit = {},
    onDownloadSelectedZip: () -> Unit,
    onScheduleDownloadLater: (requireWifi: Boolean, requireCharging: Boolean) -> Unit = { _, _ -> },
    onDownloadSelectedDirect: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showScheduleMenu by remember { mutableStateOf(false) }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("download_bottom_action_bar"),
        color = MaterialTheme.colorScheme.surfaceContainer,
        shadowElevation = 8.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (selectedCount > 0) "$selectedCount files selected" else "No files selected",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    if (selectedCount > 0) {
                        Text(
                            text = if (customNamesCount > 0) "$totalSelectedBytesFormatted • $customNamesCount renamed" else totalSelectedBytesFormatted,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                Spacer(modifier = Modifier.width(8.dp))

                // Batch Rename button
                if (selectedCount > 0) {
                    IconButton(
                        onClick = onOpenBatchRename,
                        modifier = Modifier.testTag("batch_rename_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.DriveFileRenameOutline,
                            contentDescription = "Batch Rename Files",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                // Schedule / Download Later dropdown trigger
                Box {
                    IconButton(
                        onClick = { showScheduleMenu = true },
                        enabled = selectedCount > 0 && !isDownloading,
                        modifier = Modifier.testTag("schedule_download_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Schedule,
                            contentDescription = "Schedule download later",
                            tint = if (selectedCount > 0 && !isDownloading) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.outline
                        )
                    }

                    DropdownMenu(
                        expanded = showScheduleMenu,
                        onDismissRequest = { showScheduleMenu = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("Download on Wi-Fi only") },
                            onClick = {
                                showScheduleMenu = false
                                onScheduleDownloadLater(true, false)
                            },
                            leadingIcon = {
                                Icon(Icons.Default.Schedule, contentDescription = null)
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Download when Charging") },
                            onClick = {
                                showScheduleMenu = false
                                onScheduleDownloadLater(false, true)
                            },
                            leadingIcon = {
                                Icon(Icons.Default.Schedule, contentDescription = null)
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Download on Wi-Fi & Charging") },
                            onClick = {
                                showScheduleMenu = false
                                onScheduleDownloadLater(true, true)
                            },
                            leadingIcon = {
                                Icon(Icons.Default.Schedule, contentDescription = null)
                            }
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Bulk Download actions row: Direct Bulk Download vs Save ZIP Bundle
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilledTonalButton(
                    onClick = onDownloadSelectedDirect,
                    enabled = selectedCount > 0 && !isDownloading,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("bulk_download_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Download,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (selectedCount > 0) "Download ($selectedCount)" else "Download",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Button(
                    onClick = onDownloadSelectedZip,
                    enabled = selectedCount > 0 && !isDownloading,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("download_zip_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.FolderZip,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Save ZIP",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

private fun openDownloadsFolder(context: Context) {
    try {
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(Uri.parse(Environment.DIRECTORY_DOWNLOADS), "*/*")
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        context.startActivity(intent)
    } catch (_: Exception) {
        try {
            val fallback = Intent(Intent.ACTION_GET_CONTENT).apply {
                type = "*/*"
                addCategory(Intent.CATEGORY_OPENABLE)
            }
            context.startActivity(fallback)
        } catch (_: Exception) {}
    }
}
