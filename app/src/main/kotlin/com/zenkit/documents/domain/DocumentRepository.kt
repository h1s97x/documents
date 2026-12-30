package com.zenkit.documents.domain

/** 读取文本类内容的结果：成功时带编码信息，失败时给出不可查看的原因。 */
sealed interface TextLoadResult {
    data class Success(
        val text: String,
        val encoding: TextEncoding?,
        val truncated: Boolean,
    ) : TextLoadResult

    data class Failure(val reason: UnsupportedReason) : TextLoadResult
}

/** 文档数据源抽象，UI 层通过 ViewModel 调用，实现层负责系统存储、文件读取与内容解析。 */
interface DocumentRepository {
    fun hasAccess(): Boolean

    fun storageRoot(): String

    suspend fun scan(isCancelled: () -> Boolean = { false }): DocumentIndex

    /** 纯文本 / Markdown 等文本文件：按字节上限读取并识别编码；[encoding] 非空时按指定编码解码。 */
    fun readTextDocument(path: String, encoding: TextEncoding? = null): TextLoadResult

    /** .docx 文件：提取纯文本；不支持的旧格式由调用方自行判定。 */
    fun readWordDocument(path: String): TextLoadResult

    /** .rtf 文件：提取正文纯文本；失败时给出原因。 */
    fun readRtfDocument(path: String): TextLoadResult

    /** .xlsx / .pptx / .ods / .odp / .epub：从压缩包中提取纯文本；不支持的扩展名由调用方自行判定。 */
    fun readOfficeDocument(path: String): TextLoadResult

    /** PDF 每页文本（供页内搜索）；加密、扫描件或无法解析时返回空列表。 */
    fun readPdfTextPages(path: String): List<String>

    /** PDF 目录（书签）大纲，按先序返回；没有目录、加密或无法解析时返回空列表。 */
    fun readPdfOutline(path: String): List<PdfOutlineItem> = emptyList()

    /** 供全文索引使用的正文纯文本（1 MB 以内的文本 / Office / PDF）；不支持或读取失败返回空串。 */
    fun readSearchableText(path: String): String = ""

    fun exists(path: String): Boolean
}

interface RecentStore {
    fun load(): List<RecentEntry>

    fun save(entries: List<RecentEntry>)
}

interface SettingsStore {
    fun load(): ReaderSettings

    fun save(settings: ReaderSettings)
}
