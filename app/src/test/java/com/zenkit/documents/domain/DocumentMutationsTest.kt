package com.zenkit.documents.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class DocumentMutationsTest {
    @Test
    fun renamedNameSanitizesAndKeepsOldExtension() {
        val keep = DocumentMutations.renamedName("报告.pdf", "  年度总结  ")
        assertEquals("年度总结.pdf", assertIs<DocumentMutations.RenameCheck.Ok>(keep).name)
        val explicit = DocumentMutations.renamedName("报告.pdf", "总结.md")
        assertEquals("总结.md", assertIs<DocumentMutations.RenameCheck.Ok>(explicit).name)
        val illegal = DocumentMutations.renamedName("notes.txt", "a/b:c")
        assertEquals("a_b_c.txt", assertIs<DocumentMutations.RenameCheck.Ok>(illegal).name)
        val noExt = DocumentMutations.renamedName("README", "说明")
        assertEquals("说明", assertIs<DocumentMutations.RenameCheck.Ok>(noExt).name)
    }

    @Test
    fun renamedNameRejectsBlankUnsafeAndUnchanged() {
        assertIs<DocumentMutations.RenameCheck.Invalid>(DocumentMutations.renamedName("a.txt", "   "))
        assertIs<DocumentMutations.RenameCheck.Invalid>(DocumentMutations.renamedName("a.txt", ".."))
        assertIs<DocumentMutations.RenameCheck.Invalid>(DocumentMutations.renamedName("a.txt", "a.txt"))
        assertIs<DocumentMutations.RenameCheck.Invalid>(DocumentMutations.renamedName("a.txt", "a"))
    }

    @Test
    fun renameOnlyAllowedInsideAppDirectory() {
        val root = "/storage/emulated/0"
        val appDir = DocumentNaming.appDir(root)
        assertTrue(DocumentMutations.canRename("$appDir/草稿.txt", root))
        assertFalse(DocumentMutations.canRename("$root/Download/report.pdf", root))
        assertFalse(DocumentMutations.canRename("$appDir/.hidden", root))
    }

    @Test
    fun moveToAppDirAllowedOnlyForExternalFiles() {
        val root = "/storage/emulated/0"
        val appDir = DocumentNaming.appDir(root)
        assertTrue(DocumentMutations.canMoveToAppDir("$root/Download/report.pdf", root))
        assertFalse(DocumentMutations.canMoveToAppDir("$appDir/草稿.txt", root))
        assertFalse(DocumentMutations.canMoveToAppDir("$root/Download/.hidden", root))
    }
}
