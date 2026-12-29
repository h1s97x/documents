package com.zenkit.documents.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.zenkit.documents.BuildConfig
import com.zenkit.documents.ui.components.DocumentsBackdrop
import com.zenkit.documents.ui.components.DocumentsLogo
import com.zenkit.documents.ui.components.ThinDivider
import com.zenkit.documents.ui.theme.DocumentsShapes
import com.zenkit.documents.ui.theme.LocalDocumentsPalette

private val LICENSES = listOf(
    "Kotlin" to "Apache License 2.0",
    "AndroidX / Jetpack Compose" to "Apache License 2.0",
    "Material Design 3" to "Apache License 2.0",
    "zenkit-common" to "Apache License 2.0",
)

/** 关于页：图标 + 名称 + 版本 + 说明卡 + 开源许可。 */
@Composable
fun AboutScreen(viewModel: DocumentsViewModel) {
    val palette = LocalDocumentsPalette.current
    DocumentsBackdrop {
        Column(modifier = Modifier.fillMaxSize()) {
            SubScreenTopBar(title = "关于文档", onBack = viewModel::back)
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(start = 20.dp, end = 20.dp, bottom = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Spacer(Modifier.height(18.dp))
                DocumentsLogo(size = 88.dp)
                Spacer(Modifier.height(14.dp))
                Text(
                    text = "文档",
                    style = MaterialTheme.typography.headlineSmall,
                    color = palette.text,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "版本 ${BuildConfig.VERSION_NAME}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.muted,
                )
                Spacer(Modifier.height(22.dp))

                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = DocumentsShapes.Card,
                    color = palette.surface,
                    border = BorderStroke(1.dp, palette.hairline),
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = "简单、离线、可靠的本地文档工具",
                            style = MaterialTheme.typography.titleMedium,
                            color = palette.text,
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = "按类型和日期整理本机文档，支持常见办公与电子书格式的应用内预览、文件名搜索、新建文本、回收站与离线 PDF 转换。全部处理在本机完成，不联网、不上传文件。",
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.body,
                        )
                    }
                }
                Spacer(Modifier.height(14.dp))

                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = DocumentsShapes.Card,
                    color = palette.surface,
                    border = BorderStroke(1.dp, palette.hairline),
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = "开源许可",
                            style = MaterialTheme.typography.titleMedium,
                            color = palette.text,
                        )
                        Spacer(Modifier.height(4.dp))
                        LICENSES.forEachIndexed { index, (name, license) ->
                            if (index > 0) {
                                Spacer(Modifier.height(10.dp))
                                ThinDivider()
                                Spacer(Modifier.height(10.dp))
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = name,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = palette.text,
                                    modifier = Modifier.weight(1f),
                                )
                                Spacer(Modifier.width(12.dp))
                                Text(
                                    text = license,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = palette.muted,
                                )
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                        ThinDivider()
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = "本项目遵循 Apache License 2.0 许可协议。",
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.muted,
                        )
                    }
                }
                Spacer(Modifier.height(18.dp))
                Text(
                    text = "仅在本机离线处理 · 不联网 · 不上传",
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.muted,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}
