# Changelog

本文件记录「文档」的重要变更。

格式参考 Keep a Changelog。

## [Unreleased]

## [0.0.7] - 2027-01-01

### Added

- CI 与覆盖率铺设（对齐 gallery / files / scanner / clock）：`.cnb.yml` 的 `main.push` 与新增 `main.pull_request` 作业均运行 `:app:testDebugUnitTest`、`:app:assembleDebug`、`:app:ktlintCheck`、`:app:koverXmlReportDebug`、`:app:koverVerifyDebug`；`sync-to-github` 仍只在 `main.push` 执行，PR 作业不引用密钥、不同步 GitHub。
- Kover 行覆盖率门禁：`app/build.gradle.kts` 新增 debug 变体验证规则 `minBound(33)`，低于 33% 行覆盖率时 `koverVerifyDebug` 失败阻断流水线；当前基线行 37.52%（4071 / 10851），留约 4.5 个百分点余量。
- README 新增「CI 与覆盖率」章节，`docs/ENGINEERING.md` 同步 CI 作业、覆盖率基线与门槛、本地基线测试数。

### Verification

- JVM 单元测试 319 项（48 个测试类）全部通过，`:app:assembleDebug` 构建成功，`:app:ktlintCheck` 0 告警，`:app:koverVerifyDebug` 通过（行覆盖率 37.52% ≥ 33% 门槛）。
- 覆盖率基线（2027-01-01，`:app` debug 变体）：行 37.52%（4071 / 10851）、指令 34.43%（35935 / 104367）、分支 41.45%（2869 / 6922）、方法 52.32%（664 / 1269）、类 70.20%（245 / 349）。
- CNB 流水线实际触发与 GitHub 同步未在本轮实测（需推送后由平台执行），留待观察。

## [0.0.6] - 2027-01-01

### Added

- PDF 合并：多选 PDF 按顺序合并为一个文件，可上移 / 下移调整顺序、移除单个来源、继续添加，合并前显示源文件列表与总页数；输出到「我的文档」或经系统目录选择器选定的目录，重名自动加序号，失败时清理半成品。合并 / 拆分由纯 Kotlin 自写的 PDF 解析与对象图复制重写完成（`PdfPageAssembler`，支持对象流、FlateDecode / ASCIIHexDecode、页面树属性继承与防环），不引入第三方库，保留矢量内容；单文件上限 64 MB、合并总量上限 200 MB，加密或损坏 PDF 给出对应中文提示。
- PDF 拆分：按页码范围（如 `1-3,5,7-9`，兼容全角数字与中文逗号）拆出多个新文件，或每页拆成单独文件；输入时实时预览将生成的文件数与文件名，页码越界、非数字、重复、范围颠倒等给出中文错误提示；单次最多生成 200 个文件。
- PDF 转图片：用系统 `PdfRenderer` 把 PDF 页面导出为 PNG / JPG 图片（宽 1600 px，JPG 质量 90），可选页码范围、留空导出全部页，单次最多 300 张；产物进入「我的文档」，可搜索、可在应用内打开查看。
- 图片文档类型：新增 IMAGE 分类（png / jpg / jpeg / webp）与「图片」类型筛选，图片阅读页等宽适应、纵向滚动、大图自动降采样；扫描仅收录「我的文档」内的图片，不把相册照片扫进文档列表。
- 外部 PDF 衔接：支持系统「打开方式 / 分享」传入 PDF（`ACTION_VIEW` / `ACTION_SEND` / `ACTION_SEND_MULTIPLE`，`singleTop` + `onNewIntent`），scanner 等应用导出的 PDF 可直接作为工具输入；单个直接打开阅读，多个进入合并工具；未授权时暂存，授权后自动导入。
- 入口：工具页新增「PDF 合并 / PDF 拆分 / PDF 转图片」三张卡片；文件列表多选含 PDF 时操作条出现「合并 PDF(n)」；PDF 文件信息弹层新增拆分 / 转图片 / 合并按钮；PDF 阅读页顶栏新增工具菜单（拆分此 PDF / 导出为图片 / 合并其他 PDF）。工具完成后回到「最近」列表，产物立即可见。

### Verification

- JVM 单元测试 319 项（48 个测试类）全部通过，`:app:assembleDebug` 构建成功（debug APK 10.7 MB，11,258,945 字节，versionName `0.0.6` / versionCode 6），`:app:ktlintCheck` 0 告警；新增 `PdfPageRangeTest` / `PdfToolPlansTest` / `PdfPageAssemblerTest` 与 ViewModel 合并 / 拆分 / 转图片 / 多选喂入 / 外部导入用例，以及图片分类 / 扫描限定 / 类型筛选用例。
- 本轮新增的 PDF 合并 / 拆分 / 转图片、图片阅读页与外部 PDF 导入均未上机 / 模拟器实测：真实 `PdfRenderer` 渲染质量与耗时、SAF 目录写入、系统「打开方式 / 分享」入口、合并产物在第三方阅读器的兼容性留待统一验收（清单见 `TODO.md`「0.0.6 第四批」）。合并 / 拆分不保留批注、表单、大纲与书签；加密 PDF 拒绝处理。

## [0.0.5] - 2026-12-31

### Added

- 最近搜索历史：新增 `SearchHistory` / `SearchHistoryCodec` 与 `SharedPrefsSearchHistoryStore`（每行 Base64(UTF-8)，损坏行跳过），记录时去首尾空白、合并连续空白、忽略大小写去重并置顶，上限 10 条；搜索框按键盘「搜索」键或打开搜索结果时记录关键词，搜索页空关键词时展示「最近搜索」胶囊，支持点选复用并立即触发搜索、单项删除与一键清空。
- PDF 页内搜索多命中：`PdfSearch.search` 改为每页从上一处命中之后继续查找同一页的全部命中，逐条返回各自语境片段，总数仍受 `MAX_HITS`（50）限制；阅读器搜索面板新增「共 N 处命中」（达到上限时注明仅显示前 50 处）。
- 多选批量移到「我的文档」：ViewModel 新增 `moveSelectedToAppDir`，跳过已在「我的文档」中的文件，逐个复用 `DocumentFiles.moveToAppDir` 并同步更新收藏、最近记录、阅读位置与全文索引，结束后汇总提示已移动 / 跳过 / 失败数量并重扫索引；多选底部操作栏改为两行布局，新增「移到「我的文档」」按钮并显示可移动数量，无可移动项时禁用；`SecondaryPillButton` 增加 `enabled` 状态。

### Verification

- JVM 单元测试 289 项（45 个测试类）全部通过，`:app:assembleDebug` 构建成功（debug APK 11.2 MB，11,143,957 字节，versionName `0.0.5` / versionCode 5），`:app:ktlintCheck` 0 告警；新增 `SearchHistoryTest`、`PdfSearchTest` 多处命中 / 不重叠推进 / 同页截断用例，以及 ViewModel 搜索历史去重持久化复用与多选批量移动混合 / 全部内部 / 失败用例。
- 本轮新增的最近搜索、PDF 同页多处命中与多选批量移到「我的文档」均未上机 / 模拟器实测，真实输入法搜索键、PDF 片段排版与批量移动落盘行为留待统一验收（清单见 `TODO.md`「0.0.5 第三批」）。

## [0.0.4] - 2026-12-31

### Added

- PDF 当前页文字选择与分享：阅读器顶栏新增文字选择按钮，底部弹层展示当前页提取文本（`PdfTextExtractor` 复用缓存），支持长按选中部分文字复制、一键「复制整页」与经系统选择器分享文字；无文字层、加密或损坏 PDF 给出对应提示。
- 正文全文检索：新增 `FullTextIndex` / `InMemoryFullTextIndexStore` 与 `LocalFullTextIndexStore`，扫描后在后台复用现有纯文本 / Office / PDF 文本提取器为可读文档建立本地索引并落盘到应用缓存目录（单文件 ≤ 1 MB，最多 500 篇，按大小与修改时间失效）；搜索页文件名未命中时展示「正文命中」条目与关键词摘要片段，摘要片段用 `SearchHighlighter` 高亮命中词。
- 重命名与移到「我的文档」：新增 `DocumentMutations`（`RenameCheck` 校验空白、非法字符、重名保留扩展名与未变化），文件信息弹层对 `Documents/我的文档` 内文档提供「重命名」，对外部目录文档提供「移到『我的文档』」（重名自动加序号）；改名 / 移动后同步更新收藏、最近记录、阅读位置并清理过期全文索引与缩略图缓存。
- 多选批量操作：首页三点菜单新增「多选文档」，进入多选模式后顶栏显示已选数量、全选 / 取消全选 / 完成，底部操作栏支持批量移入回收站与批量分享（`DocumentShare.shareMultiple`，`ACTION_SEND_MULTIPLE` 只读授权多个文件）。
- 阅读体验与收藏：阅读设置新增行距（紧凑 / 标准 / 宽松）与护眼模式（文本 / Markdown / Word 与 PDF 阅读页叠加淡暖色滤光），随设置持久化；新增 `FavoriteList` / `FavoriteCodec` / `SharedPrefsFavoriteStore`，文件信息弹层可收藏 / 取消收藏，首页「最近」页顶部新增「收藏」与「最近阅读」时间线卡片；收藏上限 100 条、收藏置顶，改名同步、删除与索引对齐时自动清理失效路径。

### Verification

- JVM 单元测试 280 项（44 个测试类）全部通过，`:app:assembleDebug` 构建成功（debug APK 10.6 MB，11,127,573 字节，versionName `0.0.4` / versionCode 4），`:app:ktlintCheck` 0 告警；新增 `PdfPageTextTest`、`FullTextIndexTest`、`DocumentMutationsTest`、`FavoritesTest` 与 ViewModel 重命名 / 移动 / 多选 / 收藏 / 行距护眼用例。
- 本轮新增的 PDF 文字面板、正文全文检索、重命名 / 移动 / 多选批量操作、护眼 / 行距 / 收藏 / 最近阅读时间线均未上机 / 模拟器实测，真实提取准确度、索引性能、系统分享选择器与文件落盘行为留待统一验收（清单见 `TODO.md`「0.0.4 第二批」）。

## [0.0.3] - 2026-12-31

### Added

- PDF 首页真实缩略图与磁盘缓存：最近列表、搜索结果、来源详情与「我创建的文档」卡片显示 PDF 第一页真实预览；`LocalThumbnailLoader` 复用 `PdfSession` 渲染 200px 宽首页并压缩为 PNG，`ThumbnailDiskCache` 按「路径 + 大小 + 修改时间」生成 key 存入应用 `cacheDir/thumbs`，最多 200 张 / 32 MB，命中刷新访问时间，超出按最久未用淘汰；ViewModel 按文件签名异步去重准备，文件变化自动重建、删除文档同步清理，加载中或失败回退类型图标。
- PDF 目录 / 书签与页缩略图降级：`PdfTextExtractor.extractOutline` 解析 PDF 大纲树（嵌套层级、`/Dest` 与 `/A` GoTo 动作、旧式 `/Dests` 与 `/Names` 名称树、UTF-16 / UTF-8 / GBK 标题，防环并限制 500 条）；阅读器顶栏新增「目录」按钮，弹层按层级缩进展示大纲、高亮当前页、点击跳转；没有大纲时改为展示按需渲染的页面缩略图网格，点击跳页；加密或损坏 PDF 视为没有大纲。
- 拼音首字母搜索：零依赖内置 GB2312 一级汉字边界表（`PinyinInitials`）；2 个及以上字母 / 数字的关键词在子串与字符顺序模糊匹配都未命中时按拼音首字母匹配（子串优先、其次子序列，如 `cwbg` 命中「财务报告」），搜索高亮同步支持拼音命中；多音字按 GB2312 排序归类，二级汉字 / 生僻字与单字符不参与。
- 新增真机 / 模拟器验收步骤文档 `docs/acceptance.md`：按准备、权限与首页、搜索、管理、新建编辑导入、离线工具、回收站、阅读、PDF、分享、设置与进程重建分为 11 组可勾选条目；`TODO.md` 的「未验证」清单已索引到该文档。
- 编辑器读取已有纯文本改为类型化结果 `PlainTextResult`（成功 / 超出 4 MB / 无法读取）：按与阅读器相同的规则自动识别 UTF-8 / UTF-16 / GB18030 等编码后载入（保存仍统一写回 UTF-8），超大文件不再笼统提示「无法打开」，而是明确提示「文件超过 4 MB，无法在应用内编辑」；补充对应 ViewModel 单测（自动识别编码载入后内容正确且未修改状态为干净）。

### Fixed

- 搜索高亮与搜索匹配规则保持一致：模糊子序列只有全部字符按顺序命中时才高亮，半截命中不再错误标出部分字符。
- Markdown 转 PDF 的代码块围栏识别：只有同字符（` 或 ~）、长度不短于开头且后面没有其他内容的围栏行才闭合代码块，代码行里出现的 ``` / ~~~ 不再被误判为结束标记。
- 最近记录与阅读位置列表在传入非正上限时统一按 1 条裁剪，避免 `take(负数)` 抛出异常。
- 补充 15 项领域边界单测（`DomainEdgeCasesTest`：PDF 排版与分页、Markdown 降级、日期分组闰年 / 跨年、命名与重名、模糊高亮与匹配一致性、编码识别与截断、列表上限、扫描器读取异常）。
- 回收站与删除防重复点击：移入回收站、恢复、彻底删除、清空在处理中会忽略同一文件的重复请求，避免连点造成同一文件被并发操作或出现「恢复失败 / 彻底删除失败」误报；补充对应 ViewModel 单测。
- 保存文本先写同目录 `.名称.tmp` 临时文件再整体替换，覆盖保存中途失败时原文件内容不再被截断；移入回收站后同步清除该路径的 PDF 文本缓存。
- 文件名清洗超过 120 字符时保留扩展名再截断主名，长文件名的类型后缀不再被切掉（导入 / 新建 / 导出 PDF 都能正确识别类型）；补充对应单测。

### Verification

- JVM 单元测试 254 项（40 个测试类）全部通过，`:app:assembleDebug` 构建成功（debug APK 约 10.5 MB，11,045,649 字节，versionName `0.0.3` / versionCode 3），`:app:ktlintCheck` 0 告警；新增拼音首字母、PDF 大纲解析、缩略图磁盘缓存与 ViewModel 缩略图去重 / 失败不重试 / 删除清理用例。
- 本轮新增的拼音首字母搜索、PDF 目录大纲与页缩略图网格、PDF 首页真实缩略图与缓存均未上机 / 模拟器实测，真实渲染质量、滑动性能与缓存淘汰表现留待统一验收；`LocalThumbnailLoader` 依赖 Android `PdfRenderer` 与 `Bitmap.compress`，只有 JVM 侧缓存与状态逻辑有单测覆盖。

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

- JVM 单元测试 214 项全部通过（新增系统文档风格重构领域与 ViewModel 用例：类型分类、日期分组、来源归类、搜索高亮、回收站列表、命名与 PDF 排版、新建 / 编辑 / 导入 / 删除 / 恢复 / 彻底删除 / 清空 / PDF 工具；补回收站路径安全、孤儿裁剪、超限清理与编辑器未保存确认用例），`:app:assembleDebug` 构建成功（debug APK 约 10.5 MB，10,996,501 字节）。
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
