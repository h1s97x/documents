package com.zenkit.documents.domain

object DocumentSearch {
    // Java 正则的 \s 不含全角空格（\u3000）与不换行空格（\u00A0），中文输入法下很常见，需要显式包含
    private val whitespace = Regex("[\\s\\u00A0\\u3000]+")

    fun tokens(query: String): List<String> =
        query.trim().lowercase().split(whitespace).filter { it.isNotEmpty() }

    /** 多关键词（空格分隔）全部命中文件名即匹配，忽略大小写。 */
    fun matches(name: String, query: String): Boolean {
        val tokens = tokens(query)
        if (tokens.isEmpty()) return true
        val lower = name.lowercase()
        return tokens.all { lower.contains(it) }
    }

    fun filter(docs: List<DocumentEntry>, query: String): List<DocumentEntry> {
        val tokens = tokens(query)
        if (tokens.isEmpty()) return docs
        return docs.filter { doc ->
            val lower = doc.name.lowercase()
            tokens.all { lower.contains(it) }
        }
    }
}
