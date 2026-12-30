package com.zenkit.documents.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PdfPageTextTest {
    @Test
    fun pageOfReturnsTrimmedTextAndEmptyForMissingPages() {
        val pages = listOf("  第一页\n内容  ", "", "第三页")
        assertEquals("第一页\n内容", PdfPageText.pageOf(pages, 0))
        assertEquals("", PdfPageText.pageOf(pages, 1))
        assertEquals("", PdfPageText.pageOf(pages, 3))
        assertEquals("", PdfPageText.pageOf(pages, -1))
        assertEquals("", PdfPageText.pageOf(null, 0))
    }

    @Test
    fun clipboardTextCarriesTitleAndPageNumbers() {
        val text = PdfPageText.clipboardText("报告.pdf", pageIndex = 1, pageCount = 5, text = "  正文  ")
        assertEquals("《报告.pdf》第 2 页 / 共 5 页\n\n正文", text)
    }

    @Test
    fun clipboardTextReturnsEmptyForBlankPage() {
        assertEquals("", PdfPageText.clipboardText("报告.pdf", 0, 1, "   \n "))
    }

    @Test
    fun clipboardTextTruncatesLongPages() {
        val long = "字".repeat(PdfPageText.MAX_SHARE_CHARS + 50)
        val result = PdfPageText.clipboardText("长文.pdf", 0, 1, long)
        assertTrue(result.endsWith("…（内容过长，已截断）"))
        assertTrue(result.length < long.length)
    }
}
