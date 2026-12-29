package com.zenkit.documents.domain

import java.util.Base64

/** 最近文档的本地编码：每行「打开时间戳 \t Base64(UTF-8 路径)」。 */
object RecentCodec {
    fun encode(entries: List<RecentEntry>): String = entries.joinToString("\n") { entry ->
        "${entry.openedAt}\t" + Base64.getEncoder().encodeToString(entry.path.toByteArray(Charsets.UTF_8))
    }

    fun decode(text: String): List<RecentEntry> {
        if (text.isBlank()) return emptyList()
        return text.lineSequence().mapNotNull { line ->
            val tab = line.indexOf('\t')
            if (tab <= 0 || tab == line.length - 1) return@mapNotNull null
            val openedAt = line.substring(0, tab).toLongOrNull() ?: return@mapNotNull null
            val path = try {
                String(Base64.getDecoder().decode(line.substring(tab + 1)), Charsets.UTF_8)
            } catch (_: Exception) {
                return@mapNotNull null
            }
            if (path.isEmpty()) null else RecentEntry(path, openedAt)
        }.toList()
    }
}

object RecentList {
    const val DEFAULT_LIMIT = 12

    /** 记录一次打开：同一路径只保留最新一条并置顶，超出上限截断。 */
    fun record(
        existing: List<RecentEntry>,
        path: String,
        now: Long,
        limit: Int = DEFAULT_LIMIT,
    ): List<RecentEntry> {
        val safeLimit = limit.coerceAtLeast(1)
        if (path.isEmpty()) return existing.take(safeLimit)
        val rest = existing.filterNot { it.path == path }
        return (listOf(RecentEntry(path, now)) + rest).take(safeLimit)
    }

    /** 清理已不存在的文件。 */
    fun prune(entries: List<RecentEntry>, existingPaths: Set<String>): List<RecentEntry> =
        entries.filter { it.path in existingPaths }
}
