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
}
