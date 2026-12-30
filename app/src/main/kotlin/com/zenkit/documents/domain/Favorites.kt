package com.zenkit.documents.domain

import java.util.Base64

/** 收藏的文档：路径 + 收藏时间（毫秒时间戳，最新收藏在前）。 */
data class FavoriteEntry(val path: String, val addedAt: Long)

interface FavoriteStore {
    fun load(): List<FavoriteEntry>

    fun save(entries: List<FavoriteEntry>)
}

class InMemoryFavoriteStore(initial: List<FavoriteEntry> = emptyList()) : FavoriteStore {
    var stored: List<FavoriteEntry> = initial
        private set

    override fun load(): List<FavoriteEntry> = stored

    override fun save(entries: List<FavoriteEntry>) {
        stored = entries
    }
}

/** 收藏列表的纯规则：切换、上限截断、改名路径同步、失效条目清理。 */
object FavoriteList {
    const val LIMIT = 100

    fun isFavorite(entries: List<FavoriteEntry>, path: String): Boolean = entries.any { it.path == path }

    fun toggle(entries: List<FavoriteEntry>, path: String, addedAt: Long): List<FavoriteEntry> {
        if (path.isEmpty()) return entries
        if (isFavorite(entries, path)) return entries.filterNot { it.path == path }
        return (listOf(FavoriteEntry(path, addedAt)) + entries).take(LIMIT)
    }

    fun rename(entries: List<FavoriteEntry>, oldPath: String, newPath: String): List<FavoriteEntry> =
        entries.map { if (it.path == oldPath) it.copy(path = newPath) else it }

    fun remove(entries: List<FavoriteEntry>, path: String): List<FavoriteEntry> =
        entries.filterNot { it.path == path }

    fun prune(entries: List<FavoriteEntry>, exists: (String) -> Boolean): List<FavoriteEntry> =
        entries.filter { exists(it.path) }
}

/** 收藏列表的本地编码：每行「收藏时间 \t Base64(UTF-8 路径)」，损坏行自动跳过。 */
object FavoriteCodec {
    fun encode(entries: List<FavoriteEntry>): String = entries.joinToString("\n") { entry ->
        "${entry.addedAt}\t" + Base64.getEncoder().encodeToString(entry.path.toByteArray(Charsets.UTF_8))
    }

    fun decode(text: String): List<FavoriteEntry> {
        if (text.isBlank()) return emptyList()
        return text.lineSequence().mapNotNull { line ->
            val tab = line.indexOf('\t')
            if (tab <= 0 || tab == line.length - 1) return@mapNotNull null
            val addedAt = line.substring(0, tab).toLongOrNull() ?: return@mapNotNull null
            val path = try {
                String(Base64.getDecoder().decode(line.substring(tab + 1)), Charsets.UTF_8)
            } catch (_: Exception) {
                return@mapNotNull null
            }
            if (path.isEmpty()) null else FavoriteEntry(path, addedAt.coerceAtLeast(0))
        }.toList()
    }
}
