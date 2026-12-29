package com.zenkit.documents.domain

import java.util.Base64

/** 回收站里的一条记录：原路径、文件名、大小与删除时间。 */
data class RecycleEntry(
    val id: String,
    val originalPath: String,
    val name: String,
    val size: Long,
    val deletedAt: Long,
)

/** 回收站元数据的本地编码：每行「id \t 删除时间 \t 大小 \t Base64(UTF-8 原路径)」，损坏行自动跳过。 */
object RecycleCodec {
    fun encode(entries: List<RecycleEntry>): String = entries.joinToString("\n") { entry ->
        val path = Base64.getEncoder().encodeToString(entry.originalPath.toByteArray(Charsets.UTF_8))
        "${entry.id}\t${entry.deletedAt}\t${entry.size}\t$path"
    }

    fun decode(text: String): List<RecycleEntry> {
        if (text.isBlank()) return emptyList()
        return text.lineSequence().mapNotNull { line ->
            val parts = line.split('\t')
            if (parts.size != 4) return@mapNotNull null
            val id = parts[0]
            val deletedAt = parts[1].toLongOrNull() ?: return@mapNotNull null
            val size = parts[2].toLongOrNull() ?: return@mapNotNull null
            val path = try {
                String(Base64.getDecoder().decode(parts[3]), Charsets.UTF_8)
            } catch (_: Exception) {
                return@mapNotNull null
            }
            if (id.isEmpty() || path.isEmpty()) return@mapNotNull null
            RecycleEntry(
                id = id,
                originalPath = path,
                name = DocumentPath.nameOf(path),
                size = size.coerceAtLeast(0L),
                deletedAt = deletedAt,
            )
        }.toList()
    }
}

/** 回收站列表操作：新删除的在前，同 id 去重，超出上限截断。 */
object RecycleList {
    const val DEFAULT_LIMIT = 200

    fun add(existing: List<RecycleEntry>, entry: RecycleEntry, limit: Int = DEFAULT_LIMIT): List<RecycleEntry> =
        (listOf(entry) + existing.filterNot { it.id == entry.id }).take(limit)

    fun remove(existing: List<RecycleEntry>, id: String): List<RecycleEntry> =
        existing.filterNot { it.id == id }

    fun find(existing: List<RecycleEntry>, id: String): RecycleEntry? =
        existing.firstOrNull { it.id == id }
}

interface RecycleStore {
    fun load(): List<RecycleEntry>

    fun save(entries: List<RecycleEntry>)
}

/** 回收站文件操作抽象：移入回收站、恢复到原位置、彻底删除。返回 null / false 表示失败。 */
interface RecycleBin {
    fun moveToRecycle(entry: DocumentEntry, deletedAt: Long): RecycleEntry?

    fun restore(entry: RecycleEntry): String?

    fun purge(entry: RecycleEntry): Boolean
}

/** 未提供回收站实现时的兜底（JVM 测试默认构造用），所有操作返回失败。 */
object UnsupportedRecycleBin : RecycleBin {
    override fun moveToRecycle(entry: DocumentEntry, deletedAt: Long): RecycleEntry? = null

    override fun restore(entry: RecycleEntry): String? = null

    override fun purge(entry: RecycleEntry): Boolean = false
}

/** 仅保存在内存里的回收站元数据存储（JVM 测试默认构造用）。 */
class InMemoryRecycleStore : RecycleStore {
    private var entries: List<RecycleEntry> = emptyList()

    override fun load(): List<RecycleEntry> = entries

    override fun save(entries: List<RecycleEntry>) {
        this.entries = entries
    }
}
