package com.zenkit.documents.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.zenkit.documents.domain.DocSizeFormat
import com.zenkit.documents.domain.DocTimeFormat
import com.zenkit.documents.domain.DocumentEntry
import com.zenkit.documents.domain.SearchHighlighter
import com.zenkit.documents.domain.TypeCategory
import com.zenkit.documents.ui.components.DocIcon
import com.zenkit.documents.ui.components.DocIconKind
import com.zenkit.documents.ui.components.DocumentsBackdrop
import com.zenkit.documents.ui.components.EmptyState
import com.zenkit.documents.ui.components.HeaderIconButton
import com.zenkit.documents.ui.components.SearchField
import com.zenkit.documents.ui.components.pressClickable
import com.zenkit.documents.ui.theme.DocumentsShapes
import com.zenkit.documents.ui.theme.LocalDocumentsPalette

/** 搜索页：圆角搜索框 + 取消，下方类型 chips、结果数量与筛选条件、命中高亮结果列表。 */
@Composable
fun SearchScreen(
    state: DocumentsUiState,
    viewModel: DocumentsViewModel,
) {
    val palette = LocalDocumentsPalette.current
    val now = System.currentTimeMillis()
    val filterText = buildString {
        append("共 ${state.searchResults.size + state.bodyHits.size} 项")
        append(" · 类型：")
        append(if (state.category == TypeCategory.ALL) "全部" else state.category.label)
        if (state.query.isNotBlank()) {
            append(" · 关键词：「${state.query.trim()}」")
        }
        if (state.bodyHits.isNotEmpty()) {
            append(" · 正文命中 ${state.bodyHits.size} 项")
        }
    }
    DocumentsBackdrop {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SearchField(
                    value = state.query,
                    onValueChange = viewModel::onQueryChange,
                    hint = "搜索文件名 / 拼音首字母 / 正文",
                    onClear = viewModel::clearQuery,
                    modifier = Modifier.weight(1f),
                    requestFocus = true,
                    onSearch = { viewModel.recordSearch() },
                )
                Spacer(Modifier.width(4.dp))
                Box(
                    modifier = Modifier
                        .pressClickable(role = Role.Button, pressedScale = 0.92f) { viewModel.cancelSearch() }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                ) {
                    Text(
                        text = "取消",
                        style = MaterialTheme.typography.labelLarge,
                        color = palette.accentText,
                        maxLines = 1,
                    )
                }
            }
            TypeChipRow(
                categories = state.availableCategories,
                selected = state.category,
                onSelect = viewModel::setCategory,
                modifier = Modifier.padding(top = 10.dp),
            )
            Text(
                text = filterText,
                style = MaterialTheme.typography.bodySmall,
                color = palette.muted,
                modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 4.dp),
            )
            when {
                state.query.isBlank() -> Column(modifier = Modifier.fillMaxWidth()) {
                    if (state.recentSearches.isNotEmpty()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 20.dp, end = 12.dp, top = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "最近搜索",
                                style = MaterialTheme.typography.titleSmall,
                                color = palette.text,
                                modifier = Modifier.weight(1f),
                            )
                            Box(
                                modifier = Modifier
                                    .pressClickable(role = Role.Button, pressedScale = 0.92f) {
                                        viewModel.clearSearchHistory()
                                    }
                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                            ) {
                                Text(
                                    text = "清空",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = palette.accentText,
                                    maxLines = 1,
                                )
                            }
                        }
                        LazyRow(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 6.dp),
                            contentPadding = PaddingValues(horizontal = 20.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            items(state.recentSearches, key = { it }) { term ->
                                RecentSearchChip(
                                    term = term,
                                    onClick = { viewModel.applyRecentSearch(term) },
                                    onRemove = { viewModel.removeRecentSearch(term) },
                                )
                            }
                        }
                    }
                    EmptyState(
                        title = "输入文件名开始搜索",
                        description = "支持文件名文字、字母模糊匹配与拼音首字母（如 cwbg 匹配「财务报告」），也会检索 1 MB 以内文本、Office 与 PDF 文档的正文并显示摘要，命中部分会高亮显示。",
                        modifier = Modifier.fillMaxWidth().padding(top = 20.dp),
                        icon = DocIconKind.Search,
                    )
                }

                state.searchResults.isEmpty() && state.bodyHits.isEmpty() -> EmptyState(
                    title = "没有匹配的文档",
                    description = "换个关键词，或切换上方类型再试试。",
                    modifier = Modifier.fillMaxWidth().padding(top = 20.dp),
                    icon = DocIconKind.Search,
                )

                else -> LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(top = 4.dp, bottom = 32.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    if (state.searchResults.isNotEmpty() && state.bodyHits.isNotEmpty()) {
                        item(key = "title_name") { ResultSectionTitle("文件名命中 ${state.searchResults.size} 项") }
                    }
                    items(state.searchResults, key = { it.path }) { entry ->
                        SearchResultRow(
                            entry = entry,
                            query = state.query,
                            now = now,
                            onClick = { viewModel.openSearchResult(entry) },
                            onMore = { viewModel.showInfo(entry) },
                            thumbPath = state.thumbs[entry.path],
                            onNeedThumbnail = viewModel::ensureThumbnail,
                        )
                    }
                    if (state.bodyHits.isNotEmpty()) {
                        item(key = "title_body") { ResultSectionTitle("正文命中 ${state.bodyHits.size} 项") }
                        items(state.bodyHits, key = { "body_${it.entry.path}" }) { hit ->
                            BodyResultRow(
                                entry = hit.entry,
                                snippet = hit.snippet,
                                query = state.query,
                                now = now,
                                onClick = { viewModel.openSearchResult(hit.entry) },
                                onMore = { viewModel.showInfo(hit.entry) },
                                thumbPath = state.thumbs[hit.entry.path],
                                onNeedThumbnail = viewModel::ensureThumbnail,
                            )
                        }
                    }
                }
            }
        }
    }
}

/** 最近搜索词胶囊：点击复用该关键词，右侧 × 删除单条记录。 */
@Composable
private fun RecentSearchChip(
    term: String,
    onClick: () -> Unit,
    onRemove: () -> Unit,
) {
    val palette = LocalDocumentsPalette.current
    Row(
        modifier = Modifier
            .heightIn(min = 38.dp)
            .clip(DocumentsShapes.Pill)
            .background(palette.surfaceHigh)
            .border(1.dp, palette.hairline, DocumentsShapes.Pill)
            .padding(start = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = term,
            style = MaterialTheme.typography.labelMedium,
            color = palette.body,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f, fill = false)
                .pressClickable(role = Role.Button, pressedScale = 0.94f, onClick = onClick)
                .padding(vertical = 9.dp),
        )
        Box(
            modifier = Modifier
                .pressClickable(role = Role.Button, pressedScale = 0.88f, onClick = onRemove)
                .padding(horizontal = 8.dp, vertical = 6.dp),
        ) {
            DocIcon(
                kind = DocIconKind.Close,
                contentDescription = "删除搜索记录 $term",
                modifier = Modifier.size(16.dp),
                tint = palette.muted,
                strokeWidth = 2.dp,
            )
        }
    }
}

@Composable
private fun ResultSectionTitle(text: String) {
    val palette = LocalDocumentsPalette.current
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        color = palette.text,
        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 4.dp),
    )
}

/** 正文命中行：文件名 + 高亮后的正文摘要片段。 */
@Composable
private fun BodyResultRow(
    entry: DocumentEntry,
    snippet: String,
    query: String,
    now: Long,
    onClick: () -> Unit,
    onMore: () -> Unit,
    thumbPath: String? = null,
    onNeedThumbnail: (DocumentEntry) -> Unit = {},
) {
    val palette = LocalDocumentsPalette.current
    val highlighted = buildAnnotatedString {
        SearchHighlighter.segments(snippet, query).forEach { segment ->
            if (segment.highlighted) {
                withStyle(SpanStyle(color = palette.accentText, fontWeight = FontWeight.Bold)) {
                    append(segment.text)
                }
            } else {
                append(segment.text)
            }
        }
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 8.dp)
            .pressClickable(role = Role.Button, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DocumentThumbnail(entry, thumbPath = thumbPath, onNeedThumbnail = onNeedThumbnail)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = entry.name,
                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                color = palette.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(3.dp))
            Text(
                text = highlighted,
                style = MaterialTheme.typography.bodySmall,
                color = palette.muted,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = "${DocTimeFormat.format(entry.modifiedAt, now)} | ${DocSizeFormat.format(entry.size)}",
                style = MaterialTheme.typography.labelSmall,
                color = palette.muted,
                maxLines = 1,
            )
        }
        HeaderIconButton(
            icon = DocIconKind.More,
            contentDescription = "文件信息与操作",
            onClick = onMore,
            background = Color.Transparent,
            tint = palette.muted,
        )
    }
}
