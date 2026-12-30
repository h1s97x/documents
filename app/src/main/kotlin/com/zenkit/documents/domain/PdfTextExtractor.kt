package com.zenkit.documents.domain

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.util.Collections
import java.util.IdentityHashMap
import java.util.zip.DataFormatException
import java.util.zip.Inflater
import kotlin.math.abs

/**
 * 纯 Kotlin 的简化 PDF 文本提取，仅用于「在文档内搜索」：
 * - 直接扫描 `n g obj` 与 `trailer`，不依赖交叉引用表；支持展开 /ObjStm 对象流
 * - 流解码只支持 FlateDecode / ASCIIHexDecode
 * - 字体解码优先 ToUnicode CMap（bfchar / bfrange），简单字体回退 WinAnsi
 * - 加密、损坏或没有文本层的 PDF 返回空列表；不处理注释、表单 XObject 中的文字
 *
 * 结果按页返回纯文本，每页一条；无法保证精确的排版与词序。
 */
object PdfTextExtractor {
    const val DEFAULT_MAX_PAGES = 500
    const val DEFAULT_MAX_CHARS_PER_PAGE = 20_000
    const val DEFAULT_MAX_OUTLINE_ITEMS = 500

    fun extract(
        bytes: ByteArray,
        maxPages: Int = DEFAULT_MAX_PAGES,
        maxCharsPerPage: Int = DEFAULT_MAX_CHARS_PER_PAGE,
    ): List<String> {
        if (bytes.isEmpty()) return emptyList()
        val doc = try {
            PdfDocument.parse(bytes)
        } catch (_: Exception) {
            null
        } ?: return emptyList()
        if (doc.encrypted) return emptyList()
        val pages = try {
            doc.pages()
        } catch (_: Exception) {
            return emptyList()
        }
        if (pages.isEmpty()) return emptyList()
        val limit = maxCharsPerPage.coerceAtLeast(0)
        return pages.take(maxPages.coerceAtLeast(0)).map { page ->
            val text = try {
                doc.extractPageText(page)
            } catch (_: Exception) {
                ""
            }
            if (text.length > limit) text.substring(0, limit) else text
        }
    }

    /**
     * 从 PDF 目录（/Outlines）提取大纲：按先序返回条目与嵌套层级，支持 /Dest 与 /A GoTo 跳转、
     * 命名目标（/Dests 与 /Names 名称树）。加密、损坏或没有目录的 PDF 返回空列表。
     */
    fun extractOutline(
        bytes: ByteArray,
        maxItems: Int = DEFAULT_MAX_OUTLINE_ITEMS,
    ): List<PdfOutlineItem> {
        if (bytes.isEmpty() || maxItems <= 0) return emptyList()
        val doc = try {
            PdfDocument.parse(bytes)
        } catch (_: Exception) {
            null
        } ?: return emptyList()
        if (doc.encrypted) return emptyList()
        return try {
            doc.outline(maxItems)
        } catch (_: Exception) {
            emptyList()
        }
    }
}

private sealed interface PdfObject
private data class PdfName(val value: String) : PdfObject
private data class PdfNum(val value: Double) : PdfObject
private class PdfStr(val bytes: ByteArray) : PdfObject
private data class PdfBool(val value: Boolean) : PdfObject
private data object PdfNull : PdfObject
private data class PdfArray(val items: List<PdfObject>) : PdfObject
private data class PdfDict(val map: Map<String, PdfObject>) : PdfObject
private data class PdfRef(val num: Int, val gen: Int) : PdfObject
private class PdfStream(val dict: PdfDict, val raw: ByteArray) : PdfObject

private class PdfPage(val dict: PdfDict, val resources: PdfDict?)

private class FontDecoder(
    private val codeBytes: Int,
    private val map: Map<Int, String>,
) {
    fun decode(bytes: ByteArray): String {
        val out = StringBuilder(bytes.size)
        if (codeBytes == 2) {
            var i = 0
            while (i + 1 < bytes.size) {
                val code = ((bytes[i].toInt() and 0xFF) shl 8) or (bytes[i + 1].toInt() and 0xFF)
                map[code]?.let { out.append(it) }
                i += 2
            }
        } else {
            for (b in bytes) {
                val code = b.toInt() and 0xFF
                val mapped = map[code]
                if (mapped != null) out.append(mapped) else out.append(winAnsiChar(code))
            }
        }
        return out.toString()
    }
}

private class PdfParser(private val s: String, var pos: Int = 0) {

    fun eof(): Boolean = pos >= s.length

    fun peek(): Char? = if (pos < s.length) s[pos] else null

    fun advance() {
        if (pos < s.length) pos++
    }

    fun skipWsAndComments() {
        while (pos < s.length) {
            val c = s[pos]
            if (c == ' ' || c == '\n' || c == '\r' || c == '\t' || c == '\u000C' || c == '\u0000') {
                pos++
                continue
            }
            if (c == '%') {
                while (pos < s.length && s[pos] != '\n' && s[pos] != '\r') pos++
                continue
            }
            break
        }
    }

    fun readKeyword(): String {
        skipWsAndComments()
        val start = pos
        while (pos < s.length) {
            val c = s[pos]
            if (c.isWhitespace() || c == '\u0000' || c in "()<>[]{}/%") break
            pos++
        }
        return s.substring(start, pos)
    }

    /** 解析间接对象，字典后紧跟 stream 时读取流数据。 */
    fun parseIndirectValue(): PdfObject? {
        val value = parseObject() ?: return null
        skipWsAndComments()
        if (value is PdfDict && s.startsWith("stream", pos) && isBoundaryChar(s.getOrNull(pos + 6))) {
            var p = pos + 6
            if (p < s.length && s[p] == '\r') p++
            if (p < s.length && s[p] == '\n') p++
            val lengthObj = value.map["/Length"]
            var end = -1
            if (lengthObj is PdfNum) {
                val len = lengthObj.value.toInt()
                if (len >= 0 && p + len <= s.length) end = p + len
            }
            if (end < 0) {
                val idx = s.indexOf("endstream", p)
                end = if (idx >= 0) idx else s.length
                while (end > p && (s[end - 1] == '\n' || s[end - 1] == '\r')) end--
            }
            val data = s.substring(p, end).toByteArray(Charsets.ISO_8859_1)
            pos = end
            return PdfStream(value, data)
        }
        return value
    }

    fun parseObject(): PdfObject? {
        skipWsAndComments()
        if (eof()) return null
        val c = s[pos]
        return when {
            c == '/' -> parseName()
            c == '(' -> parseLiteralString()
            c == '<' -> if (pos + 1 < s.length && s[pos + 1] == '<') parseDict() else parseHexString()
            c == '[' -> parseArray()
            c == '+' || c == '-' || c == '.' || c.isDigit() -> parseNumberOrRef()
            c == 't' && s.startsWith("true", pos) -> {
                pos += 4
                PdfBool(true)
            }

            c == 'f' && s.startsWith("false", pos) -> {
                pos += 5
                PdfBool(false)
            }

            c == 'n' && s.startsWith("null", pos) -> {
                pos += 4
                PdfNull
            }

            else -> null
        }
    }

    private fun parseName(): PdfName {
        pos++
        val sb = StringBuilder()
        while (pos < s.length) {
            val c = s[pos]
            if (c.isWhitespace() || c == '\u0000' || c in "()<>[]{}/%") break
            if (c == '#' && pos + 2 < s.length) {
                val hex = s.substring(pos + 1, pos + 3).toIntOrNull(16)
                if (hex != null) {
                    sb.append(hex.toChar())
                    pos += 3
                    continue
                }
            }
            sb.append(c)
            pos++
        }
        return PdfName(sb.toString())
    }

    private fun parseLiteralString(): PdfStr {
        pos++
        val out = ByteArrayOutputStream()
        var depth = 1
        while (pos < s.length) {
            val c = s[pos]
            when {
                c == '\\' -> {
                    pos++
                    if (pos >= s.length) break
                    val e = s[pos]
                    when (e) {
                        'n' -> {
                            out.write('\n'.code)
                            pos++
                        }

                        'r' -> {
                            out.write('\r'.code)
                            pos++
                        }

                        't' -> {
                            out.write('\t'.code)
                            pos++
                        }

                        'b' -> {
                            out.write(0x08)
                            pos++
                        }

                        'f' -> {
                            out.write(0x0C)
                            pos++
                        }

                        '\r' -> {
                            pos++
                            if (pos < s.length && s[pos] == '\n') pos++
                        }

                        '\n' -> pos++
                        in '0'..'7' -> {
                            var value = 0
                            var n = 0
                            while (n < 3 && pos < s.length && s[pos] in '0'..'7') {
                                value = value * 8 + (s[pos] - '0')
                                pos++
                                n++
                            }
                            out.write(value and 0xFF)
                        }

                        else -> {
                            out.write(e.code and 0xFF)
                            pos++
                        }
                    }
                }

                c == '(' -> {
                    depth++
                    out.write(c.code)
                    pos++
                }

                c == ')' -> {
                    depth--
                    pos++
                    if (depth == 0) break
                    out.write(c.code)
                }

                else -> {
                    out.write(c.code and 0xFF)
                    pos++
                }
            }
        }
        return PdfStr(out.toByteArray())
    }

    private fun parseHexString(): PdfStr {
        pos++
        val hex = StringBuilder()
        while (pos < s.length && s[pos] != '>') {
            val c = s[pos]
            if (!c.isWhitespace()) hex.append(c)
            pos++
        }
        if (pos < s.length) pos++
        val out = ByteArrayOutputStream()
        var i = 0
        while (i < hex.length) {
            val hi = Character.digit(hex[i], 16)
            if (hi < 0) break
            val lo = if (i + 1 < hex.length) Character.digit(hex[i + 1], 16).coerceAtLeast(0) else 0
            out.write(((hi shl 4) or lo) and 0xFF)
            i += 2
        }
        return PdfStr(out.toByteArray())
    }

    private fun parseDict(): PdfDict {
        pos += 2
        val map = LinkedHashMap<String, PdfObject>()
        while (pos < s.length) {
            skipWsAndComments()
            if (eof()) break
            if (s.startsWith(">>", pos)) {
                pos += 2
                break
            }
            if (s[pos] != '/') {
                val before = pos
                readKeyword()
                if (pos == before) pos++
                continue
            }
            val key = parseName().value
            skipWsAndComments()
            val before = pos
            val value = parseObject()
            if (value == null) {
                if (pos == before) {
                    readKeyword()
                    if (pos == before) pos++
                }
                continue
            }
            map["/$key"] = value
        }
        return PdfDict(map)
    }

    private fun parseArray(): PdfArray {
        pos++
        val items = ArrayList<PdfObject>()
        while (pos < s.length) {
            skipWsAndComments()
            if (eof()) break
            if (s[pos] == ']') {
                pos++
                break
            }
            val before = pos
            val value = parseObject()
            if (value == null) {
                if (pos == before) {
                    readKeyword()
                    if (pos == before) pos++
                }
                continue
            }
            items += value
        }
        return PdfArray(items)
    }

    private fun parseNumberOrRef(): PdfObject {
        val first = readNumberToken() ?: return PdfNull
        val firstNum = first.toDoubleOrNull() ?: return PdfNull
        if (first.toIntOrNull() != null && first.all { it.isDigit() }) {
            val save = pos
            skipWsAndComments()
            val second = readNumberToken()
            val secondInt = if (second != null && second.all { it.isDigit() }) second.toIntOrNull() else null
            if (secondInt != null) {
                skipWsAndComments()
                if (pos < s.length && s[pos] == 'R' && isBoundaryChar(s.getOrNull(pos + 1))) {
                    pos++
                    return PdfRef(first.toInt(), secondInt)
                }
            }
            pos = save
        }
        return PdfNum(firstNum)
    }

    private fun readNumberToken(): String? {
        val start = pos
        while (pos < s.length) {
            val c = s[pos]
            if (c.isDigit() || c == '+' || c == '-' || c == '.') pos++ else break
        }
        return if (pos > start) s.substring(start, pos) else null
    }

    private fun isBoundaryChar(c: Char?): Boolean =
        c == null || c.isWhitespace() || c == '\u0000' || c in "()<>[]{}/%"
}

private class PdfDocument(
    private val objects: MutableMap<Int, PdfObject>,
    var encrypted: Boolean,
    var rootRef: PdfRef?,
) {

    fun resolve(obj: PdfObject?): PdfObject? {
        var current = obj
        var depth = 0
        while (current is PdfRef && depth++ < 16) {
            current = objects[current.num]
        }
        return if (current is PdfRef) null else current
    }

    fun expandObjectStreams() {
        val streams = objects.values.filterIsInstance<PdfStream>()
            .filter { (it.dict.map["/Type"] as? PdfName)?.value == "ObjStm" }
        for (stream in streams) {
            val decoded = decodeStream(stream) ?: continue
            val content = String(decoded, Charsets.ISO_8859_1)
            val count = (resolve(stream.dict.map["/N"]) as? PdfNum)?.value?.toInt() ?: 0
            val first = (resolve(stream.dict.map["/First"]) as? PdfNum)?.value?.toInt() ?: 0
            if (count <= 0 || count > 100_000) continue
            val headerParser = PdfParser(content, 0)
            val pairs = ArrayList<Pair<Int, Int>>()
            for (i in 0 until count) {
                val objNum = headerParser.parseObject() as? PdfNum ?: break
                val offset = headerParser.parseObject() as? PdfNum ?: break
                pairs += objNum.value.toInt() to offset.value.toInt()
            }
            for ((num, offset) in pairs) {
                val at = first + offset
                if (num <= 0 || at < 0 || at >= content.length) continue
                val parser = PdfParser(content, at)
                val value = try {
                    parser.parseObject()
                } catch (_: Exception) {
                    null
                } ?: continue
                objects.putIfAbsent(num, value)
            }
        }
    }

    fun decodeStream(stream: PdfStream): ByteArray? {
        val filterObj = resolve(stream.dict.map["/Filter"])
        val filters: List<String> = when (filterObj) {
            null -> emptyList()
            is PdfName -> listOf(filterObj.value)
            is PdfArray -> filterObj.items.mapNotNull { (resolve(it) as? PdfName)?.value }
            else -> return null
        }
        var data = stream.raw
        for (filter in filters) {
            data = when (filter) {
                "FlateDecode", "Fl" -> inflate(data) ?: return null
                "ASCIIHexDecode", "AHx" -> asciiHexDecode(data) ?: return null
                else -> return null
            }
        }
        return data
    }

    fun pages(): List<PdfPage> {
        val out = ArrayList<PdfPage>()
        val catalog = findCatalog()
        val pagesRoot = catalog?.let { resolve(it.map["/Pages"]) as? PdfDict }
        if (pagesRoot != null) walkPages(pagesRoot, null, out, 0)
        if (out.isEmpty()) {
            for (num in objects.keys.sorted()) {
                val dict = objects[num] as? PdfDict ?: continue
                if ((dict.map["/Type"] as? PdfName)?.value == "Page") out += PdfPage(dict, null)
            }
        }
        return out
    }

    private fun findCatalog(): PdfDict? {
        rootRef?.let { ref -> (resolve(ref) as? PdfDict)?.let { return it } }
        for (obj in objects.values) {
            if (obj is PdfDict && (obj.map["/Type"] as? PdfName)?.value == "Catalog") return obj
        }
        return null
    }

    private fun walkPages(node: PdfDict, inherited: PdfDict?, out: MutableList<PdfPage>, depth: Int) {
        if (depth > 64) return
        val resources = (resolve(node.map["/Resources"]) as? PdfDict) ?: inherited
        val type = (resolve(node.map["/Type"]) as? PdfName)?.value
        val kids = resolve(node.map["/Kids"]) as? PdfArray
        if (type == "Pages" || (type == null && kids != null)) {
            kids?.items?.forEach { kid ->
                (resolve(kid) as? PdfDict)?.let { walkPages(it, resources, out, depth + 1) }
            }
        } else {
            out += PdfPage(node, resources)
        }
    }

    fun outline(maxItems: Int): List<PdfOutlineItem> {
        val catalog = findCatalog() ?: return emptyList()
        val outlines = resolve(catalog.map["/Outlines"]) as? PdfDict ?: return emptyList()
        val pageIndexByDict = IdentityHashMap<PdfDict, Int>()
        pages().forEachIndexed { index, page -> pageIndexByDict[page.dict] = index }
        if (pageIndexByDict.isEmpty()) return emptyList()
        val visited: MutableSet<PdfDict> = Collections.newSetFromMap(IdentityHashMap())
        val context = OutlineContext(maxItems, pageIndexByDict, collectNamedDests(catalog), visited)
        walkOutlines(resolve(outlines.map["/First"]) as? PdfDict, 0, context)
        return context.result
    }

    private fun walkOutlines(start: PdfDict?, level: Int, context: OutlineContext) {
        if (start == null || level > MAX_OUTLINE_DEPTH) return
        var node: PdfDict? = start
        while (node != null && context.result.size < context.maxItems) {
            // 同一节点只访问一次：防止 /Next 链成环导致死循环
            if (!context.visited.add(node)) return
            val title = (resolve(node.map["/Title"]) as? PdfStr)?.let { decodeOutlineTitle(it.bytes) }
            val pageIndex = outlineDestination(node, context)
            if (!title.isNullOrBlank() && pageIndex != null) {
                context.result += PdfOutlineItem(title = cleanText(title), pageIndex = pageIndex, level = level)
            }
            val first = resolve(node.map["/First"]) as? PdfDict
            if (first != null) walkOutlines(first, level + 1, context)
            node = resolve(node.map["/Next"]) as? PdfDict
        }
    }

    /** 大纲条目的跳转目标：优先 /Dest，其次 /A 动作中的 GoTo；非页内跳转返回 null。 */
    private fun outlineDestination(node: PdfDict, context: OutlineContext): Int? {
        val dest = resolve(node.map["/Dest"]) ?: run {
            val action = resolve(node.map["/A"]) as? PdfDict ?: return null
            if ((resolve(action.map["/S"]) as? PdfName)?.value != "GoTo") return null
            resolve(action.map["/D"])
        } ?: return null
        return outlinePageIndex(dest, context, 0)
    }

    private fun outlinePageIndex(dest: PdfObject?, context: OutlineContext, depth: Int): Int? {
        if (dest == null || depth > 4) return null
        return when (dest) {
            is PdfArray -> when (val first = resolve(dest.items.firstOrNull())) {
                is PdfDict -> context.pageIndexByDict[first]
                is PdfNum -> first.value.toInt().takeIf { it >= 0 && it < context.pageIndexByDict.size }
                else -> null
            }

            is PdfName -> outlinePageIndex(context.namedDests[dest.value], context, depth + 1)
            is PdfStr -> outlinePageIndex(context.namedDests[decodeOutlineTitle(dest.bytes)], context, depth + 1)
            is PdfDict -> outlinePageIndex(resolve(dest.map["/D"]), context, depth + 1)
            else -> null
        }
    }

    /** 收集命名目标：兼容旧式 catalog /Dests 字典与 /Names 名称树中的 /Dests 子树。 */
    private fun collectNamedDests(catalog: PdfDict): Map<String, PdfObject> {
        val result = HashMap<String, PdfObject>()
        val legacy = resolve(catalog.map["/Dests"]) as? PdfDict
        if (legacy != null) {
            for ((key, value) in legacy.map) {
                result[key.removePrefix("/")] = value
            }
        }
        val namesRoot = resolve(catalog.map["/Names"]) as? PdfDict
        val destsTree = namesRoot?.let { resolve(it.map["/Dests"]) as? PdfDict }
        if (destsTree != null) collectNameTree(destsTree, result, 0)
        return result
    }

    private fun collectNameTree(node: PdfDict, out: MutableMap<String, PdfObject>, depth: Int) {
        if (depth > 16 || out.size >= MAX_NAME_TREE_ENTRIES) return
        val names = resolve(node.map["/Names"]) as? PdfArray
        if (names != null) {
            var i = 0
            while (i + 1 < names.items.size && out.size < MAX_NAME_TREE_ENTRIES) {
                val key = when (val raw = resolve(names.items[i])) {
                    is PdfName -> raw.value
                    is PdfStr -> decodeOutlineTitle(raw.bytes)
                    else -> null
                }
                if (key != null) out[key] = names.items[i + 1]
                i += 2
            }
        }
        val kids = resolve(node.map["/Kids"]) as? PdfArray ?: return
        for (kid in kids.items) {
            (resolve(kid) as? PdfDict)?.let { collectNameTree(it, out, depth + 1) }
        }
    }

    fun extractPageText(page: PdfPage): String {
        val streams = when (val contents = resolve(page.dict.map["/Contents"])) {
            is PdfStream -> listOf(contents)
            is PdfArray -> contents.items.mapNotNull { resolve(it) as? PdfStream }
            else -> emptyList()
        }
        val fonts = resolve(page.resources?.map?.get("/Font")) as? PdfDict
        val fontCache = HashMap<String, FontDecoder>()
        val out = StringBuilder()
        for (stream in streams) {
            val data = decodeStream(stream) ?: continue
            extractFromContent(String(data, Charsets.ISO_8859_1), fonts, fontCache, out)
            if (out.isNotEmpty() && out.last() != '\n') out.append('\n')
        }
        return cleanText(out.toString())
    }

    private fun extractFromContent(
        content: String,
        fonts: PdfDict?,
        fontCache: MutableMap<String, FontDecoder>,
        out: StringBuilder,
    ) {
        val parser = PdfParser(content, 0)
        val operands = ArrayList<PdfObject>()
        var font: FontDecoder? = null
        var fontSize = 12.0
        var leading = 0.0
        var lineX = 0.0
        var lineY = 0.0
        var textY = 0.0
        var pendingBreak = false
        var lastDrawY: Double? = null

        fun emit(text: String) {
            if (text.isEmpty()) return
            if (pendingBreak && out.isNotEmpty() && out.last() != '\n') out.append('\n')
            pendingBreak = false
            val prevY = lastDrawY
            if (prevY != null && abs(textY - prevY) > maxOf(fontSize * 0.5, 1.0) && out.isNotEmpty() && out.last() != '\n') {
                out.append('\n')
            }
            out.append(text)
            lastDrawY = textY
        }

        while (true) {
            parser.skipWsAndComments()
            if (parser.eof()) break
            val c = parser.peek() ?: break
            val startsOperand = c == '/' || c == '(' || c == '<' || c == '[' ||
                c == '+' || c == '-' || c == '.' || c.isDigit()
            if (startsOperand) {
                val before = parser.pos
                val obj = try {
                    parser.parseObject()
                } catch (_: Exception) {
                    null
                }
                if (obj != null) operands += obj
                if (parser.pos == before) parser.advance()
                continue
            }
            val op = parser.readKeyword()
            if (op.isEmpty()) {
                parser.advance()
                operands.clear()
                continue
            }
            when (op) {
                "BT" -> {
                    lineX = 0.0
                    lineY = 0.0
                    textY = 0.0
                    lastDrawY = null
                    pendingBreak = false
                }

                "Tf" -> {
                    val name = (operands.getOrNull(operands.size - 2) as? PdfName)?.value
                    val size = (operands.lastOrNull() as? PdfNum)?.value
                    if (name != null) font = fontFor(name, fonts, fontCache)
                    if (size != null && size > 0.0) fontSize = size
                }

                "TL" -> (operands.lastOrNull() as? PdfNum)?.let { leading = it.value }

                "Td", "TD" -> {
                    val tx = (operands.getOrNull(operands.size - 2) as? PdfNum)?.value ?: 0.0
                    val ty = (operands.lastOrNull() as? PdfNum)?.value ?: 0.0
                    lineX += tx
                    lineY += ty
                    textY = lineY
                    if (abs(ty) > fontSize * 0.5) pendingBreak = true
                    if (op == "TD") leading = -ty
                }

                "Tm" -> {
                    if (operands.size >= 6) {
                        val e = (operands[operands.size - 2] as? PdfNum)?.value ?: 0.0
                        val f = (operands[operands.size - 1] as? PdfNum)?.value ?: 0.0
                        lineX = e
                        lineY = f
                        textY = f
                    }
                }

                "T*" -> {
                    lineY -= leading
                    textY = lineY
                    pendingBreak = true
                }

                "Tj" -> (operands.lastOrNull() as? PdfStr)?.let { emit(decodeText(it.bytes, font)) }

                "'" -> {
                    lineY -= leading
                    textY = lineY
                    pendingBreak = true
                    (operands.lastOrNull() as? PdfStr)?.let { emit(decodeText(it.bytes, font)) }
                }

                "\"" -> {
                    lineY -= leading
                    textY = lineY
                    pendingBreak = true
                    (operands.lastOrNull() as? PdfStr)?.let { emit(decodeText(it.bytes, font)) }
                }

                "TJ" -> {
                    val arr = operands.lastOrNull() as? PdfArray
                    if (arr != null) {
                        val sb = StringBuilder()
                        for (item in arr.items) {
                            when (item) {
                                is PdfStr -> sb.append(decodeText(item.bytes, font))
                                is PdfNum -> if (item.value <= -150.0) sb.append(' ')
                                else -> Unit
                            }
                        }
                        emit(sb.toString())
                    }
                }

                else -> Unit
            }
            operands.clear()
        }
    }

    private fun fontFor(name: String, fonts: PdfDict?, cache: MutableMap<String, FontDecoder>): FontDecoder? {
        cache[name]?.let { return it }
        val key = if (name.startsWith("/")) name else "/$name"
        val fontDict = resolve(fonts?.map?.get(key)) as? PdfDict ?: return null
        val decoder = try {
            buildFontDecoder(fontDict)
        } catch (_: Exception) {
            null
        } ?: return null
        cache[name] = decoder
        return decoder
    }

    private fun buildFontDecoder(fontDict: PdfDict): FontDecoder {
        val subtype = (resolve(fontDict.map["/Subtype"]) as? PdfName)?.value
        val type0 = subtype == "Type0"
        var cmapStream = resolve(fontDict.map["/ToUnicode"]) as? PdfStream
        if (type0 && cmapStream == null) {
            val descendants = resolve(fontDict.map["/DescendantFonts"]) as? PdfArray
            val descendant = descendants?.items?.firstOrNull()?.let { resolve(it) as? PdfDict }
            cmapStream = descendant?.let { resolve(it.map["/ToUnicode"]) as? PdfStream }
        }
        val map = cmapStream
            ?.let { decodeStream(it) }
            ?.let { parseCMap(String(it, Charsets.ISO_8859_1)) }
            ?: emptyMap()
        return FontDecoder(codeBytes = if (type0) 2 else 1, map = map)
    }

    companion object {
        fun parse(bytes: ByteArray): PdfDocument? {
            val text = String(bytes, Charsets.ISO_8859_1)
            val objects = HashMap<Int, PdfObject>()
            val header = Regex("(\\d+)\\s+(\\d+)\\s+obj\\b")
            var from = 0
            while (from < text.length) {
                val match = header.find(text, from) ?: break
                val num = match.groupValues[1].toIntOrNull()
                val parser = PdfParser(text, match.range.last + 1)
                val value = try {
                    parser.parseIndirectValue()
                } catch (_: Exception) {
                    null
                }
                if (num != null && num > 0 && value != null) {
                    objects.putIfAbsent(num, value)
                }
                val next = text.indexOf("endobj", parser.pos)
                from = when {
                    next >= 0 -> next + 6
                    parser.pos > match.range.last + 1 -> parser.pos
                    else -> match.range.last + 1
                }
            }
            if (objects.isEmpty()) return null

            val doc = PdfDocument(objects, encrypted = false, rootRef = null)
            try {
                doc.expandObjectStreams()
            } catch (_: Exception) {
                // 对象流展开失败不致命，后续按已有对象尽力解析
            }

            val trailerRegex = Regex("trailer\\s*<<")
            for (match in trailerRegex.findAll(text)) {
                val dictStart = text.indexOf("<<", match.range.first)
                if (dictStart < 0) continue
                val dict = try {
                    PdfParser(text, dictStart).parseObject() as? PdfDict
                } catch (_: Exception) {
                    null
                } ?: continue
                (dict.map["/Root"] as? PdfRef)?.let { doc.rootRef = it }
                if (dict.map.containsKey("/Encrypt")) doc.encrypted = true
            }
            for (stream in objects.values.filterIsInstance<PdfStream>()) {
                if ((stream.dict.map["/Type"] as? PdfName)?.value == "XRef") {
                    (stream.dict.map["/Root"] as? PdfRef)?.let { doc.rootRef = it }
                    if (stream.dict.map.containsKey("/Encrypt")) doc.encrypted = true
                }
            }
            if (!doc.encrypted && Regex("/Encrypt\\s*(\\d+\\s+\\d+\\s+R|<<)").containsMatchIn(text)) {
                doc.encrypted = true
            }
            return doc
        }
    }
}

private const val MAX_OUTLINE_DEPTH = 8
private const val MAX_NAME_TREE_ENTRIES = 2000

private class OutlineContext(
    val maxItems: Int,
    val pageIndexByDict: Map<PdfDict, Int>,
    val namedDests: Map<String, PdfObject>,
    val visited: MutableSet<PdfDict>,
) {
    val result = ArrayList<PdfOutlineItem>()
}

private fun inflate(data: ByteArray): ByteArray? {
    val inflater = Inflater()
    try {
        inflater.setInput(data)
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(8 * 1024)
        while (!inflater.finished()) {
            val count = inflater.inflate(buffer)
            if (count > 0) {
                out.write(buffer, 0, count)
            } else if (inflater.needsInput() || inflater.needsDictionary()) {
                break
            }
        }
        return if (out.size() > 0 || inflater.finished()) out.toByteArray() else null
    } catch (_: DataFormatException) {
        return null
    } finally {
        inflater.end()
    }
}

private fun asciiHexDecode(data: ByteArray): ByteArray? {
    val out = ByteArrayOutputStream()
    var high = -1
    for (b in data) {
        val c = (b.toInt() and 0xFF).toChar()
        if (c == '>') break
        if (c.isWhitespace()) continue
        val digit = Character.digit(c, 16)
        if (digit < 0) return null
        if (high < 0) {
            high = digit
        } else {
            out.write((high shl 4) or digit)
            high = -1
        }
    }
    if (high >= 0) out.write(high shl 4)
    return out.toByteArray()
}

private fun decodeText(bytes: ByteArray, font: FontDecoder?): String {
    if (font != null) return font.decode(bytes)
    val sb = StringBuilder(bytes.size)
    for (b in bytes) sb.append(winAnsiChar(b.toInt() and 0xFF))
    return sb.toString()
}

private fun winAnsiChar(code: Int): Char = when (code) {
    0x80 -> '€'
    0x82 -> '‚'
    0x83 -> 'ƒ'
    0x84 -> '„'
    0x85 -> '…'
    0x86 -> '†'
    0x87 -> '‡'
    0x88 -> 'ˆ'
    0x89 -> '‰'
    0x8A -> 'Š'
    0x8B -> '‹'
    0x8C -> 'Œ'
    0x8E -> 'Ž'
    0x91 -> '‘'
    0x92 -> '’'
    0x93 -> '“'
    0x94 -> '”'
    0x95 -> '•'
    0x96 -> '–'
    0x97 -> '—'
    0x98 -> '˜'
    0x99 -> '™'
    0x9A -> 'š'
    0x9B -> '›'
    0x9C -> 'œ'
    0x9E -> 'ž'
    0x9F -> 'Ÿ'
    else -> code.toChar()
}

private val CMap_BFCHAR = Regex("beginbfchar(.*?)endbfchar", RegexOption.DOT_MATCHES_ALL)
private val CMap_BFRANGE = Regex("beginbfrange(.*?)endbfrange", RegexOption.DOT_MATCHES_ALL)
private val CMap_HEX = Regex("<([0-9A-Fa-f\\s]+)>")
private val CMap_WS = Regex("\\s+")
private val CMap_RANGE_ENTRY = Regex(
    "<([0-9A-Fa-f]+)>\\s*<([0-9A-Fa-f]+)>\\s*(?:<([0-9A-Fa-f]+)>|\\[(.*?)\\])",
    RegexOption.DOT_MATCHES_ALL,
)

private fun parseCMap(text: String): Map<Int, String> {
    val map = HashMap<Int, String>()
    for (block in CMap_BFCHAR.findAll(text)) {
        val tokens = CMap_HEX.findAll(block.groupValues[1]).map { CMap_WS.replace(it.groupValues[1], "") }.toList()
        var i = 0
        while (i + 1 < tokens.size) {
            val src = tokens[i].toIntOrNull(16)
            val dst = hexToUnicode(tokens[i + 1])
            if (src != null && dst != null) map[src] = dst
            i += 2
        }
    }
    for (block in CMap_BFRANGE.findAll(text)) {
        for (match in CMap_RANGE_ENTRY.findAll(block.groupValues[1])) {
            val lo = match.groupValues[1].toIntOrNull(16) ?: continue
            val hi = match.groupValues[2].toIntOrNull(16) ?: continue
            if (hi < lo || hi - lo > 65535) continue
            val direct = match.groupValues[3]
            if (direct.isNotEmpty()) {
                val start = direct.toIntOrNull(16) ?: continue
                for (code in lo..hi) {
                    val cp = start + (code - lo)
                    if (cp in 0..0x10FFFF && cp !in 0xD800..0xDFFF) {
                        map[code] = String(Character.toChars(cp))
                    }
                }
            } else {
                val items = CMap_HEX.findAll(match.groupValues[4]).map { CMap_WS.replace(it.groupValues[1], "") }.toList()
                for ((offset, dstHex) in items.withIndex()) {
                    val code = lo + offset
                    if (code > hi) break
                    hexToUnicode(dstHex)?.let { map[code] = it }
                }
            }
        }
    }
    return map
}

private fun hexToUnicode(hex: String): String? {
    if (hex.isEmpty()) return null
    if (hex.length == 1) return hex.toIntOrNull(16)?.toChar()?.toString()
    if (hex.length % 2 != 0) return null
    val bytes = ByteArray(hex.length / 2)
    for (i in bytes.indices) {
        val value = hex.substring(i * 2, i * 2 + 2).toIntOrNull(16) ?: return null
        bytes[i] = value.toByte()
    }
    return when (bytes.size) {
        1 -> (bytes[0].toInt() and 0xFF).toChar().toString()
        2, 4 -> String(bytes, Charsets.UTF_16BE)
        else -> String(bytes, Charsets.UTF_16BE)
    }
}

private val PDF_MULTI_SPACE = Regex("[ \\t\\u00A0]+")

/** 大纲标题解码：带 BOM 的 UTF-16，其次严格 UTF-8 / GBK，最后回退 ISO-8859-1。 */
private fun decodeOutlineTitle(bytes: ByteArray): String {
    if (bytes.isEmpty()) return ""
    if (bytes.size >= 2) {
        val b0 = bytes[0].toInt() and 0xFF
        val b1 = bytes[1].toInt() and 0xFF
        if (b0 == 0xFE && b1 == 0xFF) return decodeStrict(bytes, 2, Charsets.UTF_16BE) ?: ""
        if (b0 == 0xFF && b1 == 0xFE) return decodeStrict(bytes, 2, Charsets.UTF_16LE) ?: ""
    }
    decodeStrict(bytes, 0, Charsets.UTF_8)?.let { return it }
    decodeStrict(bytes, 0, Charset.forName("GBK"))?.let { return it }
    return String(bytes, Charsets.ISO_8859_1)
}

private fun decodeStrict(bytes: ByteArray, offset: Int, charset: Charset): String? = try {
    val decoder = charset.newDecoder()
        .onMalformedInput(CodingErrorAction.REPORT)
        .onUnmappableCharacter(CodingErrorAction.REPORT)
    decoder.decode(ByteBuffer.wrap(bytes, offset, bytes.size - offset)).toString()
} catch (_: Exception) {
    null
}

private fun cleanText(raw: String): String {
    val lines = raw.replace("\r\n", "\n").replace('\r', '\n').split('\n')
        .map { PDF_MULTI_SPACE.replace(it, " ").trim() }
    val out = ArrayList<String>()
    var lastBlank = false
    for (line in lines) {
        if (line.isEmpty()) {
            if (out.isNotEmpty() && !lastBlank) out += ""
            lastBlank = true
        } else {
            out += line
            lastBlank = false
        }
    }
    while (out.isNotEmpty() && out.last().isEmpty()) out.removeAt(out.size - 1)
    return out.joinToString("\n")
}
