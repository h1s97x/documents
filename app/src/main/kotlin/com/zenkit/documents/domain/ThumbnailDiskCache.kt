package com.zenkit.documents.domain

import java.io.File
import java.security.MessageDigest

/**
 * 列表缩略图的磁盘缓存：按「路径 + 文件大小 + 修改时间」生成 key，
 * 命中时刷新文件修改时间作为 LRU 依据；写入超出条数或总字节上限时淘汰最久未用的条目。
 */
class ThumbnailDiskCache(
    private val dir: File,
    private val maxEntries: Int = DEFAULT_MAX_ENTRIES,
    private val maxBytes: Long = DEFAULT_MAX_BYTES,
) {

    /** 生成缓存 key：同一路径在大小或修改时间变化后会得到不同的 key。 */
    fun keyFor(path: String, size: Long, modifiedAt: Long): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest("$path|$size|$modifiedAt".toByteArray(Charsets.UTF_8))
        return digest.take(KEY_BYTES).joinToString("") { "%02x".format(it) }
    }

    /** 返回已缓存的缩略图文件；不存在或为空文件时返回 null。命中会刷新访问时间。 */
    @Synchronized
    fun cachedFile(key: String): File? {
        if (!isValidKey(key)) return null
        val file = File(dir, "$key.png")
        if (!file.isFile || file.length() == 0L) return null
        file.setLastModified(System.currentTimeMillis())
        return file
    }

    /** 写入缩略图字节并返回落盘文件；空内容、超出总字节上限或写入失败时返回 null。 */
    @Synchronized
    fun put(key: String, bytes: ByteArray): File? {
        if (!isValidKey(key) || bytes.isEmpty() || maxEntries <= 0 || bytes.size > maxBytes) return null
        return try {
            if (!dir.isDirectory && !dir.mkdirs()) return null
            val target = File(dir, "$key.png")
            val temp = File(dir, "$key.tmp")
            temp.writeBytes(bytes)
            if (target.exists()) target.delete()
            if (!temp.renameTo(target)) {
                temp.delete()
                return null
            }
            target.setLastModified(System.currentTimeMillis())
            evict(keep = target)
            target
        } catch (_: Exception) {
            null
        }
    }

    /** 清空缓存目录下的缩略图与临时文件。 */
    @Synchronized
    fun clear() {
        try {
            dir.listFiles()?.forEach { file ->
                if (file.isFile) file.delete()
            }
        } catch (_: Exception) {
            // 目录不可读时无事可做
        }
    }

    private fun evict(keep: File) {
        val files = dir.listFiles()?.filter { it.isFile && it != keep && it.name.endsWith(PNG_SUFFIX) }
            ?: return
        if (files.size < maxEntries && files.sumOf { it.length() } + keep.length() <= maxBytes) return
        val ordered = files.sortedWith(compareBy<File> { it.lastModified() }.thenBy { it.name })
        var count = ordered.size + 1
        var total = ordered.sumOf { it.length() } + keep.length()
        for (file in ordered) {
            if (count <= maxEntries && total <= maxBytes) break
            val length = file.length()
            if (file.delete()) {
                count--
                total -= length
            }
        }
    }

    private fun isValidKey(key: String): Boolean =
        key.length == KEY_CHARS && key.all { it in '0'..'9' || it in 'a'..'f' }

    companion object {
        const val DEFAULT_MAX_ENTRIES = 200
        const val DEFAULT_MAX_BYTES = 32L * 1024 * 1024
        private const val KEY_BYTES = 32
        private const val KEY_CHARS = KEY_BYTES * 2
        private const val PNG_SUFFIX = ".png"
    }
}
