package com.zenkit.documents.domain

/** 文件名高亮片段：命中搜索词的片段 [highlighted] 为 true。 */
data class HighlightSegment(val text: String, val highlighted: Boolean)

/**
 * 搜索命中高亮：与 [DocumentSearch] 的匹配规则一致——每个关键词先按子串（忽略大小写）标出全部出现位置，
 * 未按子串命中时再按字符顺序做子序列匹配，仍未命中时按拼音首字母匹配并标出对应汉字。
 */
object SearchHighlighter {
    fun segments(name: String, query: String): List<HighlightSegment> {
        if (name.isEmpty()) return emptyList()
        val tokens = DocumentSearch.tokens(query)
        if (tokens.isEmpty()) return listOf(HighlightSegment(name, false))
        val lower = lowerChars(name)
        val marked = BooleanArray(name.length)
        for (token in tokens) {
            val lowerToken = lowerChars(token)
            if (lowerToken.isEmpty()) continue
            var found = false
            var from = 0
            while (from <= lower.length - lowerToken.length) {
                val index = lower.indexOf(lowerToken, from)
                if (index < 0) break
                found = true
                for (i in index until index + lowerToken.length) marked[i] = true
                from = index + lowerToken.length.coerceAtLeast(1)
            }
            if (!found && lowerToken.length >= 2) {
                // 只有字符顺序全部命中（与 DocumentSearch 的子序列匹配一致）才高亮，半截命中不标
                val matched = ArrayList<Int>(lowerToken.length)
                var t = 0
                for (i in lower.indices) {
                    if (t < lowerToken.length && lower[i] == lowerToken[t]) {
                        matched += i
                        t++
                    }
                }
                if (t == lowerToken.length) {
                    found = true
                    for (index in matched) marked[index] = true
                }
            }
            if (!found) {
                for (index in PinyinInitials.matchIndices(name, token)) marked[index] = true
            }
        }
        return merge(name, marked)
    }

    /** 每个字符按单字符小写，保持下标与原文一一对应。 */
    private fun lowerChars(text: String): String = String(CharArray(text.length) { i -> text[i].lowercaseChar() })

    private fun merge(name: String, marked: BooleanArray): List<HighlightSegment> {
        val result = ArrayList<HighlightSegment>()
        var start = 0
        while (start < name.length) {
            var end = start
            val flag = marked[start]
            while (end < name.length && marked[end] == flag) end++
            result += HighlightSegment(name.substring(start, end), flag)
            start = end
        }
        return result
    }
}
