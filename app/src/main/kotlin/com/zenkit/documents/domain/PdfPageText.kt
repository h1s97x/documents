package com.zenkit.documents.domain

/**
 * PDF 当前页文字的整理与剪贴板 / 分享文本构造。
 * 渲染层保持位图不变，文字来自纯 Kotlin 文本提取器（扫描件或加密 PDF 可能为空）。
 */
object PdfPageText {
    /** 单次复制 / 分享的正文上限，避免超长页面产生超大 Intent。 */
    const val MAX_SHARE_CHARS = 20_000

    const val EMPTY_MESSAGE = "这一页没有可复制的文字（可能是扫描件或已加密）"

    /** 取某页文字并整理首尾空白；页码越界或尚未提取时返回空串。 */
    fun pageOf(pages: List<String>?, pageIndex: Int): String {
        if (pages == null || pageIndex !in pages.indices) return ""
        return pages[pageIndex].trim()
    }

    /** 构造带标题与页码的纯文本，供剪贴板或系统分享使用；正文为空时返回空串。 */
    fun clipboardText(title: String, pageIndex: Int, pageCount: Int, text: String): String {
        val body = text.trim()
        if (body.isEmpty()) return ""
        val header = "《${title.trim()}》第 ${pageIndex + 1} 页 / 共 ${pageCount.coerceAtLeast(1)} 页"
        val clipped = if (body.length > MAX_SHARE_CHARS) {
            body.substring(0, MAX_SHARE_CHARS) + "\n…（内容过长，已截断）"
        } else {
            body
        }
        return "$header\n\n$clipped"
    }
}
