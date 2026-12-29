# Changelog

本文件记录「文档」的重要变更。

格式参考 Keep a Changelog。

## [Unreleased]

## [0.0.2] - 2026-12-30

### Added

- 记住阅读位置：PDF 记录上次页码，文本 / Markdown / Word 记录滚动位置，重新打开时自动恢复；阅读器顶栏新增阅读进度条。
- PDF 页面缩放：双指捏合可在 1–3 倍间缩放，双击在 1x 与 2x 之间切换，放大后支持单指拖动平移，缩回 1x 自动恢复整页滚动。
- 首页加载态骨架屏（列表 / 网格两种形态）与列表、卡片、权限引导页的错峰入场动效；分类筛选、主题单选与视图切换补充无障碍选中语义。
- PDF 跳页输入：点击底部页码胶囊弹出输入框，输入 1–总页数 之间的页码后跳转到对应页（兼容全角数字，非法输入禁用跳转并提示范围）。
- Markdown 解析与渲染增强：支持 GFM 表格（列对齐、转义竖线、表头底色）、嵌套列表与引用内嵌套列表、任务列表勾选框、Setext 标题（`===` / `---`）、脚注（`[^label]` 含文末注释列表）、简单 HTML 标签剥离（`<br>` 视为换行）与常见 HTML 实体解码；图片仍降级为链接。
- 纯文本 / Markdown 手动切换编码：点击阅读器底部编码胶囊打开选择弹层，可选「自动识别」或 UTF-8 / UTF-16 LE / UTF-16 BE / GB18030 / ISO-8859-1，立即按指定编码容错重新解码并更新内容与编码标签；重新打开文档恢复自动识别。
- 排序增强：新增「按类型」排序（PDF → Word → 文本 → Markdown → 其他，同类按名称），排序胶囊旁新增方向胶囊（↓ / ↑）可在当前排序方式上整体倒序 / 正序切换，排序方式与方向一并持久化。
- 搜索模糊匹配：每个关键词先按子串匹配，未命中时按字符顺序做子序列匹配（如 `pln` 命中 `plan.md`）；单字符仍等价于子串匹配，多关键词可混用；不支持拼音首字母。
- RTF 纯文本预览：`.rtf` 文件应用内解析并展示正文纯文本，支持 `\'hh` 十六进制转义（按 `\ansicpg` 代码页解码，含 GB18030 / Big5 / Shift_JIS / EUC-KR / UTF-8）、`\uN` Unicode 与 `\ucN` 回退跳过、段落 / 换行 / 制表与常见符号控制字、`\bin` 二进制跳过，并跳过字体表、颜色表、样式表、信息、图片、域代码、页眉页脚等非正文组；32 MB 上限。
- 表格 / 演示 / 文本文档 / 电子书纯文本预览：`xlsx`（按工作表输出共享字符串、内联字符串、布尔与数值，行内制表符分隔）、`pptx`（按幻灯片输出段落文字）、`ods`（按表格行输出单元格文字）、`odt`（按标题与段落输出文字）、`odp`（按页面输出段落文字）、`epub`（按条目顺序提取 XHTML / HTML 正文并按块级标签分行）；不保留样式、图片与合并单元格；32 MB 上限，单个条目 8 MB。`.doc` / `.wps` / `xls` / `ppt` 等仍提示不支持。
- 系统「文档」风格重构：新增 `TypeCategory`（全部 / DOC / XLS / PPT / PDF / TXT / 其他）、`DocumentDateGroups`（按修改日期分组并生成「M月d日 | N项」组头）、`DocumentSourceClassifier` / `DocumentSourceGroups`（按目录归类下载 / 微信 / QQ / 蓝牙 / 文档 / 我的文档 / 其他）、`SearchHighlighter`（命中文字分段以高亮）。首页新增类型 chip、可折叠日期分组、「共 N 项」与「时间 | 来自 来源」副标题；新增搜索页（圆角搜索框 + 取消、类型筛选、高亮结果、「大小 | 时间」）、来源详情页、关于页（自绘叠层文档图标、版本、说明卡、开源许可）。
- 新建与编辑：`DocumentNaming` 命名规则（`Documents/我的文档`、自动补 `.txt`、重名加序号）与 `LocalDocumentFiles`；「+」新建 TXT 编辑器支持直接编辑保存，系统文件选择器导入文件到 `Documents/我的文档`（≤128 MB），已有纯文本可从文件信息弹层进入编辑。
- 删除与回收站：`RecycleEntry` / `RecycleList` / `RecycleBin` 与 `LocalRecycleBin`（隐藏目录 `.zenkit_recycle`）、`SharedPrefsRecycleStore`；文件信息弹层新增「移入回收站」，「最近删除」页可恢复（重名加序号）、彻底删除与清空。
- 离线工具页：文本 / Markdown 纯文本转 PDF（`PdfTextLayout` + `MarkdownPlainText`，A4 排版）与图片转 PDF（系统 `PdfDocument` 离线生成，多图按序各占一页），输出到 `Documents/我的文档`；不含扫描文档、去手写、云转换、AI 摘要等联网工具。
- 编辑器未保存修改保护：`EditorState` 记录初始标题 / 内容并暴露 `dirty`，有修改时按返回弹出「放弃未保存的修改？」确认（继续编辑 / 放弃），保存中或读取中忽略重复保存。

### Fixed

- 回收站孤儿清理：进入回收站时移除文件已在应用外丢失的记录；删除超出 200 条上限时一并彻底删除被挤出的旧回收文件，不再在 `.zenkit_recycle` 留下无人引用的文件。
- 回收站路径安全：记录编码与本地回收站均校验 id（拒绝路径分隔符、`..` 与隐藏文件名），损坏记录不会让恢复 / 彻底删除越出回收目录。
- 写操作健壮性：导入文件、文本 / Markdown 转 PDF、图片转 PDF 失败或超限时删除半成品文件，并区分「文件过大（上限 N MB）」「一次最多选择 50 张图片」等明确提示；编辑器读取已有文本超过 4 MB 拒绝打开；图片转 PDF 改为逐张解码绘制并立即回收位图，限制单次最多 50 张。

### Changed

- 界面按 ZenKit v2（ColorOS 风格）标准升级：补全语义色与暖色层次色板（浅色 / 深色）、卡片 24dp / 行 20dp / 徽标 15dp 圆角语言，状态栏与导航栏设为透明并补充 `values` / `values-night` 冷启动窗口底色；统一按压缩放回弹与触感反馈，圆形图标按钮与字号按钮改用 48dp 触控热区、40dp 视觉尺寸；主按钮、次要按钮、搜索框与视图切换随系统字体缩放适度增高（上限 1.5 倍，`UiMetricsTest`）；视图切换改为弹性滑动的胶囊指示器。
- 本轮进一步改为系统「文档」式首页：主题由暖橙改为蓝色强调色（背景 `#F4F6FA` / 深色 `#0D1117`，浅色 / 深色跟随系统）；首页改为大标题 + 右上角圆形搜索 / 三点按钮 + 底部胶囊 Tab（最近 / 工具 / 管理）+ 右下角蓝色「+」悬浮按钮，列表行改为左侧缩略图（类型图标兜底）+ 两行文件名 + 来源副标题；启动图标改为自绘蓝色叠层文档矢量前景 / 背景与重新生成的五档 PNG 兜底，移除 `zenkit-app-icons-v2` 旧 PNG。
- 应用由只读查看扩展为有限的本地写操作（新建 / 编辑 TXT、导入、导出 PDF、移入回收站），仍不申请 `INTERNET`，写操作仅限 `Documents/我的文档` 与回收站隐藏目录。
- 索引外的文件信息与最近记录改为按磁盘读取真实大小与修改时间，不再显示 0 B 与「未知」。
- 启动图标接入 `zenkit-app-icons-v2` 的 `documents` 正式资产（墨海蓝 #2B57A8，折角叠页 + 标题 / 正文行）：432×432 自适应前景 / 背景 PNG、五档密度 `ic_launcher.png` / `ic_launcher_round.png` 兜底与 `mipmap-anydpi-v26` 配置，移除原矢量图标；图标包未提供 monochrome 层，未接入 API 33+ 主题图标。

### Verification

- JVM 单元测试 214 项全部通过（新增系统文档风格重构领域与 ViewModel 用例：类型分类、日期分组、来源归类、搜索高亮、回收站列表、命名与 PDF 排版、新建 / 编辑 / 导入 / 删除 / 恢复 / 彻底删除 / 清空 / PDF 工具；补回收站路径安全、孤儿裁剪、超限清理与编辑器未保存确认用例），`:app:assembleDebug` 构建成功（debug APK 约 10.8 MB，11,296,777 字节）。
- 本轮界面改版、PDF 缩放与跳页、阅读位置恢复、手动切换编码、排序 / 搜索增强、RTF 与表格 / 演示 / 电子书 / ODT 预览，以及系统「文档」风格重构（新首页 / 搜索 / 管理 / 工具 / 编辑器 / 回收站 / 关于页、导入与 PDF 生成、新启动图标）均未做上机 / 模拟器实测，视觉、手感与真实文件兼容性留待统一验收。

## [0.0.1] - 2026-12-29

### 变更

- 套件统一发布：版本号统一为 `0.0.1`（`VERSION_NAME=0.0.1`，`VERSION_CODE=1`），与 ZenKit 其余 App 对齐。
- 包名 / `applicationId` 未改动，功能与代码逻辑无变更。

## [0.1.0] - 2026-12-28

### Added

- 原生 Android 文档查看应用 MVP（Kotlin 2.4.21、Jetpack Compose、Material 3、AGP 9.4.1、Gradle 9.8.2，minSdk 26 / targetSdk 36），包名 `com.zenkit.documents`，复用 `zenkit-common` 的 `ZenKitTheme`。
- 纯 Kotlin `domain` 层：文档模型（PDF / Word / 纯文本 / Markdown / 其他分类）、路径工具、扩展名分类与 MIME 映射、深度优先文档扫描（跳过隐藏项与根目录 `Android`，防目录环，默认上限 30,000 节点并在截断时标记）、多关键词文件名搜索、分类筛选与排序（修改时间 / 名称 / 大小）、大小与中文时间格式化、最近文档编码与置顶清理。
- 文本编码识别（`EncodingDetector`）：BOM、无 BOM UTF-16 零字节启发、UTF-8 严格校验（容忍被读取上限截断的末尾 1–3 字节）、GB18030 严格校验、ISO-8859-1 兜底；解码时去 BOM、统一换行、按字符上限截断且不拆代理对。
- 简化版 Markdown 解析器（`MarkdownParser`）：ATX 标题、段落（中文行间不插空格、英文行间补空格、两空格硬换行）、无序/有序列表、围栏代码块、引用（可嵌套块）、分隔线；行内代码、链接（图片降级为链接）、加粗、斜体、删除线、转义；表格与嵌套列表列在 TODO。
- DOCX 纯文本提取（`DocxTextExtractor`）：读取 zip 中的 `word/document.xml`（8 MB 上限），还原段落换行、制表符、换行符并解码 XML 实体，跳过批注与域代码。
- PDF 文本提取与页面搜索（`PdfTextExtractor`、`PdfSearch`）：纯 Kotlin 扫描对象与 trailer、展开 `/ObjStm` 对象流、支持 FlateDecode / ASCIIHexDecode、按页树顺序输出文本、ToUnicode CMap（bfchar / bfrange）与 WinAnsi 回退；加密、损坏或无文本层返回空；搜索忽略大小写与全角/连续空白，每页最多一条带上下文省略号的命中片段。
- `data` 层：`LocalDocumentFileSystem`（java.io.File 枚举）、`StorageAccess`（API 30+ 校验/跳转所有文件访问权限，API 26–29 校验运行时读取权限）、`LocalDocumentRepository`（扫描；文本最多读 1 MB 并识别编码；DOCX 上限 32 MB；PDF 提取上限 80 MB）、`SharedPrefsRecentStore` / `SharedPrefsSettingsStore`（最近记录与字号/主题/视图/排序/筛选偏好持久化）、`PdfSession`（ParcelFileDescriptor + PdfRenderer 串行渲染白底位图，打开失败返回 null）、`AppContainer` 组装。
- 占位自适应启动图标（矢量绘制蓝底白色文档，`mipmap-anydpi-v26`），因 `zenkit-app-icons.zip` 暂未提供 `documents` 资产。
- `ui` 首页与权限引导：`DocumentsTheme`（暖橙强调色的浅色 / 深色 Palette，沿用 `zenkit-common` 的 `ZenKitTheme`）、Canvas 绘制的 `DocIcon` 图标集、列表 / 卡片 / 最近打开 / 分类筛选 / 排序 / 视图切换 / 搜索框等组件；首页支持扫描加载与空状态、最近打开横向卡片、分类计数、列表与双列网格切换、多关键词搜索、只在本机处理说明；权限引导页按 Android 版本区分「所有文件访问权限」与运行时读取权限步骤；`DocumentsViewModel` 单一 StateFlow 管理权限、扫描索引、筛选排序视图偏好、最近记录、路由与一次性提示，并提供 JVM 单测。
- 文本与 Markdown 查看器（`ReaderScreen`）：纯文本可选中复制，底部显示识别出的编码与字号调节（A− / A+，与阅读设置联动）；Markdown 按标题层级、段落、有序 / 无序列表、代码块、引用、分隔线渲染，支持加粗、斜体、行内代码、删除线、链接与换行；DOCX 显示提取出的纯文本；.doc / .wps / .rtf 提示旧版格式不支持，表格 / 演示 / 电子书等提示暂不支持预览，超限或读取失败给出对应说明；首页右上角新增「阅读设置」底部弹层（字号实时预览、跟随系统 / 浅色 / 深色三选一，立即生效并持久化）。
- PDF 阅读器（`PdfReaderScreen`）：通过 `PdfSession` 打开系统 `PdfRenderer`，横向分页逐页异步渲染白底位图（页面可纵向滚动，加载中与单页渲染失败有提示，打开失败或加密给出说明），底部胶囊显示当前页码；右上角展开「搜索 PDF 中文字」，输入防抖后提取页面文本（按文档缓存，切走即丢弃结果），命中以「第 N 页 · 上下文片段」芯片列出、点击跳转到对应页；分别提示扫描件 / 加密无文字层与未找到关键词；`DocumentsViewModel` 新增 `PdfSearchState`、`onPdfQueryChange` 与对应单测。
- 文件信息面板与系统分享：列表行与网格卡片的「⋯」按钮、文本 / PDF 阅读器顶栏的信息按钮均可打开文件信息底部弹层（文件名、类型、大小、修改时间、位置、完整路径）；`DocumentInfo` 组装信息项，`DocumentShare` 通过 `FileProvider` 生成 `content://` 地址并只授予只读权限，支持「分享」（`ACTION_SEND` 选择器）、「其他应用打开」（`ACTION_VIEW` 选择器）与「复制文件路径」，文件缺失或没有可用应用时在弹层内给出说明；`DocumentsViewModel.showInfoForPath` 供阅读器解析当前文档条目。
