# 文档

Android 原生文档查看应用，简体中文界面，纯本地运行：不申请网络权限，无账号、无云同步、无广告、无统计。

## 主要功能

- **扫描与分类**：扫描内部存储，按扩展名分为 PDF、Word（doc / docx / wps / rtf）、纯文本（txt / log / csv / json / xml 等）、Markdown（md / markdown / mdown）与其他（xls / xlsx / ppt / pptx / odt / ods / odp / epub）。跳过隐藏文件与根目录下的 `Android` 目录。
- **首页**：列表与双列网格切换，显示「最近打开」、带数量的分类筛选，并按最近修改 / 名称 / 大小 / 类型排序，方向按钮可切换升序 / 降序；支持空格分隔的多关键词搜索（每个关键词先按子串匹配，未命中时按字符顺序模糊匹配文件名），视图、排序、筛选与主题会被记住。
- **文本与 Markdown**：纯文本可选中复制，底部显示识别出的编码，点击编码胶囊可手动切换编码（自动识别，或指定 UTF-8 / UTF-16 LE / UTF-16 BE / GB18030 / ISO-8859-1 重新解码），并可调节字号（12–28sp）；Markdown 渲染 ATX / Setext 标题、有序 / 无序 / 嵌套列表、任务列表勾选框、表格、围栏代码块、引用、脚注、分隔线与常见行内格式；DOCX 提取正文纯文本展示，RTF 提取正文纯文本（支持 \'hh 代码页、\uN Unicode 与常见控制字，跳过字体表 / 图片等非正文）；表格、演示文稿与文本文档（xlsx / pptx / ods / odt / odp）按工作表、幻灯片或段落提取文字，EPUB 按页面顺序提取正文；自动记住上次滚动位置，下次打开恢复到离开处。
- **PDF 查看与搜索**：使用系统 `PdfRenderer` 逐页渲染，可翻页并查看当前页码，点击页码胶囊可输入页码跳转；支持双指捏合（1–3 倍）与双击（1x ↔ 2x）缩放、放大后拖动平移，并记住上次阅读页码；支持在 PDF 中搜索中文关键词，点击结果跳转到对应页。
- **文件信息与分享**：查看文件名、类型、大小、修改时间与路径，支持分享、用其他应用打开与复制文件路径。
- **阅读设置**：字号实时预览，主题可选跟随系统 / 浅色 / 深色，修改立即生效并持久化。

## 系统要求

- Android 8.0（API 26）及以上
- 目标 SDK 36，编译 SDK 36

## 安装与构建

需要 JDK 17 与 Android SDK 36。依赖本地共享库 zenkit-common，构建前需先将其发布到本地 Maven 仓库或按项目配置传入其路径。

```bash
./gradlew :app:assembleDebug -PzenkitCommonPath=<zenkit-common 路径>
```

构建产物位于 `app/build/outputs/apk/debug/app-debug.apk`，可通过 `adb install` 安装。单元测试使用 `./gradlew :app:testDebugUnitTest`。

## 权限与隐私

| 权限 | 用途 |
| --- | --- |
| `MANAGE_EXTERNAL_STORAGE` | Android 11+ 读取本机存储中的文档（需在系统设置页手动开启） |
| `READ_EXTERNAL_STORAGE`（仅 Android 8–10） | 旧系统读取本机存储中的文档 |

- 未声明 `INTERNET`，不联网、无第三方 SDK；文档只在本机读取，不会被上传。
- 分享时通过 `FileProvider` 仅授予目标应用单个文件的只读访问，不暴露真实路径。

## 已知限制

- PDF 不支持文本选择、缩略图与目录书签；扫描件与加密 PDF 无法打开或搜索。
- `.doc` / `.wps` 与老格式 `xls` / `ppt` 仅能查看文件信息或用其他应用打开；xlsx / pptx / ods / odt / odp / epub 仅提取纯文本，不保留样式、图片、合并单元格与精确列位置。
- 搜索只匹配文件名，不搜索文档正文（PDF 页内搜索除外）；支持子串与字符顺序模糊匹配，不支持拼音首字母。
- Markdown 图片降级为链接显示（不联网加载图片）；复杂 HTML 块与脚注多段续行不支持。
- 目前仅提供 debug 构建，尚未上架应用商店。

## 许可证

本项目以 Apache License 2.0 授权，详见仓库中的 [LICENSE](LICENSE)。
