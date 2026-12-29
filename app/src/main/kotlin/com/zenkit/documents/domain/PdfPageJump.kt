package com.zenkit.documents.domain

/**
 * PDF 跳页输入的解析与校验：把用户输入的页码文本换算成从 0 开始的页索引。
 * 只接受 1..[pageCount] 范围内的纯数字（兼容全角数字与首尾空白），其余输入返回 null。
 */
object PdfPageJump {
    fun parse(input: String, pageCount: Int): Int? {
        if (pageCount <= 0) return null
        val digits = buildString {
            for (ch in input.trim()) {
                when (ch) {
                    in '0'..'9' -> append(ch)
                    in '\uFF10'..'\uFF19' -> append('0' + (ch - '\uFF10'))
                    else -> return null
                }
            }
        }
        if (digits.isEmpty() || digits.length > 9) return null
        val page = digits.toIntOrNull() ?: return null
        if (page !in 1..pageCount) return null
        return page - 1
    }
}
