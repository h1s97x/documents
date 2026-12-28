package com.zenkit.documents.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DocumentSearchTest {

    private fun doc(name: String, size: Long = 1L, modifiedAt: Long = 0L, path: String = "/storage/emulated/0/$name") =
        DocumentEntry(path = path, name = name, size = size, modifiedAt = modifiedAt)

    @Test
    fun tokensSplitOnWhitespaceAndLowercase() {
        assertEquals(listOf("周报", "2026", ".pdf"), DocumentSearch.tokens("  周报   2026\u3000.PDF "))
        assertTrue(DocumentSearch.tokens("   ").isEmpty())
    }

    @Test
    fun matchesAllTokensIgnoringCase() {
        assertTrue(DocumentSearch.matches("2026年周报.PDF", "周报 pdf"))
        assertFalse(DocumentSearch.matches("2026年周报.PDF", "月报"))
        assertTrue(DocumentSearch.matches("anything.txt", ""))
        assertTrue(DocumentSearch.matches("anything.txt", "   "))
    }

    @Test
    fun filterKeepsOrderAndReturnsAllForBlankQuery() {
        val docs = listOf(doc("合同.pdf"), doc("周报.docx"), doc("合同附件.pdf"))
        assertEquals(listOf("合同.pdf", "合同附件.pdf"), DocumentSearch.filter(docs, "合同").map { it.name })
        assertEquals(docs, DocumentSearch.filter(docs, " "))
        assertTrue(DocumentSearch.filter(docs, "不存在").isEmpty())
    }
}
