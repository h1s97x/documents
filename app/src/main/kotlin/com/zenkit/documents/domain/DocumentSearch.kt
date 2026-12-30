package com.zenkit.documents.domain

object DocumentSearch {
    // Java 正则的 \s 不含全角空格（\u3000）与不换行空格（\u00A0），中文输入法下很常见，需要显式包含
    private val whitespace = Regex("[\\s\\u00A0\\u3000]+")

    fun tokens(query: String): List<String> =
        query.trim().lowercase().split(whitespace).filter { it.isNotEmpty() }

    /**
     * 多关键词（空格分隔）全部命中文件名即匹配，忽略大小写。
     * 每个关键词依次尝试：子串匹配、模糊子序列匹配（字符按顺序出现）、拼音首字母匹配（如 cwbg 命中「财务报告」）。
     */
    fun matches(name: String, query: String): Boolean {
        val tokens = tokens(query)
        if (tokens.isEmpty()) return true
        return matchesAll(name, tokens)
    }

    fun filter(docs: List<DocumentEntry>, query: String): List<DocumentEntry> {
        val tokens = tokens(query)
        if (tokens.isEmpty()) return docs
        return docs.filter { doc -> matchesAll(doc.name, tokens) }
    }

    private fun matchesAll(name: String, tokens: List<String>): Boolean {
        val lowerName = name.lowercase()
        return tokens.all { token ->
            lowerName.contains(token) ||
                isSubsequence(token, lowerName) ||
                PinyinInitials.matchIndices(name, token).isNotEmpty()
        }
    }

    /** 关键词字符在文件名中按顺序出现即命中；单字符等价于子串匹配，直接跳过。 */
    private fun isSubsequence(needle: String, haystack: String): Boolean {
        if (needle.length < 2) return false
        var i = 0
        for (ch in haystack) {
            if (ch == needle[i]) {
                i++
                if (i == needle.length) return true
            }
        }
        return false
    }
}
