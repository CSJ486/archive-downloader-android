package com.example.data.repository

import com.example.data.api.ArchiveApiService
import com.example.data.model.ArchiveFile
import com.example.data.model.ArchiveItemMetadata
import com.example.data.model.ArchiveMetadataResponse
import com.example.data.model.FileCategory
import com.example.util.ArchiveUrlParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

data class ArchiveSample(
    val title: String,
    val type: String,
    val identifier: String,
    val description: String
)

class ArchiveRepository(
    private val apiService: ArchiveApiService = ArchiveApiService.create()
) {

    val sampleItems: List<ArchiveSample> = listOf(
        ArchiveSample(
            title = "Night of the Living Dead",
            type = "Classic Movie",
            identifier = "night_of_the_living_dead",
            description = "George A. Romero's 1968 classic public domain horror film (Video MP4)"
        ),
        ArchiveSample(
            title = "The Art of War (Sun Tzu)",
            type = "Audiobook",
            identifier = "art_of_war_librivox",
            description = "LibriVox public domain audio recording (Audio MP3/FLAC)"
        ),
        ArchiveSample(
            title = "Alice in Wonderland",
            type = "Classic Book",
            identifier = "alicesadventures1907carr",
            description = "Lewis Carroll's classic with original color illustrations (PDF/EPUB)"
        ),
        ArchiveSample(
            title = "Apollo 11 Air-to-Ground",
            type = "Historic Audio",
            identifier = "Apollo11Audio",
            description = "NASA Apollo 11 lunar landing voice transmissions"
        )
    )

    fun parseIdentifier(input: String): String? {
        return ArchiveUrlParser.extractIdentifier(input)
    }

    suspend fun fetchMetadata(identifier: String): Result<Pair<ArchiveItemMetadata, List<ArchiveFile>>> =
        withContext(Dispatchers.IO) {
            try {
                val response: ArchiveMetadataResponse = apiService.getMetadata(identifier)
                val metadata = response.metadata ?: ArchiveItemMetadata(identifier = identifier)

                val fileList = response.files.orEmpty().mapNotNull { rawFile ->
                    val fileName = rawFile.name.trim()
                    if (fileName.isEmpty()) return@mapNotNull null

                    val sizeBytes = rawFile.size?.toLongOrNull() ?: 0L
                    val extension = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
                    val category = determineCategory(extension, rawFile.format)
                    val duration = rawFile.length?.toDoubleOrNull()
                    val downloadUrl = ArchiveUrlParser.buildDirectDownloadUrl(identifier, fileName)

                    val isAudio = category == FileCategory.AUDIO || isAudioExtension(extension)
                    val isVideo = category == FileCategory.VIDEO || isVideoExtension(extension)
                    val isEbook = category == FileCategory.DOCUMENTS || isEbookExtension(extension)
                    val isImage = category == FileCategory.IMAGES || isImageExtension(extension)

                    val displayTitle = rawFile.title?.takeIf { it.isNotBlank() } ?: fileName

                    ArchiveFile(
                        name = fileName,
                        title = displayTitle,
                        format = rawFile.format ?: extension.uppercase(Locale.ROOT).ifEmpty { "FILE" },
                        sizeBytes = sizeBytes,
                        formattedSize = formatBytes(sizeBytes),
                        durationSeconds = duration,
                        category = category,
                        downloadUrl = downloadUrl,
                        isAudio = isAudio,
                        isVideo = isVideo,
                        isEbook = isEbook,
                        isImage = isImage
                    )
                }

                if (fileList.isEmpty() && metadata.title == "Unknown Title" && metadata.identifier.isNullOrBlank()) {
                    Result.failure(Exception("Item not found or has no public files on Archive.org."))
                } else {
                    Result.success(Pair(metadata, fileList))
                }
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    private fun determineCategory(ext: String, format: String?): FileCategory {
        val fmt = format?.lowercase(Locale.ROOT) ?: ""
        return when {
            isAudioExtension(ext) || fmt.contains("audio") || fmt.contains("mp3") || fmt.contains("flac") -> FileCategory.AUDIO
            isVideoExtension(ext) || fmt.contains("video") || fmt.contains("mpeg") || fmt.contains("h.264") -> FileCategory.VIDEO
            isEbookExtension(ext) || fmt.contains("pdf") || fmt.contains("epub") || fmt.contains("text") || fmt.contains("djvu") -> FileCategory.DOCUMENTS
            isImageExtension(ext) || fmt.contains("image") || fmt.contains("jpeg") || fmt.contains("png") -> FileCategory.IMAGES
            isArchiveExtension(ext) || fmt.contains("zip") || fmt.contains("tar") || fmt.contains("iso") -> FileCategory.ARCHIVES
            else -> FileCategory.OTHER
        }
    }

    private fun isAudioExtension(ext: String): Boolean =
        ext in setOf("mp3", "flac", "ogg", "wav", "m4a", "aac", "wma", "aiff", "opus")

    private fun isVideoExtension(ext: String): Boolean =
        ext in setOf("mp4", "mkv", "webm", "avi", "mov", "mpg", "mpeg", "ogv", "m4v")

    private fun isEbookExtension(ext: String): Boolean =
        ext in setOf("pdf", "epub", "mobi", "djvu", "cbr", "cbz", "txt", "doc", "docx", "rtf", "html", "htm")

    private fun isImageExtension(ext: String): Boolean =
        ext in setOf("jpg", "jpeg", "png", "gif", "webp", "tiff", "svg", "bmp")

    private fun isArchiveExtension(ext: String): Boolean =
        ext in setOf("zip", "tar", "gz", "7z", "rar", "iso", "bz2")

    private fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return "Unknown size"
        val kb = bytes / 1024.0
        val mb = kb / 1024.0
        val gb = mb / 1024.0
        return when {
            gb >= 1.0 -> String.format(Locale.US, "%.2f GB", gb)
            mb >= 1.0 -> String.format(Locale.US, "%.1f MB", mb)
            kb >= 1.0 -> String.format(Locale.US, "%.0f KB", kb)
            else -> "$bytes B"
        }
    }
}
