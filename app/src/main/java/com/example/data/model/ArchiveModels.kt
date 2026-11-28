package com.example.data.model

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import java.util.Locale

@JsonClass(generateAdapter = true)
data class ArchiveMetadataResponse(
    @Json(name = "created") val created: Long? = null,
    @Json(name = "d1") val d1: String? = null,
    @Json(name = "d2") val d2: String? = null,
    @Json(name = "dir") val dir: String? = null,
    @Json(name = "server") val server: String? = null,
    @Json(name = "item_size") val itemSize: Long? = null,
    @Json(name = "metadata") val metadata: ArchiveItemMetadata? = null,
    @Json(name = "files") val files: List<ArchiveFileItem>? = null
)

@JsonClass(generateAdapter = true)
data class ArchiveItemMetadata(
    @Json(name = "identifier") val identifier: String? = null,
    @Json(name = "title") val rawTitle: Any? = null,
    @Json(name = "creator") val rawCreator: Any? = null,
    @Json(name = "description") val rawDescription: Any? = null,
    @Json(name = "date") val date: String? = null,
    @Json(name = "year") val year: String? = null,
    @Json(name = "mediatype") val mediaType: String? = null,
    @Json(name = "collection") val rawCollection: Any? = null,
    @Json(name = "publicdate") val publicDate: String? = null,
    @Json(name = "licenseurl") val licenseUrl: String? = null
) {
    val title: String
        get() = extractString(rawTitle) ?: identifier ?: "Unknown Title"

    val creator: String
        get() = extractString(rawCreator) ?: "Internet Archive Contributor"

    val description: String
        get() {
            val text = extractString(rawDescription) ?: "No description provided."
            // Clean basic HTML tags from archive descriptions
            return text.replace(Regex("<[^>]*>"), "").trim()
        }

    val collection: String?
        get() = extractString(rawCollection)

    val displayDate: String
        get() = date ?: year ?: publicDate?.take(10) ?: "Unknown Date"

    private fun extractString(value: Any?): String? {
        return when (value) {
            is String -> value.takeIf { it.isNotBlank() }
            is List<*> -> value.filterNotNull().joinToString(", ").takeIf { it.isNotBlank() }
            else -> null
        }
    }
}

@JsonClass(generateAdapter = true)
data class ArchiveFileItem(
    @Json(name = "name") val name: String,
    @Json(name = "source") val source: String? = null,
    @Json(name = "format") val format: String? = null,
    @Json(name = "title") val title: String? = null,
    @Json(name = "creator") val creator: String? = null,
    @Json(name = "size") val size: String? = null,
    @Json(name = "length") val length: String? = null,
    @Json(name = "bitrate") val bitrate: String? = null,
    @Json(name = "mtime") val mtime: String? = null,
    @Json(name = "md5") val md5: String? = null,
    @Json(name = "sha1") val sha1: String? = null
)

enum class FileCategory(val label: String) {
    ALL("All Files"),
    AUDIO("Audio"),
    VIDEO("Video"),
    DOCUMENTS("E-Books & Docs"),
    IMAGES("Images"),
    ARCHIVES("Archives / ISO"),
    OTHER("Other")
}

data class ArchiveFile(
    val name: String,
    val title: String,
    val format: String,
    val sizeBytes: Long,
    val formattedSize: String,
    val durationSeconds: Double?,
    val category: FileCategory,
    val downloadUrl: String,
    val isAudio: Boolean,
    val isVideo: Boolean,
    val isEbook: Boolean,
    val isImage: Boolean
)

sealed class PreviewMedia {
    abstract val url: String
    abstract val title: String
    abstract val fileName: String
    abstract val autoPlay: Boolean

    data class Audio(
        override val url: String,
        override val title: String,
        override val fileName: String,
        val durationSeconds: Double? = null,
        override val autoPlay: Boolean = true
    ) : PreviewMedia()

    data class Video(
        override val url: String,
        override val title: String,
        override val fileName: String,
        override val autoPlay: Boolean = true
    ) : PreviewMedia()

    data class Ebook(
        override val url: String,
        override val title: String,
        override val fileName: String,
        override val autoPlay: Boolean = false
    ) : PreviewMedia()

    data class Image(
        override val url: String,
        override val title: String,
        override val fileName: String,
        override val autoPlay: Boolean = false
    ) : PreviewMedia()
}

data class DownloadProgressState(
    val isDownloading: Boolean = false,
    val currentFileName: String = "",
    val completedFiles: Int = 0,
    val totalFiles: Int = 0,
    val progressFraction: Float = 0f,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val isBundledZip: Boolean = false,
    val completedFilePath: String? = null,
    val error: String? = null
)
