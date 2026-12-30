package com.zenkit.documents.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.provider.OpenableColumns
import com.zenkit.documents.domain.DocumentClassifier
import com.zenkit.documents.domain.DocumentFiles
import com.zenkit.documents.domain.DocumentNaming
import com.zenkit.documents.domain.DocumentPath
import com.zenkit.documents.domain.EncodingDetector
import com.zenkit.documents.domain.FileOpResult
import com.zenkit.documents.domain.MarkdownPlainText
import com.zenkit.documents.domain.PdfTextLayout
import com.zenkit.documents.domain.PlainTextResult
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream

/**
 * 本地写操作实现（全程离线，不碰网络）：
 * - 导入系统文件选择器返回的 content:// 到 `<存储根>/Documents/我的文档`；
 * - 新建 / 覆盖保存 TXT（UTF-8）；
 * - 纯文本 / Markdown → PDF：用系统 `android.graphics.pdf.PdfDocument` 逐行绘制 A4 页面；
 * - 多张图片 → PDF：每张图片按 A4 页居中缩放绘制。
 */
class LocalDocumentFiles(
    context: Context,
    private val root: String,
) : DocumentFiles {
    private val appContext = context.applicationContext

    override fun appDocumentsDir(): String = DocumentNaming.appDir(root)

    private fun appDir(): File = File(DocumentNaming.appDir(root)).also { it.mkdirs() }

    override fun importFromUri(uri: String): FileOpResult {
        val parsed = Uri.parse(uri)
        val rawName = queryDisplayName(parsed) ?: parsed.lastPathSegment?.substringAfterLast('/')
        if (rawName.isNullOrBlank()) return FileOpResult.Failure("无法读取所选文件的名称")
        if (!DocumentClassifier.isDocument(rawName)) {
            return FileOpResult.Failure("不支持的文档类型：$rawName")
        }
        var target: File? = null
        return try {
            val dir = appDir()
            val name = DocumentNaming.uniqueName(
                DocumentNaming.sanitizeFileName(rawName),
                dir.list()?.toList().orEmpty(),
            )
            val file = File(dir, name)
            target = file
            val input = appContext.contentResolver.openInputStream(parsed)
                ?: return FileOpResult.Failure("无法打开所选文件")
            input.use { source ->
                file.outputStream().use { sink ->
                    copyLimited(source, sink, MAX_IMPORT_BYTES)
                }
            }
            if (!file.isFile || file.length() == 0L) {
                file.delete()
                FileOpResult.Failure("导入失败：文件为空或无法写入")
            } else {
                FileOpResult.Success(DocumentPath.normalize(file.absolutePath), name)
            }
        } catch (_: FileTooLargeException) {
            target?.delete()
            FileOpResult.Failure("文件过大（上限 ${MAX_IMPORT_BYTES / (1024 * 1024)} MB），无法导入")
        } catch (_: Exception) {
            target?.delete()
            FileOpResult.Failure("导入失败，请重试")
        }
    }

    override fun writeTextFile(path: String?, name: String, content: String): FileOpResult {
        var created: File? = null
        return try {
            val dir = appDir()
            val overwrite = !path.isNullOrBlank() && File(path).isFile
            val target = if (overwrite) {
                File(path!!)
            } else {
                val desired = DocumentNaming.ensureTextFileName(name)
                val unique = DocumentNaming.uniqueName(desired, dir.list()?.toList().orEmpty())
                File(dir, unique).also { created = it }
            }
            target.parentFile?.mkdirs()
            // 先写同目录临时文件再整体替换，覆盖保存中途失败时原文件内容不会被截断
            val tmp = File(target.parentFile, ".${target.name}.tmp")
            val bytes = content.toByteArray(Charsets.UTF_8)
            try {
                tmp.outputStream().use { it.write(bytes) }
                if (!tmp.renameTo(target)) {
                    // 个别文件系统不支持改名覆盖已有文件，退回直接写入
                    target.outputStream().use { it.write(bytes) }
                    tmp.delete()
                }
            } catch (e: Exception) {
                tmp.delete()
                throw e
            }
            FileOpResult.Success(DocumentPath.normalize(target.absolutePath), target.name)
        } catch (_: Exception) {
            created?.delete()
            FileOpResult.Failure("保存失败，请检查存储空间后重试")
        }
    }

    override fun readPlainText(path: String): PlainTextResult {
        return try {
            val file = File(path)
            if (!file.isFile) return PlainTextResult.Unreadable
            // 编辑器是整文载入文本框，超大文件直接拒绝，避免内存占用过高
            if (file.length() > DocumentFiles.MAX_EDIT_BYTES) return PlainTextResult.TooLarge
            // 与阅读器一致自动识别编码（GB18030 / UTF-16 / UTF-8），保存时统一写回 UTF-8
            val decoded = EncodingDetector.decode(file.readBytes())
            PlainTextResult.Success(decoded.text, decoded.encoding)
        } catch (_: Exception) {
            PlainTextResult.Unreadable
        }
    }

    override fun renameDocument(path: String, newName: String): FileOpResult {
        val source = File(path)
        if (!source.isFile) return FileOpResult.Failure("文件已不存在，可能已被移动或删除")
        val dir = source.parentFile ?: return FileOpResult.Failure("无法重命名该文件")
        return try {
            // 排除自身文件名后再做重名规避，避免大小写改名被误加序号
            val siblings = dir.list()?.filterNot { it.equals(source.name, ignoreCase = true) }.orEmpty()
            val finalName = DocumentNaming.uniqueName(DocumentNaming.sanitizeFileName(newName), siblings)
            val target = File(dir, finalName)
            if (!source.renameTo(target)) {
                FileOpResult.Failure("重命名失败，请检查存储权限后重试")
            } else {
                FileOpResult.Success(DocumentPath.normalize(target.absolutePath), target.name)
            }
        } catch (_: Exception) {
            FileOpResult.Failure("重命名失败，请检查存储权限后重试")
        }
    }

    override fun moveToAppDir(path: String): FileOpResult {
        val source = File(path)
        if (!source.isFile) return FileOpResult.Failure("文件已不存在，可能已被移动或删除")
        return try {
            val dir = appDir()
            if (source.parentFile?.canonicalPath == dir.canonicalPath) {
                return FileOpResult.Failure("文件已在「我的文档」中")
            }
            val unique = DocumentNaming.uniqueName(
                DocumentNaming.sanitizeFileName(source.name),
                dir.list()?.toList().orEmpty(),
            )
            val target = File(dir, unique)
            if (!source.renameTo(target)) {
                FileOpResult.Failure("移动失败，请检查存储权限后重试")
            } else {
                FileOpResult.Success(DocumentPath.normalize(target.absolutePath), target.name)
            }
        } catch (_: Exception) {
            FileOpResult.Failure("移动失败，请检查存储权限后重试")
        }
    }

    override fun createTextPdf(uri: String): FileOpResult {
        val parsed = Uri.parse(uri)
        val sourceName = queryDisplayName(parsed) ?: parsed.lastPathSegment?.substringAfterLast('/') ?: "文档.txt"
        val extension = DocumentPath.extensionOf(sourceName)
        if (extension !in TEXT_PDF_EXTENSIONS) {
            return FileOpResult.Failure("仅支持文本或 Markdown 文件（txt / md 等）")
        }
        var target: File? = null
        return try {
            val bytes = appContext.contentResolver.openInputStream(parsed)?.use { input ->
                val out = java.io.ByteArrayOutputStream()
                copyLimited(input, out, MAX_TEXT_TO_PDF_BYTES)
                out.toByteArray()
            } ?: return FileOpResult.Failure("无法打开所选文件")
            if (bytes.isEmpty()) return FileOpResult.Failure("文件内容为空，无法生成 PDF")
            val decoded = EncodingDetector.decode(bytes).text
            val plain = if (extension in MARKDOWN_EXTENSIONS) MarkdownPlainText.toPlainText(decoded) else decoded
            val body = plain.ifBlank { " " }
            val pages = PdfTextLayout.paginate(body)
            val dir = appDir()
            val name = DocumentNaming.uniqueName(
                DocumentNaming.pdfFileNameFor(sourceName),
                dir.list()?.toList().orEmpty(),
            )
            val file = File(dir, name)
            target = file
            writeTextPdf(file, pages)
            FileOpResult.Success(DocumentPath.normalize(file.absolutePath), name)
        } catch (_: FileTooLargeException) {
            target?.delete()
            FileOpResult.Failure("文件过大（上限 ${MAX_TEXT_TO_PDF_BYTES / (1024 * 1024)} MB），无法生成 PDF")
        } catch (_: Exception) {
            target?.delete()
            FileOpResult.Failure("生成 PDF 失败，请重试")
        }
    }

    override fun createImagePdf(uris: List<String>): FileOpResult {
        if (uris.isEmpty()) return FileOpResult.Failure("未选择图片")
        if (uris.size > MAX_IMAGE_PDF_PAGES) {
            return FileOpResult.Failure("一次最多选择 $MAX_IMAGE_PDF_PAGES 张图片")
        }
        var document: PdfDocument? = null
        var target: File? = null
        var pages = 0
        return try {
            val paint = Paint(Paint.FILTER_BITMAP_FLAG)
            val area = RectF(
                PAGE_MARGIN,
                PAGE_MARGIN,
                (PAGE_WIDTH - PAGE_MARGIN).toFloat(),
                (PAGE_HEIGHT - PAGE_MARGIN).toFloat(),
            )
            // 逐张解码 → 绘制 → 立即回收，任意时刻只占一张图片的内存，避免多图 OOM
            for (uri in uris) {
                val bitmap = decodeSampledBitmap(Uri.parse(uri)) ?: continue
                try {
                    val pdf = document ?: PdfDocument().also { document = it }
                    val page = pdf.startPage(
                        PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pages + 1).create(),
                    )
                    val canvas: Canvas = page.canvas
                    canvas.drawColor(Color.WHITE)
                    val scale = minOf(area.width() / bitmap.width, area.height() / bitmap.height)
                    val drawWidth = bitmap.width * scale
                    val drawHeight = bitmap.height * scale
                    val left = area.left + (area.width() - drawWidth) / 2f
                    val top = area.top + (area.height() - drawHeight) / 2f
                    val dest = Rect()
                    dest.set(
                        left.toInt(),
                        top.toInt(),
                        (left + drawWidth).toInt(),
                        (top + drawHeight).toInt(),
                    )
                    canvas.drawBitmap(bitmap, null, dest, paint)
                    pdf.finishPage(page)
                    pages++
                } finally {
                    if (!bitmap.isRecycled) bitmap.recycle()
                }
            }
            val pdf = document
            if (pdf == null || pages == 0) return FileOpResult.Failure("无法读取所选图片")
            val dir = appDir()
            val name = DocumentNaming.uniqueName(
                DocumentNaming.pdfFileNameFor("图片转PDF"),
                dir.list()?.toList().orEmpty(),
            )
            val file = File(dir, name)
            target = file
            FileOutputStream(file).use { pdf.writeTo(it) }
            if (!file.isFile || file.length() == 0L) {
                file.delete()
                FileOpResult.Failure("生成 PDF 失败，请重试")
            } else {
                FileOpResult.Success(DocumentPath.normalize(file.absolutePath), name)
            }
        } catch (_: Exception) {
            target?.delete()
            FileOpResult.Failure("生成 PDF 失败，请重试")
        } finally {
            try {
                document?.close()
            } catch (_: Exception) {
            }
        }
    }

    private fun writeTextPdf(target: File, pages: List<List<String>>) {
        val document = PdfDocument()
        try {
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.BLACK
                textSize = 11f
                typeface = Typeface.SANS_SERIF
            }
            pages.forEachIndexed { index, lines ->
                val page = document.startPage(
                    PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, index + 1).create(),
                )
                val canvas = page.canvas
                canvas.drawColor(Color.WHITE)
                var y = MARGIN_TOP
                for (line in lines) {
                    canvas.drawText(line, MARGIN_LEFT, y, paint)
                    y += LINE_HEIGHT
                }
                document.finishPage(page)
            }
            FileOutputStream(target).use { document.writeTo(it) }
        } finally {
            document.close()
        }
        if (!target.isFile || target.length() == 0L) throw IllegalStateException("PDF 写入失败")
    }

    private fun decodeSampledBitmap(uri: Uri): Bitmap? {
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            appContext.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            var sample = 1
            while (bounds.outWidth / sample > MAX_IMAGE_SIDE || bounds.outHeight / sample > MAX_IMAGE_SIDE) {
                sample *= 2
            }
            val options = BitmapFactory.Options().apply { inSampleSize = sample }
            appContext.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, options)
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun queryDisplayName(uri: Uri): String? = try {
        appContext.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (index >= 0) cursor.getString(index) else null
                } else {
                    null
                }
            }
    } catch (_: Exception) {
        null
    }

    private fun copyLimited(input: InputStream, output: java.io.OutputStream, limit: Long) {
        val buffer = ByteArray(64 * 1024)
        var total = 0L
        while (true) {
            val read = input.read(buffer)
            if (read <= 0) break
            total += read
            if (total > limit) throw FileTooLargeException()
            output.write(buffer, 0, read)
        }
        output.flush()
    }

    /** 超过导入 / 转换大小上限时抛出，由调用方给出明确的大小提示并清理半成品文件。 */
    private class FileTooLargeException : Exception()

    private companion object {
        const val MAX_IMPORT_BYTES = 128L * 1024 * 1024
        const val MAX_TEXT_TO_PDF_BYTES = 4L * 1024 * 1024
        const val MAX_IMAGE_PDF_PAGES = 50
        const val MAX_IMAGE_SIDE = 2400
        const val PAGE_WIDTH = 595
        const val PAGE_HEIGHT = 842
        const val PAGE_MARGIN = 24f
        const val MARGIN_LEFT = 40f
        const val MARGIN_TOP = 48f
        const val LINE_HEIGHT = 16f
        val TEXT_PDF_EXTENSIONS = setOf(
            "txt", "md", "markdown", "mdown", "log", "csv", "tsv", "json", "xml", "ini", "cfg", "conf",
        )
        val MARKDOWN_EXTENSIONS = setOf("md", "markdown", "mdown")
    }
}
