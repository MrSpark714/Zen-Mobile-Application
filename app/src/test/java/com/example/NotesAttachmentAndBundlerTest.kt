package com.example

import com.example.model.FileAttachment
import com.example.model.Note
import com.example.model.NoteFolder
import com.example.model.ZenBackupPayload
import com.example.util.AttachmentHelper
import com.example.util.BackupHelper
import com.example.util.FolderShareBundler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.nio.charset.StandardCharsets
import java.util.zip.ZipFile

/**
 * Pure JVM tests verifying core invariants for ZEN Notes folders, SAF attachments,
 * flat single-folder WhatsApp ZIP bundling, collision suffixing, study briefs,
 * and cross-device metadata ghost backup/restore.
 */
class NotesAttachmentAndBundlerTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun scopeKey_preventsDuplicatesInSameScope_allowsAcrossDifferentScopes() {
        val rawA = "content://com.android.externalstorage.documents/document/primary%3ADocs%2Flec1.pdf"
        val rawB = "CONTENT://COM.ANDROID.EXTERNALSTORAGE.DOCUMENTS/document/primary%3ADocs%2Flec1.pdf/#page=1"
        assertEquals(
            FileAttachment.normalizeUriString(rawA),
            FileAttachment.normalizeUriString(rawB)
        )

        val folder1Scope = FileAttachment.buildScopeKey(null, 1)
        val folder2Scope = FileAttachment.buildScopeKey(null, 2)
        val note5Scope = FileAttachment.buildScopeKey(5, 1)
        val rootScope = FileAttachment.buildScopeKey(null, null)

        assertEquals("folder:1", folder1Scope)
        assertEquals("folder:2", folder2Scope)
        assertEquals("note:5", note5Scope)
        assertEquals("root", rootScope)
        assertNotEquals(folder1Scope, folder2Scope)
        assertNotEquals(folder1Scope, note5Scope)
    }

    @Test
    fun flatFileName_deterministicCollisionSuffixing() {
        val used = mutableSetOf<String>()
        assertEquals("lecture_1.pdf", AttachmentHelper.buildUniqueFlatFileName("lecture_1.pdf", used))
        assertEquals("lecture_1 (2).pdf", AttachmentHelper.buildUniqueFlatFileName("lecture_1.pdf", used))
        assertEquals("LECTURE_1 (3).PDF", AttachmentHelper.buildUniqueFlatFileName("LECTURE_1.PDF", used))
        assertEquals("notes_readme", AttachmentHelper.buildUniqueFlatFileName("notes_readme", used))
        assertEquals("notes_readme (2)", AttachmentHelper.buildUniqueFlatFileName("notes_readme", used))
    }

    @Test
    fun classifyExtension_detectsSupportedTypes() {
        assertEquals(FileAttachment.EXT_PDF, AttachmentHelper.classifyExtension("syllabus.pdf", null))
        assertEquals(FileAttachment.EXT_DOCX, AttachmentHelper.classifyExtension("lab4.docx", null))
        assertEquals(FileAttachment.EXT_DOC, AttachmentHelper.classifyExtension("old.doc", null))
        assertEquals(FileAttachment.EXT_TXT, AttachmentHelper.classifyExtension("summary.txt", null))
        assertEquals(FileAttachment.EXT_IMG, AttachmentHelper.classifyExtension("diagram.png", null))
        assertEquals(
            FileAttachment.EXT_PDF,
            AttachmentHelper.classifyExtension("download_123", "application/pdf")
        )
    }

    @Test
    fun flatZipBundle_containsRootSummaryManifestCollisionsAndSkipsUnlinked() {
        val zipFile = tempFolder.newFile("ca_bundle.zip")

        val note = Note(
            1,
            "Cache Mapping",
            "<p>Direct mapped vs set associative.</p>",
            1_700_000_000_000L,
            true,
            "",
            "",
            10,
            "Computer Architecture",
            "Lecture"
        )
        val att1 = FileAttachment(
            1, null, 10, "content://doc/1", "content://doc/1", "folder:10",
            "lecture_1.pdf", "application/pdf", "pdf", 120L,
            "Computer Architecture", "Lecture", "#cache", FileAttachment.LINK_STATUS_OK, 100L
        )
        val att2 = FileAttachment(
            2, null, 10, "content://doc/2", "content://doc/2", "folder:10",
            "lecture_1.pdf", "application/pdf", "pdf", 220L,
            "Computer Architecture", "Lab", "#cache", FileAttachment.LINK_STATUS_OK, 101L
        )
        val attBroken = FileAttachment(
            3, null, 10, "content://doc/missing", "content://doc/missing", "folder:10",
            "Past_Paper_Mid_2025.pdf", "application/pdf", "pdf", 500L,
            "Computer Architecture", "Past Paper", "#midterm", FileAttachment.LINK_STATUS_NEEDS_RELINK, 102L
        )

        val preFlight = FolderShareBundler.preFlightSummary(listOf(note), listOf(att1, att2, attBroken))
        assertEquals(1, preFlight.noteCount)
        assertEquals(2, preFlight.readyFileCount)
        assertEquals(1, preFlight.unlinkedSkippedCount)
        assertEquals(340L, preFlight.totalEstimatedBytes)

        val result = FolderShareBundler.buildFlatZipToFile(
            zipFile,
            "Computer Architecture (CS-5th-A)",
            "Computer Architecture",
            listOf(note),
            listOf(att1, att2, attBroken),
            { att ->
                ByteArrayInputStream(("PAYLOAD_" + att.id).toByteArray(StandardCharsets.UTF_8))
            },
            null,
            null
        )

        assertEquals(2, result.bundledFileCount)
        assertEquals(1, result.skippedFiles.size)
        assertTrue(result.skippedFiles[0].contains("Past_Paper_Mid_2025.pdf"))

        ZipFile(zipFile).use { zf ->
            val entryNames = zf.entries().asSequence().map { it.name }.toSet()
            // Strictly flat root: zero nested directories!
            entryNames.forEach { name -> assertFalse("Nested path found: $name", name.contains("/")) }

            assertTrue(entryNames.contains("lecture_1.pdf"))
            assertTrue(entryNames.contains("lecture_1 (2).pdf"))
            assertTrue(entryNames.contains("notes_summary.md"))
            assertTrue(entryNames.contains("manifest.json"))
            assertFalse(entryNames.contains("Past_Paper_Mid_2025.pdf"))

            val summary = zf.getInputStream(zf.getEntry("notes_summary.md")).bufferedReader().readText()
            assertTrue(summary.contains("Cache Mapping"))
            assertTrue(summary.contains("lecture_1 (2).pdf"))
            assertTrue(summary.contains("Past_Paper_Mid_2025.pdf"))

            val manifest = zf.getInputStream(zf.getEntry("manifest.json")).bufferedReader().readText()
            assertTrue(manifest.contains("flat_single_folder_zip_v1"))
            assertTrue(manifest.contains("SKIPPED_NEEDS_RELINK"))
            assertTrue(manifest.contains("#cache"))
        }
    }

    @Test
    fun backupRoundTrip_preservesFoldersNotesAndAttachmentGhosts() {
        val folder = NoteFolder(10, "Computer Architecture", null, "CS-5th-A", 0, 1000L)
        val note = Note(
            5, "Lecture 08", "TAG bits formula", 2000L, true, "", "", 10,
            "Computer Architecture", "Lecture"
        )
        val ghost = FileAttachment(
            7, 5, 10, "content://com.android.providers.downloads.documents/document/99",
            "", "", "midterm_2025.pdf", "application/pdf", "pdf", 1024L,
            "Computer Architecture", "Past Paper", "#mid", FileAttachment.LINK_STATUS_NEEDS_RELINK, 3000L
        )

        val payload = ZenBackupPayload(
            ZenBackupPayload.TYPE_FULL,
            listOf(note),
            emptyList(),
            emptyList(),
            emptyList(),
            listOf(folder),
            listOf(ghost)
        )

        val json = BackupHelper.serialize(payload)
        val parsed = BackupHelper.deserialize(json)

        assertEquals(1, parsed.noteFolders.size)
        assertEquals("Computer Architecture", parsed.noteFolders[0].name)
        assertEquals("CS-5th-A", parsed.noteFolders[0].semesterTag)
        assertEquals(1, parsed.notes.size)
        assertEquals(Integer.valueOf(10), parsed.notes[0].folderId)
        assertEquals(1, parsed.fileAttachments.size)
        assertEquals("midterm_2025.pdf", parsed.fileAttachments[0].displayName)
        assertTrue(parsed.fileAttachments[0].isNeedsRelink)
        assertEquals("note:5", parsed.fileAttachments[0].scopeKey)
    }

    @Test
    fun studyBriefMarkdown_includesNotesAttachmentsAndUnlinkedStatus() {
        val folder = NoteFolder(1, "Computer Architecture", null, "CS-5th-A", 0, 1000L)
        val note = Note(1, "Cache Memory", "Direct mapping vs Set associative", 2000L, true, "", "", 1, "CA", "Lecture")
        val att = FileAttachment(
            1, 1, 1, "content://x/1", "content://x/1", "note:1",
            "Past_Paper.pdf", "application/pdf", "pdf", 2048L,
            "CA", "Reference", "#exam", FileAttachment.LINK_STATUS_NEEDS_RELINK, 3000L
        )
        val brief = AttachmentHelper.buildStudyBriefMarkdown(folder, null, listOf(note), listOf(att))
        assertTrue(brief.contains("# Computer Architecture (CS-5th-A)"))
        assertTrue(brief.contains("Cache Memory [PINNED]"))
        assertTrue(brief.contains("Past_Paper.pdf"))
        assertTrue(brief.contains("UNLINKED / NEEDS RELINK"))
    }
}
