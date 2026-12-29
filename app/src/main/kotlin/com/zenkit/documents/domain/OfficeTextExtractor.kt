package com.zenkit.documents.domain

import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.zip.ZipInputStream

/** 压缩文档结构异常（不是 zip、缺少正文条目、条目过大等），由仓库层转换为「无法读取」。 */
class OfficeFormatException(message: String) : Exception(message)

/**
 * 从 xlsx / pptx（OOXML）、ods / odt / odp（ODF）与 epub（zip + XHTML）中提取纯文本：
 * - xlsx：按工作表输出共享字符串、内联字符串与单元格值（行内制表符分隔）；
 * - pptx：按幻灯片输出段落文字（`a:t`）；
 * - ods：按表格输出单元格文字（`text:p` 等）；odt：输出标题与段落；odp：按页面输出段落文字；
 * - epub：按 zip 条目顺序输出 XHTML / HTML 正文并按块级标签与 `<br>` 分行。
 * 不保留样式、图片、合并单元格与精确列位置。
 */
object OfficeTextExtractor {
    const val DEFAULT_MAX_CHARS = 400_000
    const val MAX_ENTRY_BYTES = 8 * 1024 * 1024
    private const val MAX_ENTRIES = 1024

    val SUPPORTED_EXTENSIONS = setOf("xlsx", "pptx", "ods", "odt", "odp", "epub")

    fun supports(extension: String): Boolean = extension.lowercase() in SUPPORTED_EXTENSIONS

    fun extract(
        input: InputStream,
        extension: String,
        maxChars: Int = DEFAULT_MAX_CHARS,
    ): ExtractedText {
        val ext = extension.lowercase()
        if (ext !in SUPPORTED_EXTENSIONS) throw OfficeFormatException("不支持的格式：$extension")
        val entries = readEntries(input, entryFilter(ext)) ?: throw OfficeFormatException("不是有效的压缩文档")
        return when (ext) {
            "xlsx" -> extractXlsx(entries, maxChars)
            "pptx" -> extractPptx(entries, maxChars)
            "ods", "odt", "odp" -> extractOdf(entries, ext, maxChars)
            else -> extractEpub(entries, maxChars)
        }
    }

    private fun entryFilter(ext: String): (String) -> Boolean = when (ext) {
        "xlsx" -> { name ->
            val n = name.lowercase()
            n == "xl/sharedstrings.xml" || n == "xl/workbook.xml" || n == "xl/_rels/workbook.xml.rels" ||
                (n.startsWith("xl/worksheets/") && n.endsWith(".xml"))
        }

        "pptx" -> { name ->
            val n = name.lowercase()
            n.startsWith("ppt/slides/slide") && n.endsWith(".xml")
        }

        "ods", "odt", "odp" -> { name -> name.equals("content.xml", ignoreCase = true) }

        else -> { name ->
            val n = name.lowercase()
            (n.endsWith(".xhtml") || n.endsWith(".html") || n.endsWith(".htm")) && !n.startsWith("meta-inf/")
        }
    }

    private fun readEntries(input: InputStream, wanted: (String) -> Boolean): Map<String, ByteArray>? {
        return try {
            val result = LinkedHashMap<String, ByteArray>()
            ZipInputStream(BufferedInputStream(input)).use { zip ->
                var count = 0
                while (true) {
                    val entry = zip.nextEntry ?: break
                    count++
                    if (count > MAX_ENTRIES) break
                    if (entry.isDirectory || !wanted(entry.name)) continue
                    val data = readLimited(zip, MAX_ENTRY_BYTES) ?: continue
                    result[entry.name.lowercase()] = data
                }
            }
            result
        } catch (_: Exception) {
            null
        }
    }

    private fun readLimited(input: InputStream, limit: Int): ByteArray? {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        var total = 0
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            total += read
            if (total > limit) return null
            out.write(buffer, 0, read)
        }
        return out.toByteArray()
    }

    private class Sink(private val maxChars: Int) {
        private val out = StringBuilder()
        private var truncated = false

        fun append(text: String) {
            if (truncated || text.isEmpty()) return
            val remaining = maxChars - out.length
            if (remaining <= 0) {
                truncated = true
                return
            }
            if (text.length > remaining) {
                var cut = remaining
                if (cut > 0 && text[cut - 1].isHighSurrogate()) cut--
                if (cut > 0) out.append(text, 0, cut)
                truncated = true
            } else {
                out.append(text)
            }
        }

        fun render(): ExtractedText {
            var text = out.toString()
            text = Regex("[ \\t]+\\n").replace(text, "\n")
            text = Regex("\\n{3,}").replace(text, "\n\n")
            return ExtractedText(text = text.trim(), truncated = truncated)
        }
    }

    private val COMMENT = Regex("<!--.*?-->", RegexOption.DOT_MATCHES_ALL)
    private val TAG = Regex("<[^>]*>", RegexOption.DOT_MATCHES_ALL)
    private val BR_TAG = Regex("<br\\b[^>]*/?>", RegexOption.IGNORE_CASE)

    private fun attr(attrs: String, name: String): String? {
        val escaped = Regex.escape(name)
        val match = Regex("(?:^|\\s)$escaped\\s*=\\s*\"([^\"]*)\"").find(attrs)
            ?: Regex("(?:^|\\s)$escaped\\s*=\\s*'([^']*)'").find(attrs)
            ?: return null
        return DocxTextExtractor.decodeEntities(match.groupValues[1])
    }

    // ---------- xlsx ----------

    private val SHEET_ENTRY = Regex("^xl/worksheets/sheet(\\d+)\\.xml$")
    private val SI = Regex("<si\\b[^>]*?(?:/>|>(.*?)</si>)", RegexOption.DOT_MATCHES_ALL)
    private val RPH = Regex("<rPh\\b[^>]*>.*?</rPh>", RegexOption.DOT_MATCHES_ALL)
    private val T_ELEMENT = Regex("<t\\b[^>]*?(?:/>|>(.*?)</t>)", RegexOption.DOT_MATCHES_ALL)
    private val ROW = Regex("<row\\b[^>]*?(?:/>|>(.*?)</row>)", RegexOption.DOT_MATCHES_ALL)
    private val CELL = Regex("<c\\b([^>]*?)(?:/>|>(.*?)</c>)", RegexOption.DOT_MATCHES_ALL)
    private val V_ELEMENT = Regex("<v\\b[^>]*>(.*?)</v>", RegexOption.DOT_MATCHES_ALL)
    private val IS_ELEMENT = Regex("<is\\b[^>]*>(.*?)</is>", RegexOption.DOT_MATCHES_ALL)

    private fun extractXlsx(entries: Map<String, ByteArray>, maxChars: Int): ExtractedText {
        val shared = entries["xl/sharedstrings.xml"]?.let { parseSharedStrings(String(it, Charsets.UTF_8)) } ?: emptyList()
        val sheets = orderedSheets(entries)
        if (sheets.isEmpty()) throw OfficeFormatException("缺少工作表")
        val sink = Sink(maxChars)
        var emitted = 0
        for ((name, path) in sheets) {
            val data = entries[path] ?: continue
            if (emitted > 0) sink.append("\n")
            if (name.isNotBlank()) {
                sink.append("[$name]\n")
            }
            appendSheetRows(String(data, Charsets.UTF_8), shared, sink)
            emitted++
        }
        return sink.render()
    }

    private fun parseSharedStrings(xml: String): List<String> {
        val cleaned = RPH.replace(xml, "")
        return SI.findAll(cleaned).map { m ->
            val block = m.groupValues[1]
            T_ELEMENT.findAll(block).joinToString("") { DocxTextExtractor.decodeEntities(it.groupValues[1]) }
        }.toList()
    }

    private fun orderedSheets(entries: Map<String, ByteArray>): List<Pair<String, String>> {
        val workbook = entries["xl/workbook.xml"]?.let { String(it, Charsets.UTF_8) }
        val rels = entries["xl/_rels/workbook.xml.rels"]?.let { String(it, Charsets.UTF_8) }
        if (workbook != null && rels != null) {
            val targets = HashMap<String, String>()
            Regex("<Relationship\\b([^>]*)>").findAll(rels).forEach { m ->
                val attrs = m.groupValues[1]
                val id = attr(attrs, "Id")
                val target = attr(attrs, "Target")
                if (id != null && target != null) {
                    val normalized = if (target.startsWith("/")) target.drop(1) else "xl/$target"
                    targets[id] = normalized.lowercase()
                }
            }
            val sheets = ArrayList<Pair<String, String>>()
            Regex("<sheet\\b([^>]*)/?>").findAll(workbook).forEach { m ->
                val attrs = m.groupValues[1]
                val name = attr(attrs, "name") ?: ""
                val rid = attr(attrs, "r:id") ?: return@forEach
                val path = targets[rid] ?: return@forEach
                if (path in entries) sheets += name to path
            }
            if (sheets.isNotEmpty()) return sheets
        }
        return entries.keys
            .filter { it.matches(SHEET_ENTRY) }
            .sortedBy { SHEET_ENTRY.matchEntire(it)?.groupValues?.get(1)?.toIntOrNull() ?: Int.MAX_VALUE }
            .map { "" to it }
    }

    private fun appendSheetRows(xml: String, shared: List<String>, sink: Sink) {
        ROW.findAll(xml).forEach { rowMatch ->
            val inner = rowMatch.groupValues[1]
            if (inner.isEmpty()) return@forEach
            val cells = ArrayList<String>()
            CELL.findAll(inner).forEach { cellMatch ->
                val attrs = cellMatch.groupValues[1]
                val body = cellMatch.groupValues[2]
                val type = attr(attrs, "t")
                val value = when (type) {
                    "s" -> V_ELEMENT.find(body)?.groupValues?.get(1)?.trim()?.toIntOrNull()
                        ?.let { shared.getOrNull(it) } ?: ""

                    "inlineStr" -> IS_ELEMENT.find(body)?.let { m ->
                        T_ELEMENT.findAll(m.groupValues[1]).joinToString("") { t ->
                            DocxTextExtractor.decodeEntities(t.groupValues[1])
                        }
                    } ?: ""

                    "b" -> when (V_ELEMENT.find(body)?.groupValues?.get(1)?.trim()) {
                        "1" -> "TRUE"
                        "0" -> "FALSE"
                        else -> ""
                    }

                    else -> V_ELEMENT.find(body)?.let { m ->
                        DocxTextExtractor.decodeEntities(m.groupValues[1]).trim()
                    } ?: ""
                }
                if (value.isNotEmpty()) cells += value
            }
            if (cells.isNotEmpty()) {
                sink.append(cells.joinToString("\t"))
                sink.append("\n")
            }
        }
    }

    // ---------- pptx ----------

    private val SLIDE_ENTRY = Regex("^ppt/slides/slide(\\d+)\\.xml$")
    private val PARAGRAPH = Regex("<a:p\\b[^>]*?(?:/>|>(.*?)</a:p>)", RegexOption.DOT_MATCHES_ALL)
    private val PPT_RUN = Regex("<a:br\\b[^>]*/>|<a:t\\b[^>]*>.*?</a:t>", RegexOption.DOT_MATCHES_ALL)
    private val A_TEXT = Regex("<a:t\\b[^>]*>(.*?)</a:t>", RegexOption.DOT_MATCHES_ALL)

    private fun extractPptx(entries: Map<String, ByteArray>, maxChars: Int): ExtractedText {
        val slides = entries.keys
            .filter { it.matches(SLIDE_ENTRY) }
            .sortedBy { SLIDE_ENTRY.matchEntire(it)?.groupValues?.get(1)?.toIntOrNull() ?: Int.MAX_VALUE }
        if (slides.isEmpty()) throw OfficeFormatException("缺少幻灯片")
        val sink = Sink(maxChars)
        var emitted = 0
        for (path in slides) {
            val number = SLIDE_ENTRY.matchEntire(path)?.groupValues?.get(1)?.toIntOrNull() ?: (emitted + 1)
            val xml = String(entries.getValue(path), Charsets.UTF_8)
            val lines = ArrayList<String>()
            PARAGRAPH.findAll(xml).forEach { p ->
                val inner = p.groupValues[1]
                if (inner.isEmpty()) return@forEach
                val text = buildString {
                    for (piece in PPT_RUN.findAll(inner)) {
                        val token = piece.value
                        if (token.startsWith("<a:br")) {
                            append("\n")
                        } else {
                            append(DocxTextExtractor.decodeEntities(A_TEXT.find(token)?.groupValues?.get(1) ?: ""))
                        }
                    }
                }.trim()
                if (text.isNotEmpty()) lines += text
            }
            if (lines.isEmpty()) continue
            if (emitted > 0) sink.append("\n")
            sink.append("[幻灯片 $number]\n")
            for (line in lines) {
                sink.append(line)
                sink.append("\n")
            }
            emitted++
        }
        return sink.render()
    }

    // ---------- ods / odp ----------

    private val ODF_PARAGRAPH = Regex("<(text:p|text:h)\\b[^>]*?(?:/>|>(.*?)</\\1>)", RegexOption.DOT_MATCHES_ALL)
    private val ODF_SPACE = Regex("<text:s\\b([^>]*)/>")
    private val ODF_TAB = Regex("<text:tab\\b[^>]*/>")
    private val ODF_LINE_BREAK = Regex("<text:line-break\\b[^>]*/>")
    private val ODF_TABLE = Regex("<table:table(?:\\s[^>]*?)?(?:/>|>(.*?)</table:table>)", RegexOption.DOT_MATCHES_ALL)
    private val ODF_ROW = Regex("<table:table-row(?:\\s[^>]*?)?(?:/>|>(.*?)</table:table-row>)", RegexOption.DOT_MATCHES_ALL)
    private val ODF_CELL = Regex("<table:table-cell(?:\\s[^>]*?)?(?:/>|>(.*?)</table:table-cell>)", RegexOption.DOT_MATCHES_ALL)
    private val ODF_PAGE = Regex("<draw:page(?:\\s[^>]*?)?(?:/>|>(.*?)</draw:page>)", RegexOption.DOT_MATCHES_ALL)

    private fun extractOdf(entries: Map<String, ByteArray>, ext: String, maxChars: Int): ExtractedText {
        val content = entries["content.xml"] ?: throw OfficeFormatException("缺少 content.xml")
        val xml = String(content, Charsets.UTF_8)
        val sink = Sink(maxChars)
        when (ext) {
            "ods" -> appendOdsTables(xml, sink)
            "odp" -> appendOdpPages(xml, sink)
            else -> appendOdtParagraphs(xml, sink)
        }
        return sink.render()
    }

    private fun odfInlineText(fragment: String): String {
        var s = COMMENT.replace(fragment, "")
        s = ODF_SPACE.replace(s) { m ->
            val count = attr(m.groupValues[1], "text:c")?.toIntOrNull() ?: 1
            " ".repeat(count.coerceIn(1, 32))
        }
        s = ODF_TAB.replace(s, "\t")
        s = ODF_LINE_BREAK.replace(s, "\n")
        s = TAG.replace(s, "")
        return DocxTextExtractor.decodeEntities(s)
    }

    private fun appendOdsTables(xml: String, sink: Sink) {
        ODF_TABLE.findAll(xml).forEach { table ->
            val body = table.groupValues[1]
            if (body.isEmpty()) return@forEach
            ODF_ROW.findAll(body).forEach { row ->
                val rowBody = row.groupValues[1]
                if (rowBody.isEmpty()) return@forEach
                val cells = ArrayList<String>()
                ODF_CELL.findAll(rowBody).forEach { cell ->
                    val cellBody = cell.groupValues[1]
                    if (cellBody.isEmpty()) return@forEach
                    val text = ODF_PARAGRAPH.findAll(cellBody)
                        .map { odfInlineText(it.groupValues[2]).trim() }
                        .filter { it.isNotEmpty() }
                        .joinToString(" ")
                    if (text.isNotEmpty()) cells += text
                }
                if (cells.isNotEmpty()) {
                    sink.append(cells.joinToString("\t"))
                    sink.append("\n")
                }
            }
        }
    }

    private fun appendOdpPages(xml: String, sink: Sink) {
        var emitted = 0
        for (page in ODF_PAGE.findAll(xml)) {
            val body = page.groupValues[1]
            if (body.isEmpty()) continue
            val lines = ODF_PARAGRAPH.findAll(body)
                .map { odfInlineText(it.groupValues[2]).trim() }
                .filter { it.isNotEmpty() }
                .toList()
            if (lines.isEmpty()) continue
            emitted++
            if (emitted > 1) sink.append("\n")
            sink.append("[幻灯片 $emitted]\n")
            for (line in lines) {
                sink.append(line)
                sink.append("\n")
            }
        }
        if (emitted > 0) return
        appendOdtParagraphs(xml, sink)
    }

    private fun appendOdtParagraphs(xml: String, sink: Sink) {
        for (para in ODF_PARAGRAPH.findAll(xml)) {
            val text = odfInlineText(para.groupValues[2]).trim()
            if (text.isNotEmpty()) {
                sink.append(text)
                sink.append("\n")
            }
        }
    }

    // ---------- epub ----------

    private val HTML_BLOCK_END = Regex("</(?:p|div|h[1-6]|li|tr|section|article|blockquote|pre)>", RegexOption.IGNORE_CASE)
    private val BODY = Regex("<body\\b[^>]*>(.*)</body>", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
    private val HEAD_STYLE_SCRIPT = Regex(
        "<(?:script|style|head)\\b[^>]*>.*?</(?:script|style|head)>",
        setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE),
    )

    private fun extractEpub(entries: Map<String, ByteArray>, maxChars: Int): ExtractedText {
        val pages = entries.values
        if (pages.isEmpty()) throw OfficeFormatException("缺少正文页面")
        val sink = Sink(maxChars)
        for (data in pages) {
            val xml = String(data, Charsets.UTF_8)
            val body = BODY.find(xml)?.groupValues?.get(1) ?: xml
            var s = COMMENT.replace(body, "")
            s = HEAD_STYLE_SCRIPT.replace(s, "")
            s = BR_TAG.replace(s, "\n")
            s = HTML_BLOCK_END.replace(s, "\n")
            s = TAG.replace(s, "")
            s = DocxTextExtractor.decodeEntities(s)
            for (rawLine in s.lines()) {
                val line = rawLine.trim()
                if (line.isNotEmpty()) {
                    sink.append(line)
                    sink.append("\n")
                }
            }
        }
        return sink.render()
    }
}
