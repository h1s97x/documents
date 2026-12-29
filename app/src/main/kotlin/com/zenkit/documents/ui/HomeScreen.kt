package com.zenkit.documents.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed as gridItemsIndexed
import androidx.compose.foundation.lazy.items as lazyItems
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.zenkit.documents.BuildConfig
import com.zenkit.documents.domain.CategoryFilter
import com.zenkit.documents.domain.DocumentKind
import com.zenkit.documents.domain.SortOrder
import com.zenkit.documents.domain.ViewMode
import com.zenkit.documents.domain.defaultDescending
import com.zenkit.documents.ui.components.DocIcon
import com.zenkit.documents.ui.components.DocIconKind
import com.zenkit.documents.ui.components.DocumentCard
import com.zenkit.documents.ui.components.DocumentRow
import com.zenkit.documents.ui.components.DocumentsBackdrop
import com.zenkit.documents.ui.components.DocumentsLoading
import com.zenkit.documents.ui.components.DocumentsSnackbarHost
import com.zenkit.documents.ui.components.EmptyState
import com.zenkit.documents.ui.components.FilterPill
import com.zenkit.documents.ui.components.HeaderIconButton
import com.zenkit.documents.ui.components.RecentCard
import com.zenkit.documents.ui.components.SearchField
import com.zenkit.documents.ui.components.SortChip
import com.zenkit.documents.ui.components.SortDirectionChip
import com.zenkit.documents.ui.components.ViewModeToggle
import com.zenkit.documents.ui.components.label
import com.zenkit.documents.ui.components.staggeredEntrance
import com.zenkit.documents.ui.theme.DocumentsShapes
import com.zenkit.documents.ui.theme.LocalDocumentsPalette

@Composable
fun HomeScreen(
    state: DocumentsUiState,
    snackbarHostState: SnackbarHostState,
    viewModel: DocumentsViewModel,
) {
    val palette = LocalDocumentsPalette.current
    val now = remember { System.currentTimeMillis() }
    val showRecents = state.recentDocs.isNotEmpty() && state.query.isBlank() && state.filter == CategoryFilter.ALL

    DocumentsBackdrop {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = Color.Transparent,
            contentColor = palette.text,
            snackbarHost = { DocumentsSnackbarHost(snackbarHostState) },
            topBar = {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(start = 20.dp, end = 16.dp, top = 14.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "文档",
                        style = MaterialTheme.typography.headlineLarge,
                        color = palette.text,
                        modifier = Modifier
                            .weight(1f)
                            .staggeredEntrance(0, stepMillis = 0),
                    )
                    HeaderIconButton(
                        icon = DocIconKind.Settings,
                        contentDescription = "阅读设置",
                        onClick = viewModel::openSettings,
                    )
                    Spacer(Modifier.width(8.dp))
                    HeaderIconButton(
                        icon = DocIconKind.Refresh,
                        contentDescription = "刷新文档",
                        onClick = viewModel::refresh,
                    )
                }
            },
        ) { padding ->
            LazyVerticalGrid(
                columns = GridCells.Fixed(if (state.viewMode == ViewMode.LIST) 1 else 2),
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 28.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item(span = { GridItemSpan(maxLineSpan) }, key = "search") {
                    SearchField(
                        value = state.query,
                        onValueChange = viewModel::onQueryChange,
                        hint = "搜索文档名称，多个关键词用空格分隔",
                        onClear = viewModel::clearQuery,
                        modifier = Modifier.staggeredEntrance(1, stepMillis = 0),
                    )
                }

                if (showRecents) {
                    item(span = { GridItemSpan(maxLineSpan) }, key = "recents") {
                        Column(
                            modifier = Modifier
                                .padding(top = 4.dp)
                                .staggeredEntrance(2, stepMillis = 0),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 4.dp, end = 2.dp, bottom = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                DocIcon(
                                    kind = DocIconKind.Clock,
                                    contentDescription = null,
                                    modifier = Modifier.size(15.dp),
                                    tint = palette.onAccentSoft,
                                    strokeWidth = 2.dp,
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = "最近打开",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = palette.text,
                                )
                            }
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                contentPadding = PaddingValues(horizontal = 1.dp),
                            ) {
                                lazyItems(items = state.recentDocs, key = { it.entry.path }) { item ->
                                    RecentCard(
                                        item = item,
                                        now = now,
                                        onClick = { viewModel.openRecent(item) },
                                        modifier = Modifier.animateItem(),
                                    )
                                }
                            }
                        }
                    }
                }

                item(span = { GridItemSpan(maxLineSpan) }, key = "filters") {
                    LazyRow(
                        modifier = Modifier
                            .padding(top = 2.dp)
                            .staggeredEntrance(3, stepMillis = 0),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(horizontal = 1.dp),
                    ) {
                        lazyItems(items = CategoryFilter.entries, key = { it.name }) { filter ->
                            FilterPill(
                                label = filter.label(),
                                count = state.counts[filter] ?: 0,
                                selected = state.filter == filter,
                                onClick = { viewModel.setFilter(filter) },
                            )
                        }
                    }
                }

                item(span = { GridItemSpan(maxLineSpan) }, key = "meta") {
                    ListMetaBar(
                        state = state,
                        onSortClick = viewModel::setSortOrder,
                        onSortDirectionClick = viewModel::toggleSortDirection,
                        onViewMode = viewModel::setViewMode,
                    )
                }

                when {
                    !state.indexReady && state.scanning -> {
                        item(span = { GridItemSpan(maxLineSpan) }, key = "loading") {
                            DocumentsLoading(
                                text = "正在扫描本机文档…",
                                viewMode = state.viewMode,
                            )
                        }
                    }

                    state.documents.isEmpty() -> {
                        item(span = { GridItemSpan(maxLineSpan) }, key = "empty_all") {
                            EmptyState(
                                title = "还没有找到文档",
                                description = "把 PDF、Word、文本或 Markdown 文件放入手机存储后，点击右上角刷新即可扫描。",
                                icon = DocIconKind.Document,
                            )
                        }
                    }

                    state.visible.isEmpty() -> {
                        item(span = { GridItemSpan(maxLineSpan) }, key = "empty_filter") {
                            EmptyState(
                                title = "没有匹配的文档",
                                description = "换个关键词，或切换到「全部」分类再看看。",
                                icon = DocIconKind.Search,
                            )
                        }
                    }

                    else -> {
                        gridItemsIndexed(
                            items = state.visible,
                            key = { _, entry -> entry.path },
                            span = { _, _ ->
                                GridItemSpan(if (state.viewMode == ViewMode.LIST) maxLineSpan else 1)
                            },
                        ) { index, entry ->
                            val itemModifier = Modifier
                                .animateItem()
                                .staggeredEntrance(
                                    index = (index % 10),
                                    stepMillis = 22,
                                )
                            if (state.viewMode == ViewMode.LIST) {
                                DocumentRow(
                                    entry = entry,
                                    root = state.storageRoot,
                                    now = now,
                                    onClick = { viewModel.openDocument(entry) },
                                    onInfo = { viewModel.showInfo(entry) },
                                    modifier = itemModifier,
                                )
                            } else {
                                DocumentCard(
                                    entry = entry,
                                    now = now,
                                    onClick = { viewModel.openDocument(entry) },
                                    onInfo = { viewModel.showInfo(entry) },
                                    modifier = itemModifier,
                                )
                            }
                        }
                        item(span = { GridItemSpan(maxLineSpan) }, key = "footer") {
                            LocalOnlyFooter(modifier = Modifier.padding(top = 8.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ListMetaBar(
    state: DocumentsUiState,
    onSortClick: (SortOrder) -> Unit,
    onSortDirectionClick: () -> Unit,
    onViewMode: (ViewMode) -> Unit,
) {
    val palette = LocalDocumentsPalette.current
    val searching = state.query.isNotBlank()
    val title = when {
        searching -> "找到 ${state.visible.size} 个文档"
        state.filter == CategoryFilter.ALL -> "共 ${state.documents.size} 个文档"
        else -> "${state.filter.label()} · ${state.visible.size} 个文档"
    }
    val note = when {
        state.scanning -> "正在重新扫描…"
        state.truncated -> "已达到扫描上限，仅显示部分文档"
        else -> null
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .staggeredEntrance(4, stepMillis = 0)
            .padding(start = 4.dp, end = 0.dp, top = 6.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            AnimatedContent(
                targetState = title,
                transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(120)) },
                label = "metaTitle",
            ) { text ->
                Text(
                    text = text,
                    style = MaterialTheme.typography.labelLarge,
                    color = palette.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (note != null) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = note,
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        SortChip(
            order = state.sortOrder,
            onClick = { onSortClick(nextSortOrder(state.sortOrder)) },
        )
        Spacer(Modifier.width(6.dp))
        SortDirectionChip(
            descending = state.sortOrder.defaultDescending != state.sortReversed,
            onClick = onSortDirectionClick,
        )
        Spacer(Modifier.width(8.dp))
        ViewModeToggle(mode = state.viewMode, onSelect = onViewMode)
    }
}

/** 排序按钮循环切换：最近修改 → 按名称 → 按大小 → 按类型 → 最近修改。 */
private fun nextSortOrder(current: SortOrder): SortOrder {
    val orders = SortOrder.entries
    return orders[(current.ordinal + 1) % orders.size]
}

@Composable
private fun LocalOnlyFooter(modifier: Modifier = Modifier) {
    val palette = LocalDocumentsPalette.current
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = DocumentsShapes.Panel,
        color = palette.surface,
        border = BorderStroke(1.dp, palette.hairline),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
        ) {
            Row(verticalAlignment = Alignment.Top) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(palette.accentSoft),
                    contentAlignment = Alignment.Center,
                ) {
                    DocIcon(
                        kind = DocIconKind.Shield,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = palette.onAccentSoft,
                        strokeWidth = 1.9.dp,
                    )
                }
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "只在本机处理",
                        style = MaterialTheme.typography.titleSmall,
                        color = palette.text,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "文档扫描与查看都在本机完成，不联网、不上传任何文件。",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.muted,
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            Text(
                text = "版本 ${BuildConfig.VERSION_NAME} · ${DocumentKind.entries.size} 类文档格式",
                style = MaterialTheme.typography.labelSmall,
                color = palette.muted,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
