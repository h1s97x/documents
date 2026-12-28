package com.zenkit.documents.domain

data class FileNode(
    val path: String,
    val name: String,
    val isDirectory: Boolean,
    val size: Long,
    val modifiedAt: Long,
)

/** 目录读取抽象，便于扫描器在 JVM 单测中用内存实现替换。 */
interface DocumentFileSystem {
    /** 列出目录的直接子项；目录不可读时抛出异常。 */
    fun list(dir: String): List<FileNode>
}
