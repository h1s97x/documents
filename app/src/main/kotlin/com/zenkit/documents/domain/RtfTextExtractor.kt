package com.zenkit.documents.domain

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

/**
 * 从 .rtf 中提取纯文本：处理 \'hh 十六进制转义（按 \ansicpg 代码页解码，默认 Windows-1252）、
 * \uN Unicode 转义与 \ucN 回退跳过、段落 / 换行 / 制表控制字、常见符号控制字与转义字符；
 * 跳过字体表、颜色表、样式表、文档信息、图片、域代码、页眉页脚等非正文目标组。
 * 不保留字号、颜色、对齐等格式信息。
 */
object RtfTextExtractor {
    const val DEFAULT_MAX_CHARS = 400_000

    /** 非正文目标组：组内文字全部忽略。`\fldrslt`（域显示结果）不在其中，保留其文字。 */
    private val SKIP_DESTINATIONS = setOf(
        "fonttbl", "colortbl", "stylesheet", "info", "pict", "object", "objdata",
        "header", "headerl", "headerr", "headerf", "footer", "footerl", "footerr", "footerf",
        "footnote", "annotation", "fldinst", "listtable", "listoverridetable", "listtext",
        "revtbl", "rsidtbl", "generator", "themedata", "colorschememapping", "datastore",
        "latentstyles", "blipuid", "panose", "pgdsctbl", "filetbl", "userprops", "docvar",
        "xmlnstbl", "mmathPr", "picprop", "nonshppict", "shp", "shpinst", "template",
        "ftnsep", "ftnsepc", "aftncn", "aftnsep", "aftnsepc",
        "title", "subject", "author", "manager", "company", "category", "keywords",
        "comment", "doccomm", "creatim", "revtim", "printim", "buptim", "version", "vern",
        "atnid", "atnauthor", "atnref", "atntime", "operator",
    )

    private val MULTI_NEWLINES = Regex("\\n{3,}")

    fun extract(bytes: ByteArray, maxChars: Int = DEFAULT_MAX_CHARS): ExtractedText =
        Parser(String(bytes, Charsets.ISO_8859_1), maxChars).parse()

    private fun charsetFor(codePage: Int): Charset {
        val name = when (codePage) {
            936, 54936 -> "GB18030"
            950 -> "Big5"
            932 -> "Shift_JIS"
            949 -> "EUC-KR"
            65001 -> "UTF-8"
            1200 -> "UTF-16LE"
            else -> "windows-1252"
        }
        return runCatching { Charset.forName(name) }.getOrDefault(Charsets.ISO_8859_1)
    }

    private fun Char.isControlLetter(): Boolean = this in 'a'..'z' || this in 'A'..'Z'

    private fun hexValue(c: Char): Int = when (c) {
        in '0'..'9' -> c - '0'
        in 'a'..'f' -> c - 'a' + 10
        in 'A'..'F' -> c - 'A' + 10
        else -> -1
    }

    private class Frame(var skip: Boolean, var ucSkip: Int, var ignorable: Boolean = false)

    private class Parser(private val source: String, private val maxChars: Int) {
        private val out = StringBuilder()
        private val frames = ArrayList<Frame>()
        private val hexBytes = ByteArrayOutputStream()
        private var pendingSkip = 0
        private var binSkip = 0
        private var codePage = 1252
        private var truncated = false

        private fun skipped(): Boolean = frames.any { it.skip }

        private fun currentUc(): Int = frames.lastOrNull()?.ucSkip ?: 1

        private fun append(text: String) {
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

        private fun flushHex() {
            if (hexBytes.size() == 0) return
            val bytes = hexBytes.toByteArray()
            hexBytes.reset()
            if (skipped()) return
            append(decodeHex(bytes))
        }

        private fun decodeHex(bytes: ByteArray): String {
            val charset = charsetFor(codePage)
            return try {
                charset.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPLACE)
                    .onUnmappableCharacter(CodingErrorAction.REPLACE)
                    .decode(ByteBuffer.wrap(bytes))
                    .toString()
            } catch (_: Exception) {
                String(bytes, Charsets.ISO_8859_1)
            }
        }

        fun parse(): ExtractedText {
            frames.add(Frame(skip = false, ucSkip = 1))
            var i = 0
            val n = source.length
            while (i < n && !truncated) {
                val c = source[i]
                when {
                    binSkip > 0 -> {
                        i++
                        binSkip--
                    }
                    c == '{' -> {
                        flushHex()
                        pendingSkip = 0
                        frames.add(Frame(skip = false, ucSkip = currentUc()))
                        i++
                    }
                    c == '}' -> {
                        flushHex()
                        pendingSkip = 0
                        if (frames.size > 1) frames.removeAt(frames.size - 1)
                        i++
                    }
                    // 源码里的换行只是排版，不是内容；\<换行> 才等价于 \par
                    c == '\r' || c == '\n' -> i++
                    c == '\\' -> {
                        if (i + 1 >= n) {
                            i++
                            break
                        }
                        val next = source[i + 1]
                        if (next.isControlLetter()) {
                            flushHex()
                            val j = skipWord(i + 1)
                            handleWord(i + 1, j)
                            i = j
                        } else if (next == '\'') {
                            if (i + 3 < n) {
                                val hi = hexValue(source[i + 2])
                                val lo = hexValue(source[i + 3])
                                if (hi >= 0 && lo >= 0) {
                                    if (pendingSkip > 0) {
                                        pendingSkip--
                                    } else {
                                        hexBytes.write((hi shl 4) or lo)
                                    }
                                    i += 4
                                } else {
                                    i += 2
                                }
                            } else {
                                i += 2
                            }
                        } else {
                            flushHex()
                            pendingSkip = 0
                            handleSymbol(next)
                            i += 2
                        }
                    }
                    pendingSkip > 0 -> {
                        // \uN 之后用于兼容旧阅读器的回退字符，跳过
                        pendingSkip--
                        i++
                    }
                    else -> {
                        flushHex()
                        if (!skipped()) append(c.toString())
                        i++
                    }
                }
            }
            flushHex()
            val collapsed = out.toString().replace(MULTI_NEWLINES, "\n\n").trim()
            return ExtractedText(text = collapsed, truncated = truncated)
        }

        /** 从控制字名称首字母开始，返回控制字（含可选参数与分隔空格）结束后的位置。 */
        private fun skipWord(start: Int): Int {
            var j = start
            val n = source.length
            while (j < n && source[j].isControlLetter()) j++
            if (j < n && (source[j] == '-' || source[j] in '0'..'9')) {
                if (source[j] == '-') j++
                while (j < n && source[j] in '0'..'9') j++
            }
            if (j < n && source[j] == ' ') j++
            return j
        }

        private fun handleWord(start: Int, end: Int) {
            var j = start
            val n = source.length
            while (j < end && source[j].isControlLetter()) j++
            val word = source.substring(start, j)
            var param: Int? = null
            var negative = false
            if (j < end && (source[j] == '-' || source[j] in '0'..'9')) {
                if (source[j] == '-') {
                    negative = true
                    j++
                }
                val digitsStart = j
                while (j < end && source[j] in '0'..'9') j++
                if (j > digitsStart) {
                    val value = source.substring(digitsStart, j).toIntOrNull()
                    if (value != null) param = if (negative) -value else value
                }
            }
            val frame = frames.last()
            if (word == "bin") {
                // 二进制数据原样跳过，不按控制字解析
                binSkip = (param ?: 0).coerceAtLeast(0)
                return
            }
            if (frame.ignorable) {
                // \* 开头的未知可忽略目标：整组跳过
                frame.skip = true
                frame.ignorable = false
                return
            }
            pendingSkip = 0
            if (skipped()) return
            if (word in SKIP_DESTINATIONS) {
                frame.skip = true
                return
            }
            when (word) {
                "ansicpg" -> if (param != null) codePage = param
                "uc" -> frame.ucSkip = (param ?: 1).coerceAtLeast(0)
                "u" -> {
                    val v = param ?: return
                    val code = if (v < 0) v + 65536 else v
                    if (code in 0..0xFFFF) append(code.toChar().toString())
                    pendingSkip = frame.ucSkip
                }
                "par", "line", "sect", "page", "row" -> append("\n")
                "tab", "cell" -> append("\t")
                "emdash" -> append("—")
                "endash" -> append("–")
                "bullet" -> append("•")
                "lquote" -> append("‘")
                "rquote" -> append("’")
                "ldblquote" -> append("“")
                "rdblquote" -> append("”")
                else -> Unit
            }
        }

        private fun handleSymbol(symbol: Char) {
            if (symbol == '*') {
                frames.last().ignorable = true
                return
            }
            if (skipped()) return
            when (symbol) {
                '\\', '{', '}' -> append(symbol.toString())
                '~' -> append("\u00A0")
                '_' -> append("-")
                '\r', '\n' -> append("\n")
                else -> Unit // \- 可选连字符等不输出
            }
        }
    }
}
