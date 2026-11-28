package com.example.data.repository

import com.example.data.api.ArchiveApiService
import com.example.data.api.ArchiveFilesFallbackService
import com.example.data.model.ArchiveFile
import com.example.data.model.ArchiveFileItem
import com.example.data.model.ArchiveItemMetadata
import com.example.data.model.ArchiveMetadataResponse
import com.example.data.model.FileCategory
import com.example.util.ArchiveUrlParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.w3c.dom.Element
import org.xml.sax.InputSource
import java.io.StringReader
import java.net.URLDecoder
import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory

data class ArchiveSample(
    val title: String,
    val type: String,
    val identifier: String,
    val description: String
)

class ArchiveRepository(
    private val apiService: ArchiveApiService,
    private val fallbackService: ArchiveFilesFallbackService?
) {

    constructor() : this(
        apiService = ArchiveApiService.create(),
        fallbackService = ArchiveApiService.createFilesFallback()
    )

    constructor(apiService: ArchiveApiService) : this(
        apiService = apiService,
        fallbackService = null
    )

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
            identifier = "alicesadventur00carr",
            description = "Lewis Carroll's classic with John Tenniel illustrations (PDF/EPUB)"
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
            fetchMetadataInternal(identifier, allowCanonicalRetry = true)
        }

    private suspend fun fetchMetadataInternal(
        identifier: String,
        allowCanonicalRetry: Boolean
    ): Result<Pair<ArchiveItemMetadata, List<ArchiveFile>>> {
        return try {
            val response: ArchiveMetadataResponse = apiService.getMetadata(identifier)
            val baseMetadata = response.metadata ?: ArchiveItemMetadata(identifier = identifier)
            val metadata = if (baseMetadata.identifier.isNullOrBlank()) {
                baseMetadata.copy(identifier = identifier)
            } else {
                baseMetadata
            }

            var rawFiles = response.files.orEmpty()

            if (rawFiles.isEmpty() && fallbackService != null) {
                rawFiles = fetchFallbackFiles(identifier)
            }

            if (rawFiles.isEmpty() && allowCanonicalRetry && fallbackService != null) {
                val canonicalId = resolveCanonicalIdentifier(identifier)
                if (canonicalId != null && canonicalId != identifier) {
                    return fetchMetadataInternal(canonicalId, allowCanonicalRetry = false)
                }
            }

            val fileList = rawFiles.mapNotNull { rawFile ->
                val fileName = rawFile.name.trim()
                if (fileName.isEmpty()) return@mapNotNull null

                val sizeBytes = rawFile.sizeLong ?: 0L
                val extension = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
                val formatStr = rawFile.formatText
                val category = determineCategory(extension, formatStr)
                val duration = rawFile.lengthSeconds
                val downloadUrl = ArchiveUrlParser.buildDirectDownloadUrl(identifier, fileName)

                val isAudio = category == FileCategory.AUDIO || isAudioExtension(extension)
                val isVideo = category == FileCategory.VIDEO || isVideoExtension(extension)
                val isEbook = category == FileCategory.DOCUMENTS || isEbookExtension(extension)
                val isImage = category == FileCategory.IMAGES || isImageExtension(extension)

                val displayTitle = rawFile.titleText ?: fileName

                ArchiveFile(
                    name = fileName,
                    title = displayTitle,
                    format = formatStr ?: extension.uppercase(Locale.ROOT).ifEmpty { "FILE" },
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

            when {
                fileList.isEmpty() && response.isDark == true ->
                    Result.failure(
                        Exception("'$identifier' is marked dark/restricted on Archive.org and has no public downloadable files. Try another Archive.org item or open it in your browser.")
                    )
                fileList.isEmpty() && metadata.mediaType.equals("collection", ignoreCase = true) ->
                    Result.failure(
                        Exception("'$identifier' is an Archive.org collection. Please enter an individual item URL from inside this collection.")
                    )
                fileList.isEmpty() && baseMetadata.title == "Unknown Title" && baseMetadata.identifier.isNullOrBlank() ->
                    Result.failure(Exception("Item '$identifier' was not found or has no public files on Archive.org."))
                else ->
                    Result.success(Pair(metadata, fileList))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private suspend fun resolveCanonicalIdentifier(identifier: String): String? {
        val service = fallbackService ?: return null
        return runCatching {
            val sanitized = identifier.replace("\"", "")
            val searchResponse = service.searchByIdentifier(query = "identifier:\"$sanitized\"")
            val docs = searchResponse.response?.docs.orEmpty()
            docs.firstOrNull { doc ->
                val id = doc.identifier?.trim()
                !id.isNullOrEmpty() && id.equals(identifier, ignoreCase = true)
            }?.identifier?.trim()
        }.getOrNull()
    }

    private suspend fun fetchFallbackFiles(identifier: String): List<ArchiveFileItem> {
        val service = fallbackService ?: return emptyList()

        // Stage 1: /metadata/{id}/files sub-endpoint (used by large Archive.org items)
        val subresourceFiles = runCatching {
            service.getMetadataFiles(identifier).result.orEmpty()
        }.getOrDefault(emptyList())
        if (subresourceFiles.isNotEmpty()) return subresourceFiles

        // Stage 2: /download/{id}/{id}_files.xml manifest
        val xmlFiles = runCatching {
            val xml = service.getFilesXml(identifier, "${identifier}_files.xml").string()
            parseFilesXml(xml)
        }.getOrDefault(emptyList())
        if (xmlFiles.isNotEmpty()) return xmlFiles

        // Stage 3: /download/{id}/ HTML directory listing
        return runCatching {
            val html = service.getDownloadDirectoryHtml(identifier).string()
            parseDownloadDirectoryHtml(html)
        }.getOrDefault(emptyList())
    }

    internal fun parseFilesXml(xmlContent: String): List<ArchiveFileItem> {
        if (xmlContent.isBlank()) return emptyList()
        val parsed = mutableListOf<ArchiveFileItem>()
        val factory = DocumentBuilderFactory.newInstance().apply {
            runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
            runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
            runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
            isExpandEntityReferences = false
        }
        val document = factory.newDocumentBuilder().parse(InputSource(StringReader(xmlContent)))
        val fileNodes = document.getElementsByTagName("file")

        for (i in 0 until fileNodes.length) {
            val element = fileNodes.item(i) as? Element ?: continue
            val name = element.getAttribute("name").trim()
            if (name.isEmpty()) continue

            val source = element.getAttribute("source").trim().ifEmpty { null }
            val format = element.firstChildText("format")
            val title = element.firstChildText("title")
            val size = element.firstChildText("size")
            val length = element.firstChildText("length")

            parsed.add(
                ArchiveFileItem(
                    name = name,
                    source = source,
                    format = format,
                    title = title,
                    size = size,
                    length = length
                )
            )
        }
        return parsed
    }

    private fun Element.firstChildText(tagName: String): String? {
        val nodes = getElementsByTagName(tagName)
        if (nodes.length == 0) return null
        return nodes.item(0)?.textContent?.trim()?.takeIf { it.isNotEmpty() }
    }

    internal fun parseDownloadDirectoryHtml(html: String): List<ArchiveFileItem> {
        if (html.isBlank()) return emptyList()
        val linkRegex = Regex("""href\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
        val seen = linkedSetOf<String>()
        val results = mutableListOf<ArchiveFileItem>()

        linkRegex.findAll(html).forEach { match ->
            val rawHref = match.groupValues[1].trim()
            if (rawHref.isEmpty() ||
                rawHref.startsWith("?") ||
                rawHref.startsWith("/") ||
                rawHref.startsWith("#") ||
                rawHref.startsWith("..") ||
                rawHref.startsWith("http://", ignoreCase = true) ||
                rawHref.startsWith("https://", ignoreCase = true) ||
                rawHref.endsWith("/")
            ) {
                return@forEach
            }

            val decodedName = runCatching {
                URLDecoder.decode(rawHref.substringBefore('?').substringBefore('#'), "UTF-8")
            }.getOrDefault(rawHref).trim()

            if (decodedName.isNotBlank() && seen.add(decodedName)) {
                results.add(ArchiveFileItem(name = decodedName))
            }
        }
        return results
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
