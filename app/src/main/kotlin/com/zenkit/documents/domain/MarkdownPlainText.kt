package com.zenkit.documents.domain

/** Markdown 转 PDF 前把常见标记语法降级成可读纯文本（标题、列表、引用、链接、强调、代码块围栏等）。 */
object MarkdownPlainText {
    private val blockquote = Regex("^\\s{0,3}(>\\s?)+")
    private val heading = Regex("^\\s{0,3}#{1,6}\\s+")
    private val setext = Regex("^[=\\-]{3,}$")
    private val rule = Regex("^([*_\\-]\\s*){3,}$")
    private val checklist = Regex("^(\\s*)[-*+]\\s+\\[[ xX]]\\s+")
    private val bullet = Regex("^(\\s*)[-*+]\\s+")
    private val ordered = Regex("^(\\s*)\\d+[.)]\\s+")
    private val image = Regex("!\\[([^\\]]*)]\\([^)]*\\)")
    private val link = Regex("\\[([^\\]]+)]\\([^)]*\\)")
    private val boldStar = Regex("\\*\\*(.+?)\\*\\*")
    private val boldUnder = Regex("__(.+?)__")
    private val strike = Regex("~~(.+?)~~")
    private val italicStar = Regex("(?<!\\*)\\*([^*\\s][^*]*?)\\*(?!\\*)")
    private val tableRule = Regex("^\\|?(\\s*:?-{3,}:?\\s*\\|)+\\s*:?-{0,}:?\\s*\\|?$")
    private val footnote = Regex("^\\[\\^[^\\]]+]:\\s*")

    fun toPlainText(markdown: String): String {
        val out = ArrayList<String>()
        var inFence = false
        val normalized = markdown.replace("\r\n", "\n").replace('\r', '\n')
        for (raw in normalized.split('\n')) {
            val trimmed = raw.trim()
            if (trimmed.startsWith("```") || trimmed.startsWith("~~~")) {
                inFence = !inFence
                continue
            }
            if (inFence) {
                out += raw
                continue
            }
            if (trimmed.isEmpty()) {
                out += ""
                continue
            }
            if (setext.matches(trimmed) || tableRule.matches(trimmed)) continue
            if (rule.matches(trimmed)) {
                out += ""
                continue
            }
            var line = raw
            line = blockquote.replace(line, "")
            line = heading.replace(line, "")
            // 去掉 Markdown 表格两端的竖线，并把单元格间距拉宽一点
            val tableTrimmed = line.trim()
            if (tableTrimmed.startsWith("|") && tableTrimmed.endsWith("|") && tableTrimmed.length > 2) {
                val cells = tableTrimmed.substring(1, tableTrimmed.length - 1)
                    .split('|')
                    .map { it.trim() }
                line = cells.joinToString("    ")
            }
            line = footnote.replace(line, "")
            line = checklist.replace(line, "$1☐ ")
            line = bullet.replace(line, "$1• ")
            line = ordered.replace(line, "$1")
            line = image.replace(line, "$1")
            line = link.replace(line, "$1")
            line = line.replace("`", "")
            line = boldStar.replace(line, "$1")
            line = boldUnder.replace(line, "$1")
            line = strike.replace(line, "$1")
            line = italicStar.replace(line, "$1")
            out += line.trimEnd()
        }
        return out.joinToString("\n").replace(Regex("\\n{3,}"), "\n\n").trim()
    }
}
