package com.zenkit.documents.data

import android.content.Context
import android.os.Environment
import com.zenkit.documents.domain.DocumentClassifier
import com.zenkit.documents.domain.DocumentIndex
import com.zenkit.documents.domain.DocumentKind
import com.zenkit.documents.domain.DocumentPath
import com.zenkit.documents.domain.DocumentRepository
import com.zenkit.documents.domain.DocumentScanner
import com.zenkit.documents.domain.DocxFormatException
import com.zenkit.documents.domain.DocxTextExtractor
import com.zenkit.documents.domain.EncodingDetector
import com.zenkit.documents.domain.FullTextIndex
import com.zenkit.documents.domain.OfficeTextExtractor
import com.zenkit.documents.domain.PdfOutlineItem
import com.zenkit.documents.domain.PdfTextExtractor
import com.zenkit.documents.domain.RtfTextExtractor
import com.zenkit.documents.domain.TextEncoding
import com.zenkit.documents.domain.TextLoadResult
import com.zenkit.documents.domain.UnsupportedReason
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.InputStream

class LocalDocumentRepository(
    private val context: Context,
    private val fs: LocalDocumentFileSystem = LocalDocumentFileSystem(),
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val maxTextBytes: Int = MAX_TEXT_BYTES,
    private val maxDocxBytes: Long = MAX_DOCX_BYTES,
    private val maxPdfBytes: Long = MAX_PDF_BYTES,
) : DocumentRepository {

    private val scanner = DocumentScanner(fs)

    override fun hasAccess(): Boolean = StorageAccess.hasAccess(context)

    override fun storageRoot(): String = Environment.getExternalStorageDirectory().absolutePath

    override suspend fun scan(isCancelled: () -> Boolean): DocumentIndex = withContext(io) {
        scanner.scan(storageRoot(), isCancelled = isCancelled)
    }

    override fun readTextDocument(path: String, encoding: TextEncoding?): TextLoadResult {
        return try {
            val file = File(path)
            if (!file.isFile) return TextLoadResult.Failure(UnsupportedReason.READ_FAILED)
            val size = file.length()
            val bytes = file.inputStream().use { readUpTo(it, maxTextBytes) }
            val doc = EncodingDetector.decode(bytes, forced = encoding)
            TextLoadResult.Success(
                text = doc.text,
                encoding = doc.encoding,
                truncated = doc.truncated || size > bytes.size,
            )
        } catch (_: Exception) {
            TextLoadResult.Failure(UnsupportedReason.READ_FAILED)
        }
    }

    override fun readWordDocument(path: String): TextLoadResult {
        val file = File(path)
        if (!file.isFile) return TextLoadResult.Failure(UnsupportedReason.READ_FAILED)
        if (file.length() > maxDocxBytes) return TextLoadResult.Failure(UnsupportedReason.TOO_LARGE)
        return try {
            FileInputStream(file).use { input ->
                val extracted = DocxTextExtractor.extract(input)
                TextLoadResult.Success(text = extracted.text, encoding = null, truncated = extracted.truncated)
            }
        } catch (_: DocxFormatException) {
            TextLoadResult.Failure(UnsupportedReason.READ_FAILED)
        } catch (_: Exception) {
            TextLoadResult.Failure(UnsupportedReason.READ_FAILED)
        }
    }

    override fun readRtfDocument(path: String): TextLoadResult {
        val file = File(path)
        if (!file.isFile) return TextLoadResult.Failure(UnsupportedReason.READ_FAILED)
        val size = file.length()
        if (size > maxDocxBytes) return TextLoadResult.Failure(UnsupportedReason.TOO_LARGE)
        return try {
            val bytes = file.inputStream().use { readUpTo(it, size.coerceAtMost(maxDocxBytes).toInt()) }
            val extracted = RtfTextExtractor.extract(bytes)
            TextLoadResult.Success(
                text = extracted.text,
                encoding = null,
                truncated = extracted.truncated || size > bytes.size,
            )
        } catch (_: Exception) {
            TextLoadResult.Failure(UnsupportedReason.READ_FAILED)
        }
    }

    override fun readOfficeDocument(path: String): TextLoadResult {
        val file = File(path)
        val extension = file.extension.lowercase()
        if (!OfficeTextExtractor.supports(extension)) return TextLoadResult.Failure(UnsupportedReason.READ_FAILED)
        if (!file.isFile) return TextLoadResult.Failure(UnsupportedReason.READ_FAILED)
        if (file.length() > maxDocxBytes) return TextLoadResult.Failure(UnsupportedReason.TOO_LARGE)
        return try {
            FileInputStream(file).use { input ->
                val extracted = OfficeTextExtractor.extract(input, extension)
                TextLoadResult.Success(text = extracted.text, encoding = null, truncated = extracted.truncated)
            }
        } catch (_: Exception) {
            TextLoadResult.Failure(UnsupportedReason.READ_FAILED)
        }
    }

    override fun readPdfTextPages(path: String): List<String> {
        return try {
            val file = File(path)
            if (!file.isFile || file.length() > maxPdfBytes) return emptyList()
            PdfTextExtractor.extract(file.readBytes())
        } catch (_: Exception) {
            emptyList()
        }
    }

    override fun readPdfOutline(path: String): List<PdfOutlineItem> {
        return try {
            val file = File(path)
            if (!file.isFile || file.length() > maxPdfBytes) return emptyList()
            PdfTextExtractor.extractOutline(file.readBytes())
        } catch (_: Exception) {
            emptyList()
        }
    }

    override fun readSearchableText(path: String): String {
        return try {
            val file = File(path)
            if (!file.isFile || file.length() <= 0 || file.length() > FullTextIndex.MAX_FILE_BYTES) return ""
            val ext = DocumentPath.extensionOf(file.name)
            val loaded: TextLoadResult? = when {
                ext == "docx" -> readWordDocument(path)
                ext == "rtf" -> readRtfDocument(path)
                OfficeTextExtractor.supports(ext) -> readOfficeDocument(path)
                ext == "pdf" -> {
                    val pages = readPdfTextPages(path)
                    if (pages.isEmpty()) null else TextLoadResult.Success(pages.joinToString("\n"), null, false)
                }
                DocumentClassifier.kindOf(file.name) == DocumentKind.TEXT ||
                    DocumentClassifier.kindOf(file.name) == DocumentKind.MARKDOWN -> readTextDocument(path)
                else -> null
            }
            (loaded as? TextLoadResult.Success)?.text.orEmpty()
        } catch (_: Exception) {
            ""
        }
    }

    override fun exists(path: String): Boolean = File(path).exists()

    private fun readUpTo(input: InputStream, limit: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        var remaining = limit.coerceAtLeast(0)
        while (remaining > 0) {
            val read = input.read(buffer, 0, minOf(buffer.size, remaining))
            if (read < 0) break
            out.write(buffer, 0, read)
            remaining -= read
        }
        return out.toByteArray()
    }

    companion object {
        const val MAX_TEXT_BYTES = 1 * 1024 * 1024
        const val MAX_DOCX_BYTES = 32L * 1024 * 1024
        const val MAX_PDF_BYTES = 80L * 1024 * 1024
    }
}
