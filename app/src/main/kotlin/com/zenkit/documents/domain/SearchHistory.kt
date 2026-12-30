package com.zenkit.documents.domain

import java.util.Base64

interface SearchHistoryStore {
    fun load(): List<String>

    fun save(entries: List<String>)
}

class InMemorySearchHistoryStore(initial: List<String> = emptyList()) : SearchHistoryStore {
    var stored: List<String> = initial
        private set

    override fun load(): List<String> = stored

    override fun save(entries: List<String>) {
        stored = entries
    }
}

/** 最近搜索词：去首尾空白、合并连续空白、忽略大小写去重并置顶，最多保留 [LIMIT] 条。 */
object SearchHistory {
    const val LIMIT = 10

    fun normalize(raw: String): String = raw.trim().replace(Regex("[\\s\\u3000]+"), " ")

    fun add(entries: List<String>, rawQuery: String): List<String> {
        val query = normalize(rawQuery)
        if (query.isEmpty()) return entries
        val kept = entries.filterNot { it.equals(query, ignoreCase = true) }
        return (listOf(query) + kept).take(LIMIT)
    }

    fun remove(entries: List<String>, rawQuery: String): List<String> {
        val query = normalize(rawQuery)
        if (query.isEmpty()) return entries
        return entries.filterNot { it.equals(query, ignoreCase = true) }
    }
}

/** 搜索历史本地编码：每行 Base64(UTF-8 搜索词)，损坏行自动跳过。 */
object SearchHistoryCodec {
    fun encode(entries: List<String>): String = entries.joinToString("\n") { entry ->
        Base64.getEncoder().encodeToString(entry.toByteArray(Charsets.UTF_8))
    }

    fun decode(text: String): List<String> {
        if (text.isBlank()) return emptyList()
        val result = ArrayList<String>()
        for (line in text.lineSequence()) {
            if (line.isBlank()) continue
            val value = try {
                String(Base64.getDecoder().decode(line), Charsets.UTF_8)
            } catch (_: Exception) {
                continue
            }
            if (value.isNotBlank()) result += value
        }
        return result.take(SearchHistory.LIMIT)
    }
}
