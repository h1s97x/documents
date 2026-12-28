package com.zenkit.documents.domain

import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals

class DocumentFormatterTest {

    @Test
    fun sizeUsesBinaryUnitsWithOneDecimal() {
        assertEquals("0 B", DocSizeFormat.format(0))
        assertEquals("0 B", DocSizeFormat.format(-1))
        assertEquals("512 B", DocSizeFormat.format(512))
        assertEquals("1023 B", DocSizeFormat.format(1023))
        assertEquals("1.0 KB", DocSizeFormat.format(1024))
        assertEquals("1.5 KB", DocSizeFormat.format(1536))
        assertEquals("2.3 MB", DocSizeFormat.format((2.3 * 1024 * 1024).toLong()))
        assertEquals("1.0 GB", DocSizeFormat.format(1024L * 1024 * 1024))
        assertEquals("1.5 TB", DocSizeFormat.format((1.5 * 1024 * 1024 * 1024 * 1024).toLong()))
    }

    private val zone = ZoneId.of("Asia/Shanghai")

    private fun millis(y: Int, mo: Int, d: Int, h: Int, mi: Int, s: Int = 0): Long =
        LocalDateTime.of(y, mo, d, h, mi, s).atZone(zone).toInstant().toEpochMilli()

    @Test
    fun relativeTimeLabels() {
        val now = millis(2026, 12, 28, 15, 0)
        assertEquals("今天 09:05", DocTimeFormat.format(millis(2026, 12, 28, 9, 5), now, zone))
        assertEquals("昨天 23:59", DocTimeFormat.format(millis(2026, 12, 27, 23, 59), now, zone))
        assertEquals("3月5日 08:00", DocTimeFormat.format(millis(2026, 3, 5, 8, 0), now, zone))
        assertEquals("2025年12月31日 23:00", DocTimeFormat.format(millis(2025, 12, 31, 23, 0), now, zone))
        assertEquals("未知", DocTimeFormat.format(0L, now, zone))
    }

    @Test
    fun fullFormatIncludesSeconds() {
        assertEquals("2026年12月28日 15:00:09", DocTimeFormat.formatFull(millis(2026, 12, 28, 15, 0, 9), zone))
        assertEquals("未知", DocTimeFormat.formatFull(0L, zone))
    }
}
