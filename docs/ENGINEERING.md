# 工程化现状（Documents）

更新于 2027-01-01。记录本仓 CI、测试、覆盖率与静态检查的现状，作为后续趋势对比的基线。

构建环境：Gradle `9.8.2`、AGP `9.4.1`、Kotlin `2.4.21`、JVM `17`。

## CI（CNB）

`.cnb.yml` 在 `main.push` 下包含 `build-and-test` 与 `sync-to-github` 流水线；`main.pull_request` 下包含 `pull-request-check` 流水线（只做检查，不引用密钥、不同步 GitHub）。对齐 gallery / files / scanner / clock 的铺设方式。

- 构建环境：`ci/android.Dockerfile`（`eclipse-temurin:17-jdk-jammy` + Android cmdline-tools + `platforms;android-36`、`build-tools;36.0.0`、`platform-tools`），由 CNB 的 `docker.build` 构建并缓存。
- 公共库：通过 JitPack 坐标 `com.github.h1s97x:common:v0.1.0` 解析（首次需要联网），流水线不再克隆 `zenkit-common`。本地如需源码联调，仍可在 `settings.gradle.kts` 通过 `-PzenkitCommonPath=<zenkit-common 目录>` 走 composite build。
- 命令（push 与 PR 作业相同）：

  ```bash
  chmod +x ./gradlew
  ./gradlew :app:testDebugUnitTest :app:assembleDebug :app:ktlintCheck \
    :app:koverXmlReportDebug :app:koverVerifyDebug \
    --no-daemon --console=plain
  ```

- Gradle 缓存：声明 `gradle:/root/.gradle:copy-on-write` 数据卷。
- `sync-to-github` 仅在 `main.push` 执行，凭据经密钥仓库 `secret-env` 的 `imports` 引入；PR 作业不引用任何密钥。

## 本地基线（2027-01-01）

- `:app:testDebugUnitTest`：48 个测试类、319 项单元测试全部通过（0 失败 / 0 错误 / 0 跳过）。
- `:app:assembleDebug`：构建成功，产物 `app/build/outputs/apk/debug/app-debug.apk`（11,258,949 字节，versionName `0.0.7` / versionCode 7）。
- `:app:ktlintCheck`：主源码、单测源码与 Kotlin 脚本均通过，0 项告警。
- `:app:koverVerifyDebug`：通过（debug 行覆盖率 37.52% ≥ 33% 门槛）。
- 本地命令：`./gradlew :app:testDebugUnitTest :app:assembleDebug :app:ktlintCheck :app:koverXmlReportDebug :app:koverVerifyDebug`（未运行 `gradlew --stop`）。

## 覆盖率（Kover）

- 已接入 Kover Gradle 插件 `0.9.11`（`org.jetbrains.kotlinx.kover`）：版本写在 `gradle/libs.versions.toml`，根 `build.gradle.kts` 声明 `apply false`，`app/build.gradle.kts` 应用插件。
- 生成报告：

  ```bash
  ./gradlew :app:koverHtmlReportDebug :app:koverXmlReportDebug
  ```

  报告位置：`app/build/reports/kover/htmlDebug/index.html`、`app/build/reports/kover/reportDebug.xml`。报告任务会自动触发该构建变体的单元测试。
- 门禁：`app/build.gradle.kts` 的 `kover { reports { variant("debug") { verify { rule { minBound(33) } } } } }` 要求 debug 变体行覆盖率（LINE）不低于 **33%**，低于门槛时 `:app:koverVerifyDebug` 失败并阻断 CNB 流水线；门槛按当前基线留约 4.5 个百分点波动余量。
- 基线（2027-01-01，`:app` debug 变体，319 项 JVM 单元测试）：

  | 指标 | 已覆盖 / 总数 | 覆盖率 |
  | --- | --- | --- |
  | 行（LINE） | 4071 / 10851 | 37.52% |
  | 指令（INSTRUCTION） | 35935 / 104367 | 34.43% |
  | 分支（BRANCH） | 2869 / 6922 | 41.45% |
  | 方法（METHOD） | 664 / 1269 | 52.32% |
  | 类（CLASS） | 245 / 349 | 70.20% |

- 说明：当前只统计本地 JVM 单元测试（不含 `androidTest` / 真机插桩测试），统计范围包含 Compose UI、依赖 `Context` / `PdfRenderer` / `MediaStore` 的实现与 `BuildConfig` 等；本基线用于后续趋势对比，已配置 `koverVerify` 门禁阈值（33% 行覆盖率）。

## 静态检查（ktlint）

- 已接入 ktlint Gradle 插件 `15.0.1`（`org.jlleitschuh.gradle.ktlint`，使用插件默认 ktlint `1.5.0`）：版本写在 `gradle/libs.versions.toml`，根 `build.gradle.kts` 声明 `apply false`，`app/build.gradle.kts` 应用插件；未额外接入 detekt。
- 配置（根 `.editorconfig`）：采用 `ktlint_code_style = intellij_idea` 对齐现有写法；`ktlint_function_naming_ignore_when_annotated_with = Composable` 允许 Compose 组件首字母大写；关闭 6 条当前代码未遵循的换行类规则（`argument-list-wrapping`、`class-signature`、`comment-wrapping`、`condition-wrapping`、`function-signature`、`multiline-if-else`）；另关闭 `filename` 规则（`DocumentCategories.kt` 以单文件承载多个类型别名，保留现有文件名），其余规则全部启用。
- 为通过检查只做了不改变语义的格式化修正：ktlintFormat 自动整理 18 个源码文件：移除 16 处未使用 import、调整 import 排序、把 3 处 `return try/if` 单表达式函数改写为等价表达式函数体、枚举末尾补尾逗号与分号换行、括号与参数换行对齐。无逻辑改动。
- 当前基线：`./gradlew :app:ktlintCheck` **0 项告警**；已纳入 CNB 的 `build-and-test` 流水线。
- 后续可逐步开启上述关闭的规则并在 CI 中收紧，不建议使用 `ignoreFailures` 掩盖新告警。
