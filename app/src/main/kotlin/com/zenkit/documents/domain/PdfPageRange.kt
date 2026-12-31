package com.zenkit.documents.domain

/** 页码范围里的单个区间（连续页）：[first]、[last] 为 1 起始页码，[pages] 为对应的 0 起始页索引。 */
data class PdfPageSegment(val first: Int, val last: Int, val pages: List<Int>) {
    /** 文件名 / 提示里使用的区间标签：单页为 "5"，多页为 "1-3"。 */
    val label: String
        get() = if (first == last) first.toString() else "$first-$last"
}

/** 页码范围解析结果：成功按输入顺序给出区间；失败给出可直接展示的中文提示。 */
sealed interface PdfRangeResult {
    data class Success(val segments: List<PdfPageSegment>) : PdfRangeResult

    data class Failure(val message: String) : PdfRangeResult
}

/**
 * 页码范围解析：支持 "1-3,5,7-9" 这类写法，逗号（含中文逗号、顿号、分号）分隔多个区间，
 * 连字符（含 ~ ～ – — 至 到）表示连续范围，兼容全角数字与多余空白。
 * 每段区间对应拆分 / 导出里的一个独立单元，页索引统一换算为 0 起始。
 */
object PdfPageRange {
    private val CONNECTORS = charArrayOf('-', '~', '～', '–', '—', '至', '到')

    fun parse(raw: String, totalPages: Int): PdfRangeResult {
        if (totalPages <= 0) return PdfRangeResult.Failure("这个 PDF 没有页面，无法按页码处理")
        if (raw.isBlank()) return PdfRangeResult.Failure("请输入页码范围，例如 1-3,5,7-9")
        val text = normalize(raw)
        val tokens = text.split(',').map { it.trim().replace(" ", "") }
        if (tokens.any { it.isEmpty() }) {
            return PdfRangeResult.Failure("页码范围「${raw.trim()}」中有空项，请检查逗号分隔")
        }
        val segments = ArrayList<PdfPageSegment>()
        val seen = HashSet<Int>()
        for (token in tokens) {
            val parts = splitToken(token)
            if (parts == null) {
                return PdfRangeResult.Failure("无法识别的页码「$token」，请使用 1-3 这样的范围")
            }
            val start = when (val check = parsePage(parts[0], token, totalPages)) {
                is PageCheck.Ok -> check.page
                is PageCheck.Error -> return PdfRangeResult.Failure(check.message)
            }
            val end = if (parts.size == 2) {
                when (val check = parsePage(parts[1], token, totalPages)) {
                    is PageCheck.Ok -> check.page
                    is PageCheck.Error -> return PdfRangeResult.Failure(check.message)
                }
            } else {
                start
            }
            if (start > end) {
                return PdfRangeResult.Failure("范围 $start-$end 有误：起始页不能大于结束页")
            }
            val pages = ArrayList<Int>()
            for (page in start..end) {
                if (!seen.add(page)) {
                    return PdfRangeResult.Failure("第 $page 页重复出现，请检查页码范围")
                }
                pages += page - 1
            }
            segments += PdfPageSegment(first = start, last = end, pages = pages)
        }
        return PdfRangeResult.Success(segments)
    }

    /** 全部页对应的单页区间列表（每页一段），用于逐页拆分与导出全部页。 */
    fun allPages(totalPages: Int): List<PdfPageSegment> =
        (1..totalPages.coerceAtLeast(0)).map { page -> PdfPageSegment(page, page, listOf(page - 1)) }

    private sealed interface PageCheck {
        data class Ok(val page: Int) : PageCheck

        data class Error(val message: String) : PageCheck
    }

    private fun parsePage(part: String, token: String, totalPages: Int): PageCheck {
        if (part.isEmpty()) {
            return PageCheck.Error("无法识别的页码「$token」，请使用 1-3 这样的范围")
        }
        if (part.any { !it.isDigit() }) {
            return PageCheck.Error("页码「$part」不是数字，请输入 1 到 $totalPages 之间的页码")
        }
        val page = part.toIntOrNull()
            ?: return PageCheck.Error("页码「$part」超出范围：当前 PDF 共 $totalPages 页")
        if (page < 1) {
            return PageCheck.Error("页码必须从 1 开始（当前 PDF 共 $totalPages 页）")
        }
        if (page > totalPages) {
            return PageCheck.Error("第 $page 页超出范围：当前 PDF 共 $totalPages 页")
        }
        return PageCheck.Ok(page)
    }

    /** 按连接符拆分单个片段；出现多个连接符或空片段时返回 null。 */
    private fun splitToken(token: String): List<String>? {
        var count = 0
        token.forEach { if (it in CONNECTORS) count++ }
        if (count == 0) return listOf(token)
        if (count > 1) return null
        val index = token.indexOfFirst { it in CONNECTORS }
        val left = token.substring(0, index)
        val right = token.substring(index + 1)
        if (left.isEmpty() || right.isEmpty()) return null
        return listOf(left, right)
    }

    /** 全角数字转半角，中文分隔与连接符归一化为 ASCII 逗号 / 连字符，多余空白压成单空格。 */
    private fun normalize(raw: String): String = buildString(raw.length) {
        for (ch in raw) {
            when {
                ch in '\uFF10'..'\uFF19' -> append(('0' + (ch - '\uFF10')))
                ch == '，' || ch == '、' || ch == '；' || ch == ';' -> append(',')
                ch == '～' || ch == '–' || ch == '—' || ch == '至' || ch == '到' -> append('-')
                ch == '\u3000' -> append(' ')
                else -> append(ch)
            }
        }
    }
}
