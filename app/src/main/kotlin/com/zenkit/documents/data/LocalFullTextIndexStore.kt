package com.zenkit.documents.data

import com.zenkit.documents.domain.FullTextEntry
import com.zenkit.documents.domain.FullTextIndex
import com.zenkit.documents.domain.FullTextIndexStore
import java.io.File

/** 全文索引落盘：单文件保存在应用缓存目录，写入先写临时文件再替换。 */
class LocalFullTextIndexStore(private val file: File) : FullTextIndexStore {
    override fun load(): List<FullTextEntry> = try {
        if (file.isFile) FullTextIndex.decode(file.readText(Charsets.UTF_8)) else emptyList()
    } catch (_: Exception) {
        emptyList()
    }

    override fun save(entries: List<FullTextEntry>) {
        try {
            file.parentFile?.mkdirs()
            val tmp = File(file.parentFile, ".${file.name}.tmp")
            tmp.writeText(FullTextIndex.encode(entries), Charsets.UTF_8)
            if (!tmp.renameTo(file)) {
                file.writeText(FullTextIndex.encode(entries), Charsets.UTF_8)
                tmp.delete()
            }
        } catch (_: Exception) {
            // 缓存写入失败不影响搜索，下次重新扫描时再重建
        }
    }
}
