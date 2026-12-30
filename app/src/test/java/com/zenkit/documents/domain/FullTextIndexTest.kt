package com.zenkit.documents.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class FullTextIndexTest {
    private fun entry(path: String, text: String, size: Long = 100, modifiedAt: Long = 1) =
        FullTextEntry(path, size, modifiedAt, FullTextIndex.clip(text))

    @Test
    fun eligibleFiltersBySizeAndSupportedFormat() {
        assertTrue(FullTextIndex.eligible(DocumentEntry("/a/report.pdf", "report.pdf", 1024, 0)))
        assertTrue(FullTextIndex.eligible(DocumentEntry("/a/plan.docx", "plan.docx", 1024, 0)))
        assertTrue(FullTextIndex.eligible(DocumentEntry("/a/data.xlsx", "data.xlsx", 1024, 0)))
        assertTrue(FullTextIndex.eligible(DocumentEntry("/a/note.md", "note.md", 1024, 0)))
        assertTrue(FullTextIndex.eligible(DocumentEntry("/a/tiny.txt", "tiny.txt", 1, 0)))
        assertFalse(FullTextIndex.eligible(DocumentEntry("/a/big.txt", "big.txt", FullTextIndex.MAX_FILE_BYTES + 1, 0)))
        assertFalse(FullTextIndex.eligible(DocumentEntry("/a/empty.txt", "empty.txt", 0, 0)))
        assertFalse(FullTextIndex.eligible(DocumentEntry("/a/old.doc", "old.doc", 1024, 0)))
        assertFalse(FullTextIndex.eligible(DocumentEntry("/a/old.xls", "old.xls", 1024, 0)))
    }

    @Test
    fun clipCollapsesWhitespaceAndTruncates() {
        assertEquals("第一段 第二段 第三行", FullTextIndex.clip("  第一段\n\n第二段\t第三行  "))
        val long = "字".repeat(FullTextIndex.MAX_TEXT_CHARS + 10)
        assertEquals(FullTextIndex.MAX_TEXT_CHARS, FullTextIndex.clip(long).length)
    }

    @Test
    fun codecRoundTripsSpecialCharacters() {
        val entries = listOf(
            entry("/storage/a b.txt", "含\t制表符\n换行和\\反斜杠的内容"),
            entry("/storage/二.md", "第二篇 正文"),
        )
        assertEquals(entries, FullTextIndex.decode(FullTextIndex.encode(entries)))
        assertEquals(emptyList(), FullTextIndex.decode(""))
        assertEquals(emptyList(), FullTextIndex.decode("坏行\npath\t1\t2"))
    }

    @Test
    fun searchRequiresAllTokensAndBuildsSnippet() {
        val entries = listOf(
            entry("/a.pdf", "项目预算说明：本季度市场推广费用为十万元，详见附件。"),
            entry("/b.txt", "会议纪要 预算 待定"),
            entry("/c.txt", "只有市场推广内容"),
        )
        val hits = FullTextIndex.search(entries, "预算 推广")
        assertEquals(1, hits.size)
        assertEquals("/a.pdf", hits[0].path)
        assertTrue(hits[0].snippet.contains("预算"))
        assertTrue(hits[0].snippet.contains("推广"))
        assertTrue(FullTextIndex.search(entries, "预算", maxHits = 1).size == 1)
        assertEquals(emptyList(), FullTextIndex.search(entries, "   "))
        assertEquals(emptyList(), FullTextIndex.search(entries, "不存在"))
    }

    @Test
    fun isFreshComparesSizeAndModifiedTime() {
        val doc = DocumentEntry("/a.pdf", "a.pdf", 100, 5)
        assertTrue(FullTextIndex.isFresh(doc, entry("/a.pdf", "正文", size = 100, modifiedAt = 5)))
        assertFalse(FullTextIndex.isFresh(doc, entry("/a.pdf", "正文", size = 99, modifiedAt = 5)))
        assertFalse(FullTextIndex.isFresh(doc, entry("/a.pdf", "正文", size = 100, modifiedAt = 6)))
        assertFalse(FullTextIndex.isFresh(doc, null))
    }
}
