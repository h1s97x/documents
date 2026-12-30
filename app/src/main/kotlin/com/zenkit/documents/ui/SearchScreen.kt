package com.zenkit.documents.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.zenkit.documents.domain.TypeCategory
import com.zenkit.documents.ui.components.DocIconKind
import com.zenkit.documents.ui.components.DocumentsBackdrop
import com.zenkit.documents.ui.components.EmptyState
import com.zenkit.documents.ui.components.SearchField
import com.zenkit.documents.ui.components.pressClickable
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
        append("共 ${state.searchResults.size} 项")
        append(" · 类型：")
        append(if (state.category == TypeCategory.ALL) "全部" else state.category.label)
        if (state.query.isNotBlank()) {
            append(" · 关键词：「${state.query.trim()}」")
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
                    hint = "搜索文件名 / 拼音首字母",
                    onClear = viewModel::clearQuery,
                    modifier = Modifier.weight(1f),
                    requestFocus = true,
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
                state.query.isBlank() -> EmptyState(
                    title = "输入文件名开始搜索",
                    description = "支持文件名文字、字母模糊匹配与拼音首字母（如 cwbg 匹配「财务报告」），命中部分会高亮显示。",
                    modifier = Modifier.fillMaxWidth().padding(top = 20.dp),
                    icon = DocIconKind.Search,
                )

                state.searchResults.isEmpty() -> EmptyState(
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
                    items(state.searchResults, key = { it.path }) { entry ->
                        SearchResultRow(
                            entry = entry,
                            query = state.query,
                            now = now,
                            onClick = { viewModel.openDocument(entry) },
                            onMore = { viewModel.showInfo(entry) },
                            thumbPath = state.thumbs[entry.path],
                            onNeedThumbnail = viewModel::ensureThumbnail,
                        )
                    }
                }
            }
        }
    }
}
