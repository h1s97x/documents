package com.zenkit.documents.domain

/**
 * PDF 纯文本排版：按半角/全角宽度（ASCII 宽 1、其它宽 2）折行，再按每页行数分页。
 * 纯 Kotlin 实现，JVM 单测可覆盖；Android 侧用系统 PdfDocument 逐行绘制。
 */
object PdfTextLayout {
    const val DEFAULT_MAX_UNITS = 74
    const val DEFAULT_LINES_PER_PAGE = 44

    fun unitWidth(ch: Char): Int = if (ch.code <= 0x7F) 1 else 2

    fun wrapLine(line: String, maxUnits: Int = DEFAULT_MAX_UNITS): List<String> {
        val limit = maxUnits.coerceAtLeast(2)
        if (line.isEmpty()) return listOf("")
        val out = ArrayList<String>()
        var start = 0
        while (start < line.length) {
            var units = 0
            var end = start
            while (end < line.length) {
                val width = unitWidth(line[end])
                if (units + width > limit && end > start) break
                units += width
                end++
            }
            if (end < line.length) {
                val space = line.lastIndexOf(' ', end - 1)
                if (space in (start + 1) until end && line[end - 1] != ' ') {
                    out += line.substring(start, space).trimEnd()
                    start = space + 1
                    continue
                }
            }
            out += line.substring(start, end).trimEnd()
            start = end
            // 折行后吃掉下一行开头的空格，避免续行出现缩进空白
            if (end < line.length) {
                while (start < line.length && line[start] == ' ') start++
            }
        }
        return out.ifEmpty { listOf("") }
    }

    fun paginate(
        text: String,
        maxUnits: Int = DEFAULT_MAX_UNITS,
        maxLinesPerPage: Int = DEFAULT_LINES_PER_PAGE,
    ): List<List<String>> {
        val normalized = text.replace("\r\n", "\n").replace('\r', '\n')
        val lines = ArrayList<String>()
        for (raw in normalized.split('\n')) {
            if (raw.isEmpty()) {
                lines += ""
            } else {
                lines += wrapLine(raw, maxUnits)
            }
        }
        while (lines.size > 1 && lines.last().isEmpty()) lines.removeAt(lines.lastIndex)
        if (lines.isEmpty()) return listOf(listOf(""))
        val perPage = maxLinesPerPage.coerceAtLeast(1)
        return lines.chunked(perPage)
    }
}
