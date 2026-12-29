package com.zenkit.documents.domain

import kotlinx.coroutines.runBlocking
import java.nio.charset.Charset
import java.time.LocalDate
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PdfTextLayoutEdgeTest {
    @Test
    fun `wrap line clamps tiny limit and trims trailing spaces`() {
        assertEquals(listOf("ab", "cd", "ef"), PdfTextLayout.wrapLine("abcdef", 1))
        assertEquals(listOf("你", "好"), PdfTextLayout.wrapLine("你好", 2))
        assertEquals(listOf(""), PdfTextLayout.wrapLine("   ", 6))
        assertEquals(listOf("abc"), PdfTextLayout.wrapLine("abc ", 3))
        assertEquals(listOf("a", "b"), PdfTextLayout.wrapLine("a b", 2))
        assertEquals(listOf("aa", "bbb"), PdfTextLayout.wrapLine("aa bbb", 4))
    }

    @Test
    fun `paginate normalizes newlines and clamps page size`() {
        assertEquals(listOf(listOf("a", "b")), PdfTextLayout.paginate("a\rb", maxLinesPerPage = 5))
        assertEquals(listOf(listOf("a"), listOf("b")), PdfTextLayout.paginate("a\nb", maxLinesPerPage = 0))
        assertEquals(listOf(listOf("")), PdfTextLayout.paginate("\n\n\n", maxLinesPerPage = 3))
        assertEquals(
            listOf(listOf("x"), listOf("y"), listOf("z")),
            PdfTextLayout.paginate("x\ny\nz", maxLinesPerPage = 1),
        )
    }
}

class MarkdownPlainTextEdgeTest {
    @Test
    fun `keeps fenced code verbatim and drops fences and setext underlines`() {
        val md = "Title\n===\n~~~\n  code **raw**\n~~~\n# 标题\n#没空格"
        val plain = MarkdownPlainText.toPlainText(md)
        assertEquals("Title\n  code **raw**\n标题\n#没空格", plain)
    }

    @Test
    fun `handles nested quotes tables checklists and inline markers`() {
        val md = """
            > > 嵌套引用

            | 列A | 列B |
            | :--- | ---: |
            | 1 | 2 |

            - [X] 已完成
            1) 有序项
            *斜体* 与 __加粗__
            [^note]: 注释
            ***

            结尾
        """.trimIndent()
        val plain = MarkdownPlainText.toPlainText(md)
        assertEquals(
            "嵌套引用\n\n列A    列B\n1    2\n\n☐ 已完成\n有序项\n斜体 与 加粗\n注释\n\n结尾",
            plain,
        )
    }

    @Test
    fun `normalizes crlf and unwraps links images and inline code`() {
        val plain = MarkdownPlainText.toPlainText("![图](a.png) 和 [链接](b) `x=1`\r\n\r\n~~~py\r\n```inner\r\n~~~")
        assertEquals("图 和 链接 x=1\n\n```inner", plain)
    }
}

class DocumentDateGroupsEdgeTest {
    private val zone = ZoneId.of("Asia/Shanghai")

    private fun millis(y: Int, m: Int, d: Int, h: Int = 12): Long =
        LocalDate.of(y, m, d).atTime(h, 0).atZone(zone).toInstant().toEpochMilli()

    private fun doc(name: String, modifiedAt: Long) = DocumentEntry("/root/$name", name, 1L, modifiedAt)

    @Test
    fun `labels handle year and month boundaries and leap day`() {
        assertEquals("昨天", DocumentDateGroups.labelOf(LocalDate.of(2026, 2, 28), LocalDate.of(2026, 3, 1)))
        assertEquals("昨天", DocumentDateGroups.labelOf(LocalDate.of(2025, 12, 31), LocalDate.of(2026, 1, 1)))
        assertEquals("2025年12月30日", DocumentDateGroups.labelOf(LocalDate.of(2025, 12, 30), LocalDate.of(2026, 1, 1)))
        assertEquals("昨天", DocumentDateGroups.labelOf(LocalDate.of(2024, 2, 29), LocalDate.of(2024, 3, 1)))
        assertEquals("2月29日", DocumentDateGroups.labelOf(LocalDate.of(2024, 2, 29), LocalDate.of(2024, 3, 10)))
    }

    @Test
    fun `sorts groups newest first with unknown last and stable name order`() {
        val now = millis(2026, 12, 30)
        val docs = listOf(
            doc("b.txt", millis(2026, 12, 30, 9)),
            doc("A.txt", millis(2026, 12, 30, 9)),
            doc("newer.txt", millis(2026, 12, 30, 18)),
            doc("old.txt", millis(2025, 1, 2)),
            doc("zero.txt", 0L),
            doc("negative.txt", -5L),
        )
        val groups = DocumentDateGroups.group(docs, now, zone)
        assertEquals(listOf("2026-12-30", "2025-01-02", DocumentDateGroups.UNKNOWN_KEY), groups.map { it.key })
        assertEquals(listOf("newer.txt", "A.txt", "b.txt"), groups[0].documents.map { it.name })
        assertEquals(listOf("old.txt"), groups[1].documents.map { it.name })
        assertEquals(listOf("zero.txt", "negative.txt"), groups[2].documents.map { it.name })
        assertEquals("今天", groups[0].label)
        assertEquals("今天 | 3项", DocumentDateGroups.headerText(groups[0]))
        assertEquals(DocumentDateGroups.UNKNOWN_LABEL, groups[2].label)
        assertTrue(DocumentDateGroups.group(emptyList(), now, zone).isEmpty())
    }
}

class DocumentNamingEdgeTest {
    @Test
    fun `sanitizes control chars and caps name length`() {
        assertEquals("a b", DocumentNaming.sanitizeFileName("a\u0001b"))
        assertEquals("未命名", DocumentNaming.sanitizeFileName("..."))
        assertEquals("未命名", DocumentNaming.sanitizeFileName("\u0007  "))
        assertEquals(120, DocumentNaming.sanitizeFileName("a".repeat(200)).length)
        assertEquals("a...b", DocumentNaming.sanitizeFileName("a...b"))
    }

    @Test
    fun `keeps extension when truncating long file names`() {
        val longPdf = DocumentNaming.sanitizeFileName("a".repeat(140) + ".pdf")
        assertEquals(120, longPdf.length)
        assertEquals("a".repeat(116) + ".pdf", longPdf)
        assertEquals("pdf", DocumentPath.extensionOf(longPdf))
        // 极端超长「扩展名」不按扩展名保留，整串截断
        val weird = DocumentNaming.sanitizeFileName("b".repeat(130) + "." + "c".repeat(30))
        assertEquals(120, weird.length)
        assertEquals("b".repeat(120), weird)
        // 文本文件名保留扩展名：不会把 .txt 截掉后再补一个 .txt
        assertEquals("a".repeat(116) + ".txt", DocumentNaming.ensureTextFileName("a".repeat(140) + ".txt"))
    }

    @Test
    fun `text and pdf names handle blank and dotted inputs`() {
        assertEquals("新建文本.txt", DocumentNaming.ensureTextFileName("   "))
        assertEquals("a (1).txt", DocumentNaming.ensureTextFileName("a (1)"))
        assertEquals("未命名.pdf", DocumentNaming.pdfFileNameFor("   "))
        assertEquals("report.tar.pdf", DocumentNaming.pdfFileNameFor("report.tar.gz"))
        assertEquals(".hidden", DocumentNaming.stripExtension(".hidden"))
        assertEquals("a.b", DocumentNaming.stripExtension("a.b.c"))
        assertEquals("noext", DocumentNaming.stripExtension("noext"))
    }

    @Test
    fun `unique name handles no extension uppercase and dotted stems`() {
        assertEquals("README (1)", DocumentNaming.uniqueName("README", listOf("readme")))
        assertEquals("a (1).txt", DocumentNaming.uniqueName("a.TXT", listOf("a.txt")))
        assertEquals("a (2).txt", DocumentNaming.uniqueName("a.TXT", listOf("a.txt", "A (1).txt")))
        assertEquals("report (1).pdf", DocumentNaming.uniqueName("report.pdf", listOf("REPORT.PDF")))
        assertEquals("报告 (2).pdf", DocumentNaming.uniqueName("报告.pdf", listOf("报告.pdf", "报告 (1).pdf")))
        assertFalse(DocumentNaming.isInside("/storage/emulated/0/Documents/我的文档2/a.txt", DocumentNaming.appDir("/storage/emulated/0")))
    }
}

class SearchHighlighterMatchConsistencyTest {
    private fun marked(name: String, query: String): String =
        SearchHighlighter.segments(name, query).filter { it.highlighted }.joinToString("") { it.text }

    @Test
    fun `incomplete fuzzy subsequence is not highlighted`() {
        assertEquals("", marked("annual.pdf", "az"))
        assertEquals("", marked("annual.pdf", "alz"))
        assertEquals("arp", marked("annual_report.pdf", "arp"))
        // 与 DocumentSearch 的匹配结果一致：不匹配的查询不高亮任何字符
        val name = "ProjectPlan_2026.docx"
        for (query in listOf("pp26", "p26", "z9", "plan 26", "pln9", "2026")) {
            assertEquals(DocumentSearch.matches(name, query), marked(name, query).isNotEmpty(), "query=$query")
        }
    }
}

class EncodingDetectorEdgeTest {
    @Test
    fun `normalizes lone cr and truncates to zero or negative chars`() {
        assertEquals("a\nb", EncodingDetector.decode("a\rb".toByteArray(Charsets.UTF_8)).text)
        for (limit in listOf(0, -1)) {
            val doc = EncodingDetector.decode("abc".toByteArray(Charsets.UTF_8), maxChars = limit)
            assertEquals("", doc.text, "maxChars=$limit")
            assertTrue(doc.truncated, "maxChars=$limit")
        }
    }

    @Test
    fun `decodes utf16be without bom and handles bom only files`() {
        val be = "Hi there".toByteArray(Charset.forName("UTF-16BE"))
        assertEquals(TextEncoding.UTF_16_BE, EncodingDetector.detect(be))
        assertEquals("Hi there", EncodingDetector.decode(be).text)

        val bomOnly = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())
        val doc = EncodingDetector.decode(bomOnly)
        assertEquals(TextEncoding.UTF_8, doc.encoding)
        assertEquals("", doc.text)
        assertFalse(doc.truncated)

        val le = EncodingDetector.decode(byteArrayOf(0xFF.toByte(), 0xFE.toByte()))
        assertEquals(TextEncoding.UTF_16_LE, le.encoding)
        assertEquals("", le.text)
    }
}

class RecentAndPositionListEdgeTest {
    @Test
    fun `record clamps non positive limits and ignores empty path`() {
        val entries = listOf(RecentEntry("/a.txt", 1L), RecentEntry("/b.txt", 2L))
        assertEquals(listOf(RecentEntry("/c.txt", 3L)), RecentList.record(entries, "/c.txt", now = 3L, limit = -2))
        assertEquals(listOf(entries[0]), RecentList.record(entries, "", now = 3L, limit = -2))
        assertEquals(emptyList(), RecentList.record(emptyList(), "", now = 3L, limit = 5))

        val positions = listOf(ReadingPosition("/a.pdf", page = 2), ReadingPosition("/b.txt", scroll = 100))
        assertEquals(
            listOf(ReadingPosition("/c.pdf", page = 1)),
            ReadingPositionList.record(positions, ReadingPosition("/c.pdf", page = 1), limit = 0),
        )
        assertEquals(
            listOf(positions[0]),
            ReadingPositionList.record(positions, ReadingPosition("", page = 1), limit = -1),
        )
        assertEquals(
            listOf(positions[1]),
            ReadingPositionList.record(positions, ReadingPosition("/a.pdf", page = 0, scroll = 0), limit = 5),
        )
    }
}

private class ThrowingFileSystem : DocumentFileSystem {
    override fun list(dir: String): List<FileNode> = throw IllegalStateException("无法读取 $dir")
}

class DocumentScannerEdgeTest {
    @Test
    fun `unreadable root yields empty index without throwing`() = runBlocking {
        val index = DocumentScanner(ThrowingFileSystem()).scan("/storage/emulated/0")
        assertTrue(index.documents.isEmpty())
        assertFalse(index.truncated)
        assertEquals(0, index.visitedCount)
    }
}
