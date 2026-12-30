package com.zenkit.documents.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.zenkit.documents.domain.DocumentSourceGroups
import com.zenkit.documents.ui.components.DocIconKind
import com.zenkit.documents.ui.components.DocumentsBackdrop
import com.zenkit.documents.ui.components.EmptyState
import com.zenkit.documents.ui.theme.LocalDocumentsPalette

/** 某个来源目录下的文档列表（管理页「来源」点进来）。 */
@Composable
fun SourceScreen(
    state: DocumentsUiState,
    sourceKey: String,
    viewModel: DocumentsViewModel,
) {
    val palette = LocalDocumentsPalette.current
    val docs = DocumentSourceGroups.documentsOf(state.sourceGroups, sourceKey)
    val now = System.currentTimeMillis()
    DocumentsBackdrop {
        Column(modifier = Modifier.fillMaxSize()) {
            SubScreenTopBar(
                title = sourceLabel(state, sourceKey),
                onBack = viewModel::back,
            )
            Text(
                text = "共 ${docs.size} 项",
                style = MaterialTheme.typography.bodyMedium,
                color = palette.muted,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 2.dp),
            )
            if (docs.isEmpty()) {
                EmptyState(
                    title = "这个来源下没有文档",
                    description = "文档可能已被移动或删除，可回到首页重新扫描。",
                    modifier = Modifier.fillMaxWidth().padding(top = 32.dp),
                    icon = DocIconKind.Folder,
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(top = 6.dp, bottom = 32.dp),
                ) {
                    items(docs, key = { it.path }) { entry ->
                        DocumentListRow(
                            entry = entry,
                            root = state.storageRoot,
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
