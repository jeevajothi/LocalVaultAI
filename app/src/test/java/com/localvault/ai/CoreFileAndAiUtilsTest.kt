package com.localvault.ai

import com.localvault.ai.data.model.FileCategory
import com.localvault.ai.data.model.formatBytes
import com.localvault.ai.data.storage.FileClassifier
import com.localvault.ai.data.storage.TextAndHashUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class CoreFileAndAiUtilsTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun categorizesCommonExtensionsAccurately() {
        assertEquals(FileCategory.DOCUMENTS, FileClassifier.categorize("pdf"))
        assertEquals(FileCategory.DOCUMENTS, FileClassifier.categorize("MD"))
        assertEquals(FileCategory.IMAGES, FileClassifier.categorize("heic"))
        assertEquals(FileCategory.VIDEO, FileClassifier.categorize("mkv"))
        assertEquals(FileCategory.AUDIO, FileClassifier.categorize("flac"))
        assertEquals(FileCategory.CODE, FileClassifier.categorize("kt"))
        assertEquals(FileCategory.ARCHIVES, FileClassifier.categorize("zip"))
        assertEquals(FileCategory.APKS, FileClassifier.categorize("apk"))
        assertEquals(FileCategory.OTHER, FileClassifier.categorize("bin"))
    }

    @Test
    fun blocksZipSlipTraversalPaths() {
        val dest = tempFolder.newFolder("extract")
        assertTrue(FileClassifier.isSafeZipEntryPath(dest, "docs/readme.txt"))
        assertTrue(FileClassifier.isSafeZipEntryPath(dest, "nested/sub/file.json"))
        assertFalse(FileClassifier.isSafeZipEntryPath(dest, "../evil.sh"))
        assertFalse(FileClassifier.isSafeZipEntryPath(dest, "a/../../outside.txt"))
    }

    @Test
    fun resolvesUniqueConflictFilenames() {
        val dir = tempFolder.newFolder("conflicts")
        File(dir, "report.pdf").writeText("v1")
        assertEquals("report (1).pdf", FileClassifier.resolveUniqueTarget(dir, "report.pdf").name)
        File(dir, "report (1).pdf").writeText("v2")
        assertEquals("report (2).pdf", FileClassifier.resolveUniqueTarget(dir, "report.pdf").name)
    }

    @Test
    fun computesIdenticalSha256ForIdenticalContent() {
        val a = tempFolder.newFile("a.txt").apply { writeText("LocalVault AI offline test payload") }
        val b = tempFolder.newFile("b.txt").apply { writeText("LocalVault AI offline test payload") }
        val c = tempFolder.newFile("c.txt").apply { writeText("Different payload") }

        val hashA = TextAndHashUtils.computeSha256(a)
        val hashB = TextAndHashUtils.computeSha256(b)
        val hashC = TextAndHashUtils.computeSha256(c)

        assertEquals(64, hashA.length)
        assertEquals(hashA, hashB)
        assertFalse(hashA == hashC)
    }

    @Test
    fun extractsDocxXmlTextOffline() {
        val docx = tempFolder.newFile("sample.docx")
        ZipOutputStream(FileOutputStream(docx)).use { zos ->
            zos.putNextEntry(ZipEntry("word/document.xml"))
            val xml = "<w:document><w:body><w:p><w:r><w:t>Hello LocalVault Offline</w:t></w:r></w:p></w:body></w:document>"
            zos.write(xml.toByteArray(Charsets.UTF_8))
            zos.closeEntry()
        }
        val text = TextAndHashUtils.extractText(docx)
        assertTrue(text.contains("Hello LocalVault Offline"))
    }

    @Test
    fun generatesExtractiveSummaryAndKeywords() {
        val sample = """
            LocalVault AI indexes all local Markdown, PDF, and DOCX documents directly on Android.
            It uses Google AI Edge LiteRT-LM for completely offline private inference without cloud uploads.
            Users can safely review every move, rename, or duplicate cleanup action before confirming.
            The built-in storage analyzer highlights oversized files and reclaims wasted space.
        """.trimIndent()
        val keywords = TextAndHashUtils.extractKeywords(sample, limit = 5)
        val summary = TextAndHashUtils.extractiveSummary(sample, maxSentences = 2)
        val snippet = TextAndHashUtils.buildSnippet(sample, listOf("litert-lm"))

        assertTrue(keywords.isNotEmpty())
        assertTrue(summary.contains("LocalVault"))
        assertTrue(snippet.contains("LiteRT-LM", ignoreCase = true))
    }

    @Test
    fun formatsBytesHumanReadably() {
        assertEquals("0 B", formatBytes(0))
        assertEquals("512 B", formatBytes(512))
        assertEquals("1 KB", formatBytes(1024))
        assertEquals("1.5 MB", formatBytes((1.5 * 1024 * 1024).toLong()))
        assertEquals("2 GB", formatBytes(2L * 1024 * 1024 * 1024))
    }
}
