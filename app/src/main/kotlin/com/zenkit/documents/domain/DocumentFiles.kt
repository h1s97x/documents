package com.zenkit.documents.domain

/** 写操作结果：成功返回落盘后的路径与文件名，失败带可展示给用户的中文原因。 */
sealed interface FileOpResult {
    data class Success(val path: String, val name: String) : FileOpResult

    data class Failure(val message: String) : FileOpResult
}

/** 编辑器读取已有纯文本的结果：成功返回解码后的文本与识别出的编码，失败区分文件过大与无法读取。 */
sealed interface PlainTextResult {
    data class Success(val text: String, val encoding: TextEncoding) : PlainTextResult

    data object TooLarge : PlainTextResult

    data object Unreadable : PlainTextResult
}

/** 读取 PDF 页数的结果：正常返回页数；加密、损坏或不存在分别标记。 */
sealed interface PdfPageCountResult {
    data class Ok(val pageCount: Int) : PdfPageCountResult

    data object Encrypted : PdfPageCountResult

    data object Unreadable : PdfPageCountResult
}

/** 批量输出（拆分 / 导出图片）结果：全部成功返回产物列表，任一步失败会清理已写出的半成品。 */
sealed interface PdfBatchResult {
    data class Success(val items: List<FileOpResult.Success>) : PdfBatchResult

    data class Failure(val message: String) : PdfBatchResult
}

/** 暂存到应用缓存后的 PDF 输入：可读路径、展示名与页数。 */
data class StagedPdf(val path: String, val name: String, val pageCount: Int)

/** 外部 PDF 输入暂存结果：全部成功返回暂存条目，任一失败给出中文原因并清理本次缓存。 */
sealed interface PdfStageResult {
    data class Success(val items: List<StagedPdf>) : PdfStageResult

    data class Failure(val message: String) : PdfStageResult
}

/**
 * 本应用新增的写操作抽象（Android 侧用 ContentResolver + File + 系统 PdfDocument 实现，
 * JVM 单测用假实现）：导入文档、新建/保存文本、文本/Markdown 转 PDF、图片转 PDF、PDF 工具。
 */
interface DocumentFiles {
    fun appDocumentsDir(): String

    fun importFromUri(uri: String): FileOpResult

    fun createTextPdf(uri: String): FileOpResult

    fun createImagePdf(uris: List<String>): FileOpResult

    /** [path] 非空表示覆盖已有文本文件（编辑器再次保存），否则在应用文档目录下按 [name] 新建。 */
    fun writeTextFile(path: String?, name: String, content: String): FileOpResult

    fun readPlainText(path: String): PlainTextResult

    /** 重命名「我的文档」内的文件：保留扩展名、重名自动追加序号，成功返回新路径与文件名。 */
    fun renameDocument(path: String, newName: String): FileOpResult = FileOpResult.Failure("暂不支持重命名")

    /** 把外部目录的文档移入「我的文档」：重名自动追加序号，成功返回新路径与文件名。 */
    fun moveToAppDir(path: String): FileOpResult = FileOpResult.Failure("暂不支持移动")

    /** 读取 PDF 页数（支持「我的文档」内的路径与暂存路径）。 */
    fun pdfPageCount(path: String): PdfPageCountResult = PdfPageCountResult.Unreadable

    /** 把外部传入的 PDF（content:// 或 file://）复制到应用缓存并读取页数，返回可直接解析的本地路径。 */
    fun stagePdfInputs(uris: List<String>): PdfStageResult = PdfStageResult.Failure("暂不支持读取该 PDF")

    /** 按给定顺序合并多个 PDF；[treeUri] 为空写入「我的文档」，否则写入用户选定的 SAF 目录。 */
    fun mergePdfs(paths: List<String>, treeUri: String? = null): FileOpResult =
        FileOpResult.Failure("暂不支持合并 PDF")

    /** 按页索引分组拆分 PDF（每组一个文件，0 起始页索引）；失败时清理已生成的半成品。 */
    fun splitPdf(path: String, pageGroups: List<List<Int>>, treeUri: String? = null): PdfBatchResult =
        PdfBatchResult.Failure("暂不支持拆分 PDF")

    /** 把指定页渲染为图片导出（PNG / JPG）；失败时清理已生成的半成品。 */
    fun exportPdfImages(
        path: String,
        pageIndices: List<Int>,
        format: PdfImageFormat,
        treeUri: String? = null,
    ): PdfBatchResult = PdfBatchResult.Failure("暂不支持导出图片")

    companion object {
        /** 编辑器整文载入文本框的大小上限，超过时提示无法编辑。 */
        const val MAX_EDIT_BYTES = 4L * 1024 * 1024
    }
}

/** 未提供写实现时的兜底（JVM 测试默认构造用）。 */
object UnsupportedDocumentFiles : DocumentFiles {
    override fun appDocumentsDir(): String = ""

    override fun importFromUri(uri: String): FileOpResult = FileOpResult.Failure("暂不支持导入")

    override fun createTextPdf(uri: String): FileOpResult = FileOpResult.Failure("暂不支持转换")

    override fun createImagePdf(uris: List<String>): FileOpResult = FileOpResult.Failure("暂不支持转换")

    override fun writeTextFile(path: String?, name: String, content: String): FileOpResult =
        FileOpResult.Failure("暂不支持保存")

    override fun readPlainText(path: String): PlainTextResult = PlainTextResult.Unreadable
}
