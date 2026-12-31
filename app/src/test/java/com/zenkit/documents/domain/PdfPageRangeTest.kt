package com.zenkit.documents.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class PdfPageRangeTest {

    @Test
    fun parsesSingleAndRangePagesInInputOrder() {
        val result = PdfPageRange.parse("1-3, 5, 7-9", totalPages = 10)
        val success = assertIs<PdfRangeResult.Success>(result)
        assertEquals(listOf("1-3", "5", "7-9"), success.segments.map { it.label })
        assertEquals(listOf(0, 1, 2), success.segments[0].pages)
        assertEquals(listOf(4), success.segments[1].pages)
        assertEquals(listOf(6, 7, 8), success.segments[2].pages)
        assertEquals(1, success.segments[0].first)
        assertEquals(3, success.segments[0].last)
    }

    @Test
    fun acceptsFullWidthDigitsAndChinesePunctuation() {
        val result = PdfPageRange.parse("１～３，５、７至９", totalPages = 9)
        val success = assertIs<PdfRangeResult.Success>(result)
        assertEquals(listOf("1-3", "5", "7-9"), success.segments.map { it.label })
        assertEquals(listOf(0, 1, 2, 4, 6, 7, 8), success.segments.flatMap { it.pages })
    }

    @Test
    fun acceptsAllPageWhenRangeCoversWholeDocument() {
        val result = PdfPageRange.parse("1-4", totalPages = 4)
        val success = assertIs<PdfRangeResult.Success>(result)
        assertEquals(listOf(0, 1, 2, 3), success.segments.single().pages)
        assertEquals(4, PdfPageRange.allPages(4).flatMap { it.pages }.size)
    }

    @Test
    fun rejectsBlankAndEmptyItemsWithChineseHints() {
        val blank = assertIs<PdfRangeResult.Failure>(PdfPageRange.parse("  ", totalPages = 5))
        assertTrue(blank.message.contains("页码范围"))
        val empty = assertIs<PdfRangeResult.Failure>(PdfPageRange.parse("1,,3", totalPages = 5))
        assertTrue(empty.message.contains("空项"))
        val trailing = assertIs<PdfRangeResult.Failure>(PdfPageRange.parse("1,", totalPages = 5))
        assertTrue(trailing.message.contains("空项"))
    }

    @Test
    fun rejectsNonNumericAndMalformedTokens() {
        val letters = assertIs<PdfRangeResult.Failure>(PdfPageRange.parse("1-a", totalPages = 5))
        assertTrue(letters.message.contains("不是数字"))
        val multi = assertIs<PdfRangeResult.Failure>(PdfPageRange.parse("1-2-3", totalPages = 5))
        assertTrue(multi.message.contains("无法识别"))
        val dangling = assertIs<PdfRangeResult.Failure>(PdfPageRange.parse("1-", totalPages = 5))
        assertTrue(dangling.message.contains("无法识别"))
    }

    @Test
    fun rejectsReversedZeroAndOutOfRangePages() {
        val reversed = assertIs<PdfRangeResult.Failure>(PdfPageRange.parse("5-3", totalPages = 10))
        assertTrue(reversed.message.contains("起始页不能大于结束页"))
        val zero = assertIs<PdfRangeResult.Failure>(PdfPageRange.parse("0-2", totalPages = 10))
        assertTrue(zero.message.contains("从 1 开始"))
        val tooLarge = assertIs<PdfRangeResult.Failure>(PdfPageRange.parse("1-11", totalPages = 10))
        assertTrue(tooLarge.message.contains("超出范围"))
        assertTrue(tooLarge.message.contains("共 10 页"))
        val noPages = assertIs<PdfRangeResult.Failure>(PdfPageRange.parse("1", totalPages = 0))
        assertTrue(noPages.message.contains("没有页面"))
    }

    @Test
    fun rejectsDuplicatePagesAcrossSegments() {
        val duplicate = assertIs<PdfRangeResult.Failure>(PdfPageRange.parse("1-3,2-4", totalPages = 10))
        assertTrue(duplicate.message.contains("第 2 页重复"))
        val repeatedSingle = assertIs<PdfRangeResult.Failure>(PdfPageRange.parse("5,5", totalPages = 10))
        assertTrue(repeatedSingle.message.contains("第 5 页重复"))
    }
}
