package com.zenkit.documents.domain

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneOffset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TypeCategoryTest {
    private fun entry(name: String, size: Long = 1L, modifiedAt: Long = 1L) =
        DocumentEntry("/root/$name", name, size, modifiedAt)

    @Test
    fun `maps extensions to type chips`() {
        assertEquals(TypeCategory.DOC, TypeCategory.ofExtension("docx"))
        assertEquals(TypeCategory.DOC, TypeCategory.ofExtension("RTF"))
        assertEquals(TypeCategory.DOC, TypeCategory.ofExtension("odt"))
        assertEquals(TypeCategory.XLS, TypeCategory.ofExtension("xlsx"))
        assertEquals(TypeCategory.XLS, TypeCategory.ofExtension("ods"))
        assertEquals(TypeCategory.PPT, TypeCategory.ofExtension("pptx"))
        assertEquals(TypeCategory.PPT, TypeCategory.ofExtension("odp"))
        assertEquals(TypeCategory.PDF, TypeCategory.ofExtension("pdf"))
        assertEquals(TypeCategory.TXT, TypeCategory.ofExtension("txt"))
        assertEquals(TypeCategory.TXT, TypeCategory.ofExtension("md"))
        assertEquals(TypeCategory.TXT, TypeCategory.ofExtension("log"))
        assertEquals(TypeCategory.OTHER, TypeCategory.ofExtension("epub"))
        assertEquals(TypeCategory.OTHER, TypeCategory.ofExtension("bin"))
        assertEquals(TypeCategory.IMAGE, TypeCategory.ofExtension("png"))
        assertEquals(TypeCategory.IMAGE, TypeCategory.ofExtension("JPG"))
        assertEquals(TypeCategory.IMAGE, TypeCategory.ofExtension("webp"))
    }

    @Test
    fun `available lists all plus present types in fixed order`() {
        val docs = listOf(
            entry("a.pdf"),
            entry("b.docx"),
            entry("c.txt"),
            entry("d.epub"),
        )
        assertEquals(
            listOf(TypeCategory.ALL, TypeCategory.DOC, TypeCategory.PDF, TypeCategory.TXT, TypeCategory.OTHER),
            TypeCategory.available(docs),
        )
        assertEquals(listOf(TypeCategory.ALL), TypeCategory.available(emptyList()))
        assertEquals(
            listOf(TypeCategory.ALL, TypeCategory.PDF, TypeCategory.IMAGE),
            TypeCategory.available(listOf(entry("a.pdf"), entry("导出_1.png"))),
        )
    }

    @Test
    fun `filter keeps only matching category`() {
        val docs = listOf(entry("a.pdf"), entry("b.docx"), entry("c.md"))
        assertEquals(docs, TypeCategory.filter(docs, TypeCategory.ALL))
        assertEquals(listOf(docs[1]), TypeCategory.filter(docs, TypeCategory.DOC))
        assertEquals(listOf(docs[2]), TypeCategory.filter(docs, TypeCategory.TXT))
        assertTrue(TypeCategory.filter(docs, TypeCategory.XLS).isEmpty())
        assertTrue(TypeCategory.matches(docs[0], TypeCategory.PDF))
        assertFalse(TypeCategory.matches(docs[0], TypeCategory.DOC))
    }
}

class DocumentDateGroupsTest {
    private val zone = ZoneOffset.UTC

    private fun millis(y: Int, m: Int, d: Int, h: Int = 12): Long =
        LocalDateTime.of(y, m, d, h, 0).toInstant(ZoneOffset.UTC).toEpochMilli()

    private fun entry(name: String, modifiedAt: Long) = DocumentEntry("/root/$name", name, 10L, modifiedAt)

    @Test
    fun `groups by local date with today yesterday and monthday labels`() {
        val now = millis(2026, 12, 29, 10)
        val docs = listOf(
            entry("old.pdf", millis(2025, 1, 2)),
            entry("dec10-b.txt", millis(2026, 12, 10, 9)),
            entry("dec10-a.txt", millis(2026, 12, 10, 8)),
            entry("yesterday.docx", millis(2026, 12, 28)),
            entry("today.md", millis(2026, 12, 29, 9)),
            entry("unknown.txt", 0L),
        )
        val groups = DocumentDateGroups.group(docs, now, zone)
        assertEquals(
            listOf("2026-12-29", "2026-12-28", "2026-12-10", "2025-01-02", DocumentDateGroups.UNKNOWN_KEY),
            groups.map { it.key },
        )
        assertEquals(listOf("今天", "昨天", "12月10日", "2025年1月2日", "未知日期"), groups.map { it.label })
        // 组内按修改时间倒序
        assertEquals(listOf("dec10-b.txt", "dec10-a.txt"), groups[2].documents.map { it.name })
        assertEquals("12月10日 | 2项", DocumentDateGroups.headerText(groups[2]))
        assertEquals("今天 | 1项", DocumentDateGroups.headerText(groups[0]))
    }

    @Test
    fun `unknown group sorted last and empty input returns empty`() {
        val now = millis(2026, 12, 29)
        val groups = DocumentDateGroups.group(listOf(entry("u.txt", 0L), entry("t.txt", now)), now, zone)
        assertEquals(listOf("2026-12-29", DocumentDateGroups.UNKNOWN_KEY), groups.map { it.key })
        assertTrue(DocumentDateGroups.group(emptyList(), now, zone).isEmpty())
        assertEquals("1月2日", DocumentDateGroups.labelOf(LocalDate.of(2026, 1, 2), LocalDate.of(2026, 12, 29)))
        assertEquals("2024年1月2日", DocumentDateGroups.labelOf(LocalDate.of(2024, 1, 2), LocalDate.of(2026, 12, 29)))
    }
}

class DocumentSourcesTest {
    private val root = "/storage/emulated/0"
    private val appDir = DocumentNaming.appDir(root)

    private fun classify(path: String) = DocumentSourceClassifier.classify(path, root, appDir)

    @Test
    fun `classifies common source directories`() {
        assertEquals(DocumentSource("app", "我的文档"), classify("$root/Documents/我的文档/note.txt"))
        assertEquals(DocumentSource("download", "下载"), classify("$root/Download/a.pdf"))
        assertEquals(DocumentSource("download", "下载"), classify("$root/Downloads/sub/a.pdf"))
        assertEquals(DocumentSource("wechat", "微信"), classify("$root/Tencent/MicroMsg/Download/w.docx"))
        assertEquals(DocumentSource("wechat", "微信"), classify("$root/tencent/MicroMsg/abc/file/w.pdf"))
        assertEquals(DocumentSource("qq", "QQ"), classify("$root/Tencent/QQfile_recv/q.pdf"))
        assertEquals(DocumentSource("qq", "QQ"), classify("$root/QQ/a.txt"))
        assertEquals(DocumentSource("bluetooth", "蓝牙"), classify("$root/Bluetooth/b.pdf"))
        assertEquals(DocumentSource("documents", "文档"), classify("$root/Documents/report.pdf"))
        assertEquals(DocumentSource("other", "DCIM"), classify("$root/DCIM/other.pdf"))
        assertEquals("其他", classify("$root/loose.pdf").label)
    }

    @Test
    fun `group orders fixed sources first then other dirs and sorts docs by time`() {
        val docs = listOf(
            DocumentEntry("$root/DCIM/b.pdf", "b.pdf", 1, 50),
            DocumentEntry("$root/DCIM/a.pdf", "a.pdf", 1, 90),
            DocumentEntry("$root/Download/d1.pdf", "d1.pdf", 1, 20),
            DocumentEntry("$root/Download/d2.pdf", "d2.pdf", 1, 80),
            DocumentEntry("$root/Tencent/MicroMsg/Download/w.docx", "w.docx", 1, 30),
            DocumentEntry("$root/Documents/我的文档/n1.txt", "n1.txt", 1, 70),
            DocumentEntry("$root/Documents/我的文档/n2.txt", "n2.txt", 1, 60),
            DocumentEntry("$root/Documents/我的文档/n3.txt", "n3.txt", 1, 10),
            DocumentEntry("$root/Documents/我的文档/n4.txt", "n4.txt", 1, 5),
        )
        val groups = DocumentSourceGroups.group(docs, root, appDir)
        assertEquals(listOf("download", "wechat", "app", "other:dcim"), groups.map { it.key })
        assertEquals(listOf("下载", "微信", "我的文档", "DCIM"), groups.map { it.label })
        assertEquals(listOf("d2.pdf", "d1.pdf"), groups[0].documents.map { it.name })
        assertEquals(4, groups[2].documents.size)
        assertEquals(listOf("a.pdf", "b.pdf"), groups[3].documents.map { it.name })
        assertEquals(groups[0].documents, DocumentSourceGroups.documentsOf(groups, "download"))
        assertTrue(DocumentSourceGroups.documentsOf(groups, "missing").isEmpty())
        assertTrue(DocumentSourceGroups.group(emptyList(), root, appDir).isEmpty())
    }
}

class SearchHighlighterTest {
    private fun markedText(name: String, query: String): String =
        SearchHighlighter.segments(name, query).filter { it.highlighted }.joinToString("") { it.text }

    @Test
    fun `highlights substring case insensitively`() {
        val segments = SearchHighlighter.segments("Annual_Report_2026.pdf", "report")
        assertEquals(
            listOf(
                HighlightSegment("Annual_", false),
                HighlightSegment("Report", true),
                HighlightSegment("_2026.pdf", false),
            ),
            segments,
        )
        assertEquals("Report", markedText("Annual_Report_2026.pdf", "REPORT"))
        assertEquals("Annual_Report_2026.pdf", SearchHighlighter.segments("Annual_Report_2026.pdf", "report").joinToString("") { it.text })
    }

    @Test
    fun `highlights every occurrence and multiple tokens`() {
        val segments = SearchHighlighter.segments("aXa.txt", "a")
        assertEquals(
            listOf(
                HighlightSegment("a", true),
                HighlightSegment("X", false),
                HighlightSegment("a", true),
                HighlightSegment(".txt", false),
            ),
            segments,
        )
        assertEquals("aa", markedText("a b a.txt", "a"))
        assertEquals("财务报告", markedText("2026财务报告.pdf", "财务 报告"))
    }

    @Test
    fun `highlights chinese substring and fuzzy subsequence`() {
        assertEquals(
            listOf(
                HighlightSegment("2026", false),
                HighlightSegment("财务", true),
                HighlightSegment("报告.pdf", false),
            ),
            SearchHighlighter.segments("2026财务报告.pdf", "财务"),
        )
        // 子序列匹配：a r p 在 annual_report.pdf 中按顺序命中
        assertEquals("arp", markedText("annual_report.pdf", "arp"))
        assertEquals(listOf(HighlightSegment("a.pdf", false)), SearchHighlighter.segments("a.pdf", "   "))
        assertTrue(SearchHighlighter.segments("", "a").isEmpty())
        assertEquals(listOf(HighlightSegment("Annual_Report.pdf", false)), SearchHighlighter.segments("Annual_Report.pdf", "xyz"))
    }

    @Test
    fun `highlights pinyin initials hits`() {
        assertEquals("财务报告", markedText("2026财务报告.pdf", "cwbg"))
        assertEquals(
            listOf(
                HighlightSegment("2026", false),
                HighlightSegment("财务报告", true),
                HighlightSegment(".pdf", false),
            ),
            SearchHighlighter.segments("2026财务报告.pdf", "CWbg"),
        )
        // 首字母子序列命中
        assertEquals("总结", markedText("季度工作总结.docx", "zj"))
        assertEquals("", markedText("周报.pdf", "yb"))
        assertTrue(SearchHighlighter.segments("2026财务报告.pdf", "cwbg").joinToString("") { it.text } == "2026财务报告.pdf")
    }

    @Test
    fun `segments always reconstruct the original name`() {
        val names = listOf("a.txt", "Hello World.pdf", "季度总结_2026Q4.docx", "x")
        val queries = listOf("", "a", "hello", "2026", "总结", "q4", "zzz")
        for (name in names) {
            for (query in queries) {
                val joined = SearchHighlighter.segments(name, query).joinToString("") { it.text }
                assertEquals(name, joined, "name=$name query=$query")
            }
        }
    }
}

class RecycleBinDomainTest {
    private fun entry(id: String, path: String, at: Long = 1L) =
        RecycleEntry(id, path, DocumentPath.nameOf(path), 100L, at)

    @Test
    fun `codec roundtrips unicode paths and unordered fields`() {
        val entries = listOf(
            entry("item_100", "/storage/emulated/0/Download/合同 2026.pdf", 100L),
            RecycleEntry("item_200", "/root/我的文档/a\tb.txt", "a\tb.txt", 22L, 200L),
        )
        val decoded = RecycleCodec.decode(RecycleCodec.encode(entries))
        assertEquals(entries, decoded)
        assertEquals(emptyList(), RecycleCodec.decode(""))
        assertEquals(emptyList(), RecycleCodec.decode("   "))
    }

    @Test
    fun `codec skips malformed lines and unsafe ids`() {
        val valid = entry("ok", "/root/ok.txt", 5L)
        val encoded = RecycleCodec.encode(listOf(valid))
        val validPath = encoded.substringAfterLast('\t')
        val text = listOf(
            "bad-line",
            "id\tnotnum\t10\t$validPath",
            "id\t10\tnotnum\t$validPath",
            "id\t10\t10\t***",
            "\t10\t10\t$validPath",
            "../escape\t10\t10\t$validPath",
            "a/b\t10\t10\t$validPath",
            ".hidden\t10\t10\t$validPath",
            "..\t10\t10\t$validPath",
            encoded,
        ).joinToString("\n")
        assertEquals(listOf(valid), RecycleCodec.decode(text))
        assertTrue(RecycleCodec.isSafeId("item_100"))
        assertFalse(RecycleCodec.isSafeId(""))
        assertFalse(RecycleCodec.isSafeId(".."))
        assertFalse(RecycleCodec.isSafeId(".dot"))
        assertFalse(RecycleCodec.isSafeId("a/b"))
        assertFalse(RecycleCodec.isSafeId("a\\b"))
        assertFalse(RecycleCodec.isSafeId("a..b"))
    }

    @Test
    fun `addWithOverflow reports dropped entries and prune removes orphans`() {
        val a = entry("a", "/root/a.txt")
        val b = entry("b", "/root/b.txt")
        val c = entry("c", "/root/c.txt")
        val result = RecycleList.addWithOverflow(listOf(b, a), c, limit = 2)
        assertEquals(listOf(c, b), result.entries)
        assertEquals(listOf(a), result.dropped)
        assertTrue(RecycleList.addWithOverflow(emptyList(), a, limit = 1).dropped.isEmpty())
        // 重复 id 更新不会挤出其他记录
        val updated = RecycleList.addWithOverflow(listOf(b, a), a.copy(size = 9), limit = 2)
        assertEquals(listOf(a.copy(size = 9), b), updated.entries)
        assertTrue(updated.dropped.isEmpty())
        // limit 至少为 1
        assertEquals(listOf(c), RecycleList.addWithOverflow(listOf(b, a), c, limit = 0).entries)

        assertEquals(listOf(a, c), RecycleList.prune(listOf(a, b, c)) { it.id != "b" })
        assertTrue(RecycleList.prune(emptyList()) { true }.isEmpty())
    }

    @Test
    fun `list add dedupes and truncates and remove works`() {
        val a = entry("a", "/root/a.txt")
        val b = entry("b", "/root/b.txt")
        val c = entry("c", "/root/c.txt")
        var list = RecycleList.add(emptyList(), a)
        list = RecycleList.add(list, b)
        assertEquals(listOf(b, a), list)
        list = RecycleList.add(list, b.copy(size = 9))
        assertEquals(listOf(b.copy(size = 9), a), list)
        list = RecycleList.add(list, c, limit = 2)
        assertEquals(listOf(c, b.copy(size = 9)), list)
        assertEquals(listOf(c), RecycleList.remove(list, "b"))
        assertEquals(b.copy(size = 9), RecycleList.find(list, "b"))
        assertEquals(null, RecycleList.find(list, "none"))
    }

    @Test
    fun `unsupported bin and in memory store defaults`() {
        val doc = DocumentEntry("/root/a.txt", "a.txt", 1, 1)
        assertEquals(null, UnsupportedRecycleBin.moveToRecycle(doc, 1))
        assertEquals(null, UnsupportedRecycleBin.restore(entry("a", "/root/a.txt")))
        assertFalse(UnsupportedRecycleBin.purge(entry("a", "/root/a.txt")))
        val store = InMemoryRecycleStore()
        assertEquals(emptyList(), store.load())
        val list = listOf(entry("a", "/root/a.txt"))
        store.save(list)
        assertEquals(list, store.load())
    }
}

class DocumentNamingTest {
    @Test
    fun `appDir and isInside`() {
        val root = "/storage/emulated/0"
        val appDir = DocumentNaming.appDir(root)
        assertEquals("/storage/emulated/0/Documents/我的文档", appDir)
        assertTrue(DocumentNaming.isInside("$appDir/a.txt", appDir))
        assertTrue(DocumentNaming.isInside("$appDir/sub/a.txt", appDir))
        assertFalse(DocumentNaming.isInside("/storage/emulated/0/Documents/我的文档2/a.txt", appDir))
        assertFalse(DocumentNaming.isInside("$appDir", appDir))
        assertFalse(DocumentNaming.isInside("/a.txt", ""))
    }

    @Test
    fun `sanitizes illegal characters and empty names`() {
        assertEquals("a_b_c_d_.txt", DocumentNaming.sanitizeFileName("a/b:c*d?.txt"))
        assertEquals("未命名", DocumentNaming.sanitizeFileName("   "))
        assertEquals("name", DocumentNaming.sanitizeFileName(" name... "))
    }

    @Test
    fun `text file name ensures txt extension`() {
        assertEquals("笔记.txt", DocumentNaming.ensureTextFileName("笔记"))
        assertEquals("notes.md", DocumentNaming.ensureTextFileName("notes.md"))
        assertEquals("新建文本.txt", DocumentNaming.ensureTextFileName(""))
        assertEquals("a_b.txt", DocumentNaming.ensureTextFileName("a/b"))
    }

    @Test
    fun `pdf name strips source extension`() {
        assertEquals("report.pdf", DocumentNaming.pdfFileNameFor("report.md"))
        assertEquals("report.pdf", DocumentNaming.pdfFileNameFor("report"))
        assertEquals("a_b.pdf", DocumentNaming.pdfFileNameFor("a?b.txt"))
    }

    @Test
    fun `unique name appends counter case insensitively`() {
        assertEquals("a.txt", DocumentNaming.uniqueName("a.txt", listOf("b.txt")))
        assertEquals("a (1).txt", DocumentNaming.uniqueName("a.txt", listOf("A.TXT")))
        assertEquals("a (2).txt", DocumentNaming.uniqueName("a.txt", listOf("a.txt", "a (1).TXT")))
        assertEquals("a (1)", DocumentNaming.uniqueName("a", listOf("a")))
        assertEquals("报告 (1).pdf", DocumentNaming.uniqueName("报告.pdf", listOf("报告.pdf")))
    }
}

class PdfTextLayoutTest {
    @Test
    fun `wraps ascii at word boundaries`() {
        assertEquals(listOf("aaaa", "bbbb", "cccc"), PdfTextLayout.wrapLine("aaaa bbbb cccc", 6))
        assertEquals(listOf(""), PdfTextLayout.wrapLine("", 6))
        assertEquals(listOf("short"), PdfTextLayout.wrapLine("short", 10))
    }

    @Test
    fun `wraps cjk by double width`() {
        assertEquals(listOf("你好", "世界"), PdfTextLayout.wrapLine("你好世界", 4))
        assertEquals(listOf("你好a", "bc"), PdfTextLayout.wrapLine("你好abc", 5))
        assertEquals(2, PdfTextLayout.unitWidth('你'))
        assertEquals(1, PdfTextLayout.unitWidth('a'))
        // 长英文单词无空格时按字符硬折行
        assertEquals(listOf("abcde", "fghij", "k"), PdfTextLayout.wrapLine("abcdefghijk", 5))
    }

    @Test
    fun `paginates by lines per page`() {
        assertEquals(listOf(listOf("a", "b"), listOf("c", "d")), PdfTextLayout.paginate("a\nb\nc\nd", maxLinesPerPage = 2))
        assertEquals(listOf(listOf("")), PdfTextLayout.paginate(""))
        assertEquals(listOf(listOf("a", ""), listOf("b")), PdfTextLayout.paginate("a\n\nb", maxLinesPerPage = 2))
        assertEquals(listOf(listOf("x", "y")), PdfTextLayout.paginate("x\ny\n\n\n", maxLinesPerPage = 5))
        // 单行折成多行后按每页行数切页
        assertEquals(
            listOf(listOf("aaaa", "bbbb"), listOf("cccc", "dddd")),
            PdfTextLayout.paginate("aaaa bbbb cccc dddd", maxUnits = 6, maxLinesPerPage = 2),
        )
        assertEquals(listOf(listOf("a")), PdfTextLayout.paginate("a\r\n", maxLinesPerPage = 3))
    }
}

class MarkdownPlainTextTest {
    @Test
    fun `strips common markdown markers`() {
        val markdown = """
            # 标题一
            ## 二级标题

            - 项目 **加粗** 和 *斜体* 与 ~~删除线~~
            > 引用 [链接](https://example.com)
            1. 有序项
            `内联代码`

            ```
            code # not heading
            ```

            | 列A | 列B |
            | --- | --- |
            | 1 | 2 |

            ![图片](img.png)
        """.trimIndent()
        val plain = MarkdownPlainText.toPlainText(markdown)
        assertTrue(plain.contains("标题一"))
        assertTrue(plain.contains("二级标题"))
        assertTrue(plain.contains("• 项目 加粗 和 斜体 与 删除线"))
        assertTrue(plain.contains("引用 链接"))
        assertTrue(plain.contains("有序项"))
        assertTrue(plain.contains("内联代码"))
        assertTrue(plain.contains("code # not heading"))
        assertTrue(plain.contains("列A    列B"))
        assertTrue(plain.contains("1    2"))
        assertTrue(plain.contains("图片"))
        assertFalse(plain.contains("# 标题"))
        assertFalse(plain.contains("**"))
        assertFalse(plain.contains("]("))
        assertFalse(plain.contains("---"))
        assertFalse(plain.contains("```"))
    }

    @Test
    fun `keeps plain text and handles checklists and rules`() {
        assertEquals("hello world", MarkdownPlainText.toPlainText("hello world"))
        assertEquals("• a\n• b", MarkdownPlainText.toPlainText("- a\n- b"))
        val checklist = MarkdownPlainText.toPlainText("- [ ] todo\n- [x] done\n---\n[^1]: note")
        assertTrue(checklist.contains("☐ todo"))
        assertTrue(checklist.contains("☐ done"))
        assertTrue(checklist.contains("note"))
        assertFalse(checklist.contains("---"))
        assertEquals("", MarkdownPlainText.toPlainText("").trim())
    }
}
