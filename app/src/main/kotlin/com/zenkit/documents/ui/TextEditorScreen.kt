package com.zenkit.documents.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.zenkit.documents.ui.components.AccentPillButton
import com.zenkit.documents.ui.components.DocIconKind
import com.zenkit.documents.ui.components.DocumentsBackdrop
import com.zenkit.documents.ui.components.HeaderIconButton
import com.zenkit.documents.ui.components.SecondaryPillButton
import com.zenkit.documents.ui.components.pressClickable
import com.zenkit.documents.ui.theme.DocumentsShapes
import com.zenkit.documents.ui.theme.LocalDocumentsPalette

/** 文本编辑器：新建 TXT 或编辑已有纯文本，保存到「我的文档」。 */
@Composable
fun TextEditorScreen(
    state: DocumentsUiState,
    viewModel: DocumentsViewModel,
) {
    val palette = LocalDocumentsPalette.current
    val editor = state.editor
    DocumentsBackdrop {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .imePadding(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 8.dp, end = 16.dp, top = 8.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                HeaderIconButton(
                    icon = DocIconKind.Back,
                    contentDescription = "返回",
                    onClick = viewModel::back,
                    background = androidx.compose.ui.graphics.Color.Transparent,
                )
                Text(
                    text = if (editor?.path == null) "新建文本" else "编辑文本",
                    style = MaterialTheme.typography.headlineSmall,
                    color = palette.text,
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 4.dp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val canSave = editor != null && !editor.saving && !editor.loading
                Box(
                    modifier = Modifier
                        .clip(DocumentsShapes.Pill)
                        .background(if (canSave) palette.accent else palette.muted.copy(alpha = 0.4f))
                        .pressClickable(enabled = canSave, role = Role.Button, pressedScale = 0.94f) {
                            viewModel.saveEditor()
                        }
                        .padding(horizontal = 20.dp, vertical = 9.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = if (editor?.saving == true) "保存中…" else "保存",
                        style = MaterialTheme.typography.labelLarge,
                        color = palette.onAccent,
                        maxLines = 1,
                    )
                }
            }
            if (editor == null) return@Column
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(start = 20.dp, end = 20.dp, bottom = 16.dp),
            ) {
                Text(
                    text = "文件名",
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.muted,
                )
                Spacer(Modifier.height(6.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(DocumentsShapes.Row)
                        .background(palette.surfaceAlt)
                        .border(1.dp, palette.hairline, DocumentsShapes.Row)
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    if (editor.title.isEmpty()) {
                        Text(
                            text = "新建文本",
                            style = MaterialTheme.typography.bodyLarge,
                            color = palette.muted,
                        )
                    }
                    BasicTextField(
                        value = editor.title,
                        onValueChange = viewModel::onEditorTitleChange,
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = palette.text),
                        cursorBrush = SolidColor(palette.accent),
                        enabled = !editor.saving,
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "保存后自动补 .txt，重名会自动加序号；留空则命名为「新建文本.txt」。",
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.muted,
                )
                Spacer(Modifier.height(14.dp))
                Text(
                    text = "内容",
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.muted,
                )
                Spacer(Modifier.height(6.dp))
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .clip(DocumentsShapes.Row)
                        .background(palette.surface)
                        .border(1.dp, palette.hairline, DocumentsShapes.Row)
                        .padding(14.dp),
                ) {
                    if (editor.loading) {
                        Text(
                            text = "正在读取…",
                            style = MaterialTheme.typography.bodyLarge,
                            color = palette.muted,
                            modifier = Modifier.align(Alignment.Center),
                        )
                    } else {
                        if (editor.content.isEmpty()) {
                            Text(
                                text = "开始输入文字…",
                                style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 24.sp),
                                color = palette.muted,
                            )
                        }
                        BasicTextField(
                            value = editor.content,
                            onValueChange = viewModel::onEditorContentChange,
                            modifier = Modifier.fillMaxSize(),
                            textStyle = MaterialTheme.typography.bodyLarge.copy(
                                color = palette.text,
                                lineHeight = 24.sp,
                            ),
                            cursorBrush = SolidColor(palette.accent),
                            enabled = !editor.saving,
                        )
                    }
                }
            }
        }
    }
    if (state.discardConfirm) {
        DiscardChangesDialog(
            onKeepEditing = viewModel::cancelDiscardEditor,
            onDiscard = viewModel::confirmDiscardEditor,
        )
    }
}

/** 编辑器有未保存修改时按返回的确认弹窗，避免误触丢失内容。 */
@Composable
private fun DiscardChangesDialog(
    onKeepEditing: () -> Unit,
    onDiscard: () -> Unit,
) {
    val palette = LocalDocumentsPalette.current
    Dialog(onDismissRequest = onKeepEditing) {
        Surface(
            shape = DocumentsShapes.Panel,
            color = palette.surface,
            border = BorderStroke(1.dp, palette.hairline),
            shadowElevation = 8.dp,
        ) {
            Column(modifier = Modifier.padding(20.dp)) {
                Text(
                    text = "放弃未保存的修改？",
                    style = MaterialTheme.typography.titleLarge,
                    color = palette.text,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "当前编辑的内容还没有保存，返回后这些修改会丢失。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.muted,
                )
                Spacer(Modifier.height(18.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    SecondaryPillButton(
                        text = "继续编辑",
                        onClick = onKeepEditing,
                        modifier = Modifier.weight(1f),
                    )
                    AccentPillButton(
                        text = "放弃",
                        onClick = onDiscard,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}
