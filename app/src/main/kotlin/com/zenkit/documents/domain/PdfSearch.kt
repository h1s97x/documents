package com.zenkit.documents.domain

data class PdfSearchHit(
    val pageIndex: Int,
    val snippet: String,
)

/** PDF 页面文本搜索：忽略大小写与空白差异，每页最多返回一条命中片段。 */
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
        for ((index, page) in pages.withIndex()) {
            val text = normalize(page)
            val found = text.lowercase().indexOf(needle)
            if (found < 0) continue
            val start = (found - radius.coerceAtLeast(0)).coerceAtLeast(0)
            val end = (found + needle.length + radius.coerceAtLeast(0)).coerceAtMost(text.length)
            val prefix = if (start > 0) "…" else ""
            val suffix = if (end < text.length) "…" else ""
            val snippet = prefix + text.substring(start, end).trim() + suffix
            hits += PdfSearchHit(pageIndex = index, snippet = snippet)
            if (hits.size >= maxHits) break
        }
        return hits
    }
}
