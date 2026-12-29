package com.zenkit.documents.data

import com.zenkit.documents.domain.DocumentEntry
import com.zenkit.documents.domain.DocumentNaming
import com.zenkit.documents.domain.DocumentPath
import com.zenkit.documents.domain.RecycleBin
import com.zenkit.documents.domain.RecycleCodec
import com.zenkit.documents.domain.RecycleEntry
import java.io.File

/**
 * 本地回收站：把删除的文件移动到 `<存储根>/.zenkit_recycle/`（隐藏目录，扫描时自动跳过），
 * 记录里保存原路径、名称、大小与删除时间；恢复时移回原位置（重名则自动追加「(1)」）。
 */
class LocalRecycleBin(root: String) : RecycleBin {
    private val rootDir = File(DocumentPath.normalize(root))

    private val recycleDir: File
        get() = File(rootDir, RECYCLE_DIR_NAME)

    override fun moveToRecycle(entry: DocumentEntry, deletedAt: Long): RecycleEntry? {
        val source = File(entry.path)
        if (!source.isFile) return null
        return try {
            val dir = recycleDir
            if (!dir.exists() && !dir.mkdirs()) return null
            val id = uniqueId(deletedAt)
            val target = File(dir, id)
            if (!moveFile(source, target)) return null
            RecycleEntry(
                id = id,
                originalPath = DocumentPath.normalize(entry.path),
                name = entry.name,
                size = entry.size.coerceAtLeast(0L),
                deletedAt = deletedAt,
            )
        } catch (_: Exception) {
            null
        }
    }

    override fun restore(entry: RecycleEntry): String? {
        val stored = storedFile(entry.id) ?: return null
        if (!stored.isFile) return null
        return try {
            val original = File(entry.originalPath)
            val parent = original.parentFile
            if (parent != null && !parent.exists()) parent.mkdirs()
            val target = if (original.exists()) {
                val existing = parent?.list()?.toList().orEmpty()
                File(parent, DocumentNaming.uniqueName(original.name, existing))
            } else {
                original
            }
            if (!moveFile(stored, target)) return null
            DocumentPath.normalize(target.absolutePath)
        } catch (_: Exception) {
            null
        }
    }

    override fun purge(entry: RecycleEntry): Boolean {
        return try {
            val stored = storedFile(entry.id) ?: return false
            !stored.exists() || stored.delete()
        } catch (_: Exception) {
            false
        }
    }

    override fun exists(entry: RecycleEntry): Boolean {
        return try {
            storedFile(entry.id)?.isFile == true
        } catch (_: Exception) {
            false
        }
    }

    /** 回收目录下对应记录的文件；id 含路径分隔符等非法内容时返回 null，防止越出回收目录。 */
    private fun storedFile(id: String): File? =
        if (RecycleCodec.isSafeId(id)) File(recycleDir, id) else null

    private fun moveFile(source: File, target: File): Boolean {
        if (source.renameTo(target)) return true
        return try {
            source.inputStream().use { input ->
                target.outputStream().use { output -> input.copyTo(output) }
            }
            if (source.delete()) {
                true
            } else {
                target.delete()
                false
            }
        } catch (_: Exception) {
            target.delete()
            false
        }
    }

    private fun uniqueId(deletedAt: Long): String {
        val dir = recycleDir
        val base = "item_$deletedAt"
        var candidate = base
        var index = 1
        while (File(dir, candidate).exists()) {
            candidate = "${base}_$index"
            index++
        }
        return candidate
    }

    companion object {
        const val RECYCLE_DIR_NAME = ".zenkit_recycle"
    }
}
