package com.zenkit.documents.domain

data class PdfSearchHit(
    val pageIndex: Int,
    val snippet: String,
)

/** PDF 页面文本搜索：忽略大小写与空白差异，同一页出现多处时逐条返回各自语境的命中片段，总数受 [MAX_HITS] 限制。 */
object PdfSearch {
    const val MAX_HITS = 50
    const val DEFAULT_RADIUS = 20

    private val whitespace = Regex("[\\s\\u00A0\\u3000]+")

    fun normalize(text: String): String = text.replace(whitespace, " ").trim()

    fun search(
        pages: List<String>,
        query: String,
        maxHits: Int = MAX_HITS,
        radius: Int = DEFAULT_RADIUS,
    ): List<PdfSearchHit> {
        val needle = normalize(query).lowercase()
        if (needle.isEmpty() || maxHits <= 0) return emptyList()
        val hits = ArrayList<PdfSearchHit>()
        val context = radius.coerceAtLeast(0)
        for ((index, page) in pages.withIndex()) {
            if (hits.size >= maxHits) break
            val text = normalize(page)
            val lower = text.lowercase()
            var from = 0
            while (hits.size < maxHits) {
                val found = lower.indexOf(needle, from)
                if (found < 0) break
                val start = (found - context).coerceAtLeast(0)
                val end = (found + needle.length + context).coerceAtMost(text.length)
                val prefix = if (start > 0) "…" else ""
                val suffix = if (end < text.length) "…" else ""
                val snippet = prefix + text.substring(start, end).trim() + suffix
                hits += PdfSearchHit(pageIndex = index, snippet = snippet)
                from = found + needle.length
            }
        }
        return hits
    }
}
