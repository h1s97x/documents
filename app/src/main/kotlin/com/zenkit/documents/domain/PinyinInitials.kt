package com.zenkit.documents.domain

import java.nio.charset.Charset

/**
 * 汉字拼音首字母：基于 GB2312 一级汉字（按拼音排序）的编码边界推导，零依赖。
 * 一级汉字以外的不常用字返回 null，不参与首字母匹配；ASCII 字母与数字原样参与匹配。
 */
object PinyinInitials {
    private const val BOUNDARY_LETTERS = "ABCDEFGHJKLMNOPQRSTWXYZ"
    private const val BOUNDARY_CHARS = "啊芭擦搭蛾发噶哈击喀垃妈拿哦啪期然撒塌挖昔压匝"
    private const val LAST_LEVEL1_CODE = 0xD7F9
    private val gbk: Charset = Charset.forName("GBK")
    private val boundaryCodes: IntArray = IntArray(BOUNDARY_CHARS.length) { index ->
        val bytes = BOUNDARY_CHARS[index].toString().toByteArray(gbk)
        ((bytes[0].toInt() and 0xFF) shl 8) or (bytes[1].toInt() and 0xFF)
    }

    /** 单字符首字母：汉字返回小写 a-z，ASCII 字母/数字原样返回，其余返回 null。 */
    fun initialOf(ch: Char): Char? {
        if (ch in 'a'..'z' || ch in '0'..'9') return ch
        if (ch in 'A'..'Z') return ch.lowercaseChar()
        if (ch.code !in 0x4E00..0x9FFF) return null
        val bytes = ch.toString().toByteArray(gbk)
        if (bytes.size != 2) return null
        val code = ((bytes[0].toInt() and 0xFF) shl 8) or (bytes[1].toInt() and 0xFF)
        // 仅一级汉字（0xB0A1..0xD7F9）按拼音排序，可直接按编码区间判断首字母
        if (code < boundaryCodes.first() || code > LAST_LEVEL1_CODE) return null
        var index = 0
        while (index + 1 < boundaryCodes.size && code >= boundaryCodes[index + 1]) index++
        return BOUNDARY_LETTERS[index].lowercaseChar()
    }

    /** 逐字符取首字母，返回 (原文件名下标, 首字母小写) 列表，仅保留有首字母的字符。 */
    fun indexed(text: String): List<Pair<Int, Char>> {
        val result = ArrayList<Pair<Int, Char>>(text.length)
        for (index in text.indices) {
            val initial = initialOf(text[index]) ?: continue
            result += index to initial
        }
        return result
    }

    /** 文件名全部首字母小写串（仅含字母数字）。 */
    fun initials(text: String): String {
        val builder = StringBuilder(text.length)
        for (ch in text) {
            val initial = initialOf(ch) ?: continue
            builder.append(initial)
        }
        return builder.toString()
    }

    /**
     * 关键词按首字母匹配：关键词须为 2 位及以上的小写字母/数字，
     * 在文件名首字母串中按子串或子序列命中，返回命中的原文件名字符下标；未命中返回空列表。
     */
    fun matchIndices(text: String, token: String): List<Int> {
        if (!isPinyinToken(token)) return emptyList()
        val pairs = indexed(text)
        if (pairs.size < token.length) return emptyList()
        val letters = String(CharArray(pairs.size) { pairs[it].second })
        val start = letters.indexOf(token)
        if (start >= 0) {
            return List(token.length) { pairs[start + it].first }
        }
        val matched = ArrayList<Int>(token.length)
        var target = 0
        for (i in pairs.indices) {
            if (target < token.length && pairs[i].second == token[target]) {
                matched += pairs[i].first
                target++
                if (target == token.length) return matched
            }
        }
        return emptyList()
    }

    fun isPinyinToken(token: String): Boolean =
        token.length >= 2 && token.all { it in 'a'..'z' || it in '0'..'9' }
}
