package com.zenkit.documents.domain

sealed interface MdInline {
    data class Text(val text: String) : MdInline
    data class Bold(val children: List<MdInline>) : MdInline
    data class Italic(val children: List<MdInline>) : MdInline
    data class Code(val text: String) : MdInline
    data class Link(val children: List<MdInline>, val url: String) : MdInline
    data class Strike(val children: List<MdInline>) : MdInline
    data class FootnoteRef(val index: Int, val label: String) : MdInline
    data object LineBreak : MdInline
}

enum class MdTableAlign { LEFT, CENTER, RIGHT, NONE }

/** 列表项：可带任务勾选状态（true 已勾选 / false 未勾选 / null 普通项）与嵌套的子块（如子列表）。 */
data class MdListItem(
    val inlines: List<MdInline>,
    val checked: Boolean? = null,
    val children: List<MdBlock> = emptyList(),
)

/** 文末注释：index 按正文中首次引用顺序从 1 开始编号。 */
data class MdFootnote(
    val index: Int,
    val label: String,
    val inlines: List<MdInline>,
)

sealed interface MdBlock {
    data class Heading(val level: Int, val inlines: List<MdInline>) : MdBlock
    data class Paragraph(val inlines: List<MdInline>) : MdBlock
    data class BulletList(val items: List<MdListItem>) : MdBlock
    data class OrderedList(val start: Int, val items: List<MdListItem>) : MdBlock
    data class Table(
        val header: List<List<MdInline>>,
        val rows: List<List<List<MdInline>>>,
        val alignments: List<MdTableAlign> = emptyList(),
    ) : MdBlock

    data class CodeBlock(val language: String, val code: String) : MdBlock
    data class Quote(val blocks: List<MdBlock>) : MdBlock
    data class Footnotes(val items: List<MdFootnote>) : MdBlock
    data object Divider : MdBlock
}

/**
 * 简化版 Markdown 解析器：覆盖 ATX / Setext 标题、段落、无序 / 有序 / 嵌套列表、任务列表勾选框、
 * 围栏代码块、引用（可嵌套块）、表格、分隔线、脚注；行内支持代码、链接（图片降级为链接）、
 * 加粗、斜体、删除线、脚注引用、转义、常见 HTML 实体与简单 HTML 标签剥离（`<br>` 视为换行）。
 * 复杂 HTML 块、脚注续行与图片加载不在支持范围内。
 */
object MarkdownParser {

    private val HEADING = Regex("^(#{1,6})\\s+(.*)$")
    private val DIVIDER = Regex("^([-*_])(\\s*\\1){2,}\\s*$")
    private val SETEXT = Regex("^ {0,3}(=+|-+)\\s*$")
    private val FENCE = Regex("^(`{3,}|~{3,})(.*)$")
    private val BULLET = Regex("^(\\s*)([-*+])\\s+(.*)$")
    private val ORDERED = Regex("^(\\s*)(\\d+)[.)]\\s+(.*)$")
    private val TASK = Regex("^\\[([ xX])]\\s+(.*)$")
    private val TABLE_DELIM_CELL = Regex("^:?-+:?$")
    private val FOOTNOTE_DEF = Regex("^ {0,3}\\[\\^([^\\]]+)]:\\s*(.*)$")
    private val HTML_TAG = Regex("^</?([a-zA-Z][a-zA-Z0-9]*)(\\s[^<>]*)?/?>")
    private val ENTITY = Regex("^&(#[xX]?[0-9a-fA-F]+|[a-zA-Z][a-zA-Z0-9]*);")

    fun parse(source: String): List<MdBlock> {
        val rawLines = source.replace("\r\n", "\n").replace('\r', '\n').split('\n')
        val (lines, definitions) = extractFootnotes(rawLines)
        val context = ParseContext(definitions)
        val blocks = ArrayList(parseLines(lines, context))
        val referenced = context.referenced.toList()
        if (referenced.isNotEmpty()) {
            val notes = referenced.mapIndexedNotNull { index, label ->
                val body = definitions[label] ?: return@mapIndexedNotNull null
                MdFootnote(
                    index = index + 1,
                    label = label,
                    inlines = InlineParser(body, context).parse(),
                )
            }
            if (notes.isNotEmpty()) blocks += MdBlock.Footnotes(notes)
        }
        return blocks
    }

    /** 抽取 `[^label]: 文本` 脚注定义（其余行保持原序返回）；同名定义以后出现的为准。 */
    private fun extractFootnotes(lines: List<String>): Pair<List<String>, Map<String, String>> {
        val kept = ArrayList<String>()
        val definitions = LinkedHashMap<String, String>()
        var i = 0
        while (i < lines.size) {
            val match = FOOTNOTE_DEF.matchEntire(expandLeadingTabs(lines[i]))
            if (match == null) {
                kept += lines[i]
                i++
                continue
            }
            val label = match.groupValues[1].trim()
            val text = StringBuilder(match.groupValues[2].trim())
            i++
            // 续行：缩进 4 个空格以上（或制表符）的非空行并入同一脚注
            while (i < lines.size) {
                val line = lines[i]
                if (line.isBlank() || leadingSpaces(line) < 4) break
                val part = line.trim()
                if (part.isNotEmpty()) {
                    if (text.isNotEmpty() && (!isCjk(text.last()) || !isCjk(part.first()))) text.append(' ')
                    text.append(part)
                }
                i++
            }
            if (label.isNotEmpty()) definitions[label] = text.toString()
        }
        return kept to definitions
    }

    private fun parseLines(lines: List<String>, context: ParseContext): List<MdBlock> {
        val blocks = ArrayList<MdBlock>()
        var i = 0
        while (i < lines.size) {
            val raw = lines[i]
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) {
                i++
                continue
            }

            val fence = FENCE.matchEntire(trimmed)
            if (fence != null) {
                val marker = fence.groupValues[1]
                val fenceChar = marker[0]
                val info = fence.groupValues[2].trim()
                val code = ArrayList<String>()
                i++
                while (i < lines.size) {
                    val candidate = lines[i].trim()
                    if (candidate.length >= marker.length && candidate.all { it == fenceChar }) {
                        i++
                        break
                    }
                    code += lines[i]
                    i++
                }
                blocks += MdBlock.CodeBlock(
                    language = info.substringBefore(' ').trim(),
                    code = code.joinToString("\n"),
                )
                continue
            }

            val heading = HEADING.matchEntire(trimmed)
            if (heading != null) {
                val text = heading.groupValues[2].trim().trimEnd('#').trimEnd()
                blocks += MdBlock.Heading(heading.groupValues[1].length, InlineParser(text, context).parse())
                i++
                continue
            }

            if (DIVIDER.matches(trimmed)) {
                blocks += MdBlock.Divider
                i++
                continue
            }

            if (trimmed.startsWith(">")) {
                val inner = ArrayList<String>()
                while (i < lines.size && lines[i].trimStart().startsWith(">")) {
                    val content = lines[i].trimStart().removePrefix(">")
                    inner += if (content.startsWith(" ")) content.substring(1) else content
                    i++
                }
                blocks += MdBlock.Quote(parseLines(inner, context))
                continue
            }

            val tableAlignments = tableAlignmentsAt(lines, i)
            if (tableAlignments != null) {
                val header = splitTableRow(lines[i]).map { InlineParser(it, context).parse() }
                val columnCount = header.size
                i += 2
                val rows = ArrayList<List<List<MdInline>>>()
                while (i < lines.size) {
                    val candidate = lines[i]
                    if (candidate.trim().isEmpty()) break
                    if (!candidate.contains('|')) break
                    if (startsNonTableBlock(candidate)) break
                    val cells = splitTableRow(candidate)
                    rows += List(columnCount) { column ->
                        InlineParser(cells.getOrElse(column) { "" }, context).parse()
                    }
                    i++
                }
                blocks += MdBlock.Table(
                    header = header,
                    rows = rows,
                    alignments = tableAlignments.take(columnCount).let { aligns ->
                        if (aligns.size < columnCount) aligns + List(columnCount - aligns.size) { MdTableAlign.NONE } else aligns
                    },
                )
                continue
            }

            if (listMarkerAt(lines[i]) != null) {
                val (listBlock, next) = parseList(lines, i, context)
                blocks += listBlock
                i = next
                continue
            }

            val paragraphLines = ArrayList<String>()
            var setextLevel = 0
            while (i < lines.size) {
                val candidate = lines[i]
                if (candidate.trim().isEmpty()) break
                if (paragraphLines.isNotEmpty()) {
                    val setext = SETEXT.matchEntire(candidate)
                    if (setext != null) {
                        setextLevel = if (setext.groupValues[1][0] == '=') 1 else 2
                        i++
                        break
                    }
                    if (startsBlock(candidate)) break
                }
                paragraphLines += candidate
                i++
            }
            if (setextLevel > 0) {
                val inlines = paragraphInlines(paragraphLines, context)
                if (inlines.isNotEmpty()) blocks += MdBlock.Heading(setextLevel, inlines)
            } else {
                val inlines = paragraphInlines(paragraphLines, context)
                if (inlines.isNotEmpty()) blocks += MdBlock.Paragraph(inlines)
            }
        }
        return blocks
    }

    private fun startsBlock(line: String): Boolean {
        val trimmed = line.trim()
        return FENCE.matches(trimmed) ||
            HEADING.matches(trimmed) ||
            DIVIDER.matches(trimmed) ||
            trimmed.startsWith(">") ||
            listMarkerAt(line) != null
    }

    private fun startsNonTableBlock(line: String): Boolean {
        val trimmed = line.trim()
        return FENCE.matches(trimmed) ||
            HEADING.matches(trimmed) ||
            trimmed.startsWith(">") ||
            listMarkerAt(line) != null
    }

    // ---------- 表格 ----------

    /** 第 index 行是表头且下一行是合法分隔行时返回各列对齐方式，否则返回 null。 */
    private fun tableAlignmentsAt(lines: List<String>, index: Int): List<MdTableAlign>? {
        if (index + 1 >= lines.size) return null
        val headerLine = lines[index]
        if (!headerLine.contains('|')) return null
        val delimiterLine = lines[index + 1].trim()
        if (!delimiterLine.contains('-')) return null
        val headerCells = splitTableRow(headerLine)
        val delimiterCells = splitTableRow(delimiterLine)
        if (headerCells.isEmpty() || headerCells.size != delimiterCells.size) return null
        val aligns = ArrayList<MdTableAlign>(delimiterCells.size)
        for (cell in delimiterCells) {
            if (!TABLE_DELIM_CELL.matches(cell)) return null
            aligns += when {
                cell.startsWith(":") && cell.endsWith(":") -> MdTableAlign.CENTER
                cell.endsWith(":") -> MdTableAlign.RIGHT
                cell.startsWith(":") -> MdTableAlign.LEFT
                else -> MdTableAlign.NONE
            }
        }
        return aligns
    }

    private fun splitTableRow(line: String): List<String> {
        var body = line.trim()
        if (body.startsWith("|")) body = body.substring(1)
        if (body.endsWith("|") && !body.endsWith("\\|")) body = body.substring(0, body.length - 1)
        val cells = ArrayList<String>()
        val current = StringBuilder()
        var i = 0
        while (i < body.length) {
            val ch = body[i]
            if (ch == '\\' && i + 1 < body.length && body[i + 1] == '|') {
                current.append('|')
                i += 2
                continue
            }
            if (ch == '|') {
                cells += current.toString().trim()
                current.setLength(0)
            } else {
                current.append(ch)
            }
            i++
        }
        cells += current.toString().trim()
        return cells
    }

    // ---------- 列表（支持嵌套与任务勾选） ----------

    private data class ListMarker(
        val indent: Int,
        val ordered: Boolean,
        val number: Int,
        val content: String,
    )

    private fun expandLeadingTabs(line: String): String {
        var i = 0
        val out = StringBuilder()
        while (i < line.length && (line[i] == ' ' || line[i] == '\t')) {
            if (line[i] == '\t') out.append("    ") else out.append(' ')
            i++
        }
        out.append(line, i, line.length)
        return out.toString()
    }

    private fun leadingSpaces(line: String): Int = expandLeadingTabs(line).indexOfFirst { it != ' ' }.let {
        if (it < 0) line.length else it
    }

    private fun listMarkerAt(line: String): ListMarker? {
        val expanded = expandLeadingTabs(line)
        BULLET.matchEntire(expanded)?.let { match ->
            return ListMarker(
                indent = match.groupValues[1].length,
                ordered = false,
                number = 0,
                content = match.groupValues[3],
            )
        }
        ORDERED.matchEntire(expanded)?.let { match ->
            return ListMarker(
                indent = match.groupValues[1].length,
                ordered = true,
                number = match.groupValues[2].toIntOrNull() ?: 1,
                content = match.groupValues[3],
            )
        }
        return null
    }

    private fun parseList(lines: List<String>, startIndex: Int, context: ParseContext): Pair<MdBlock, Int> {
        val first = listMarkerAt(lines[startIndex])!!
        val baseIndent = first.indent
        val ordered = first.ordered
        val startNumber = first.number
        val items = ArrayList<MdListItem>()
        var i = startIndex
        while (i < lines.size) {
            val marker = listMarkerAt(lines[i])
            if (marker == null || marker.indent != baseIndent || marker.ordered != ordered) break
            var content = marker.content.trim()
            var checked: Boolean? = null
            val task = TASK.matchEntire(content)
            if (task != null) {
                checked = task.groupValues[1].equals("x", ignoreCase = true)
                content = task.groupValues[2].trim()
            }
            val textLines = ArrayList<String>()
            textLines += content
            val children = ArrayList<MdBlock>()
            i++
            while (i < lines.size) {
                val line = lines[i]
                if (line.trim().isEmpty()) {
                    var j = i + 1
                    while (j < lines.size && lines[j].trim().isEmpty()) j++
                    if (j >= lines.size) {
                        i = j
                        break
                    }
                    val peek = listMarkerAt(lines[j])
                    if (peek != null && peek.indent > baseIndent) {
                        // 空行之后的缩进列表仍属于当前项的子列表
                        val (childBlock, next) = parseList(lines, j, context)
                        children += childBlock
                        i = next
                        continue
                    }
                    i = j
                    break
                }
                val next = listMarkerAt(line)
                if (next != null) {
                    if (next.indent > baseIndent) {
                        val (childBlock, nextIndex) = parseList(lines, i, context)
                        children += childBlock
                        i = nextIndex
                        continue
                    }
                    break
                }
                val indent = leadingSpaces(line)
                if (indent > baseIndent && children.isEmpty()) {
                    // 缩进续行并入当前项正文
                    val continuation = line.trim()
                    if (continuation.isNotEmpty()) textLines += continuation
                    i++
                    continue
                }
                break
            }
            items += MdListItem(
                inlines = paragraphInlines(textLines, context),
                checked = checked,
                children = children,
            )
        }
        val block: MdBlock = if (ordered) {
            MdBlock.OrderedList(start = startNumber, items = items)
        } else {
            MdBlock.BulletList(items = items)
        }
        return block to i
    }

    // ---------- 段落与行内 ----------

    private fun paragraphInlines(lines: List<String>, context: ParseContext): List<MdInline> {
        val joined = StringBuilder()
        for (index in lines.indices) {
            val raw = lines[index]
            val content = raw.trim()
            if (index > 0) {
                val prevHardBreak = lines[index - 1].let { it.length >= 2 && it.endsWith("  ") }
                if (prevHardBreak) {
                    joined.append('\n')
                } else {
                    val prev = joined.lastOrNull() ?: ' '
                    val next = content.firstOrNull() ?: ' '
                    // 中文与中文之间直接拼接，避免出现多余空格；其他情况以空格合并软换行
                    if (!isCjk(prev) || !isCjk(next)) joined.append(' ')
                }
            }
            joined.append(content)
        }
        if (joined.isEmpty()) return emptyList()
        return InlineParser(joined.toString(), context).parse()
    }

    private fun isCjk(c: Char): Boolean {
        val code = c.code
        return code in 0x4E00..0x9FFF ||
            code in 0x3400..0x4DBF ||
            code in 0x3000..0x303F ||
            code in 0xFF00..0xFFEF
    }

    /** 单次解析共享的上下文：脚注定义表与正文中首次引用顺序。 */
    private class ParseContext(private val definitions: Map<String, String>) {
        val referenced = ArrayList<String>()

        fun referenceIndex(label: String): Int? {
            if (!definitions.containsKey(label)) return null
            val existing = referenced.indexOf(label)
            if (existing >= 0) return existing + 1
            referenced += label
            return referenced.size
        }
    }

    private class InlineParser(private val src: String, private val context: ParseContext) {
        private var pos = 0

        fun parse(): List<MdInline> {
            val out = ArrayList<MdInline>()
            val text = StringBuilder()
            fun flush() {
                if (text.isNotEmpty()) {
                    out += MdInline.Text(text.toString())
                    text.setLength(0)
                }
            }
            while (pos < src.length) {
                val c = src[pos]
                when {
                    c == '\n' -> {
                        flush()
                        out += MdInline.LineBreak
                        pos++
                    }

                    c == '\\' && pos + 1 < src.length && src[pos + 1] in ESCAPABLE -> {
                        text.append(src[pos + 1])
                        pos += 2
                    }

                    c == '`' -> {
                        val ticks = runLength('`')
                        val close = findBackticks(ticks, pos + ticks)
                        if (close >= 0) {
                            flush()
                            out += MdInline.Code(trimCodeSpan(src.substring(pos + ticks, close)))
                            pos = close + ticks
                        } else {
                            text.append(c)
                            pos++
                        }
                    }

                    c == '<' -> {
                        val tag = HTML_TAG.find(src.substring(pos))
                        if (tag != null) {
                            flush()
                            if (tag.groupValues[1].equals("br", ignoreCase = true)) {
                                out += MdInline.LineBreak
                            }
                            pos += tag.value.length
                        } else {
                            text.append(c)
                            pos++
                        }
                    }

                    c == '&' -> {
                        val entity = decodeEntity(src.substring(pos))
                        if (entity != null) {
                            text.append(entity.first)
                            pos += entity.second
                        } else {
                            text.append(c)
                            pos++
                        }
                    }

                    c == '!' && pos + 1 < src.length && src[pos + 1] == '[' -> {
                        if (!tryLink(out, ::flush, image = true)) {
                            text.append(c)
                            pos++
                        }
                    }

                    c == '[' -> {
                        val handled = tryFootnoteRef(out, ::flush) || tryLink(out, ::flush, image = false)
                        if (!handled) {
                            text.append(c)
                            pos++
                        }
                    }

                    c == '*' || c == '_' -> {
                        val handled = when {
                            runLength(c) >= 2 -> tryEmphasis(out, ::flush, "$c$c") { MdInline.Bold(it) }
                            else -> tryEmphasis(out, ::flush, c.toString()) { MdInline.Italic(it) }
                        }
                        if (!handled) {
                            text.append(c)
                            pos++
                        }
                    }

                    c == '~' && pos + 1 < src.length && src[pos + 1] == '~' -> {
                        if (!tryEmphasis(out, ::flush, "~~") { MdInline.Strike(it) }) {
                            text.append(c)
                            pos++
                        }
                    }

                    else -> {
                        text.append(c)
                        pos++
                    }
                }
            }
            flush()
            return out
        }

        private fun runLength(ch: Char): Int {
            var n = 0
            while (pos + n < src.length && src[pos + n] == ch) n++
            return n
        }

        private fun findBackticks(count: Int, from: Int): Int {
            var i = from
            while (i + count <= src.length) {
                val idx = src.indexOf('`', i)
                if (idx < 0) return -1
                var run = 0
                while (idx + run < src.length && src[idx + run] == '`') run++
                if (run == count) return idx
                i = idx + run
            }
            return -1
        }

        private fun tryFootnoteRef(out: MutableList<MdInline>, flush: () -> Unit): Boolean {
            if (pos + 1 >= src.length || src[pos + 1] != '^') return false
            val close = src.indexOf(']', pos + 2)
            if (close < 0) return false
            val label = src.substring(pos + 2, close).trim()
            if (label.isEmpty() || label.contains(' ')) return false
            val index = context.referenceIndex(label) ?: return false
            flush()
            out += MdInline.FootnoteRef(index, label)
            pos = close + 1
            return true
        }

        private fun tryLink(out: MutableList<MdInline>, flush: () -> Unit, image: Boolean): Boolean {
            val labelStart = if (image) pos + 2 else pos + 1
            val labelEnd = src.indexOf(']', labelStart)
            if (labelEnd < 0 || labelEnd + 1 >= src.length || src[labelEnd + 1] != '(') return false
            val urlEnd = src.indexOf(')', labelEnd + 2)
            if (urlEnd < 0) return false
            val label = src.substring(labelStart, labelEnd)
            val url = src.substring(labelEnd + 2, urlEnd).trim().substringBefore(' ').trim('<', '>')
            flush()
            val children = InlineParser(label, context).parse()
            val fallback = if (image) "图片" else url
            out += MdInline.Link(
                children = children.ifEmpty { listOf(MdInline.Text(fallback)) },
                url = url,
            )
            pos = urlEnd + 1
            return true
        }

        private fun tryEmphasis(
            out: MutableList<MdInline>,
            flush: () -> Unit,
            delim: String,
            wrap: (List<MdInline>) -> MdInline,
        ): Boolean {
            val innerStart = pos + delim.length
            if (innerStart >= src.length || src[innerStart].isWhitespace()) return false
            val underscore = delim[0] == '_'
            if (underscore && pos > 0 && src[pos - 1].isLetterOrDigit()) return false
            var search = innerStart
            var close = -1
            while (search < src.length) {
                val idx = src.indexOf(delim, search)
                if (idx <= innerStart) {
                    if (idx < 0) break
                    search = idx + 1
                    continue
                }
                val before = src[idx - 1]
                val after = if (idx + delim.length < src.length) src[idx + delim.length] else ' '
                if (!before.isWhitespace() && !(underscore && after.isLetterOrDigit())) {
                    close = idx
                    break
                }
                search = idx + delim.length
            }
            if (close < 0) return false
            if (underscore && close + delim.length < src.length && src[close + delim.length].isLetterOrDigit()) {
                return false
            }
            val inner = src.substring(innerStart, close)
            if (inner.isEmpty()) return false
            flush()
            out += wrap(InlineParser(inner, context).parse())
            pos = close + delim.length
            return true
        }

        private fun decodeEntity(input: String): Pair<String, Int>? {
            val match = ENTITY.find(input) ?: return null
            val body = match.groupValues[1]
            val decoded = if (body.startsWith("#")) {
                val code = if (body.startsWith("#x") || body.startsWith("#X")) {
                    body.substring(2).toIntOrNull(16)
                } else {
                    body.substring(1).toIntOrNull()
                }
                code?.takeIf { Character.isValidCodePoint(it) && it > 0 }?.let { String(Character.toChars(it)) }
            } else {
                when (body.lowercase()) {
                    "amp" -> "&"
                    "lt" -> "<"
                    "gt" -> ">"
                    "quot" -> "\""
                    "apos" -> "'"
                    "nbsp" -> "\u00A0"
                    "copy" -> "©"
                    "hellip" -> "…"
                    "mdash" -> "—"
                    "ndash" -> "–"
                    "ldquo" -> "“"
                    "rdquo" -> "”"
                    "lsquo" -> "‘"
                    "rsquo" -> "’"
                    else -> null
                }
            } ?: return null
            return decoded to match.value.length
        }

        private fun trimCodeSpan(raw: String): String {
            if (raw.length >= 2 && raw.first() == ' ' && raw.last() == ' ' && raw.isNotBlank()) {
                return raw.substring(1, raw.length - 1)
            }
            return raw
        }

        companion object {
            private const val ESCAPABLE = "\\`*_{}[]()#+-.!~>"
        }
    }
}
