# 扫雷 · MinesweeperOffline

一款纯离线原生 Android「扫雷」游戏应用，使用 Kotlin + Jetpack Compose 构建。无任何网络权限与外部存储权限，支持经典三档难度与自定义棋盘、多槽位残局存档与踩雷撤回续命、残局码分享、离线逻辑推理提示、多套视觉主题、程序合成音效，以及支持卸载重装与跨手机换机的对战数据备份迁移。

**[下载 Android 安装包（APK，约 15.9 MB）](https://github.com/myh1203142548-alt/Android-Minesweeper-Offline/releases/download/v1.1.0/MinesweeperOffline-1.1.0.apk)**

支持 Android 7.0 及以上设备，无需登录 GitHub 即可下载。

## 功能

### 玩法与操控
- **四档棋盘模式**：内置初级（`9×9 · 10雷`）、中级（`16×16 · 40雷`）、高级（竖屏友好的 `16×30 · 99雷`）与自定义棋盘（宽 `6–24` × 高 `6–30`，雷数 `1` 至 `min(格数 - 9, 250)` 并实时显示地雷密度）
- **首开保护与连通展开**：首次点击绝对安全，优先排除周围 `3×3` 九宫格（极端自定义配置下自动退化为单格保护）；采用迭代式 BFS 扩散翻开空白区域
- **单手友好操作**：底部大号「挖雷 / 插旗」双态切换胶囊，配合约 320ms 长按反向操作；支持点击数字快捷展开（Chording，旗数不足时闪烁高亮未标记邻格）及可选问号标记（`?`）
- **大盘平移缩放与复盘**：单 `Canvas` 视口裁剪绘制，支持单指拖动平移、双指捏合缩放与底部「`- / 适配 / +`」单手缩放；胜负结算浮层支持「查看棋盘」自由平移缩放复盘，胜利时带轻量礼花动效

### 残局继续与续命
- **多槽位未完残局**：切换难度、重新开局或手动存档时自动保留当前进度（最多 20 个槽位），来源标记包括自动保留、手动存档、踩雷抢救与残局码导入；重新打开应用时弹出「发现未完残局」卡片，可一键继续或新开一局
- **撤回踩雷 · 残局继续**：踩雷后支持回到踩雷前一刻并标记雷位继续挑战，结算页显示续命次数（使用续命不刷新最佳用时纪录）
- **残局码分享与导入**：任意未完残局可生成 GZIP 压缩 + Base64URL 编码 + CRC32 校验的单局残局码（`MSEG1:...`），复制分享给好友或旧手机后在「残局继续 → 残局码续玩」粘贴即可载入；也可直接粘贴含残局的全量备份口令（`MSBAK1:...`），自动过滤已结束或无效的棋盘
- **难度面板直达**：难度选择对话框中，若该难度存在未完残局会直接显示「继续残局 XX%」按钮，并可进入全部未完残局列表

### 离线智能提示
纯 Kotlin 逻辑推理提示器位于 [`app/src/main/java/com/minesweeper/offline/engine/MinesweeperEngine.kt`](app/src/main/java/com/minesweeper/offline/engine/MinesweeperEngine.kt)：
- 优先级 1：推导周围旗数已满的确定安全格
- 优先级 2：推导剩余未标记格数等于剩余雷数的确定地雷格
- 优先级 3：无法纯逻辑推导时，自动定位一处边界安全格（或任意安全格）
- 触发后自动将提示格居中到视口并脉冲高亮（安全格青绿光环，地雷格橙红光环）；使用提示的对局不刷新最佳用时纪录

### 主题、音效与触感
- **3 套内置配色主题**：经典石板、复古 95、暗夜护眼，状态栏与导航栏随深浅主题自动适配
- **纯本地合成音效**：程序实时生成 22050 Hz 16-bit PCM 音效（复用静态 `AudioTrack`），无需外部音频文件，支持翻开、连锁展开、插旗、提示、胜利琶音与踩雷音效
- **触觉反馈**：兼容 Android 7.0–15（API 24–35），按操作强度区分轻震动、长震动与胜利波形震动

### 战绩统计与跨机数据迁移
- **战绩与历史对局**：分别记录初级、中级、高级的总局数、胜场、胜率、当前/最高连胜与最佳用时（仅 0 提示胜利刷新），补充记录自定义局数与胜场，并保留最近 **100 场历史对局明细**（时间、难度、规格、用时、完成度、提示次数）、进行中残局断点与最多 20 个未完残局存档
- **Android 系统备份与换机直传**：配置 `backup_rules.xml` 与 `data_extraction_rules.xml`，显式纳入 `minesweeper_offline_prefs.xml`，配合系统云备份与安卓换机助手自动迁移
- **本地备份文件与自动同步（SAF）**：通过系统文件选择器导出/导入带 CRC32 校验的 JSON 备份文件（默认名 `扫雷对战数据_YYYYMMDD.json`，备份格式 v2 完整包含全部残局存档并兼容旧版 v1 备份）；导出后若系统授予持久化权限，自动绑定并支持「每局结束自动同步」，卸载重装后仍可从文件找回
- **便携备份口令**：通过纯 Kotlin 实现的 GZIP 压缩 + Base64URL 编码 + CRC32 校验生成 `MSBAK1:...` 紧凑口令，支持一键复制、系统分享至微信文件传输助手/备忘录/蓝牙，以及在新手机粘贴解析
- **预览确认与智能合并**：导入前展示备份时间、总局数、胜场、历史条数、最佳纪录与残局存档数（当前残局 + 已存档残局），支持**智能合并（推荐，按对局 ID 去重且多次导入幂等不翻倍，保留更优纪录，残局存档同样按 ID 去重并保留较新槽位）**与**完全覆盖**两种模式

## 技术栈

| 项 | 版本 |
| --- | --- |
| Kotlin | 2.0.21 |
| Jetpack Compose | BOM 2025.03.01 (Material 3) |
| Android Gradle Plugin | 8.7.3 |
| Gradle | 8.11.1 |
| JDK | 17 |
| minSdk / targetSdk | 24 (Android 7.0) / 35 (Android 15) |

架构上采用单 Activity + Compose 状态驱动，状态集中在 `MinesweeperViewModel`，游戏引擎、备份编解码器与合并逻辑均为纯 Kotlin 实现（无 Android 依赖），可直接运行 JVM 单元测试。

## 构建

需要 Android SDK（`compileSdk 35`）与 JDK 17。

```bash
# 指定 SDK 路径：写入 local.properties 的 sdk.dir，或设置 ANDROID_HOME 环境变量
./gradlew assembleDebug        # 产物：app/build/outputs/apk/debug/app-debug.apk
./gradlew assembleRelease      # 未配置签名，产物为未签名包
./gradlew testDebugUnitTest    # 运行全部单元测试
```

单元测试（共 22 个用例）覆盖 `MinesweeperEngineTest`（10 项：首开安全保护、BFS 展开、踩雷结算、胜利自动标旗、问号循环、快捷展开、提示推理、棋盘序列化与续命字段兼容）与 `BackupCodecTest`（12 项：Base64URL、JSON/口令往返、防篡改校验、格式自动识别、智能合并幂等性、残局码往返与防篡改、残局存档 JSON 校验、v1 备份向后兼容及残局合并去重）。

## 安装

点击 [下载扫雷.apk](https://github.com/myh1203142548-alt/Android-Minesweeper-Offline/releases/download/v1.1.0/MinesweeperOffline-1.1.0.apk)，在 Android 7.0 及以上设备安装即可离线运行，下载过程无需登录 GitHub。也可以前往 [v1.1.0 Release 发布页](https://github.com/myh1203142548-alt/Android-Minesweeper-Offline/releases/tag/v1.1.0) 下载。应用不申请 `INTERNET` 或外部存储权限，仅声明 `android.permission.VIBRATE`。

## 目录结构

```
app/src/main/
├── java/com/minesweeper/offline/
│   ├── MainActivity.kt               入口 Activity、Edge-to-Edge 与主题系统栏适配
│   ├── model/                        难度、棋盘、战绩、历史记录、残局存档与备份数据模型
│   ├── engine/                       纯 Kotlin 扫雷核心引擎、提示器与棋盘序列化
│   ├── data/                         LocalStorage（SharedPreferences）与 BackupCodec
│   ├── audio/                        SoundFeedbackManager（PCM 合成音效与震动反馈）
│   ├── viewmodel/                    MinesweeperViewModel、计时器与备份/恢复状态流
│   └── ui/                           MinesweeperScreen、主题配色、Canvas 棋盘与弹窗组件（含 EndgameDialog 残局继续）
└── res/
    └── xml/                          backup_rules.xml、data_extraction_rules.xml
```
