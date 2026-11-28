package com.example

import com.example.util.ArchiveUrlParser
import com.example.util.ZipUtil
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.zip.ZipFile

class ArchiveDownloaderUnitTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun urlParser_extractsIdentifierFromVariousFormats() {
        // Standard details URL
        assertEquals("george_orwell_1984", ArchiveUrlParser.extractIdentifier("https://archive.org/details/george_orwell_1984"))
        
        // URL with trailing slash
        assertEquals("george_orwell_1984", ArchiveUrlParser.extractIdentifier("https://archive.org/details/george_orwell_1984/"))
        
        // Download URL
        assertEquals("george_orwell_1984", ArchiveUrlParser.extractIdentifier("https://archive.org/download/george_orwell_1984/chapter1.mp3"))
        
        // Stream URL
        assertEquals("george_orwell_1984", ArchiveUrlParser.extractIdentifier("https://archive.org/stream/george_orwell_1984"))
        
        // URL with query parameters
        assertEquals("night_of_the_living_dead", ArchiveUrlParser.extractIdentifier("https://archive.org/details/night_of_the_living_dead?tab=files"))
        
        // Plain identifier string
        assertEquals("night_of_the_living_dead", ArchiveUrlParser.extractIdentifier("night_of_the_living_dead"))
    }

    @Test
    fun zipUtil_bundlesFilesIntoValidZip() = runBlocking {
        val testFile1 = tempFolder.newFile("sample1.txt").apply { writeText("Hello Internet Archive") }
        val testFile2 = tempFolder.newFile("sample2.mp3").apply { writeText("Simulated audio data stream") }
        val outputZip = File(tempFolder.root, "test_bundle.zip")

        var reportedProgress = -1
        val result = ZipUtil.createZipArchive(listOf(testFile1, testFile2), outputZip) { _, percent ->
            reportedProgress = percent
        }

        assertTrue(result.isSuccess)
        assertTrue(outputZip.exists())
        assertTrue(reportedProgress in 0..100)

        // Verify ZIP contents
        ZipFile(outputZip).use { zip ->
            assertNotNull(zip.getEntry("sample1.txt"))
            assertNotNull(zip.getEntry("sample2.mp3"))
            assertEquals(2, zip.size())
        }
    }

    @Test
    fun repository_fallsBackToFilesSubresourceWhenRootFilesEmpty() = runBlocking {
        val emptyRootApi = object : com.example.data.api.ArchiveApiService {
            override suspend fun getMetadata(identifier: String): com.example.data.model.ArchiveMetadataResponse {
                return com.example.data.model.ArchiveMetadataResponse(
                    metadata = com.example.data.model.ArchiveItemMetadata(identifier = identifier, rawTitle = "Large Book"),
                    files = emptyList()
                )
            }
        }
        val fallbackApi = object : com.example.data.api.ArchiveFilesFallbackService {
            override suspend fun getMetadataFiles(identifier: String): com.example.data.model.ArchiveFilesSubresourceResponse {
                return com.example.data.model.ArchiveFilesSubresourceResponse(
                    result = listOf(
                        com.example.data.model.ArchiveFileItem(
                            name = "chapter 01.mp3",
                            format = "VBR MP3",
                            size = 2048000,
                            length = "02:30"
                        )
                    )
                )
            }

            override suspend fun getFilesXml(identifier: String, xmlFileName: String): okhttp3.ResponseBody {
                error("Should not be called when /files succeeds")
            }

            override suspend fun getDownloadDirectoryHtml(identifier: String): okhttp3.ResponseBody {
                error("Should not be called when /files succeeds")
            }

            override suspend fun searchByIdentifier(
                query: String,
                fields: List<String>,
                rows: Int,
                output: String
            ): com.example.data.model.ArchiveSearchResponse {
                return com.example.data.model.ArchiveSearchResponse()
            }
        }

        val repo = com.example.data.repository.ArchiveRepository(emptyRootApi, fallbackApi)
        val result = repo.fetchMetadata("large_book_item")
        assertTrue(result.isSuccess)
        val (_, files) = result.getOrThrow()
        assertEquals(1, files.size)
        assertEquals("chapter 01.mp3", files.first().name)
        assertEquals("https://archive.org/download/large_book_item/chapter%2001.mp3", files.first().downloadUrl)
        assertEquals(150.0, files.first().durationSeconds!!, 0.01)
    }

    @Test
    fun repository_fallsBackToFilesXmlWhenJsonFilesEmpty() = runBlocking {
        val emptyRootApi = object : com.example.data.api.ArchiveApiService {
            override suspend fun getMetadata(identifier: String): com.example.data.model.ArchiveMetadataResponse {
                return com.example.data.model.ArchiveMetadataResponse(
                    metadata = com.example.data.model.ArchiveItemMetadata(identifier = identifier, rawTitle = "XML Only Item"),
                    files = null
                )
            }
        }
        val xmlPayload = """
            <files>
              <file name="movie.mp4" source="derivative">
                <format>MPEG4</format>
                <size>10485760</size>
                <length>300.5</length>
              </file>
            </files>
        """.trimIndent()
        val fallbackApi = object : com.example.data.api.ArchiveFilesFallbackService {
            override suspend fun getMetadataFiles(identifier: String): com.example.data.model.ArchiveFilesSubresourceResponse {
                return com.example.data.model.ArchiveFilesSubresourceResponse(result = emptyList())
            }

            override suspend fun getFilesXml(identifier: String, xmlFileName: String): okhttp3.ResponseBody {
                return with(okhttp3.ResponseBody.Companion) { xmlPayload.toResponseBody(null) }
            }

            override suspend fun getDownloadDirectoryHtml(identifier: String): okhttp3.ResponseBody {
                error("Should not be called when _files.xml succeeds")
            }

            override suspend fun searchByIdentifier(
                query: String,
                fields: List<String>,
                rows: Int,
                output: String
            ): com.example.data.model.ArchiveSearchResponse {
                return com.example.data.model.ArchiveSearchResponse()
            }
        }

        val repo = com.example.data.repository.ArchiveRepository(emptyRootApi, fallbackApi)
        val result = repo.fetchMetadata("xml_only_item")
        assertTrue(result.isSuccess)
        val (_, files) = result.getOrThrow()
        assertEquals(1, files.size)
        assertEquals("movie.mp4", files.first().name)
        assertTrue(files.first().isVideo)
    }

    @Test
    fun repository_resolvesCanonicalIdentifierWhenLowercaseLookupReturnsDarkOrEmpty() = runBlocking {
        val caseSensitiveApi = object : com.example.data.api.ArchiveApiService {
            override suspend fun getMetadata(identifier: String): com.example.data.model.ArchiveMetadataResponse {
                return if (identifier == "Apollo11Audio") {
                    com.example.data.model.ArchiveMetadataResponse(
                        metadata = com.example.data.model.ArchiveItemMetadata(
                            identifier = "Apollo11Audio",
                            rawTitle = "Apollo 11 Audio"
                        ),
                        files = listOf(
                            com.example.data.model.ArchiveFileItem(name = "apollo_clip.mp3", format = "VBR MP3", size = 512000)
                        )
                    )
                } else {
                    com.example.data.model.ArchiveMetadataResponse(isDark = true)
                }
            }
        }
        val emptyBody = with(okhttp3.ResponseBody.Companion) { "".toResponseBody(null) }
        val fallbackApi = object : com.example.data.api.ArchiveFilesFallbackService {
            override suspend fun getMetadataFiles(identifier: String) =
                com.example.data.model.ArchiveFilesSubresourceResponse(result = emptyList())

            override suspend fun getFilesXml(identifier: String, xmlFileName: String) = emptyBody
            override suspend fun getDownloadDirectoryHtml(identifier: String) = emptyBody

            override suspend fun searchByIdentifier(
                query: String,
                fields: List<String>,
                rows: Int,
                output: String
            ): com.example.data.model.ArchiveSearchResponse {
                return com.example.data.model.ArchiveSearchResponse(
                    response = com.example.data.model.ArchiveSearchBody(
                        numFound = 1,
                        docs = listOf(
                            com.example.data.model.ArchiveSearchDoc(
                                identifier = "Apollo11Audio",
                                title = "Apollo 11 Audio"
                            )
                        )
                    )
                )
            }
        }

        val repo = com.example.data.repository.ArchiveRepository(caseSensitiveApi, fallbackApi)
        val result = repo.fetchMetadata("apollo11audio")
        assertTrue(result.isSuccess)
        val (metadata, files) = result.getOrThrow()
        assertEquals("Apollo11Audio", metadata.identifier)
        assertEquals(1, files.size)
        assertEquals("apollo_clip.mp3", files.first().name)
    }

    @Test
    fun sampleItems_useVerifiedPublicIdentifiersAndParserHandlesUnencodedQuery() {
        val repo = com.example.data.repository.ArchiveRepository()
        assertTrue(repo.sampleItems.any { it.identifier == "alicesadventur00carr" })
        assertTrue(repo.sampleItems.none { it.identifier == "alicesadventures1907carr" })

        val bracketedUrl = ArchiveUrlParser.validateInput("https://archive.org/details/Apollo11Audio?and[]=mediatype:audio")
        assertTrue(bracketedUrl.isValid)
        assertEquals("Apollo11Audio", bracketedUrl.identifier)
    }
}
