package com.zenkit.documents.domain

import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals

class DocumentInfoTest {

    private val zone = ZoneId.of("Asia/Shanghai")

    private fun millis(y: Int, mo: Int, d: Int, h: Int, mi: Int, s: Int = 0): Long =
        LocalDateTime.of(y, mo, d, h, mi, s).atZone(zone).toInstant().toEpochMilli()

    @Test
    fun itemsListAllFieldsInOrder() {
        val entry = DocumentEntry(
            path = "/storage/emulated/0/Download/年度报告.pdf",
            name = "年度报告.pdf",
            size = 1_572_864L,
            modifiedAt = millis(2026, 12, 28, 15, 0, 9),
        )

        val items = DocumentInfo.items(
            entry = entry,
            root = "/storage/emulated/0",
            typeLabel = "PDF 文档",
            zone = zone,
        )

        assertEquals(
            listOf(
                DocumentInfoItem("文件名", "年度报告.pdf"),
                DocumentInfoItem("类型", "PDF 文档"),
                DocumentInfoItem("大小", "1.5 MB"),
                DocumentInfoItem("修改时间", "2026年12月28日 15:00:09"),
                DocumentInfoItem("位置", "内部存储 / Download"),
                DocumentInfoItem("完整路径", "/storage/emulated/0/Download/年度报告.pdf"),
            ),
            items,
        )
    }

    @Test
    fun unknownSizeAndTimeDegradeGracefully() {
        val entry = DocumentEntry(
            path = "/storage/emulated/0/notes/todo.md",
            name = "todo.md",
            size = 0L,
            modifiedAt = 0L,
        )

        val values = DocumentInfo.items(entry, "/storage/emulated/0", "Markdown", zone).associate { it.label to it.value }

        assertEquals("0 B", values["大小"])
        assertEquals("未知", values["修改时间"])
        assertEquals("内部存储 / notes", values["位置"])
        assertEquals("Markdown", values["类型"])
    }
}
