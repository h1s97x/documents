package com.zenkit.documents.domain

sealed interface MdInline {
    data class Text(val text: String) : MdInline
    data class Bold(val children: List<MdInline>) : MdInline
    data class Italic(val children: List<MdInline>) : MdInline
    data class Code(val text: String) : MdInline
    data class Link(val children: List<MdInline>, val url: String) : MdInline
    data class Strike(val children: List<MdInline>) : MdInline
    data object LineBreak : MdInline
}

sealed interface MdBlock {
    data class Heading(val level: Int, val inlines: List<MdInline>) : MdBlock
    data class Paragraph(val inlines: List<MdInline>) : MdBlock
    data class BulletList(val items: List<List<MdInline>>) : MdBlock
    data class OrderedList(val start: Int, val items: List<List<MdInline>>) : MdBlock
    data class CodeBlock(val language: String, val code: String) : MdBlock
    data class Quote(val blocks: List<MdBlock>) : MdBlock
    data object Divider : MdBlock
}

/**
 * 简化版 Markdown 解析器：覆盖标题、段落、无序/有序列表、围栏代码块、引用、分隔线，
 * 行内代码、链接（图片降级为链接）、加粗、斜体、删除线、转义与硬换行。
 * 表格、嵌套列表（缩进子项会被拍平）、HTML 等不在支持范围内。
 */
object MarkdownParser {

    private val HEADING = Regex("^(#{1,6})\\s+(.*)$")
    private val DIVIDER = Regex("^([-*_])(\\s*\\1){2,}\\s*$")
    private val BULLET = Regex("^\\s*[-*+]\\s+(.*)$")
    private val ORDERED = Regex("^\\s*(\\d+)[.)]\\s+(.*)$")
    private val FENCE = Regex("^(`{3,}|~{3,})(.*)$")

    fun parse(source: String): List<MdBlock> =
        parseLines(source.replace("\r\n", "\n").replace('\r', '\n').split('\n'))

    private fun parseLines(lines: List<String>): List<MdBlock> {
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
                blocks += MdBlock.Heading(heading.groupValues[1].length, InlineParser(text).parse())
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
                blocks += MdBlock.Quote(parseLines(inner))
                continue
            }

            if (BULLET.matches(raw)) {
                val items = ArrayList<List<MdInline>>()
                while (i < lines.size) {
                    val match = BULLET.matchEntire(lines[i]) ?: break
                    items += InlineParser(match.groupValues[1].trim()).parse()
                    i++
                }
                blocks += MdBlock.BulletList(items)
                continue
            }

            if (ORDERED.matches(raw)) {
                val items = ArrayList<List<MdInline>>()
                var start = 1
                var first = true
                while (i < lines.size) {
                    val match = ORDERED.matchEntire(lines[i]) ?: break
                    if (first) {
                        start = match.groupValues[1].toIntOrNull() ?: 1
                        first = false
                    }
                    items += InlineParser(match.groupValues[2].trim()).parse()
                    i++
                }
                blocks += MdBlock.OrderedList(start, items)
                continue
            }

            val paragraphLines = ArrayList<String>()
            while (i < lines.size) {
                val candidate = lines[i]
                if (candidate.trim().isEmpty()) break
                if (paragraphLines.isNotEmpty() && startsBlock(candidate)) break
                paragraphLines += candidate
                i++
            }
            val inlines = paragraphInlines(paragraphLines)
            if (inlines.isNotEmpty()) blocks += MdBlock.Paragraph(inlines)
        }
        return blocks
    }

    private fun startsBlock(line: String): Boolean {
        val trimmed = line.trim()
        return FENCE.matches(trimmed) ||
            HEADING.matches(trimmed) ||
            DIVIDER.matches(trimmed) ||
            trimmed.startsWith(">") ||
            BULLET.matches(line) ||
            ORDERED.matches(line)
    }

    private fun paragraphInlines(lines: List<String>): List<MdInline> {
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
        return InlineParser(joined.toString()).parse()
    }

    private fun isCjk(c: Char): Boolean {
        val code = c.code
        return code in 0x4E00..0x9FFF ||
            code in 0x3400..0x4DBF ||
            code in 0x3000..0x303F ||
            code in 0xFF00..0xFFEF
    }

    private class InlineParser(private val src: String) {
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

                    c == '!' && pos + 1 < src.length && src[pos + 1] == '[' -> {
                        if (!tryLink(out, ::flush, image = true)) {
                            text.append(c)
                            pos++
                        }
                    }

                    c == '[' -> {
                        if (!tryLink(out, ::flush, image = false)) {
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

        private fun tryLink(out: MutableList<MdInline>, flush: () -> Unit, image: Boolean): Boolean {
            val labelStart = if (image) pos + 2 else pos + 1
            val labelEnd = src.indexOf(']', labelStart)
            if (labelEnd < 0 || labelEnd + 1 >= src.length || src[labelEnd + 1] != '(') return false
            val urlEnd = src.indexOf(')', labelEnd + 2)
            if (urlEnd < 0) return false
            val label = src.substring(labelStart, labelEnd)
            val url = src.substring(labelEnd + 2, urlEnd).trim().substringBefore(' ').trim('<', '>')
            flush()
            val children = InlineParser(label).parse()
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
            out += wrap(InlineParser(inner).parse())
            pos = close + delim.length
            return true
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
