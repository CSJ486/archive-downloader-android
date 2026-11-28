package com.example.util

import java.net.URI
import java.util.Locale

data class ArchiveInputValidation(
    val isValid: Boolean,
    val identifier: String? = null,
    val targetFileName: String? = null,
    val errorMessage: String? = null
)

object ArchiveUrlParser {

    private val IDENTIFIER_REGEX = Regex("""^[a-zA-Z0-9_@][a-zA-Z0-9_.\-@+]{1,150}$""")
    private val KNOWN_PREFIXES = setOf("details", "download", "embed", "stream", "metadata")

    /**
     * Validates an Internet Archive URL or direct item identifier.
     * Supports:
     * - https://archive.org/details/<identifier>
     * - https://archive.org/download/<identifier>/<optional_file>
     * - https://archive.org/embed/<identifier>
     * - https://archive.org/stream/<identifier>
     * - https://archive.org/metadata/<identifier>
     * - archive.org/details/<identifier>
     * - <identifier> (e.g. night_of_the_living_dead)
     */
    fun validateInput(input: String): ArchiveInputValidation {
        val trimmed = input.trim()
        if (trimmed.isEmpty()) {
            return ArchiveInputValidation(
                isValid = false,
                errorMessage = "Enter an Internet Archive URL or item identifier."
            )
        }

        if (trimmed.any { it.isWhitespace() }) {
            return ArchiveInputValidation(
                isValid = false,
                errorMessage = "Invalid URL format: spaces are not allowed."
            )
        }

        val looksLikeUrl = trimmed.contains("://") ||
            trimmed.contains("/") ||
            trimmed.lowercase(Locale.ROOT).startsWith("www.") ||
            trimmed.lowercase(Locale.ROOT) == "archive.org" ||
            trimmed.lowercase(Locale.ROOT).endsWith(".archive.org") ||
            looksLikeDomain(trimmed)

        if (!looksLikeUrl) {
            return if (IDENTIFIER_REGEX.matches(trimmed)) {
                ArchiveInputValidation(isValid = true, identifier = trimmed)
            } else {
                ArchiveInputValidation(
                    isValid = false,
                    errorMessage = "Invalid identifier. Use letters, numbers, '-', '_', or '.' (min 2 chars)."
                )
            }
        }

        val normalizedUrl = if (trimmed.contains("://")) trimmed else "https://$trimmed"
        val uri = try {
            URI(normalizedUrl)
        } catch (_: Exception) {
            // Retry without raw query/fragment in case of unencoded brackets (e.g. ?and[]=...)
            try {
                URI(normalizedUrl.substringBefore('?').substringBefore('#'))
            } catch (_: Exception) {
                return ArchiveInputValidation(
                    isValid = false,
                    errorMessage = "Malformed URL. Example: https://archive.org/details/night_of_the_living_dead"
                )
            }
        }

        val scheme = uri.scheme?.lowercase(Locale.ROOT)
        if (scheme != "http" && scheme != "https") {
            return ArchiveInputValidation(
                isValid = false,
                errorMessage = "URL must start with http:// or https://."
            )
        }

        val host = uri.host?.lowercase(Locale.ROOT) ?: ""
        val isArchiveHost = host == "archive.org" || host.endsWith(".archive.org")
        if (!isArchiveHost) {
            return ArchiveInputValidation(
                isValid = false,
                errorMessage = "URL must point to archive.org (e.g. https://archive.org/details/item_id)."
            )
        }

        val segments = (uri.path ?: "").trim('/').split('/').filter { it.isNotEmpty() }
        if (segments.isEmpty()) {
            return ArchiveInputValidation(
                isValid = false,
                errorMessage = "URL is missing an Archive.org item identifier."
            )
        }

        val prefixIndex = segments.indexOfFirst { KNOWN_PREFIXES.contains(it.lowercase(Locale.ROOT)) }
        val identifierRaw: String?
        val targetFileRaw: String?

        if (prefixIndex != -1) {
            identifierRaw = segments.getOrNull(prefixIndex + 1)
            targetFileRaw = if (segments[prefixIndex].equals("download", ignoreCase = true) &&
                segments.size > prefixIndex + 2
            ) {
                segments.subList(prefixIndex + 2, segments.size).joinToString("/")
            } else {
                null
            }
        } else if (segments.size == 1) {
            identifierRaw = segments[0]
            targetFileRaw = null
        } else {
            return ArchiveInputValidation(
                isValid = false,
                errorMessage = "Unrecognized Archive.org path. Use /details/<id> or /download/<id>."
            )
        }

        val sanitizedId = identifierRaw?.let { sanitizeIdentifier(it) }
        if (sanitizedId == null) {
            return ArchiveInputValidation(
                isValid = false,
                errorMessage = "URL is missing a valid Archive.org item identifier."
            )
        }

        return ArchiveInputValidation(
            isValid = true,
            identifier = sanitizedId,
            targetFileName = targetFileRaw?.substringBefore('?')?.substringBefore('#')?.takeIf { it.isNotBlank() }
        )
    }

    private fun looksLikeDomain(value: String): Boolean {
        val lower = value.lowercase(Locale.ROOT)
        val commonTlds = listOf(".com", ".org", ".net", ".io", ".edu", ".gov", ".co")
        return commonTlds.any { lower.endsWith(it) || lower.contains("$it/") || lower.contains("$it?") }
    }

    /**
     * Extracts the Archive.org item identifier from a valid URL or direct identifier string.
     */
    fun extractIdentifier(input: String): String? {
        return validateInput(input).identifier
    }

    private fun sanitizeIdentifier(raw: String): String? {
        val clean = raw.substringBefore('?').substringBefore('#').trim()
        if (clean.contains("..")) return null
        return if (IDENTIFIER_REGEX.matches(clean)) clean else null
    }

    fun buildDirectDownloadUrl(identifier: String, fileName: String): String {
        val cleanName = fileName.trimStart('/')
        val encodedPath = cleanName.split('/').joinToString("/") { segment ->
            java.net.URLEncoder.encode(segment, "UTF-8").replace("+", "%20")
        }
        return "https://archive.org/download/$identifier/$encodedPath"
    }

    fun buildWebReaderUrl(identifier: String): String {
        return "https://archive.org/stream/$identifier#page/n0/mode/2up"
    }

    fun buildItemDetailsUrl(identifier: String): String {
        return "https://archive.org/details/$identifier"
    }

    fun buildThumbnailUrl(identifier: String): String {
        return "https://archive.org/services/img/$identifier"
    }
}
