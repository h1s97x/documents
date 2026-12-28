package com.zenkit.documents.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DocumentPathTest {

    @Test
    fun normalizeAndNameAndParent() {
        assertEquals("/storage/emulated/0/Download", DocumentPath.normalize("/storage/emulated/0/Download/"))
        assertEquals("/storage/emulated/0", DocumentPath.normalize("/storage/emulated/0\\"))
        assertEquals("/", DocumentPath.normalize(""))
        assertEquals("报告.docx", DocumentPath.nameOf("/storage/emulated/0/Download/报告.docx"))
        assertEquals("/storage/emulated/0/Download", DocumentPath.parentOf("/storage/emulated/0/Download/报告.docx"))
        assertEquals("/", DocumentPath.parentOf("/a.txt"))
        assertEquals("", DocumentPath.parentOf("a.txt"))
    }

    @Test
    fun extensionRules() {
        assertEquals("pdf", DocumentPath.extensionOf("合同.PDF"))
        assertEquals("gz", DocumentPath.extensionOf("a.tar.gz"))
        assertEquals("", DocumentPath.extensionOf(".nomedia"))
        assertEquals("", DocumentPath.extensionOf("note."))
        assertEquals("", DocumentPath.extensionOf("README"))
        assertTrue(DocumentPath.isHiddenName(".cache"))
        assertFalse(DocumentPath.isHiddenName("docs"))
    }

    @Test
    fun locationLabelIsChineseAndRelativeToRoot() {
        val root = "/storage/emulated/0"
        assertEquals("内部存储", DocumentPath.locationLabel(root, "$root/报告.pdf"))
        assertEquals("内部存储 / Download", DocumentPath.locationLabel(root, "$root/Download/合同.pdf"))
        assertEquals("内部存储 / Documents/工作", DocumentPath.locationLabel(root, "$root/Documents/工作/a.docx"))
        assertEquals("/other/place", DocumentPath.locationLabel(root, "/other/place/a.txt"))
    }
}
