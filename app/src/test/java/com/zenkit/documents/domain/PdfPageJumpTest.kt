package com.zenkit.documents.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PdfPageJumpTest {

    @Test
    fun parsesValidPageNumbersToZeroBasedIndex() {
        assertEquals(0, PdfPageJump.parse("1", 10))
        assertEquals(4, PdfPageJump.parse("5", 10))
        assertEquals(9, PdfPageJump.parse("10", 10))
    }

    @Test
    fun trimsWhitespaceAndAcceptsFullWidthDigits() {
        assertEquals(2, PdfPageJump.parse("  3 ", 10))
        assertEquals(6, PdfPageJump.parse("７", 10))
        assertEquals(11, PdfPageJump.parse("１２", 20))
    }

    @Test
    fun rejectsOutOfRangePages() {
        assertNull(PdfPageJump.parse("0", 10))
        assertNull(PdfPageJump.parse("11", 10))
        assertNull(PdfPageJump.parse("99999999999999999999", 10))
    }

    @Test
    fun rejectsNonNumericAndEmptyInput() {
        assertNull(PdfPageJump.parse("", 10))
        assertNull(PdfPageJump.parse("   ", 10))
        assertNull(PdfPageJump.parse("abc", 10))
        assertNull(PdfPageJump.parse("3页", 10))
        assertNull(PdfPageJump.parse("-1", 10))
        assertNull(PdfPageJump.parse("1.5", 10))
        assertNull(PdfPageJump.parse("3/10", 10))
    }

    @Test
    fun rejectsAnyInputWhenDocumentHasNoPages() {
        assertNull(PdfPageJump.parse("1", 0))
        assertNull(PdfPageJump.parse("1", -3))
    }
}
