package com.zenkit.documents.domain

import java.io.ByteArrayOutputStream
import java.util.TreeMap
import java.util.zip.Inflater

/** PDF 结构检查结果：成功返回页数；加密与损坏分别返回对应状态。 */
sealed interface PdfInspection {
    data class Ok(val pageCount: Int) : PdfInspection

    data object Encrypted : PdfInspection

    data object Invalid : PdfInspection
}

/** 合并 / 拆分生成结果：成功返回新 PDF 字节；失败给出中文原因。 */
sealed interface PdfAssembleResult {
    data class Success(val bytes: ByteArray) : PdfAssembleResult

    data class Failure(val message: String) : PdfAssembleResult
}

/** 拆分多份结果的汇总：成功返回与分组一一对应的 PDF 字节。 */
sealed interface PdfSplitAssembleResult {
    data class Success(val documents: List<ByteArray>) : PdfSplitAssembleResult

    data class Failure(val message: String) : PdfSplitAssembleResult
}

/** 单份待写入的 PDF 源：完整文件字节与要保留的 0 起始页索引列表（null 表示全部页）。 */
data class PdfPageSource(val bytes: ByteArray, val pages: List<Int>? = null)

/**
 * 纯 Kotlin 的 PDF 页面级重写器（不依赖第三方库，也不经过系统 PdfDocument）：
 * - 解析源 PDF 的间接对象（支持对象流 /ObjStm、FlateDecode 与 ASCIIHexDecode），按页树顺序收集页面；
 * - 合并 / 拆分时把选中页面的对象图（资源、内容流、字体、图片等）按引用重新编号复制进一份全新的经典 PDF；
 * - 输出保留原始内容流，页面内容仍是可选中、可搜索的矢量文字而非整页位图；
 * - 丢弃页面上的批注 / 表单（/Annots）、文章串（/B）与结构树引用，不保留大纲、书签与命名目标；
 * - 加密 / 受密码保护的 PDF 与损坏文件直接拒绝，避免生成打不开的半成品。
 */
object PdfPageAssembler {
    const val MAX_PAGES = 5000

    fun inspect(bytes: ByteArray): PdfInspection {
        val doc = try {
            PdfFile.parse(bytes)
        } catch (_: Exception) {
            null
        } ?: return PdfInspection.Invalid
        if (doc.encrypted) return PdfInspection.Encrypted
        return PdfInspection.Ok(doc.pages().size)
    }

    /** 把多份源文件的选中页按顺序合并成一份 PDF。 */
    fun build(sources: List<PdfPageSource>): PdfAssembleResult {
        if (sources.isEmpty()) return PdfAssembleResult.Failure("没有可处理的 PDF 文件")
        val parsed = ArrayList<PdfFile>()
        val selections = ArrayList<List<AsmPage>>()
        var total = 0
        for (source in sources) {
            val doc = try {
                PdfFile.parse(source.bytes)
            } catch (_: Exception) {
                null
            } ?: return PdfAssembleResult.Failure("PDF 文件已损坏或格式不受支持")
            if (doc.encrypted) return PdfAssembleResult.Failure(ENCRYPTED_MESSAGE)
            val pages = doc.pages()
            if (pages.isEmpty()) return PdfAssembleResult.Failure("PDF 文件没有可读取的页面")
            val chosen = selectPages(pages, source.pages) ?: return PdfAssembleResult.Failure(
                "页码超出范围：PDF 共 ${pages.size} 页",
            )
            if (chosen.isEmpty()) return PdfAssembleResult.Failure("未选择任何页面")
            total += chosen.size
            parsed += doc
            selections += chosen
        }
        if (total > MAX_PAGES) return PdfAssembleResult.Failure("生成的 PDF 页数过多（上限 $MAX_PAGES 页）")
        return try {
            PdfAssembleResult.Success(PdfFileWriter().write(parsed, selections))
        } catch (_: Exception) {
            PdfAssembleResult.Failure("生成 PDF 失败，文件可能已损坏")
        }
    }

    /** 拆分：源文件只解析一次，按分组分别写出独立的 PDF。 */
    fun split(bytes: ByteArray, pageGroups: List<List<Int>>): PdfSplitAssembleResult {
        if (pageGroups.isEmpty()) return PdfSplitAssembleResult.Failure("未选择任何页面")
        val doc = try {
            PdfFile.parse(bytes)
        } catch (_: Exception) {
            null
        } ?: return PdfSplitAssembleResult.Failure("PDF 文件已损坏或格式不受支持")
        if (doc.encrypted) return PdfSplitAssembleResult.Failure(ENCRYPTED_MESSAGE)
        val pages = doc.pages()
        if (pages.isEmpty()) return PdfSplitAssembleResult.Failure("PDF 文件没有可读取的页面")
        val outputs = ArrayList<ByteArray>()
        for (group in pageGroups) {
            val chosen = selectPages(pages, group)
                ?: return PdfSplitAssembleResult.Failure("页码超出范围：PDF 共 ${pages.size} 页")
            if (chosen.isEmpty()) return PdfSplitAssembleResult.Failure("未选择任何页面")
            if (outputs.size + 1 > MAX_PAGES) {
                return PdfSplitAssembleResult.Failure("拆分出的文件过多（上限 $MAX_PAGES 个）")
            }
            val out = try {
                PdfFileWriter().write(listOf(doc), listOf(chosen))
            } catch (_: Exception) {
                return PdfSplitAssembleResult.Failure("生成 PDF 失败，文件可能已损坏")
            }
            outputs += out
        }
        return PdfSplitAssembleResult.Success(outputs)
    }

    private fun selectPages(pages: List<AsmPage>, indices: List<Int>?): List<AsmPage>? {
        if (indices == null) return pages
        val chosen = ArrayList<AsmPage>()
        for (index in indices) {
            if (index !in pages.indices) return null
            chosen += pages[index]
        }
        return chosen
    }

    private const val ENCRYPTED_MESSAGE = "该 PDF 已加密或受密码保护，暂不支持合并 / 拆分"
}

// ---------- 内部解析模型 ----------

private sealed interface AsmVal {
    data class Name(val raw: String) : AsmVal

    data class Num(val raw: String) : AsmVal

    /** 字符串字面量原样保留（含括号 / 尖括号），写出时逐字节还原。 */
    data class Literal(val raw: String) : AsmVal

    data class Bool(val value: Boolean) : AsmVal

    data object Null : AsmVal

    data class Arr(val items: List<AsmVal>) : AsmVal

    data class Dict(val map: LinkedHashMap<String, AsmVal>) : AsmVal

    data class Ref(val num: Int) : AsmVal

    data class Stream(val dict: Dict, val raw: ByteArray) : AsmVal
}

private data class AsmPage(
    val num: Int,
    val dict: AsmVal.Dict,
    val inherited: Map<String, AsmVal>,
)

private fun isPdfWhitespace(c: Char): Boolean =
    c == ' ' || c == '\n' || c == '\r' || c == '\t' || c == '\u000C' || c == '\u0000'

private fun isPdfDelimiter(c: Char): Boolean = c in "()<>[]{}/%"

private val INT_TOKEN = Regex("^[+-]?\\d+$")
private val NUM_TOKEN = Regex("^[+-]?(\\d+\\.?\\d*|\\.\\d+)$")

private class AsmParser(private val s: String, var pos: Int, private val end: Int = s.length) {

    fun skipWs() {
        while (pos < end) {
            val c = s[pos]
            if (isPdfWhitespace(c)) {
                pos++
                continue
            }
            if (c == '%') {
                while (pos < end && s[pos] != '\n' && s[pos] != '\r') pos++
                continue
            }
            break
        }
    }

    fun parseValue(depth: Int = 0): AsmVal? {
        if (depth > 80) return null
        skipWs()
        if (pos >= end) return null
        val c = s[pos]
        return when {
            c == '/' -> parseName()
            c == '<' && pos + 1 < end && s[pos + 1] == '<' -> parseDict(depth)
            c == '<' -> parseHexString()
            c == '[' -> parseArray(depth)
            c == '(' -> parseLiteralString()
            c == '+' || c == '-' || c == '.' || c.isDigit() -> parseNumberOrRef()
            s.startsWith("true", pos) && isTokenBoundary(pos + 4) -> {
                pos += 4
                AsmVal.Bool(true)
            }

            s.startsWith("false", pos) && isTokenBoundary(pos + 5) -> {
                pos += 5
                AsmVal.Bool(false)
            }

            s.startsWith("null", pos) && isTokenBoundary(pos + 4) -> {
                pos += 4
                AsmVal.Null
            }

            else -> null
        }
    }

    /** 间接对象体：普通对象，或「字典 + stream 二进制流」（流数据按 /Length 或 endstream 截取）。 */
    fun parseIndirectValue(): AsmVal? {
        val value = parseValue() ?: return null
        if (value !is AsmVal.Dict) return value
        val save = pos
        skipWs()
        if (!s.startsWith("stream", pos) || !isTokenBoundary(pos + 6)) {
            pos = save
            return value
        }
        pos += 6
        // stream 关键字后必须换行：兼容 \r\n、\n 与单独的 \r
        if (pos < end && s[pos] == '\r') {
            pos++
            if (pos < end && s[pos] == '\n') pos++
        } else if (pos < end && s[pos] == '\n') {
            pos++
        }
        val dataStart = pos
        val declared = (value.map["Length"] as? AsmVal.Num)?.raw?.toIntOrNull()
        var rawEnd = -1
        var nextPos = -1
        if (declared != null && declared >= 0 && dataStart + declared <= end) {
            val after = dataStart + declared
            var probe = after
            if (probe < end && s[probe] == '\r') probe++
            if (probe < end && s[probe] == '\n') probe++
            if (s.startsWith("endstream", probe)) {
                rawEnd = after
                nextPos = probe + 9
            }
        }
        if (rawEnd < 0) {
            val found = s.indexOf("endstream", dataStart)
            if (found < 0) return null
            var stop = found
            if (stop > dataStart && s[stop - 1] == '\n') stop--
            if (stop > dataStart && s[stop - 1] == '\r') stop--
            rawEnd = stop
            nextPos = found + 9
        }
        pos = nextPos
        val raw = s.substring(dataStart, rawEnd).toByteArray(Charsets.ISO_8859_1)
        return AsmVal.Stream(value, raw)
    }

    private fun parseName(): AsmVal.Name? {
        pos++ // 跳过 '/'
        val start = pos
        while (pos < end && !isPdfWhitespace(s[pos]) && !isPdfDelimiter(s[pos])) pos++
        return AsmVal.Name(s.substring(start, pos))
    }

    private fun parseLiteralString(): AsmVal? {
        val start = pos
        pos++ // 跳过 '('
        var depth = 1
        while (pos < end && depth > 0) {
            val c = s[pos]
            when {
                c == '\\' -> pos += 2
                c == '(' -> {
                    depth++
                    pos++
                }

                c == ')' -> {
                    depth--
                    pos++
                }

                else -> pos++
            }
        }
        if (depth != 0) return null
        return AsmVal.Literal(s.substring(start, pos.coerceAtMost(end)))
    }

    private fun parseHexString(): AsmVal? {
        val start = pos
        pos++ // 跳过 '<'
        val close = s.indexOf('>', pos)
        if (close < 0 || close >= end) return null
        pos = close + 1
        return AsmVal.Literal(s.substring(start, pos))
    }

    private fun parseArray(depth: Int): AsmVal? {
        pos++ // 跳过 '['
        val items = ArrayList<AsmVal>()
        while (true) {
            skipWs()
            if (pos >= end) return null
            if (s[pos] == ']') {
                pos++
                break
            }
            val item = parseValue(depth + 1) ?: return null
            items += item
        }
        return AsmVal.Arr(items)
    }

    private fun parseDict(depth: Int): AsmVal? {
        pos += 2 // 跳过 '<<'
        val map = LinkedHashMap<String, AsmVal>()
        while (true) {
            skipWs()
            if (pos >= end) return null
            if (s.startsWith(">>", pos)) {
                pos += 2
                break
            }
            val key = parseName() ?: return null
            val value = parseValue(depth + 1) ?: return null
            map[key.raw] = value
        }
        return AsmVal.Dict(map)
    }

    /** 读取数字；若形如「整数 整数 R」则识别为间接引用。 */
    private fun parseNumberOrRef(): AsmVal? {
        skipWs()
        val token = readToken()
        if (token.isEmpty() || !NUM_TOKEN.matches(token)) return null
        if (INT_TOKEN.matches(token)) {
            val first = token.toIntOrNull()
            val afterFirst = pos
            if (first != null && first >= 0) {
                skipWs()
                val second = readToken()
                if (second.isNotEmpty() && INT_TOKEN.matches(second) && second.toIntOrNull() != null) {
                    skipWs()
                    if (pos < end && s[pos] == 'R' && isTokenBoundary(pos + 1)) {
                        pos++
                        return AsmVal.Ref(first)
                    }
                }
            }
            pos = afterFirst
        }
        return AsmVal.Num(token)
    }

    private fun readToken(): String {
        val start = pos
        while (pos < end && !isPdfWhitespace(s[pos]) && !isPdfDelimiter(s[pos])) pos++
        return s.substring(start, pos)
    }

    private fun isTokenBoundary(index: Int): Boolean =
        index >= end || isPdfWhitespace(s[index]) || isPdfDelimiter(s[index])
}

private class PdfFile(
    val objects: MutableMap<Int, AsmVal>,
    var encrypted: Boolean,
    var rootRef: Int?,
) {

    fun resolve(obj: AsmVal?): AsmVal? {
        var current = obj
        var depth = 0
        while (current is AsmVal.Ref && depth++ < 32) {
            current = objects[current.num]
        }
        return if (current is AsmVal.Ref) null else current
    }

    fun findCatalog(): AsmVal.Dict? {
        rootRef?.let { ref -> (resolve(AsmVal.Ref(ref)) as? AsmVal.Dict)?.let { return it } }
        for (obj in objects.values) {
            if (obj is AsmVal.Dict && (obj.map["Type"] as? AsmVal.Name)?.raw == "Catalog") return obj
        }
        return null
    }

    fun expandObjectStreams() {
        val streams = objects.values.filterIsInstance<AsmVal.Stream>()
            .filter { (it.dict.map["Type"] as? AsmVal.Name)?.raw == "ObjStm" }
        for (stream in streams) {
            val decoded = decodeStream(stream) ?: continue
            val content = String(decoded, Charsets.ISO_8859_1)
            val count = (resolve(stream.dict.map["N"]) as? AsmVal.Num)?.raw?.toIntOrNull() ?: continue
            val first = (resolve(stream.dict.map["First"]) as? AsmVal.Num)?.raw?.toIntOrNull() ?: continue
            if (count <= 0 || count > 200_000 || first < 0 || first > content.length) continue
            val headerParser = AsmParser(content, 0)
            val pairs = ArrayList<Pair<Int, Int>>()
            for (i in 0 until count) {
                val objNum = (headerParser.parseValue() as? AsmVal.Num)?.raw?.toIntOrNull() ?: break
                val offset = (headerParser.parseValue() as? AsmVal.Num)?.raw?.toIntOrNull() ?: break
                pairs += objNum to offset
            }
            for ((num, offset) in pairs) {
                val at = first + offset
                if (num <= 0 || at < 0 || at >= content.length) continue
                val parser = AsmParser(content, at)
                val value = try {
                    parser.parseValue()
                } catch (_: Exception) {
                    null
                } ?: continue
                objects.putIfAbsent(num, value)
            }
        }
    }

    fun decodeStream(stream: AsmVal.Stream): ByteArray? {
        val filterObj = resolve(stream.dict.map["Filter"])
        val filters: List<String> = when (filterObj) {
            null -> emptyList()
            is AsmVal.Name -> listOf(filterObj.raw)
            is AsmVal.Arr -> filterObj.items.mapNotNull { (resolve(it) as? AsmVal.Name)?.raw }
            else -> return null
        }
        var data = stream.raw
        for (filter in filters) {
            data = when (filter) {
                "FlateDecode", "Fl" -> asmInflate(data) ?: return null
                "ASCIIHexDecode", "AHx" -> asmAsciiHexDecode(data) ?: return null
                else -> return null
            }
        }
        return data
    }

    fun pages(): List<AsmPage> {
        val out = ArrayList<AsmPage>()
        val visited = HashSet<Int>()
        var synthetic = 0
        val catalog = findCatalog()
        val pagesRoot = catalog?.let { resolve(it.map["Pages"]) as? AsmVal.Dict }
        val pagesRootNum = (catalog?.map?.get("Pages") as? AsmVal.Ref)?.num
        fun walk(node: AsmVal.Dict, num: Int, inherited: Map<String, AsmVal>, depth: Int) {
            if (depth > 64 || !visited.add(num)) return
            val merged = HashMap(inherited)
            for (key in INHERITABLE_KEYS) node.map[key]?.let { merged[key] = it }
            val type = (resolve(node.map["Type"]) as? AsmVal.Name)?.raw
            val kids = resolve(node.map["Kids"]) as? AsmVal.Arr
            if (type == "Pages" || (type == null && kids != null)) {
                kids?.items?.forEach { kid ->
                    when (kid) {
                        is AsmVal.Ref -> {
                            val child = resolve(kid) as? AsmVal.Dict
                            if (child != null) walk(child, kid.num, merged, depth + 1)
                        }

                        is AsmVal.Dict -> walk(kid, --synthetic, merged, depth + 1)
                        else -> {}
                    }
                }
            } else if (type == "Page" || type == null) {
                out += AsmPage(num, node, merged)
            }
        }
        if (pagesRoot != null) {
            walk(pagesRoot, pagesRootNum ?: -100_000, emptyMap(), 0)
        }
        if (out.isEmpty()) {
            for (num in objects.keys.sorted()) {
                val dict = objects[num] as? AsmVal.Dict ?: continue
                if ((dict.map["Type"] as? AsmVal.Name)?.raw == "Page") out += AsmPage(num, dict, emptyMap())
            }
        }
        return out
    }

    companion object {
        private val HEADER = Regex("(\\d+)\\s+(\\d+)\\s+obj\\b")
        private val TRAILER = Regex("trailer\\s*<<")
        private val ENCRYPT_REF = Regex("/Encrypt\\s*(\\d+\\s+\\d+\\s+R|<<)")

        fun parse(bytes: ByteArray): PdfFile? {
            val text = String(bytes, Charsets.ISO_8859_1)
            val objects = HashMap<Int, AsmVal>()
            var from = 0
            while (from < text.length) {
                val match = HEADER.find(text, from) ?: break
                val num = match.groupValues[1].toIntOrNull()
                val parser = AsmParser(text, match.range.last + 1)
                val value = try {
                    parser.parseIndirectValue()
                } catch (_: Exception) {
                    null
                }
                if (num != null && num > 0 && value != null) objects[num] = value
                val endobj = text.indexOf("endobj", parser.pos)
                from = when {
                    parser.pos > match.range.last + 1 && (endobj < 0 || parser.pos <= endobj) -> parser.pos
                    endobj >= 0 -> endobj + 6
                    else -> match.range.last + 1
                }
            }
            if (objects.isEmpty()) return null

            val doc = PdfFile(objects, encrypted = false, rootRef = null)
            try {
                doc.expandObjectStreams()
            } catch (_: Exception) {
                // 对象流展开失败不致命，按已解析到的对象尽力继续
            }
            for (match in TRAILER.findAll(text)) {
                val dictStart = text.indexOf("<<", match.range.first)
                if (dictStart < 0) continue
                val dict = try {
                    AsmParser(text, dictStart).parseValue() as? AsmVal.Dict
                } catch (_: Exception) {
                    null
                } ?: continue
                (dict.map["Root"] as? AsmVal.Ref)?.let { doc.rootRef = it.num }
                if (dict.map.containsKey("Encrypt")) doc.encrypted = true
            }
            for (stream in objects.values.filterIsInstance<AsmVal.Stream>()) {
                if ((stream.dict.map["Type"] as? AsmVal.Name)?.raw == "XRef") {
                    (stream.dict.map["Root"] as? AsmVal.Ref)?.let { doc.rootRef = it.num }
                    if (stream.dict.map.containsKey("Encrypt")) doc.encrypted = true
                }
            }
            if (!doc.encrypted && ENCRYPT_REF.containsMatchIn(text)) doc.encrypted = true
            return doc
        }
    }
}

private val INHERITABLE_KEYS = listOf("Resources", "MediaBox", "CropBox", "Rotate")

/** 新 PDF 里不保留的页面键：父节点、批注 / 表单、文章串与结构树索引。 */
private val DROPPED_PAGE_KEYS = setOf("Parent", "Annots", "B", "StructParents")

/** 从一份源 PDF 复制对象图到新文档：每个源对象编号只复制一次，引用统一改为新编号。 */
private class PdfSourceCopier(private val source: PdfFile, private val writer: PdfFileWriter) {
    private val copied = HashMap<Int, Int>()

    fun copyPage(page: AsmPage, parentRef: AsmVal.Ref): AsmVal.Dict {
        val map = LinkedHashMap<String, AsmVal>()
        for ((key, value) in page.dict.map) {
            if (key in DROPPED_PAGE_KEYS) continue
            map[key] = copyValue(value)
        }
        for ((key, value) in page.inherited) {
            if (key !in map) map[key] = copyValue(value)
        }
        map["Type"] = AsmVal.Name("Page")
        map["Parent"] = parentRef
        if ("MediaBox" !in map) {
            map["MediaBox"] = AsmVal.Arr(
                listOf(
                    AsmVal.Num("0"),
                    AsmVal.Num("0"),
                    AsmVal.Num("612"),
                    AsmVal.Num("792"),
                ),
            )
        }
        if ("Resources" !in map) map["Resources"] = AsmVal.Dict(LinkedHashMap())
        return AsmVal.Dict(map)
    }

    private fun copyValue(value: AsmVal): AsmVal = when (value) {
        is AsmVal.Ref -> copyRef(value.num)
        is AsmVal.Arr -> AsmVal.Arr(value.items.map { copyValue(it) })
        is AsmVal.Dict -> AsmVal.Dict(
            LinkedHashMap<String, AsmVal>().also { out ->
                for ((key, item) in value.map) out[key] = copyValue(item)
            },
        )

        is AsmVal.Stream -> AsmVal.Stream(copyDict(value.dict), value.raw)
        else -> value
    }

    private fun copyDict(dict: AsmVal.Dict): AsmVal.Dict =
        AsmVal.Dict(
            LinkedHashMap<String, AsmVal>().also { out ->
                for ((key, item) in dict.map) out[key] = copyValue(item)
            },
        )

    private fun copyRef(srcNum: Int): AsmVal {
        copied[srcNum]?.let { return AsmVal.Ref(it) }
        val value = source.objects[srcNum] ?: return AsmVal.Null
        val newNum = writer.alloc()
        copied[srcNum] = newNum
        writer.put(newNum, copyValue(value))
        return AsmVal.Ref(newNum)
    }
}

/** 输出新 PDF：所有对象展开写出（不写对象流）， trailers 带经典 xref 表。 */
private class PdfFileWriter {
    private val objects = TreeMap<Int, AsmVal>()
    private var nextNum = 1

    fun alloc(): Int = nextNum++

    fun put(num: Int, value: AsmVal) {
        objects[num] = value
    }

    fun write(sources: List<PdfFile>, selections: List<List<AsmPage>>): ByteArray {
        val pagesNum = alloc()
        val catalogNum = alloc()
        val pageRefs = ArrayList<AsmVal>()
        for (i in sources.indices) {
            val copier = PdfSourceCopier(sources[i], this)
            for (page in selections[i]) {
                val pageNum = alloc()
                val dict = copier.copyPage(page, AsmVal.Ref(pagesNum))
                put(pageNum, dict)
                pageRefs += AsmVal.Ref(pageNum)
            }
        }
        put(
            pagesNum,
            AsmVal.Dict(
                linkedMapOf(
                    "Type" to AsmVal.Name("Pages"),
                    "Kids" to AsmVal.Arr(pageRefs),
                    "Count" to AsmVal.Num(pageRefs.size.toString()),
                ),
            ),
        )
        put(
            catalogNum,
            AsmVal.Dict(
                linkedMapOf(
                    "Type" to AsmVal.Name("Catalog"),
                    "Pages" to AsmVal.Ref(pagesNum),
                ),
            ),
        )
        return serialize(catalogNum)
    }

    private fun serialize(catalogNum: Int): ByteArray {
        val out = ByteArrayOutputStream()
        writeAscii(out, "%PDF-1.7\n")
        out.write(byteArrayOf(0x25, 0xE2.toByte(), 0xE3.toByte(), 0xCF.toByte(), 0xD3.toByte(), 0x0A))
        val count = nextNum
        val offsets = IntArray(count) { -1 }
        for (num in 1 until count) {
            val value = objects[num] ?: AsmVal.Null
            offsets[num] = out.size()
            writeAscii(out, "$num 0 obj\n")
            writeValue(out, value, 0)
            writeAscii(out, "\nendobj\n")
        }
        val xrefOffset = out.size()
        writeAscii(out, "xref\n0 $count\n")
        writeAscii(out, "0000000000 65535 f \n")
        for (num in 1 until count) {
            val offset = offsets[num].coerceAtLeast(0).toString().padStart(10, '0')
            writeAscii(out, "$offset 00000 n \n")
        }
        writeAscii(out, "trailer\n<< /Size $count /Root $catalogNum 0 R >>\nstartxref\n$xrefOffset\n%%EOF\n")
        return out.toByteArray()
    }

    private fun writeValue(out: ByteArrayOutputStream, value: AsmVal, depth: Int) {
        if (depth > 200) return
        when (value) {
            is AsmVal.Name -> writeAscii(out, "/" + value.raw)
            is AsmVal.Num -> writeAscii(out, value.raw)
            is AsmVal.Literal -> writeAscii(out, value.raw)
            is AsmVal.Bool -> writeAscii(out, if (value.value) "true" else "false")
            AsmVal.Null -> writeAscii(out, "null")
            is AsmVal.Ref -> writeAscii(out, "${value.num} 0 R")
            is AsmVal.Arr -> {
                writeAscii(out, "[")
                value.items.forEachIndexed { index, item ->
                    if (index > 0) writeAscii(out, " ")
                    writeValue(out, item, depth + 1)
                }
                writeAscii(out, "]")
            }

            is AsmVal.Dict -> writeDict(out, value, depth)
            is AsmVal.Stream -> writeStream(out, value, depth)
        }
    }

    private fun writeDict(out: ByteArrayOutputStream, dict: AsmVal.Dict, depth: Int) {
        writeAscii(out, "<<")
        for ((key, value) in dict.map) {
            writeAscii(out, " /$key ")
            writeValue(out, value, depth + 1)
        }
        writeAscii(out, " >>")
    }

    private fun writeStream(out: ByteArrayOutputStream, stream: AsmVal.Stream, depth: Int) {
        val fixed = LinkedHashMap(stream.dict.map)
        fixed["Length"] = AsmVal.Num(stream.raw.size.toString())
        writeDict(out, AsmVal.Dict(fixed), depth)
        writeAscii(out, "\nstream\n")
        out.write(stream.raw)
        writeAscii(out, "\nendstream")
    }

    private fun writeAscii(out: ByteArrayOutputStream, text: String) {
        out.write(text.toByteArray(Charsets.ISO_8859_1))
    }
}

// ---------- 流解码 ----------

private const val MAX_DECODED_BYTES = 128 * 1024 * 1024

private fun asmInflate(data: ByteArray): ByteArray? {
    val inflater = Inflater()
    return try {
        inflater.setInput(data)
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        var overflow = false
        while (!inflater.finished()) {
            val read = inflater.inflate(buffer)
            if (read == 0) {
                if (inflater.needsInput() || inflater.needsDictionary()) break
            } else {
                out.write(buffer, 0, read)
                if (out.size() > MAX_DECODED_BYTES) {
                    overflow = true
                    break
                }
            }
        }
        if (overflow || !inflater.finished()) null else out.toByteArray()
    } catch (_: Exception) {
        null
    } finally {
        inflater.end()
    }
}

private fun asmAsciiHexDecode(data: ByteArray): ByteArray? {
    val out = ByteArrayOutputStream()
    var high = -1
    for (byte in data) {
        val c = byte.toInt().toChar()
        if (isPdfWhitespace(c)) continue
        if (c == '>') break
        val value = when (c) {
            in '0'..'9' -> c - '0'
            in 'a'..'f' -> c - 'a' + 10
            in 'A'..'F' -> c - 'A' + 10
            else -> return null
        }
        if (high < 0) {
            high = value
        } else {
            out.write((high shl 4) or value)
            high = -1
        }
    }
    if (high >= 0) out.write(high shl 4)
    return out.toByteArray()
}
