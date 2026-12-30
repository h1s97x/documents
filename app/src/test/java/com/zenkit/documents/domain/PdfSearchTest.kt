package com.zenkit.documents.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PdfSearchTest {

    @Test
    fun normalizeCollapsesAllWhitespace() {
        assertEquals("你好 世界 再见", PdfSearch.normalize("  你好\t\t世界\u3000再见 \n"))
        assertEquals("", PdfSearch.normalize(" \n\t "))
    }

    @Test
    fun findsCaseInsensitiveHitsAcrossPages() {
        val pages = listOf(
            "第一页没有关键词",
            "Hello World, hello again",
            "第三页 hello",
        )
        val hits = PdfSearch.search(pages, "HELLO")
        assertEquals(listOf(1, 1, 2), hits.map { it.pageIndex })
        assertTrue(hits[0].snippet.contains("Hello"))
        assertTrue(hits[1].snippet.contains("hello"))
        assertEquals("第三页 hello", hits[2].snippet)
    }

    @Test
    fun returnsEveryHitWithContextAndEllipsis() {
        val longPrefix = "甲".repeat(60)
        val longSuffix = "乙".repeat(60)
        val pages = listOf(
            "$longPrefix 关键内容 关键词 后文 $longSuffix",
            "重复 关键词 中间 关键词 again",
        )
        val hits = PdfSearch.search(pages, "关键词", radius = 10)
        assertEquals(3, hits.size)
        assertEquals(listOf(0, 1, 1), hits.map { it.pageIndex })
        assertTrue(hits[0].snippet.startsWith("…"))
        assertTrue(hits[0].snippet.endsWith("…"))
        assertTrue(hits.all { it.snippet.contains("关键词") })
        assertEquals("重复 关键词 中间 关键词 ag…", hits[1].snippet)
        assertEquals("重复 关键词 中间 关键词 again", hits[2].snippet)
    }

    @Test
    fun repeatedHitStartsAfterPreviousMatchWithoutOverlap() {
        val hits = PdfSearch.search(listOf("aaa aaa aaa"), "aa", radius = 1)
        assertEquals(3, hits.size)
        assertEquals(listOf("aaa…", "…aaa…", "…aaa"), hits.map { it.snippet })
    }

    @Test
    fun maxHitsStopsWithinSamePage() {
        val pages = listOf("关键词 关键词 关键词", "关键词")
        val hits = PdfSearch.search(pages, "关键词", maxHits = 2, radius = 0)
        assertEquals(2, hits.size)
        assertEquals(listOf(0, 0), hits.map { it.pageIndex })
        assertEquals(listOf("关键词…", "…关键词…"), hits.map { it.snippet })
    }

    @Test
    fun matchesChineseWithFullWidthSpaceQuery() {
        val pages = listOf("近日 天气 不错，适合出行。")
        val hits = PdfSearch.search(pages, "近日\u3000天气")
        assertEquals(1, hits.size)
        assertEquals(0, hits[0].pageIndex)
    }

    @Test
    fun blankOrMissingQueryReturnsEmpty() {
        val pages = listOf("anything")
        assertTrue(PdfSearch.search(pages, "").isEmpty())
        assertTrue(PdfSearch.search(pages, "   ").isEmpty())
        assertTrue(PdfSearch.search(pages, "不存在").isEmpty())
        assertTrue(PdfSearch.search(emptyList(), "anything").isEmpty())
    }

    @Test
    fun respectsMaxHits() {
        val pages = List(10) { "第 $it 页 关键词" }
        val hits = PdfSearch.search(pages, "关键词", maxHits = 3)
        assertEquals(3, hits.size)
        assertEquals(listOf(0, 1, 2), hits.map { it.pageIndex })
        assertTrue(PdfSearch.search(pages, "关键词", maxHits = 0).isEmpty())
    }
}
