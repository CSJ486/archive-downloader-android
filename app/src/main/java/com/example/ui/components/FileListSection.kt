package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.InsertDriveFile
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Badge
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.ArchiveFile
import com.example.data.model.FileCategory
import com.example.data.model.PreviewMedia
import java.util.Locale

@Composable
fun FileListHeader(
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    activeCategory: FileCategory,
    onCategorySelected: (FileCategory) -> Unit,
    totalFilesCount: Int,
    filteredFilesCount: Int,
    selectedFilesCount: Int,
    totalSelectedBytesFormatted: String,
    isAllSelected: Boolean,
    onToggleSelectAll: () -> Unit,
    onClearSelection: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxWidth()) {
        // Real-time Search Bar
        OutlinedTextField(
            value = searchQuery,
            onValueChange = onSearchQueryChange,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("file_search_text_field"),
            placeholder = { Text("Filter files by name or extension (e.g. mp3, pdf)...") },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Default.Search,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
            },
            trailingIcon = {
                AnimatedVisibility(visible = searchQuery.isNotEmpty()) {
                    IconButton(onClick = { onSearchQueryChange("") }) {
                        Icon(
                            imageVector = Icons.Default.Clear,
                            contentDescription = "Clear search",
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            colors = TextFieldDefaults.colors(
                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer
            )
        )

        Spacer(modifier = Modifier.height(10.dp))

        // Horizontal Category Filter Chips
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FileCategory.values().forEach { category ->
                val isSelected = category == activeCategory
                FilterChip(
                    selected = isSelected,
                    onClick = { onCategorySelected(category) },
                    label = { Text(category.label) },
                    leadingIcon = {
                        val icon = when (category) {
                            FileCategory.ALL -> Icons.Default.Archive
                            FileCategory.AUDIO -> Icons.Default.GraphicEq
                            FileCategory.VIDEO -> Icons.Default.Videocam
                            FileCategory.DOCUMENTS -> Icons.AutoMirrored.Filled.MenuBook
                            FileCategory.IMAGES -> Icons.Default.Image
                            FileCategory.ARCHIVES -> Icons.Default.FolderZip
                            FileCategory.OTHER -> Icons.Default.InsertDriveFile
                        }
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    shape = RoundedCornerShape(12.dp),
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                        selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // "Select All" and statistics row
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onToggleSelectAll() }
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Checkbox(
                        checked = isAllSelected,
                        onCheckedChange = { onToggleSelectAll() },
                        colors = CheckboxDefaults.colors(
                            checkedColor = MaterialTheme.colorScheme.primary
                        ),
                        modifier = Modifier.testTag("select_all_checkbox")
                    )
                    Text(
                        text = "Select All ($filteredFilesCount files)",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                if (selectedFilesCount > 0) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "$selectedFilesCount • $totalSelectedBytesFormatted",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Medium
                        )
                        androidx.compose.material3.TextButton(
                            onClick = onClearSelection,
                            modifier = Modifier.testTag("clear_selection_button")
                        ) {
                            Text("Clear", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ArchiveFileRowItem(
    file: ArchiveFile,
    isSelected: Boolean,
    onToggleSelect: () -> Unit,
    onPreview: (PreviewMedia) -> Unit,
    onSingleDownload: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .clickable { onToggleSelect() }
            .testTag("file_item_${file.name}"),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isSelected) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f)
            } else {
                MaterialTheme.colorScheme.surfaceContainer
            }
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Checkbox
            Checkbox(
                checked = isSelected,
                onCheckedChange = { onToggleSelect() },
                colors = CheckboxDefaults.colors(
                    checkedColor = MaterialTheme.colorScheme.primary
                ),
                modifier = Modifier.testTag("checkbox_${file.name}")
            )

            Spacer(modifier = Modifier.width(6.dp))

            // Format Badge
            Box(
                modifier = Modifier
                    .size(width = 46.dp, height = 34.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(getFormatBadgeColor(file.format)),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = file.format.take(4).uppercase(Locale.ROOT),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    maxLines = 1
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            // File Info
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = file.title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = file.name,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = file.formattedSize,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.outline
                )
            }

            // Action buttons (Preview & Download)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                // Preview Button if supported
                if (file.isAudio) {
                    IconButton(
                        onClick = {
                            onPreview(
                                PreviewMedia.Audio(
                                    url = file.downloadUrl,
                                    title = file.title,
                                    fileName = file.name,
                                    durationSeconds = file.durationSeconds
                                )
                            )
                        },
                        modifier = Modifier.size(36.dp).testTag("preview_audio_${file.name}")
                    ) {
                        Icon(
                            imageVector = Icons.Default.PlayArrow,
                            contentDescription = "Preview Audio",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                } else if (file.isVideo) {
                    IconButton(
                        onClick = {
                            onPreview(
                                PreviewMedia.Video(
                                    url = file.downloadUrl,
                                    title = file.title,
                                    fileName = file.name
                                )
                            )
                        },
                        modifier = Modifier.size(36.dp).testTag("preview_video_${file.name}")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Videocam,
                            contentDescription = "Stream Video",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                } else if (file.isEbook) {
                    IconButton(
                        onClick = {
                            onPreview(
                                PreviewMedia.Ebook(
                                    url = file.downloadUrl,
                                    title = file.title,
                                    fileName = file.name
                                )
                            )
                        },
                        modifier = Modifier.size(36.dp).testTag("preview_ebook_${file.name}")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.MenuBook,
                            contentDescription = "Read E-Book",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                } else if (file.isImage) {
                    IconButton(
                        onClick = {
                            onPreview(
                                PreviewMedia.Image(
                                    url = file.downloadUrl,
                                    title = file.title,
                                    fileName = file.name
                                )
                            )
                        },
                        modifier = Modifier.size(36.dp).testTag("preview_image_${file.name}")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Image,
                            contentDescription = "Preview Image",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                // Single download trigger
                IconButton(
                    onClick = onSingleDownload,
                    modifier = Modifier.size(36.dp).testTag("single_download_${file.name}")
                ) {
                    Icon(
                        imageVector = Icons.Default.Download,
                        contentDescription = "Download ${file.name}",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

private fun getFormatBadgeColor(format: String): Color {
    val lower = format.lowercase(Locale.ROOT)
    return when {
        lower.contains("mp3") || lower.contains("flac") || lower.contains("ogg") || lower.contains("audio") ->
            Color(0xFF0284C7) // Sky Blue
        lower.contains("mp4") || lower.contains("video") || lower.contains("mpeg") || lower.contains("mkv") ->
            Color(0xFFE11D48) // Rose
        lower.contains("pdf") || lower.contains("epub") || lower.contains("mobi") || lower.contains("text") ->
            Color(0xFF16A34A) // Green
        lower.contains("jpg") || lower.contains("png") || lower.contains("jpeg") || lower.contains("image") ->
            Color(0xFFD97706) // Amber
        lower.contains("zip") || lower.contains("tar") || lower.contains("iso") || lower.contains("archive") ->
            Color(0xFF9333EA) // Purple
        else -> Color(0xFF64748B) // Slate
    }
}
