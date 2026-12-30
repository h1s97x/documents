package com.zenkit.documents.data

import android.graphics.Bitmap
import com.zenkit.documents.domain.DocumentEntry
import com.zenkit.documents.domain.DocumentKind
import com.zenkit.documents.domain.ThumbnailDiskCache
import com.zenkit.documents.domain.ThumbnailLoader
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File

/**
 * PDF 首页缩略图加载器：先按「路径 + 大小 + 修改时间」查磁盘缓存，
 * 未命中时用系统 PdfRenderer 渲染第一页并压缩为 PNG 落盘。
 */
class LocalThumbnailLoader(
    private val cache: ThumbnailDiskCache,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : ThumbnailLoader {

    override suspend fun prepare(entry: DocumentEntry): String? = withContext(io) {
        if (entry.kind != DocumentKind.PDF) return@withContext null
        val file = File(entry.path)
        if (!file.isFile) return@withContext null
        val key = cache.keyFor(entry.path, file.length(), file.lastModified())
        cache.cachedFile(key)?.let { return@withContext it.absolutePath }
        renderThumbnail(file)?.let { bytes ->
            cache.put(key, bytes)?.absolutePath
        }
    }

    /** 渲染第一页并编码为 PNG；打开失败或页面为空时返回 null。 */
    private suspend fun renderThumbnail(file: File): ByteArray? {
        val session = PdfSession.open(file) ?: return null
        return try {
            val bitmap = session.renderPage(0, THUMB_WIDTH_PX) ?: return null
            try {
                val out = ByteArrayOutputStream()
                if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) return null
                out.toByteArray()
            } finally {
                bitmap.recycle()
            }
        } finally {
            session.close()
        }
    }

    companion object {
        const val THUMB_WIDTH_PX = 200
    }
}
