package com.zenkit.documents.domain

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** 按修改日期分组后的文档组：组头展示「12月10日 | 1项」这类信息。 */
data class DateGroup(
    val key: String,
    val label: String,
    val documents: List<DocumentEntry>,
)

/** 把文档按本地修改日期分组：日期新的在前，组内按修改时间倒序、名称正序；缺失日期归入「未知日期」末尾。 */
object DocumentDateGroups {
    const val UNKNOWN_KEY = "unknown"
    const val UNKNOWN_LABEL = "未知日期"

    fun group(
        documents: List<DocumentEntry>,
        now: Long,
        zone: ZoneId = ZoneId.systemDefault(),
    ): List<DateGroup> {
        if (documents.isEmpty()) return emptyList()
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val sorted = documents.sortedWith(
            compareByDescending<DocumentEntry> { it.modifiedAt }.thenBy { it.name.lowercase() },
        )
        val buckets = HashMap<LocalDate?, MutableList<DocumentEntry>>()
        val order = ArrayList<LocalDate?>()
        for (doc in sorted) {
            val date = if (doc.modifiedAt <= 0L) {
                null
            } else {
                Instant.ofEpochMilli(doc.modifiedAt).atZone(zone).toLocalDate()
            }
            val list = buckets.getOrPut(date) {
                order += date
                ArrayList()
            }
            list += doc
        }
        val dated = order.filterNotNull().sortedDescending()
        val orderedKeys: List<LocalDate?> = if (null in order) dated + listOf<LocalDate?>(null) else dated
        return orderedKeys.map { date ->
            DateGroup(
                key = date?.toString() ?: UNKNOWN_KEY,
                label = date?.let { labelOf(it, today) } ?: UNKNOWN_LABEL,
                documents = buckets.getValue(date),
            )
        }
    }

    fun labelOf(date: LocalDate, today: LocalDate): String = when {
        date == today -> "今天"
        date == today.minusDays(1) -> "昨天"
        date.year == today.year -> "${date.monthValue}月${date.dayOfMonth}日"
        else -> "${date.year}年${date.monthValue}月${date.dayOfMonth}日"
    }

    /** 组头文案，例如「今天 | 2项」「12月10日 | 1项」。 */
    fun headerText(group: DateGroup): String = "${group.label} | ${group.documents.size}项"
}
