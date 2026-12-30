package com.zenkit.documents.domain

/** 全文索引中的一篇文档：记录路径、用于失效判断的大小与修改时间，以及整理后的正文。 */
data class FullTextEntry(
    val path: String,
    val size: Long,
    val modifiedAt: Long,
    val text: String,
)

/** 正文命中：文档路径与高亮摘要片段。 */
data class FullTextHit(val path: String, val snippet: String)

/** 全文索引持久化抽象：JVM 测试用内存实现，Android 侧落盘到应用缓存目录。 */
interface FullTextIndexStore {
    fun load(): List<FullTextEntry>

    fun save(entries: List<FullTextEntry>)
}

class InMemoryFullTextIndexStore : FullTextIndexStore {
    var stored: List<FullTextEntry> = emptyList()

    override fun load(): List<FullTextEntry> = stored

    override fun save(entries: List<FullTextEntry>) {
        stored = entries
    }
}

/**
 * 全文检索的纯逻辑：限定参与索引的文件类型与大小（单文件 ≤ 1 MB、最多 500 篇），
 * 正文折叠空白与截断，索引以制表符分隔的文本落盘，搜索按空格分词全部命中并截取摘要片段。
 */
object FullTextIndex {
    const val MAX_FILE_BYTES = 1L * 1024 * 1024
    const val MAX_DOCUMENTS = 500
    const val MAX_TEXT_CHARS = 60_000
    const val MAX_HITS = 50
    const val SNIPPET_RADIUS = 28

    private val whitespace = Regex("[\\s\\u00A0\\u3000]+")

    /** 该文档是否适合建全文索引：大小在 1 MB 以内，且为已支持的文本 / Office / PDF 格式。 */
    fun eligible(entry: DocumentEntry): Boolean =
        entry.size in 1..MAX_FILE_BYTES && supported(entry.name)

    fun supported(name: String): Boolean {
        val ext = DocumentPath.extensionOf(name)
        if (ext == "docx" || ext == "rtf") return true
        if (OfficeTextExtractor.supports(ext)) return true
        return when (DocumentClassifier.kindOf(name)) {
            DocumentKind.PDF, DocumentKind.TEXT, DocumentKind.MARKDOWN -> true
            else -> false
        }
    }

    fun normalize(text: String): String = text.replace(whitespace, " ").trim()

    fun clip(text: String): String {
        val normalized = normalize(text)
        return if (normalized.length > MAX_TEXT_CHARS) normalized.substring(0, MAX_TEXT_CHARS) else normalized
    }

    /** 是否可复用已有索引条目（文件大小与修改时间都未变化）。 */
    fun isFresh(entry: DocumentEntry, indexed: FullTextEntry?): Boolean =
        indexed != null && indexed.size == entry.size && indexed.modifiedAt == entry.modifiedAt

    fun search(entries: List<FullTextEntry>, query: String, maxHits: Int = MAX_HITS): List<FullTextHit> {
        val tokens = DocumentSearch.tokens(query)
        if (tokens.isEmpty() || maxHits <= 0) return emptyList()
        val hits = ArrayList<FullTextHit>()
        for (entry in entries) {
            val text = entry.text
            if (text.isEmpty()) continue
            val lower = text.lowercase()
            if (!tokens.all { lower.contains(it) }) continue
            val first = tokens.first()
            val found = lower.indexOf(first).coerceAtLeast(0)
            val start = (found - SNIPPET_RADIUS).coerceAtLeast(0)
            val end = (found + first.length + SNIPPET_RADIUS).coerceAtMost(text.length)
            val prefix = if (start > 0) "…" else ""
            val suffix = if (end < text.length) "…" else ""
            hits += FullTextHit(entry.path, prefix + text.substring(start, end).trim() + suffix)
            if (hits.size >= maxHits) break
        }
        return hits
    }

    fun encode(entries: List<FullTextEntry>): String =
        entries.joinToString("\n") { entry ->
            listOf(escape(entry.path), entry.size.toString(), entry.modifiedAt.toString(), escape(entry.text))
                .joinToString("\t")
        }

    fun decode(raw: String): List<FullTextEntry> {
        if (raw.isBlank()) return emptyList()
        val result = ArrayList<FullTextEntry>()
        for (line in raw.split('\n')) {
            if (line.isEmpty()) continue
            val parts = line.split('\t')
            if (parts.size != 4) continue
            val size = parts[1].toLongOrNull() ?: continue
            val modified = parts[2].toLongOrNull() ?: continue
            val path = unescape(parts[0])
            val text = unescape(parts[3])
            if (path.isEmpty()) continue
            result += FullTextEntry(path, size, modified, text)
        }
        return result
    }

    private fun escape(text: String): String = buildString(text.length) {
        for (ch in text) {
            when (ch) {
                '\\' -> append("\\\\")
                '\t' -> append("\\t")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                else -> append(ch)
            }
        }
    }

    private fun unescape(text: String): String = buildString(text.length) {
        var i = 0
        while (i < text.length) {
            val ch = text[i]
            if (ch == '\\' && i + 1 < text.length) {
                when (text[i + 1]) {
                    '\\' -> append('\\')
                    't' -> append('\t')
                    'n' -> append('\n')
                    'r' -> append('\r')
                    else -> append(text[i + 1])
                }
                i += 2
            } else {
                append(ch)
                i++
            }
        }
    }
}
