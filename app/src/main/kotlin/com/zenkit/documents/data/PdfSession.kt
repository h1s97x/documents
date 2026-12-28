package com.zenkit.documents.data

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import java.io.Closeable
import java.io.File
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * 系统 PdfRenderer 的会话封装：同一时间只允许一个渲染任务（Mutex 串行），
 * 页面位图按 [widthPx] 等比计算高度，白底渲染。
 */
class PdfSession private constructor(
    private val descriptor: ParcelFileDescriptor,
    private val renderer: PdfRenderer,
) : Closeable {

    private val mutex = Mutex()
    private var closed = false

    val pageCount: Int
        get() = if (closed) 0 else renderer.pageCount

    suspend fun renderPage(index: Int, widthPx: Int): Bitmap? = mutex.withLock {
        if (closed || index < 0 || index >= renderer.pageCount) return@withLock null
        var page: PdfRenderer.Page? = null
        try {
            page = renderer.openPage(index)
            val width = widthPx.coerceAtLeast(1)
            val height = (width.toLong() * page.height / page.width.coerceAtLeast(1))
                .toInt()
                .coerceIn(1, MAX_BITMAP_SIDE)
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            bitmap.eraseColor(Color.WHITE)
            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            bitmap
        } catch (_: Exception) {
            null
        } finally {
            try {
                page?.close()
            } catch (_: Exception) {
                // 页面已随文档关闭
            }
        }
    }

    override fun close() {
        if (closed) return
        closed = true
        try {
            renderer.close()
        } catch (_: Exception) {
            // 忽略重复关闭
        }
        try {
            descriptor.close()
        } catch (_: Exception) {
            // 忽略重复关闭
        }
    }

    companion object {
        private const val MAX_BITMAP_SIDE = 6000

        /** 打开 PDF；文件不存在、损坏或被密码保护时返回 null。 */
        fun open(file: File): PdfSession? {
            var descriptor: ParcelFileDescriptor? = null
            return try {
                descriptor = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
                val renderer = PdfRenderer(descriptor)
                PdfSession(descriptor, renderer)
            } catch (_: Exception) {
                try {
                    descriptor?.close()
                } catch (_: Exception) {
                    // 忽略
                }
                null
            }
        }
    }
}
