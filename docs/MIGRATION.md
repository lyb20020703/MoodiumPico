# Moodium 原生 Spatial 迁移状态

最新状态：Spatial Editor 6.2.7、PICO Emulator 6.2.1 已安装；Android 编译通过，4 项 JUnit 测试通过，APK 已安装至 PICO_6.2 模拟器。已接入原 Moodi 与胶囊的 Full Space 模型预览入口和环境光照，真实显示与手部交互仍未验证。下方早期阻塞记录为过程记录，以此摘要及文末最新记录为准。

目标：以现有 Unity Moodium 为行为和视觉基准，迁移至 Kotlin + Compose + PICO Spatial SDK。当前未完成，不是参赛交付版。

## 当前工程

基于官方 PICO-Spatial-SDK-Sample-WelcomeSpace main 分支的下载快照，保留原版权和许可证。SDK BOM 6.2.8、AGP 8.8.0、Kotlin 2.0.0、Gradle 8.10.2、compile/target SDK 35。原家具展示及房间为官方参考内容，不是 Moodium 已迁移资产。默认入口改为明确标注的 Moodium 流程模拟 UI。

新增 `com.moodium.domain`：移植 MoodClassifier、WorldJourneyDirector、CandyEnergyController 的基础规则。尚未接入 MR 输入和场景。模拟按钮不代表功能迁移完成。

## 功能对齐清单

| 功能 | 状态 | Unity 基准 |
|---|---|---|
| 情绪分类、推荐、比较 | 已通过独立 Kotlin 编译与冒烟测试，Android 集成待验证 | MoodCheck/MoodClassifier.cs |
| 救援→探索→泡泡→结束 | 已通过独立 Kotlin 编译与冒烟测试，Android 集成待验证 | Flow/WorldJourneyDirector.cs |
| 能量 20/50/80/100 阈值、速度倍率 | 已通过独立 Kotlin 编译与冒烟测试，Android 集成待验证 | CandyEnergyController.cs |
| 中文流程验证界面 | 已编写，未运行 | 临时调试用途 |
| 教程视频、分支、字幕、语言与持久化 | 待迁移 | Opening/ |
| 前后测、二维情绪盘、JSONL 日志、访次统计 | 待迁移 | MoodCheck/ |
| 图片追踪、双实物定位、桌面与感官袋校准 | 待能力核查及迁移 | Calibration/、ImageTrackingCapsuleSpawner |
| 手部关节、捏合、碰触、多来源挤压去重 | 待 Full Space 真机验证 | Interaction/、Squeeze/ |
| Moodi 动画、救援、掌上陪伴与语音 | 待模型转换及迁移 | Characters/ |
| 糖果与自然世界、环境反馈 | 待场景重建 | CandyWorld、Nature |
| 泡泡入口、嵌套世界、点云及动态效果 | 待渲染能力验证及迁移 | BubbleWorld/ |
| 奖励、成长、许愿、腕部界面和结束流程 | 待迁移 | Rewards/、Wish、Wrist |
| 30 分钟稳定性、退出恢复、设备性能 | 未测试 | 比赛准入门槛 |

`unity-script-inventory.txt` 是 Assets/Scripts/Moodium 下 231 个脚本的初步清单，不包括此目录外的交互等脚本，因此不是最终全量资产清单。

## 构建阻塞

2026-11-16：本机未发现 Android Studio、用户 Android SDK 或可用 Java runtime。Homebrew 安装 Android Studio 首次因 cask 元数据异常失败，备用安装因 GitHub TLS 连接失败。尚未得到 APK；所有新增代码尚未通过 Kotlin/Android 编译。打开 Android Studio 后需要 JDK 17+、Android SDK 35，再运行 `./gradlew :app:testDebugUnitTest :app:assembleDebug`。SDK 及依赖需能访问 Google、Maven Central、PICO Volcengine Maven 仓库。

## 必须先验证的 MR 纵向流程

真实背景 → 原 Moodi 模型 → 手部关节 → 糖果触碰/捏压 → 能量与动画/音效反馈。跑通后再重建其余场景。不得用平面按钮代替这些交互并标记为完成。

## 最新验证结果

Android Studio 已安装至 `/Applications/Android Studio.app`，官方安装包 SHA-256 校验通过。命令行工具已安装至 `~/Library/Android/sdk/cmdline-tools/latest`。Java 25 与 Gradle 8.10.2 不兼容，正在准备 JDK 17。SDK Platform 35、Build Tools 35、platform-tools 因 Google SDK 许可未接受而未安装，已向用户请求许可确认。

`tools/DomainSmoke.kt` 已由 Android Studio 自带 Kotlin 编译器编译运行成功：情绪预设分类、推荐回退、泡泡内延迟退出、能量阈值、多输入源挤压去重与追踪丢失宽限均通过。JUnit Android 构建测试尚未运行成功，APK 未生成。新增 SqueezeTracker 为 Unity 同名类的 Kotlin 移植，尚未接入硬件输入。

JDK 17 的 Homebrew 下载也阻塞于 raw.githubusercontent.com，已停止该安装尝试，尚未安装 JDK 17。当前可用 Java 25 仅用于独立 Kotlin 测试；不能用于此版本 Gradle 的 Android 构建。Android Studio 已安装完成。

## 环境与模型更新

用户已同意 Google Android SDK 许可，SDK 35、Build Tools 35 和 platform-tools 安装成功。JDK 17 通过 Azul 官方元数据接口下载并安装成功。Android 构建已在 JDK 17 下重试，使用系统现有 HTTP/HTTPS 代理 127.0.0.1:7897，依赖解析尚在进行。

三个原 Unity FBX 已导出至 `migration-assets/models/`：Moodi_Rigged.glb、chocolate.glb、Chocolate_Capsule.glb。转换报告位于同目录。尚未接入 Spatial 场景或视觉验收；导出提示角色部分顶点有超过四个骨骼权重，按四个最高权重归一化，动画外观可能有变化。胶囊含大量动画 action，需要清理、检查；不能以转换完成推断运行等价。

呼吸模式基础计分器 BreathScorer 已移植，独立 Kotlin 编译与验证通过，包括首次开始奖励、4 秒吸气积分、释放质量和 5 秒呼气奖励。GLB 容器结构校验通过：Moodi 9 个动画、胶囊 23 个动画；Blender action 数不等于最终导出动画数。

## 当前确定的阻塞

JDK 17 下 Android 构建在项目配置阶段失败：`Spatial Tools is not installed`。必须安装 PICO Spatial Editor 6.2 并设置 `spatial.tools.dir` 或 `PICO_HOME`。PICO Spatial (CN) 6.2.3 插件已从 JetBrains Marketplace 官方下载并解压安装到 Android Studio 2026.2.2 的 plugins 目录，尚未通过 IDE 启动验证。当前插件元数据兼容范围为 251.0+；旧版 6.1 文档的 IDE 限制不能直接当作 6.2 的限制。

尝试通过桌面打开 Android Studio 继续安装 Spatial Tools 时，系统报告 Mac 已锁定，自动解锁失败。需要用户手动解锁才能继续 IDE 配置。adb devices 当前无连接设备。未生成 APK，未执行 Android UI 或 MR 真机测试。

2026-11-16 解锁后已成功打开 Android Studio，插件正常加载。已选择 Spatial Editor 6.2.7（874.3 MB 下载，约 3.4 GB 安装）。安装停在 pico-spatial-tools-license：明确要求开发者已与 PICO 签署 Mutual Non-Disclosure Agreement，并接受 PICO SDK License Terms。尚未点击 Accept，等待用户确认 NDA 资格与接受许可。Google SDK 许可授权不覆盖此协议。

用户已确认签署 PICO NDA 并授权接受 PICO 工具许可。Spatial Editor 6.2.7 已通过 IDE 安装完成，`local.properties` 已配置 `spatial.tools.dir`。

构建修复：已从上游下载并按 SHA-256 与长度校验恢复 29 个源文件 LFS 对象（其余 6 个占位文件位于旧 build 中间产物，不作为源码恢复）。官方 6.2.2 Gradle 插件没有传新版 CLI 要求的 `--compress-textures`，导致 exit 25。改用标准 Gradle Exec 调用已安装的官方 spatialbundle，显式指定纹理压缩，生成 assets/editor-asset.bundle。原示例资源已成功打包；仍有上游 USD 法线类型与缺失环境贴图的非阻断警告，未做视觉验收。

`tools/build-android.sh` 固定选择 JDK 17，可通过 MOODIUM_PROXY_PORT 指定本机代理；`tools/restore-reference-lfs.py` 可校验恢复源码中的 LFS 占位文件。Android 构建正在重试。

## APK 与运行进展

Android 构建已成功，JUnit `PolicyParityTest` 共 4 项、0 失败、0 错误。已新增 `MoodiumModelScene.kt`，打包三个原始 GLB 至 moodium-models.bundle，预览加载 Moodi 和胶囊并添加 IBL。场景以零默认沉浸度注册 Full Space Stage；未验证画面、比例、动画或手部交互。

PICO Emulator 6.2.1 已安装并创建 PICO_6.2 AVD，启动后 adb 在线、sys.boot_completed=1。APK `com.moodium.spatial` 安装成功；模拟器初次启动时黑屏，随后系统主界面正常显示并出现 Moodium 图标。自动 UI 点击只触发悬停，未观察到应用进程启动，已请用户手动打开应用后继续验证。不能据此宣称应用已运行或模型已显示。

## 已观察到的运行结果

已在 PICO 模拟器观察到原生 Moodium 窗口及原 Moodi 的独立 3D 模型；应用日志无 MoodiumScene 加载异常。初次预览是白色模型且位置偏低。已从 Unity 外部材质恢复 base_color.png、normal.png，并使用标准 PBR 近似；原 Aqua 的 Matcap/Flow/Rim 自定义着色仍未复刻。发现胶囊 FBX 为约 2mm 且带偏移，导出增加外层归一化节点到 12cm，保留内部动画目标。预览改用 StageStyle.Mixed，待检查新包画面。

已取消注册上游家具界面，并将其 180MB 示例 bundle 从常规 APK 排除；上游参考源码保留。`packSpatialAssets` 可单独运行用于参考，原生应用仅打包自己的 moodium-models.bundle。

## 最新可交付预览包

`dist/Moodium-PICO-native-preview.apk`：约 34 MiB，包名 com.moodium.spatial，debug 签名校验通过，SHA-256 文件在同目录。最近完整构建与 4 项 JUnit 测试通过；去掉上游家具资源后再次编译通过。最新包已成功安装到 emulator-5554。

已实际观察：旧预览包的中文窗口、Moodium 进程正常启动、原 Moodi 3D 模型可显示，且模型加载日志无异常。最新包新增 Unity 基础贴图、胶囊归一化、Mixed 模式与更高摆放位置，但这些最终画面尚未复验。模拟器原生坐标自动点击多次只产生悬停，因此当前运行验收不覆盖最新版材质、胶囊、重入或真实手势。用户先前已手动打开过上一版。

完整复刻仍未完成：双世界、教程视频、现实识别与校准、手部输入、动画行为、特效、奖励和持久化等待迁移；不可将本预览当作比赛交付版。
