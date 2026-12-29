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
        return try {
            val dir = appDir()
            val name = DocumentNaming.uniqueName(
                DocumentNaming.sanitizeFileName(rawName),
                dir.list()?.toList().orEmpty(),
            )
            val target = File(dir, name)
            val input = appContext.contentResolver.openInputStream(parsed)
                ?: return FileOpResult.Failure("无法打开所选文件")
            input.use { source ->
                target.outputStream().use { sink ->
                    copyLimited(source, sink, MAX_IMPORT_BYTES)
                }
            }
            if (!target.isFile || target.length() == 0L) {
                target.delete()
                FileOpResult.Failure("导入失败：文件为空或无法写入")
            } else {
                FileOpResult.Success(DocumentPath.normalize(target.absolutePath), name)
            }
        } catch (_: Exception) {
            FileOpResult.Failure("导入失败，请重试")
        }
    }

    override fun writeTextFile(path: String?, name: String, content: String): FileOpResult {
        return try {
            val dir = appDir()
            val target = if (!path.isNullOrBlank() && File(path).isFile) {
                File(path)
            } else {
                val desired = DocumentNaming.ensureTextFileName(name)
                val unique = DocumentNaming.uniqueName(desired, dir.list()?.toList().orEmpty())
                File(dir, unique)
            }
            target.parentFile?.mkdirs()
            target.outputStream().use { it.write(content.toByteArray(Charsets.UTF_8)) }
            FileOpResult.Success(DocumentPath.normalize(target.absolutePath), target.name)
        } catch (_: Exception) {
            FileOpResult.Failure("保存失败，请检查存储空间后重试")
        }
    }

    override fun readPlainText(path: String): String? {
        return try {
            val file = File(path)
            if (!file.isFile) null else file.readText(Charsets.UTF_8)
        } catch (_: Exception) {
            null
        }
    }

    override fun createTextPdf(uri: String): FileOpResult {
        val parsed = Uri.parse(uri)
        val sourceName = queryDisplayName(parsed) ?: parsed.lastPathSegment?.substringAfterLast('/') ?: "文档.txt"
        val extension = DocumentPath.extensionOf(sourceName)
        if (extension !in TEXT_PDF_EXTENSIONS) {
            return FileOpResult.Failure("仅支持文本或 Markdown 文件（txt / md 等）")
        }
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
            val target = File(dir, name)
            writeTextPdf(target, pages)
            FileOpResult.Success(DocumentPath.normalize(target.absolutePath), name)
        } catch (_: Exception) {
            FileOpResult.Failure("生成 PDF 失败，请重试")
        }
    }

    override fun createImagePdf(uris: List<String>): FileOpResult {
        if (uris.isEmpty()) return FileOpResult.Failure("未选择图片")
        val bitmaps = ArrayList<Bitmap>()
        try {
            for (uri in uris) {
                decodeSampledBitmap(Uri.parse(uri))?.let { bitmaps += it }
            }
            if (bitmaps.isEmpty()) return FileOpResult.Failure("无法读取所选图片")
            val dir = appDir()
            val name = DocumentNaming.uniqueName(
                DocumentNaming.pdfFileNameFor("图片转PDF"),
                dir.list()?.toList().orEmpty(),
            )
            val target = File(dir, name)
            writeImagePdf(target, bitmaps)
            return FileOpResult.Success(DocumentPath.normalize(target.absolutePath), name)
        } catch (_: Exception) {
            return FileOpResult.Failure("生成 PDF 失败，请重试")
        } finally {
            for (bitmap in bitmaps) {
                if (!bitmap.isRecycled) bitmap.recycle()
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

    private fun writeImagePdf(target: File, bitmaps: List<Bitmap>) {
        val document = PdfDocument()
        try {
            val paint = Paint(Paint.FILTER_BITMAP_FLAG)
            val area = RectF(
                PAGE_MARGIN,
                PAGE_MARGIN,
                (PAGE_WIDTH - PAGE_MARGIN).toFloat(),
                (PAGE_HEIGHT - PAGE_MARGIN).toFloat(),
            )
            bitmaps.forEachIndexed { index, bitmap ->
                val page = document.startPage(
                    PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, index + 1).create(),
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

    private fun queryDisplayName(uri: Uri): String? {
        return try {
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
    }

    private fun copyLimited(input: InputStream, output: java.io.OutputStream, limit: Long) {
        val buffer = ByteArray(64 * 1024)
        var total = 0L
        while (true) {
            val read = input.read(buffer)
            if (read <= 0) break
            total += read
            if (total > limit) throw IllegalStateException("文件过大")
            output.write(buffer, 0, read)
        }
        output.flush()
    }

    private companion object {
        const val MAX_IMPORT_BYTES = 128L * 1024 * 1024
        const val MAX_TEXT_TO_PDF_BYTES = 4L * 1024 * 1024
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
