package com.zenkit.documents.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.zenkit.documents.data.DocumentShare
import com.zenkit.documents.data.ShareResult
import com.zenkit.documents.domain.DocumentEntry
import com.zenkit.documents.domain.DocumentInfo
import com.zenkit.documents.domain.DocumentKind
import com.zenkit.documents.domain.DocumentMutations
import com.zenkit.documents.domain.DocumentPath
import com.zenkit.documents.domain.RenameCheck
import com.zenkit.documents.ui.components.AccentPillButton
import com.zenkit.documents.ui.components.DocumentBadge
import com.zenkit.documents.ui.components.SecondaryPillButton
import com.zenkit.documents.ui.components.ThinDivider
import com.zenkit.documents.ui.components.label
import com.zenkit.documents.ui.components.pressClickable
import com.zenkit.documents.ui.theme.DocumentsShapes
import com.zenkit.documents.ui.theme.LocalDocumentsPalette

/**
 * 文件信息底部弹层：展示文件名、类型、大小、修改时间、位置与完整路径，
 * 并提供「分享」「其他应用打开」「复制文件路径」。分享经 FileProvider 临时授权给目标应用。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DocumentInfoSheet(
    entry: DocumentEntry,
    storageRoot: String,
    onDismiss: () -> Unit,
    onEdit: ((DocumentEntry) -> Unit)? = null,
    onDelete: ((DocumentEntry) -> Unit)? = null,
    onRename: ((DocumentEntry, String) -> Unit)? = null,
    onMoveToAppDir: ((DocumentEntry) -> Unit)? = null,
    isFavorite: Boolean = false,
    onToggleFavorite: ((DocumentEntry) -> Unit)? = null,
    onPdfTool: ((DocumentEntry, PdfToolMode) -> Unit)? = null,
) {
    val palette = LocalDocumentsPalette.current
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var hint by remember(entry.path) { mutableStateOf<String?>(null) }
    var renameOpen by remember(entry.path) { mutableStateOf(false) }

    val items = remember(entry, storageRoot) {
        DocumentInfo.items(
            entry = entry,
            root = storageRoot,
            typeLabel = entry.kind.label(),
        )
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = palette.surface,
        contentColor = palette.text,
        scrimColor = palette.scrim,
        shape = DocumentsShapes.Sheet,
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 10.dp, bottom = 4.dp)
                    .width(36.dp)
                    .height(4.dp)
                    .clip(DocumentsShapes.Pill)
                    .background(palette.muted.copy(alpha = 0.35f)),
            )
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 20.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                DocumentBadge(kind = entry.kind, size = 46.dp)
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "文件信息",
                        style = MaterialTheme.typography.titleLarge,
                        color = palette.text,
                    )
                    Text(
                        text = entry.name,
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.muted,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(Modifier.height(14.dp))

            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = DocumentsShapes.Panel,
                color = palette.surfaceAlt,
                border = BorderStroke(1.dp, palette.hairline),
            ) {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                    items.forEachIndexed { index, item ->
                        if (index > 0) ThinDivider()
                        Column(modifier = Modifier.padding(vertical = 9.dp)) {
                            Text(
                                text = item.label,
                                style = MaterialTheme.typography.labelSmall,
                                color = palette.muted,
                                maxLines = 1,
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = item.value,
                                style = if (item.label == "完整路径") {
                                    MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace)
                                } else {
                                    MaterialTheme.typography.bodyMedium
                                },
                                color = palette.text,
                            )
                        }
                    }
                }
            }

            if (hint != null) {
                Spacer(Modifier.height(10.dp))
                Text(
                    text = hint.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.danger,
                    modifier = Modifier.padding(start = 4.dp),
                )
            }
            Spacer(Modifier.height(16.dp))

            Row(modifier = Modifier.fillMaxWidth()) {
                AccentPillButton(
                    text = "分享",
                    onClick = {
                        when (DocumentShare.share(context, entry)) {
                            ShareResult.LAUNCHED -> onDismiss()
                            ShareResult.MISSING -> hint = "文件已不存在，可能已被移动或删除"
                            ShareResult.NO_APP -> hint = "没有可用于分享的应用"
                        }
                    },
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(10.dp))
                SecondaryPillButton(
                    text = "其他应用打开",
                    onClick = {
                        when (DocumentShare.openWith(context, entry)) {
                            ShareResult.LAUNCHED -> onDismiss()
                            ShareResult.MISSING -> hint = "文件已不存在，可能已被移动或删除"
                            ShareResult.NO_APP -> hint = "没有可以打开这种文件的应用"
                        }
                    },
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(6.dp))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(DocumentsShapes.Pill)
                    .pressClickable(role = Role.Button, pressedScale = 0.97f) {
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        val copied = clipboard?.let { manager ->
                            runCatching {
                                manager.setPrimaryClip(ClipData.newPlainText("文档路径", entry.path))
                            }.isSuccess
                        } ?: false
                        hint = if (!copied) {
                            "复制失败，请重试"
                        } else if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                            // Android 13 起系统会自行弹出「已复制」提示，避免重复
                            "已复制文件路径"
                        } else {
                            null
                        }
                    }
                    .padding(vertical = 11.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "复制文件路径",
                    style = MaterialTheme.typography.labelLarge,
                    color = palette.accentText,
                    maxLines = 1,
                )
            }
            if (entry.kind == DocumentKind.TEXT && onEdit != null) {
                Spacer(Modifier.height(10.dp))
                SecondaryPillButton(
                    text = "编辑文本",
                    onClick = { onEdit(entry) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (entry.kind == DocumentKind.PDF && onPdfTool != null) {
                Spacer(Modifier.height(12.dp))
                Text(
                    text = "PDF 工具",
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.muted,
                    modifier = Modifier.padding(start = 4.dp),
                )
                Spacer(Modifier.height(6.dp))
                Row(modifier = Modifier.fillMaxWidth()) {
                    SecondaryPillButton(
                        text = "拆分",
                        onClick = { onPdfTool(entry, PdfToolMode.SPLIT) },
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(8.dp))
                    SecondaryPillButton(
                        text = "转图片",
                        onClick = { onPdfTool(entry, PdfToolMode.EXPORT_IMAGES) },
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(8.dp))
                    SecondaryPillButton(
                        text = "合并",
                        onClick = { onPdfTool(entry, PdfToolMode.MERGE) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            val canRename = DocumentMutations.canRename(entry.path, storageRoot)
            if (onRename != null) {
                Spacer(Modifier.height(10.dp))
                if (canRename) {
                    SecondaryPillButton(
                        text = "重命名",
                        onClick = { renameOpen = true },
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    Text(
                        text = DocumentMutations.EXTERNAL_RENAME_HINT,
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.muted,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                }
            }
            if (onMoveToAppDir != null && DocumentMutations.canMoveToAppDir(entry.path, storageRoot)) {
                Spacer(Modifier.height(10.dp))
                SecondaryPillButton(
                    text = "移到「我的文档」",
                    onClick = { onMoveToAppDir(entry) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (onToggleFavorite != null) {
                Spacer(Modifier.height(10.dp))
                SecondaryPillButton(
                    text = if (isFavorite) "取消收藏" else "收藏到首页",
                    onClick = {
                        onToggleFavorite(entry)
                        onDismiss()
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (onDelete != null) {
                Spacer(Modifier.height(4.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(DocumentsShapes.Pill)
                        .pressClickable(role = Role.Button, pressedScale = 0.97f) { onDelete(entry) }
                        .padding(vertical = 11.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "移入回收站",
                        style = MaterialTheme.typography.labelLarge,
                        color = palette.danger,
                        maxLines = 1,
                    )
                }
            }
        }
    }
    if (renameOpen && onRename != null) {
        RenameDialog(
            entry = entry,
            onDismiss = { renameOpen = false },
            onConfirm = { input ->
                renameOpen = false
                onRename(entry, input)
                onDismiss()
            },
        )
    }
}

/** 重命名弹窗：实时校验名称，未写扩展名时沿用原扩展名。 */
@Composable
private fun RenameDialog(
    entry: DocumentEntry,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    val palette = LocalDocumentsPalette.current
    var input by remember(entry.path) {
        val ext = DocumentPath.extensionOf(entry.name)
        val stem = if (ext.isEmpty()) entry.name else entry.name.removeSuffix(".$ext")
        mutableStateOf(stem)
    }
    var error by remember(entry.path) { mutableStateOf<String?>(null) }
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = DocumentsShapes.Panel,
            color = palette.surface,
            border = BorderStroke(1.dp, palette.hairline),
            shadowElevation = 8.dp,
        ) {
            Column(modifier = Modifier.padding(20.dp)) {
                Text(
                    text = "重命名",
                    style = MaterialTheme.typography.titleLarge,
                    color = palette.text,
                )
                Spacer(Modifier.height(10.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(DocumentsShapes.Row)
                        .background(palette.surfaceAlt)
                        .border(1.dp, palette.hairline, DocumentsShapes.Row)
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    BasicTextField(
                        value = input,
                        onValueChange = {
                            input = it
                            error = null
                        },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = palette.text),
                        cursorBrush = SolidColor(palette.accent),
                    )
                }
                if (error != null) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = error.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.danger,
                    )
                }
                Spacer(Modifier.height(14.dp))
                Row(modifier = Modifier.fillMaxWidth()) {
                    SecondaryPillButton(
                        text = "取消",
                        onClick = onDismiss,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(10.dp))
                    AccentPillButton(
                        text = "保存",
                        onClick = {
                            when (val check = DocumentMutations.renamedName(entry.name, input)) {
                                is RenameCheck.Ok -> onConfirm(check.name)
                                is RenameCheck.Invalid -> error = check.message
                            }
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}
