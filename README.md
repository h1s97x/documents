# ZenKit 文档（ZenKit Documents）

面向国内使用习惯的 Android 原生文档查看应用，全简体中文界面，纯本地运行：不申请网络权限、无账号、无云同步、无广告、无统计，是 ZenKit 中文化工具套件的一员。定位对标 ColorOS 17 的文档查看体验。

> 当前状态：**MVP（0.1.0）**。JVM 单元测试 114 项全部通过，`:app:assembleDebug` 构建成功。已在主模拟器 `CnbPocket_API36`（Android 16 / API 36）上用真实样本做了部分界面实测：权限引导页、深色主题首页（扫描到 9 份文档并正确分类计数、最近打开卡片、排序与视图切换控件、文档行与「⋯」信息入口）、打开 2 页 PDF 样本逐页渲染与页码胶囊、打开 Markdown 文档后写入最近打开、系统返回键回到首页，全程进程存活且无崩溃 / ANR 记录。其余界面（浅色主题、网格、分类筛选与搜索、阅读设置弹层、文本 / Markdown / DOCX 正文、PDF 搜索跳页、信息弹层与分享选择器）尚未逐屏验证，原因是共用模拟器在实测期间被其他并行任务频繁抢占前台；完整未验清单见 [TODO.md](TODO.md)。

## 功能（MVP）

- **扫描本机文档**：深度优先扫描内部存储，按扩展名分五类：PDF、Word（doc / docx / wps / rtf）、纯文本（txt / log / csv / tsv / json / xml / ini / cfg / conf）、Markdown（md / markdown / mdown）、其他（xls / xlsx / ppt / pptx / odt / ods / odp / epub）。跳过隐藏文件 / 目录与根目录下的 `Android`，防止目录环；默认最多访问 30,000 个节点，截断时在列表上方提示。右上角可随时重新扫描。
- **首页**：列表 / 双列网格切换；「最近打开」横向卡片（最多 12 条，置顶最近一次）；分类胶囊带数量；排序在「最近修改 → 按名称 → 按大小」间循环切换；搜索框支持多个关键词（空格分隔、忽略大小写）；扫描中、全部为空、筛选无结果各有独立空状态；底部「只在本机处理」说明卡片。视图、排序、筛选、字号、主题会记住。
- **文本与 Markdown 查看**：纯文本可选中复制；底部显示识别出的编码胶囊（UTF-8 / UTF-16 LE / UTF-16 BE / GB18030 / ISO-8859-1），A− / A+ 调节字号（12–28sp）；Markdown 渲染标题层级、段落、有序 / 无序列表、围栏代码块、引用、分隔线，以及加粗、斜体、行内代码、删除线、链接、换行；DOCX 提取 `word/document.xml` 中的纯文本展示。
- **PDF 查看与搜索**：用系统 `PdfRenderer` 打开，横向分页逐页异步渲染白底位图（页面内可纵向滚动），底部胶囊显示当前页码；右上角展开「搜索 PDF 中文字」，防抖后提取页面文字，命中以「第 N 页 · 上下文片段」芯片列出，点击跳页；分别提示正在提取、扫描件 / 加密无文字层、未找到关键词。
- **文件信息与分享**：列表行 / 网格卡片的「⋯」按钮和两个阅读器顶栏的信息按钮打开文件信息弹层：文件名、类型、大小、修改时间、位置、完整路径；支持「分享」（`ACTION_SEND` 选择器）、「其他应用打开」（`ACTION_VIEW` 选择器）与「复制文件路径」。分享通过 `FileProvider` 生成 `content://` 地址，只授予只读权限，不暴露真实路径。
- **阅读设置**：首页右上角打开底部弹层，字号实时预览，主题跟随系统 / 浅色 / 深色三选一，立即生效并持久化。
- **权限引导**：Android 11+ 引导开启「所有文件访问权限」（`MANAGE_EXTERNAL_STORAGE`），Android 8–10 申请运行时读取权限；权限页说明用途与授权步骤，支持「重新检查」与跳转系统设置；从系统设置返回前台自动复查并扫描。
- **视觉与主题**：沿用 `zenkit-common` 的 `ZenKitTheme`，在其外层提供 `DocumentsPalette`（暖橙强调色的浅色 / 深色两套）、`DocumentsShapes`、`DocumentsTypography`、按文档类型区分的徽章配色；图标全部用 Canvas 自绘（`DocIcon`）；列表项错峰入场、按钮按压回弹与触感反馈。

## 技术栈

- Kotlin 2.4.21 + Jetpack Compose + Material 3
- AGP 9.4.1 + Gradle 9.8.2，Java 17 兼容
- minSdk 26 / targetSdk 36 / compileSdk 36
- 共享设计系统：`com.zenkit:common`（不修改共享库，通过 `-PzenkitCommonPath` 以组合构建引用本地源码）
- 依赖原则：仅 activity-compose / foundation / material3 / lifecycle 与 `zenkit-common`；未引入 material-icons、Room、pdfbox 等第三方库，PDF 文本提取、Markdown 解析、编码识别全部纯 Kotlin 自研

## 模块与目录

```text
app/src/main/kotlin/com/zenkit/documents/
  domain/     纯 Kotlin 业务逻辑（无 Android 依赖，可 JVM 单测）：
              DocumentModels（文档 / 最近 / 设置 / 枚举与约束）、DocumentPath、DocumentClassifier（扩展名分类与 MIME）、
              DocumentScanner（扫描索引）、DocumentSorter（筛选排序计数）、DocumentSearch（多关键词匹配）、
              DocumentFormatter（大小与中文时间）、DocumentInfo（信息面板条目）、RecentDocuments（最近记录编解码与置顶清理）、
              EncodingDetector、MarkdownParser、DocxTextExtractor、PdfTextExtractor、PdfSearch
  data/       LocalDocumentFileSystem（File 枚举）、StorageAccess（权限校验与跳转）、
              LocalDocumentRepository（读取上限与编码识别）、SharedPrefsStores（最近记录与设置）、
              PdfSession（ParcelFileDescriptor + PdfRenderer 串行渲染）、DocumentShare（FileProvider 分享 / 打开）、AppContainer
  ui/         DocumentsViewModel + DocumentsUiState（单一 StateFlow 管理权限、扫描、筛选、最近、阅读器、PDF 搜索与信息面板）、
              DocumentsApp（主题、权限闸门、路由转场、全局 BackHandler 与底部弹层）、
              HomeScreen、PermissionScreen、ReaderScreen、PdfReaderScreen、ReaderSettingsSheet、DocumentInfoSheet
  ui/components/  DocumentsUi（列表行 / 卡片 / 最近卡片 / 筛选胶囊 / 排序 / 视图切换 / 搜索框 / 胶囊按钮 / 轻提示等）、
                  DocumentsIcons（Canvas 自绘 DocIcon）、DocumentsMotion（背景、按压回弹、错峰入场）
  ui/theme/   DocumentsTheme（调色板、形状、字体、类型徽章配色、深色 / 浅色）
  MainActivity.kt / DocumentsApplication.kt
app/src/main/res/
  mipmap-xxxhdpi/ic_launcher_background.png、ic_launcher_foreground.png（ZenKit v2 自适应前景 / 背景层，432×432）
  mipmap-{mdpi,hdpi,xhdpi,xxhdpi,xxxhdpi}/ic_launcher.png、ic_launcher_round.png（五档密度传统图标兜底）
  mipmap-anydpi-v26/ic_launcher.xml、ic_launcher_round.xml（Adaptive Icon，引用 @mipmap 前景 / 背景层）
  values/strings.xml（仅 app_name）、values/themes.xml、xml/file_paths.xml（FileProvider 路径）
app/src/test/java/com/zenkit/documents/
  domain/     13 个测试类（分类、路径、扫描、排序、搜索、格式化、信息项、最近记录、编码识别、
              Markdown 解析、DOCX 提取、PDF 文本提取、PDF 搜索）
  data/       LocalDocumentFileSystemTest
  ui/         DocumentsViewModelTest（内存假仓库 + 假存储，覆盖权限、扫描、筛选搜索排序、视图与设置、
              打开文档与最近记录、文本 / Markdown / DOCX 读取与失败、PDF 搜索状态、信息面板）
```

设计要点：

- `domain/` 不依赖 Android；`DocumentsViewModel` 只依赖 `DocumentRepository` / `RecentStore` / `SettingsStore` 抽象，构造时可注入 `io` 调度器、协程作用域、时钟与 PDF 搜索防抖时长，在 JVM 上同步驱动测试。
- 文本类阅读器读取、Markdown 解析、PDF 页面文本提取与搜索都在 ViewModel 的后台任务里完成，结果只回填给仍然匹配的文档 / 关键词，切回首页或打开其他文档时自动取消；PDF 页面文本按文档缓存一份，避免重复解析。`MainActivity` 为默认 `standard` 启动模式，从桌面或 `am start` 再次启动会新建实例并回到首页，阅读路由只在当前实例内保持。
- 实测说明：模拟器实测使用 `adb shell am start --activity-single-top` 复用同一实例，避免每次拉起都回到首页；授权用 `appops` 完成。
- PDF 渲染保留在 UI 层（`PdfSession`），用 `Mutex` 串行调用 `PdfRenderer`，仅保留当前页与相邻页在分页器中按需渲染。
- 主题：`ZenKitTheme` 只覆盖部分 Material 3 颜色槽位，因此 `DocumentsTheme` 在其外层提供 `DocumentsPalette` + `DocumentsShapes` / `DocumentsTypography`，通过 `CompositionLocal` 下发；所有自定义图标集中在 `DocIcon`，按 24×24 网格用 Canvas 绘制。

## 构建与测试

环境要求：JDK 17+、Android SDK（compileSdk 36）。离线开发时需要本地 `zenkit-common` 源码：

```bash
# 单元测试（114 项）
./gradlew :app:testDebugUnitTest -PzenkitCommonPath=F:/code/h1s97x/zenkit-common --console=plain --offline

# 构建 debug APK（产物：app/build/outputs/apk/debug/app-debug.apk）
./gradlew :app:assembleDebug -PzenkitCommonPath=F:/code/h1s97x/zenkit-common --console=plain --offline
```

- 联网环境下可去掉 `-PzenkitCommonPath`（`settings.gradle.kts` 未传入时从仓库解析 `com.zenkit:common`），或去掉 `--offline`。
- C 盘紧张时可指定 `GRADLE_USER_HOME=F:/gradle` 复用已有依赖缓存。
- 应用图标已接入 ZenKit v2 图标包 `documents`（墨海蓝 #2B57A8，折角叠页 + 标题 / 正文行）：`mipmap-xxxhdpi/` 存放 432×432 自适应前景 / 背景 PNG，`mipmap-{mdpi,hdpi,xhdpi,xxhdpi,xxxhdpi}/` 提供 48–192px 传统 `ic_launcher.png` / `ic_launcher_round.png` 兜底，`mipmap-anydpi-v26/` 的 `ic_launcher.xml` 与 `ic_launcher_round.xml` 引用 `@mipmap/ic_launcher_background` 与 `@mipmap/ic_launcher_foreground`；`AndroidManifest.xml` 使用 `android:icon="@mipmap/ic_launcher"` 与 `android:roundIcon="@mipmap/ic_launcher_round"`。图标包未提供 monochrome 单色层，未接入 API 33+ 主题图标。

## 权限说明

| 权限 | 用途 |
| --- | --- |
| `MANAGE_EXTERNAL_STORAGE` | Android 11+ 读取本机存储中的文档文件（需在系统设置页手动开启） |
| `READ_EXTERNAL_STORAGE`（maxSdkVersion 32） | Android 8–10 读取本机存储中的文档文件 |

不申请 `INTERNET` 权限；分享时通过 `FileProvider` 仅授予目标应用单个文件的只读访问。

## 已知限制

详见 [TODO.md](TODO.md)，主要有：界面仅完成主模拟器部分实测（权限页、深色首页、PDF 渲染、最近打开与返回导航），其余逐屏验证仍待补；PDF 不支持缩放、文本选择、缩略图与书签，扫描件与加密 PDF 无法搜索或打开；`.doc` / `.wps` / `.rtf` 与表格 / 演示 / 电子书仅能查看信息与用其他应用打开；纯文本不支持手动切换编码；文件名搜索不搜正文（PDF 页内搜索除外）；Markdown 不支持表格、嵌套列表与图片渲染。
