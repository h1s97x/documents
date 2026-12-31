package com.zenkit.documents.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.zenkit.documents.domain.PdfImageFormat
import com.zenkit.documents.domain.PdfPageRange
import com.zenkit.documents.domain.PdfRangeResult
import com.zenkit.documents.domain.PdfToolPlans
import com.zenkit.documents.domain.PdfToolSource
import com.zenkit.documents.ui.components.AccentPillButton
import com.zenkit.documents.ui.components.ChoicePill
import com.zenkit.documents.ui.components.DocIconKind
import com.zenkit.documents.ui.components.DocumentsBackdrop
import com.zenkit.documents.ui.components.HeaderIconButton
import com.zenkit.documents.ui.components.RoundTextButton
import com.zenkit.documents.ui.components.SecondaryPillButton
import com.zenkit.documents.ui.theme.DocumentsShapes
import com.zenkit.documents.ui.theme.LocalDocumentsPalette

/**
 * PDF 工具页：合并（多选排序）、拆分（按范围 / 逐页）、导出图片（PNG / JPG）。
 * 输入可来自文件选择器、列表多选、阅读页入口或外部分享；输出默认进「我的文档」，也可选目录。
 */
@Composable
fun PdfToolsScreen(
    state: DocumentsUiState,
    viewModel: DocumentsViewModel,
) {
    val palette = LocalDocumentsPalette.current
    val tools = state.pdfTools ?: return
    var rangeText by rememberSaveable { mutableStateOf("") }
    var imageFormat by rememberSaveable { mutableStateOf(PdfImageFormat.PNG) }
    val pdfPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) viewModel.addPdfToolUris(uris.map { it.toString() })
    }
    val treePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) viewModel.setPdfToolDestination(uri.toString())
    }

    DocumentsBackdrop {
        Column(modifier = Modifier.fillMaxSize()) {
            SubScreenTopBar(title = "PDF 工具", onBack = viewModel::back)
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PdfToolMode.entries.forEach { mode ->
                        ChoicePill(
                            label = mode.label,
                            selected = tools.mode == mode,
                            onClick = { viewModel.setPdfToolMode(mode) },
                        )
                    }
                }

                when (tools.mode) {
                    PdfToolMode.MERGE -> MergeInputs(
                        tools = tools,
                        onAdd = { pdfPicker.launch(arrayOf("application/pdf")) },
                        onMove = viewModel::movePdfToolSource,
                        onRemove = viewModel::removePdfToolSource,
                    )

                    PdfToolMode.SPLIT, PdfToolMode.EXPORT_IMAGES -> TargetInputs(
                        tools = tools,
                        onAdd = { pdfPicker.launch(arrayOf("application/pdf")) },
                        onSelect = viewModel::selectPdfToolTarget,
                    )
                }

                if (tools.mode != PdfToolMode.MERGE) {
                    val target = tools.target
                    RangeField(
                        value = rangeText,
                        onValueChange = { rangeText = it },
                        hint = if (tools.mode == PdfToolMode.SPLIT) {
                            "页码范围，例如 1-3,5,7-9"
                        } else {
                            "页码范围，留空导出全部页"
                        },
                        enabled = !tools.busy,
                    )
                    RangePreview(
                        mode = tools.mode,
                        target = target,
                        rangeText = rangeText,
                        format = imageFormat,
                    )
                }

                if (tools.mode == PdfToolMode.EXPORT_IMAGES) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = "图片格式",
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.body,
                        )
                        PdfImageFormat.entries.forEach { format ->
                            ChoicePill(
                                label = format.label,
                                selected = imageFormat == format,
                                onClick = { if (!tools.busy) imageFormat = format },
                            )
                        }
                    }
                }

                DestinationRow(
                    label = tools.destinationLabel,
                    customSelected = tools.destinationTreeUri != null,
                    enabled = !tools.busy,
                    onPick = { treePicker.launch(null) },
                    onReset = { viewModel.setPdfToolDestination(null) },
                )

                when (tools.mode) {
                    PdfToolMode.MERGE -> AccentPillButton(
                        text = if (tools.busy) "正在合并…" else "开始合并",
                        onClick = viewModel::runPdfMerge,
                        enabled = !tools.busy && tools.sources.size >= 2,
                        modifier = Modifier.fillMaxWidth(),
                    )

                    PdfToolMode.SPLIT -> {
                        AccentPillButton(
                            text = if (tools.busy) "正在拆分…" else "按范围拆分",
                            onClick = { viewModel.runPdfSplit(rangeText) },
                            enabled = !tools.busy && tools.target != null && rangeText.isNotBlank(),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        SecondaryPillButton(
                            text = "每页拆成单独文件",
                            onClick = viewModel::runPdfSplitEveryPage,
                            enabled = !tools.busy && tools.target != null,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }

                    PdfToolMode.EXPORT_IMAGES -> AccentPillButton(
                        text = if (tools.busy) "正在导出…" else "导出图片",
                        onClick = { viewModel.runPdfExportImages(rangeText, imageFormat) },
                        enabled = !tools.busy && tools.target != null,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                if (tools.busy) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(14.dp),
                            color = palette.accent,
                            strokeWidth = 2.dp,
                        )
                        Text(
                            text = "正在本机处理，文件较大时请稍候…",
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.muted,
                        )
                    }
                }

                Text(
                    text = "单个 PDF 不超过 64MB，合并总量不超过 200MB；加密或损坏的 PDF 会被拒绝。" +
                        "合并 / 拆分保留页面内容，但批注、表单与大纲不会保留。",
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.muted,
                )
                Spacer(Modifier.height(12.dp))
            }
        }
    }
}

/** 合并输入：汇总 + 可排序的源文件列表。 */
@Composable
private fun MergeInputs(
    tools: PdfToolsState,
    onAdd: () -> Unit,
    onMove: (Int, Int) -> Unit,
    onRemove: (String) -> Unit,
) {
    val palette = LocalDocumentsPalette.current
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = DocumentsShapes.Card,
        color = palette.surface,
        border = BorderStroke(1.dp, palette.hairline),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(
                text = if (tools.sources.isEmpty()) {
                    "还没有输入文件"
                } else {
                    "共 ${tools.sources.size} 个文件 · 合计 ${tools.totalPages} 页"
                },
                style = MaterialTheme.typography.titleSmall,
                color = palette.text,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "按列表顺序合并为一个 PDF，可用 ↑ ↓ 调整顺序。",
                style = MaterialTheme.typography.bodySmall,
                color = palette.muted,
            )
            if (tools.sources.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    tools.sources.forEachIndexed { index, source ->
                        MergeSourceRow(
                            index = index,
                            source = source,
                            count = tools.sources.size,
                            enabled = !tools.busy,
                            onMove = onMove,
                            onRemove = onRemove,
                        )
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            SecondaryPillButton(
                text = "添加 PDF 文件",
                onClick = onAdd,
                enabled = !tools.busy,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun MergeSourceRow(
    index: Int,
    source: PdfToolSource,
    count: Int,
    enabled: Boolean,
    onMove: (Int, Int) -> Unit,
    onRemove: (String) -> Unit,
) {
    val palette = LocalDocumentsPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(palette.surfaceAlt, DocumentsShapes.Inner)
            .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "${index + 1}",
            style = MaterialTheme.typography.labelMedium,
            color = palette.onAccentSoft,
            fontWeight = FontWeight.Bold,
        )
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = source.name,
                style = MaterialTheme.typography.bodyMedium,
                color = palette.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = if (source.valid) "${source.pageCount} 页" else "无法读取页数",
                style = MaterialTheme.typography.bodySmall,
                color = if (source.valid) palette.muted else palette.danger,
                maxLines = 1,
            )
        }
        RoundTextButton(
            label = "↑",
            contentDescription = "上移：${source.name}",
            enabled = enabled && index > 0,
            onClick = { onMove(index, -1) },
        )
        RoundTextButton(
            label = "↓",
            contentDescription = "下移：${source.name}",
            enabled = enabled && index < count - 1,
            onClick = { onMove(index, 1) },
        )
        HeaderIconButton(
            icon = DocIconKind.Close,
            contentDescription = "移除：${source.name}",
            onClick = { onRemove(source.path) },
            tint = palette.muted,
            background = Color.Transparent,
        )
    }
}

/** 拆分 / 导出输入：选择目标文件（多个输入时以胶囊切换）。 */
@Composable
private fun TargetInputs(
    tools: PdfToolsState,
    onAdd: () -> Unit,
    onSelect: (String) -> Unit,
) {
    val palette = LocalDocumentsPalette.current
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = DocumentsShapes.Card,
        color = palette.surface,
        border = BorderStroke(1.dp, palette.hairline),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            val target = tools.target
            Text(
                text = if (target == null) "还没有输入文件" else "当前文件：${target.name}",
                style = MaterialTheme.typography.titleSmall,
                color = palette.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = if (target == null) {
                    "添加一个 PDF 后选择要处理的页面。"
                } else {
                    "共 ${target.pageCount} 页" + if (tools.sources.size > 1) " · 已添加 ${tools.sources.size} 个文件" else ""
                },
                style = MaterialTheme.typography.bodySmall,
                color = palette.muted,
            )
            if (tools.sources.size > 1) {
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    tools.sources.forEach { source ->
                        ChoicePill(
                            label = source.name,
                            selected = target?.path == source.path,
                            onClick = { onSelect(source.path) },
                        )
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            SecondaryPillButton(
                text = "添加 PDF 文件",
                onClick = onAdd,
                enabled = !tools.busy,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/** 页码范围输入框：单行、等宽数字友好的内凹样式。 */
@Composable
private fun RangeField(
    value: String,
    onValueChange: (String) -> Unit,
    hint: String,
    enabled: Boolean,
) {
    val palette = LocalDocumentsPalette.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .background(palette.surfaceAlt, DocumentsShapes.Pill)
            .border(1.dp, palette.hairline, DocumentsShapes.Pill)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        if (value.isEmpty()) {
            Text(
                text = hint,
                style = MaterialTheme.typography.bodyMedium,
                color = palette.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            enabled = enabled,
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyMedium.copy(color = palette.text),
            cursorBrush = SolidColor(palette.accent),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** 范围实时预览：成功显示将生成的文件 / 图片数量与名称，失败直接展示中文原因。 */
@Composable
private fun RangePreview(
    mode: PdfToolMode,
    target: PdfToolSource?,
    rangeText: String,
    format: PdfImageFormat,
) {
    val palette = LocalDocumentsPalette.current
    if (target == null || !target.valid) return
    if (mode == PdfToolMode.EXPORT_IMAGES && rangeText.isBlank()) {
        Text(
            text = "将导出全部 ${target.pageCount} 页为 ${format.label} 图片。",
            style = MaterialTheme.typography.bodySmall,
            color = palette.muted,
        )
        return
    }
    if (rangeText.isBlank()) {
        Text(
            text = "输入页码范围后，这里会预览将生成的文件。",
            style = MaterialTheme.typography.bodySmall,
            color = palette.muted,
        )
        return
    }
    when (val parsed = PdfPageRange.parse(rangeText, target.pageCount)) {
        is PdfRangeResult.Failure -> Text(
            text = parsed.message,
            style = MaterialTheme.typography.bodySmall,
            color = palette.danger,
        )

        is PdfRangeResult.Success -> {
            if (mode == PdfToolMode.SPLIT) {
                val plan = PdfToolPlans.splitBySegments(target.name, target.pageCount, parsed.segments, emptySet())
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "将生成 ${plan.outputs.size} 个文件：",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.body,
                    )
                    plan.outputs.take(8).forEach { output ->
                        Text(
                            text = output.name,
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.muted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (plan.outputs.size > 8) {
                        Text(
                            text = "…等共 ${plan.outputs.size} 个",
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.muted,
                        )
                    }
                }
            } else {
                val count = parsed.segments.sumOf { it.pages.size }
                Text(
                    text = "将导出 $count 张 ${format.label} 图片。",
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.body,
                )
            }
        }
    }
}

/** 输出目录：默认「我的文档」，可切换到系统目录选择器选定的位置。 */
@Composable
private fun DestinationRow(
    label: String,
    customSelected: Boolean,
    enabled: Boolean,
    onPick: () -> Unit,
    onReset: () -> Unit,
) {
    val palette = LocalDocumentsPalette.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "输出到",
                style = MaterialTheme.typography.bodySmall,
                color = palette.muted,
            )
            Text(
                text = label,
                style = MaterialTheme.typography.titleSmall,
                color = palette.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (customSelected) {
            SecondaryPillButton(
                text = "恢复默认",
                onClick = onReset,
                enabled = enabled,
            )
            Spacer(Modifier.width(8.dp))
        }
        SecondaryPillButton(
            text = "选择目录",
            onClick = onPick,
            enabled = enabled,
        )
    }
}
