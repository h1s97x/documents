package com.zenkit.documents.ui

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.zenkit.documents.domain.DocSizeFormat
import com.zenkit.documents.domain.DocTimeFormat
import com.zenkit.documents.domain.DocumentEntry
import com.zenkit.documents.domain.RecycleEntry
import com.zenkit.documents.ui.components.AccentPillButton
import com.zenkit.documents.ui.components.DocIconKind
import com.zenkit.documents.ui.components.DocumentsBackdrop
import com.zenkit.documents.ui.components.EmptyState
import com.zenkit.documents.ui.components.pressClickable
import com.zenkit.documents.ui.theme.DocumentsShapes
import com.zenkit.documents.ui.theme.LocalDocumentsPalette

/** 回收站「最近删除」：可逐个恢复或彻底删除，也可清空。 */
@Composable
fun RecycleBinScreen(
    state: DocumentsUiState,
    viewModel: DocumentsViewModel,
) {
    val palette = LocalDocumentsPalette.current
    val now = System.currentTimeMillis()
    DocumentsBackdrop {
        Column(modifier = Modifier.fillMaxSize()) {
            SubScreenTopBar(
                title = "最近删除",
                onBack = viewModel::back,
                trailing = {
                    if (state.recycle.isNotEmpty()) {
                        Box(
                            modifier = Modifier
                                .clip(DocumentsShapes.Pill)
                                .pressClickable(role = Role.Button, pressedScale = 0.92f) { viewModel.clearRecycle() }
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                        ) {
                            Text(
                                text = "清空",
                                style = MaterialTheme.typography.labelLarge,
                                color = palette.danger,
                                maxLines = 1,
                            )
                        }
                    }
                },
            )
            Text(
                text = if (state.recycle.isEmpty()) "共 0 项" else "共 ${state.recycle.size} 项 · 删除的文档可随时恢复",
                style = MaterialTheme.typography.bodyMedium,
                color = palette.muted,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 2.dp),
            )
            if (state.recycle.isEmpty()) {
                EmptyState(
                    title = "回收站为空",
                    description = "在文件信息里选「移入回收站」删除的文档会先放到这里，可随时恢复。",
                    modifier = Modifier.fillMaxWidth().padding(top = 32.dp),
                    icon = DocIconKind.Trash,
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 10.dp, bottom = 32.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(state.recycle, key = { it.id }) { entry ->
                        RecycleCard(
                            entry = entry,
                            now = now,
                            onRestore = { viewModel.restoreRecycle(entry.id) },
                            onPurge = { viewModel.purgeRecycle(entry.id) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RecycleCard(
    entry: RecycleEntry,
    now: Long,
    onRestore: () -> Unit,
    onPurge: () -> Unit,
) {
    val palette = LocalDocumentsPalette.current
    val doc = remember(entry.id) {
        DocumentEntry(
            path = entry.originalPath,
            name = entry.name,
            size = entry.size,
            modifiedAt = entry.deletedAt,
        )
    }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = DocumentsShapes.Card,
        color = palette.surface,
        border = BorderStroke(1.dp, palette.hairline),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                DocumentThumbnail(entry = doc)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = entry.name,
                        style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                        color = palette.text,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = "删除于 ${DocTimeFormat.format(entry.deletedAt, now)} | ${DocSizeFormat.format(entry.size)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                AccentPillButton(
                    text = "恢复",
                    onClick = onRestore,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(10.dp))
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(DocumentsShapes.Pill)
                        .background(palette.dangerSoft)
                        .pressClickable(role = Role.Button, pressedScale = 0.97f, onClick = onPurge)
                        .padding(vertical = 14.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "彻底删除",
                        style = MaterialTheme.typography.labelLarge,
                        color = palette.onDangerSoft,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}
