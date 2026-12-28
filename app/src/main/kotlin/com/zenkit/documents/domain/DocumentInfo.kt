package com.zenkit.documents.domain

import java.time.ZoneId

/** 信息面板里的一行「标签 — 值」。 */
data class DocumentInfoItem(
    val label: String,
    val value: String,
)

/** 组装文件信息面板的展示内容：文件名、类型、大小、修改时间、位置与完整路径。 */
object DocumentInfo {
    fun items(
        entry: DocumentEntry,
        root: String,
        typeLabel: String,
        zone: ZoneId = ZoneId.systemDefault(),
    ): List<DocumentInfoItem> = listOf(
        DocumentInfoItem("文件名", entry.name),
        DocumentInfoItem("类型", typeLabel),
        DocumentInfoItem("大小", DocSizeFormat.format(entry.size)),
        DocumentInfoItem("修改时间", DocTimeFormat.formatFull(entry.modifiedAt, zone)),
        DocumentInfoItem("位置", DocumentPath.locationLabel(root, entry.path)),
        DocumentInfoItem("完整路径", entry.path),
    )
}
