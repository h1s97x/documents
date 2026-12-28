# Changelog

本文件记录「文档」（ZenKit Documents）的重要变更。

格式参考 Keep a Changelog。

## [0.1.0] - 2026-12-28

### Added

- 原生 Android 文档查看应用 MVP（Kotlin 2.4.21、Jetpack Compose、Material 3、AGP 9.4.1、Gradle 9.8.2，minSdk 26 / targetSdk 36），包名 `com.zenkit.documents`，复用 `zenkit-common` 的 `ZenKitTheme`。
- 纯 Kotlin `domain` 层：文档模型（PDF / Word / 纯文本 / Markdown / 其他分类）、路径工具、扩展名分类与 MIME 映射、深度优先文档扫描（跳过隐藏项与根目录 `Android`，防目录环，默认上限 30,000 节点并在截断时标记）、多关键词文件名搜索、分类筛选与排序（修改时间 / 名称 / 大小）、大小与中文时间格式化、最近文档编码与置顶清理。
- 占位自适应启动图标（矢量绘制蓝底白色文档，`mipmap-anydpi-v26`），因 `zenkit-app-icons.zip` 暂未提供 `documents` 资产。
