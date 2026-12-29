package com.zenkit.documents.domain

import java.util.Base64

/**
 * 单个文档的阅读位置：PDF 记录页码（从 0 开始），文本 / Markdown / DOCX 记录纵向滚动偏移（像素）。
 * 同一路径只保存一条，页码与滚动偏移互不干扰（一个路径只会用到其中一种）。
 */
data class ReadingPosition(
    val path: String,
    val page: Int = 0,
    val scroll: Int = 0,
)

interface ReadingPositionStore {
    fun load(): List<ReadingPosition>

    fun save(positions: List<ReadingPosition>)
}

/** 阅读位置的本地编码：每行「页码 \t 滚动偏移 \t Base64(UTF-8 路径)」，损坏行自动跳过。 */
object ReadingPositionCodec {
    fun encode(positions: List<ReadingPosition>): String = positions.joinToString("\n") { position ->
        "${position.page}\t${position.scroll}\t" +
            Base64.getEncoder().encodeToString(position.path.toByteArray(Charsets.UTF_8))
    }

    fun decode(text: String): List<ReadingPosition> {
        if (text.isBlank()) return emptyList()
        return text.lineSequence().mapNotNull { line ->
            val first = line.indexOf('\t')
            val second = if (first > 0) line.indexOf('\t', first + 1) else -1
            if (first <= 0 || second <= first + 1 || second == line.length - 1) return@mapNotNull null
            val page = line.substring(0, first).toIntOrNull() ?: return@mapNotNull null
            val scroll = line.substring(first + 1, second).toIntOrNull() ?: return@mapNotNull null
            val path = try {
                String(Base64.getDecoder().decode(line.substring(second + 1)), Charsets.UTF_8)
            } catch (_: Exception) {
                return@mapNotNull null
            }
            if (path.isEmpty()) null else ReadingPosition(path, page.coerceAtLeast(0), scroll.coerceAtLeast(0))
        }.toList()
    }
}

/**
 * 阅读位置列表操作：同一路径只保留最新一条并置顶，超出上限截断。
 * 回到原点（第 1 页且滚动到顶部）视为读完，移除记录避免下次打开被固定在第 1 页。
 */
object ReadingPositionList {
    const val DEFAULT_LIMIT = 40

    fun find(positions: List<ReadingPosition>, path: String): ReadingPosition? =
        positions.firstOrNull { it.path == path }

    fun record(
        existing: List<ReadingPosition>,
        position: ReadingPosition,
        limit: Int = DEFAULT_LIMIT,
    ): List<ReadingPosition> {
        val safeLimit = limit.coerceAtLeast(1)
        if (position.path.isEmpty()) return existing.take(safeLimit)
        val rest = existing.filterNot { it.path == position.path }
        val normalized = ReadingPosition(
            path = position.path,
            page = position.page.coerceAtLeast(0),
            scroll = position.scroll.coerceAtLeast(0),
        )
        if (normalized.page == 0 && normalized.scroll == 0) return rest.take(safeLimit)
        return (listOf(normalized) + rest).take(safeLimit)
    }
}
