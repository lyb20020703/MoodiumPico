# Moodium PICO 复刻交接文档

更新于 2026-12-01。代码基准：`pico-1to1-port` 分支，提交 `98359b2`。Unity 基准：`86f5a55`。

`docs/MIGRATION.md` 是 11 月的早期过程记录，状态已过时，以本文为准。

## 1. 先看这里

- **目标：** 把 Unity 版 Moodium（Vision Pro）1:1 复刻成 PICO Spatial SDK 原生应用（Kotlin + Compose），参加 PICO Space Program CN 的空间赛道。
- **截止：** 2026-12-19 09:00（北京时间）。入围名单 12-24，决赛 12-26。
- **现状：** 主流程能在模拟器上走通：开场 → 选世界 → 捏袋子 → 救出 Moodi → 传送门 → 进出泡泡世界 → 退出再选。92 个单元测试通过。
- **最大的未知：** 从来没有在 PICO 真机上跑过。手部、房间网格、声音、帧率都没有真机结论。
- **下一步：** 见第 6 节。先做真机验证和发布包，再补内容。

## 2. 仓库和约束

| 项 | 内容 |
|---|---|
| PICO 仓库 | https://github.com/lyb20020703/MoodiumPico ，本机 `~/Downloads/yibei/pico-port/MoodiumPico` |
| 工作分支 | `pico-1to1-port`，不要直接改 `main` |
| Unity 参考 | 本机 `~/Downloads/yibei/pico-port/Moodium-main`，稀疏克隆，只读 |
| 大文件 | 图片、GLB 走 Git LFS，克隆后要 `git lfs pull` |

必须遵守：

- 用户没有明确要求，不要提交或推送。
- 提交作者用 `git -c user.name=yibei -c user.email=yibei commit`，不要带上用户的邮箱。
- 不要读写 `~/Downloads/yibei/Moodium-unity`，那里有用户未提交的工作。
- 不要替用户登录账号或填写凭据，不要运行 `pico-cli setup`。
- 付费 Unity 插件素材（ARTnGAME IvyStudio、Altos）不能进仓库。唯一例外是 Animated Trees 的桦树和橡树，用户已同意。
- 回复、任务列表、收尾说明都用中文。
- 界面是深色烟熏玻璃。新文案不写"·"分隔和填充句，语气温和，不打分、不催促。Unity 原图里自带的"·"保留原样。
- 枫叶颜色保持和 Unity 一致，用户已决定不改。
- 新录的语音里，"藤蔓"要读 téngwàn，文本用同音的"藤万"。

## 3. 已复刻的内容

"模拟器"列表示在 PICO 模拟器里看到过效果，不代表真机可用。源码在 `app/src/main/java/com/moodium/`。

| 模块 | 内容 | 源码 | 模拟器 |
|---|---|---|---|
| 开场 | 透明视频、语言和感官袋选择、字幕、跳过、重播 | `opening/` `video/` | 已看到 |
| 选世界 | 双世界转盘、滑动进入、Moodi 小人、推荐标签 | `world/` | 已看到 |
| 心情测试 | 表盘、五个心情、确认、推荐世界、决定默认捏法 | `mood/` | 点选已看到，拖动未验证 |
| 设置 | 语言、感官袋、开机动画、灵敏度、进度快慢 | `world/SettingsPanel.kt` | 已看到 |
| 本地记录 | 心情和到访日志，格式同 Unity，只存本机 | `mood/MoodCheck.kt` | 已核对文件内容 |
| 找桌面 | 平面识别，3 秒找不到就放在面前 | `calibration/` | 只走过找不到的分支 |
| 捏袋子 | 自由、节奏、呼吸三种模式，能量环，手部接触判断 | `squeeze/` | 用无障碍点击触发，真手未验证 |
| 果冻视频 | 袋面视频随能量推进，果冻罩回弹，满后爆开 | `squeeze/SqueezeVideo.kt` | 已看到 |
| 救出 Moodi | 出现、鼓励、提醒、救出动作和 K 系列语音 | `rescue/` `voice/` | 画面已看到，声音未听 |
| 房间生长 | 糖果屋、蜂蜜罐；五棵树；脚步草和糖豆 | `room/RoomGrowth.kt` | 已看到生长物 |
| 氛围 | 自然落叶，桌面小糖果 | `room/RoomAtmosphere.kt` | 已看到 |
| 藤蔓 | 沿真实表面爬藤，手触和注视种植，V1–V3 引导 | `room/NatureVines.kt` `room/VineRules.kt` | 用调试墙面看到，真房间和手未验证 |
| 传送门 | 水滴、镜面门、切换、关闭、走进走出 | `bubble/` | 已看到 |
| 泡泡世界 | 棉花糖、薄荷巧克力、森林、雪原四个点云世界 | `bubble/` | 四个都加载过，身处其中的画面看不到 |
| 退出世界 | 袋子右侧按钮，泡泡世界里隐藏，返回后可再进 | `squeeze/WorldDock.kt` | 已看到 |

流程总入口是 `MoodiumRoot.kt`，世界内的总装在 `squeeze/SqueezeScene.kt`。

**有意和 Unity 不同的地方：**

- 传送门用 PICO 原生 Portal，替代 Unity 的遮挡壳。
- 每个泡泡世界只保留 1/6 的点（83,334 个），点放大 √6 倍。
- 落叶上限 300（Unity 是 768）。
- 没有贴纸识别，选"有感官袋"或"没有"都走转盘。
- 枫林世界没有接入，和 Unity 主分支的停用状态一致。
- 心情面板的玻璃颜色取自设置面板图，没有移植 Unity 玻璃材质。

## 4. 还没复刻的内容

| 内容 | Unity 参考（`Assets/Scripts/Moodium/` 下） | 说明 |
|---|---|---|
| 洒落按钮 | `WorldActionDock.cs` `CandyRainRewardController.cs` | 能量满后解锁。注意类注释写的是"落在袋子右侧桌面"，这份提交的 `SpawnReward` 却落在视线前方。用户要的是袋子右侧桌面，以用户为准 |
| 泡泡世界旁白 | `BubbleWorld/BubbleWorldNarrator.cs` | W 系列语音已在 `assets/voice` 里。森林不播 W1n，代码里有意跳过 |
| 呼吸语音引导 | `Squeeze/BreathAudioGuide.cs` | 未开始，语音编号见该文件 |
| 世界内玩法 | `BubbleWorld/Play/` | 接落物、许愿风铃、写愿望 |
| 许愿日记 | `WishJournal/` | 依赖许愿数据；心情和到访日志已就绪 |
| 传送门细节 | `BubbleWorld/BubbleDoor.cs` `BubbleDoorSwitcher.cs` | 光晕、裙边、拖动、水滴飞行 |
| 按心情选首个泡泡世界 | `BubbleWorld/BubbleEntryChoice.cs` | 现在固定用各系列第一个 |
| 门外房间内容隐藏 | `Flow/RoomContentVisibility.cs` `BubbleDoorRoomContent` | 进泡泡后仍能看到房间里的树和屋子 |
| 散步引导和光环 | `WalkTrailGuideController.cs` `BubbleWorld/BubbleRingController.cs` | 只移植了脚步草和糖豆 |
| Moodi 手掌陪伴 | `Characters/MoodiHandCompanion.cs` | 未开始 |
| 玩法说明卡 | `Guide/WorldGuideCards.cs` `Squeeze/HelpPuck.cs` | 帮助圆盘已显示，`onHelp = {}`，点了没反应 |
| 捏袋粒子和喷糖 | `CandyBurstController.cs` `Interaction/ParticleBurstEffect.cs` | 未开始 |
| 糖霜氛围、房间糖衣 | `CandyFrostParticleController.cs` `Reality/CandySpatialMeshTransformationController.cs` | 需要先查 PICO 能否实现 |
| 糖果屋软触 | `Interaction/CompletionHouseSoftInteraction.cs` | 未开始 |
| 手在世界里的尾迹、点云动态 | `BubbleWorld/BubbleHandWake.cs` `BubbleSplatMotion.cs` | 现在点云是静态的 |
| 背景音乐、触碰音效 | `MoodiumAudioManager.cs` | 现在只有语音、生长声和藤蔓声 |
| 转盘左右滑动、转头跟随 | `Flow/WorldCarouselSelectionController.cs` | 规则常量已写，界面没接，现在只能点箭头 |
| 感官袋校准 | `Calibration/SensoryBagCalibrator.cs` | 现在固定 40 × 25 cm |

不要移植：`WorldMoodOverlayController`（Unity 里没有任何地方引用）；进世界后的心情后测（Unity 已改为直接返回）；`CandyEnergyWristUI`（已被 `WorldActionDock` 取代）。

移植前先确认功能在 `CandyWorldManager.StartExperience` 里真的启用，仓库里有不少停用代码。

## 5. 已知问题和风险

1. **没有真机结果。** 见第 1 节。
2. **安装包 269 MB。** 主要是 `moodium-models.bundle` 145 MB 和视频 87 MB，其中 `VideoPLUS.mp4` 48.5 MB。打包工具会把贴图压成头显格式，比 GLB 大很多。
3. **只编译过 debug 包。** release 开了 `isMinifyEnabled`，签名和混淆都没验证。
4. **糖果门切换有一次没反应**，后来复测正常，没能复现，原因不明。
5. **`dist/Moodium-PICO-native-preview.apk` 是早期预览包**，本机只有 133 字节的 LFS 指针，不要拿去提交。
6. **参赛资格。** 规则说已在别处获奖的项目不能参赛。Moodium 参加过决赛，用户还没回答是否获奖，需要向主办方确认。提交时还要说明空间化升级的内容。
7. **仓库里有未使用的上游示例代码**（`com.pico.spatial.sample.welcomespace`）和旧的 `MoodiumPrototype.kt`、`spatial/MoodiumModelScene.kt`。删之前先查引用：`IblViewModel`、`mainApp`、`LaunchActivity`、`SpatialApplication` 和资源 `R` 仍在使用。

## 6. 接下来的计划

日期是建议，按用户的优先级调整。每一阶段结束：测试通过、模拟器走一遍、发截图给用户、等用户说"提交并推送"。

### 阶段一：确认能交付（12-01 至 12-04）

1. 请用户借 PICO 头显，装 debug 包，按第 8 节清单验证。没有头显就跳过，继续往下。
2. 出 release 包：签名由用户提供或确认，修混淆问题，装到模拟器走完主流程。
3. 压缩安装包：先压 `VideoPLUS.mp4`，再降点云颜色图和天空贴图的分辨率。每压一项都要截图对比，透明边缘不能变差。
4. 请用户确认参赛资格。

完成标准：有一个能安装、能走完主流程的 release 包，体积明显下降。

### 阶段二：补演示最容易看到的内容（12-05 至 12-10）

1. 洒落按钮。糖果用现有 `Mini*` 模型和 `AmbientCandies` 的物理；自然世界的花要先从 Unity 找 `m_NatureBurstPrefabs` 并转换。
2. 泡泡世界旁白和背景音乐。
3. 走进泡泡世界时隐藏房间内容。
4. 帮助圆盘接上玩法说明卡。
5. 按心情选首个泡泡世界（规则小，顺手做）。
6. 捏袋的粒子和喷糖反馈。

完成标准：不用讲解，第一次体验的人也能走完主流程，并且每一步都有声音或画面反馈。

### 阶段三：有余力再做（12-11 至 12-14）

1. 传送门光晕和水滴飞行。
2. 转盘左右滑动、转头跟随。
3. 接落物玩法、Moodi 手掌陪伴。
4. 许愿风铃和许愿日记。量大，时间不够就不做，不要留半成品入口。

### 阶段四：冻结和提交（12-15 至 12-18）

1. 12-15 起只修 bug，不加功能。
2. 连续运行 30 分钟，检查崩溃、发热、内存，反复进出世界。
3. 更新 README、录演示视频、写空间化升级说明。文字说明不要编造数据。
4. 12-18 当天由用户提交，留出一天余量。

## 7. 怎么构建和验证

以下路径只在用户这台 Mac 上有。脚本在仓库外的 `~/SpaceProgram/cache`，换机器要重建。

构建并跑测试（日志在 `~/SpaceProgram/cache/build.log`）：

```bash
bash ~/SpaceProgram/cache/build.sh
```

模拟器没开时启动它：

```bash
source ~/SpaceProgram/env.sh && pico-cli emulator start --avd Pico_Emulator_6_2 --location "$PICO_HOME/6.2/emulator" --yes
```

自动走流程：`source ~/SpaceProgram/cache/ui.sh` 后可用 `start`（安装并启动）、`press "名称"`、`names`、`node`、`shot 名称`、`logs`。按无障碍名称点按钮。现成脚本有 `flow1.sh` 到 `flow3.sh`（选世界）、`run_world.sh`、`run_door.sh`。脚本里的按钮名分中英文，取决于应用当前语言，`run_world.sh` 和 `run_door.sh` 只认英文界面。

判断安装包大小前，先删掉 `app/build/outputs/apk/debug` 和 `app/build/intermediates/incremental/packageDebug` 再打包，否则增量打包会留下空洞（出现过 107 MB）。

素材转换：

- 模型：`tools/world-models/export_*.py`，用 Blender 后台运行。复杂命令写成 bash 脚本再跑，zsh 的 `set -- $x` 不分词。
- 视频：Unity 的 HEVC 透明视频用 `tools/stack-alpha` 转成上下叠放的颜色加透明，由 `StackedAlphaVideoView` 播放。
- Unity 稀疏克隆里没有图片。文件清单在 `~/SpaceProgram/cache/unity-tree.tsv`，下载写法参考 `fetch_moodui.py`。

## 8. 真机验证清单

- [ ] 权限弹窗（空间数据、手部追踪）都能同意，拒绝后仍能用
- [ ] 真手捏袋子能涨能量，5 档灵敏度有区别
- [ ] 能找到真实桌面，袋子大小和位置合适
- [ ] 手拖心情表盘顺手，滑动进入顺手
- [ ] 语音、生长声能听到，方向正确
- [ ] 藤蔓能沿真实墙面和桌面长
- [ ] 走进泡泡世界后四周都是世界，走出正常
- [ ] 退出按钮坐着伸手能按到，文字能看清
- [ ] 帧率稳定，30 分钟不崩溃

## 9. 踩过的坑

**渲染**

- glTF 自发光贴图显示为黑。用 `KHR_materials_unlit`，颜色放进 base color。
- Portal 用 `MeshResource.createPlane`（圆角做成门形），`allowClipping` 必须为 false，否则门里全黑。传送门实体要和世界实体平级或是它的父级。
- 转换后的 GLB 包围盒不随缩放线性变化。摆模型一律用 `SpatialSupport.kt` 的 `fitModel()`，树按高度适配。
- 坐标：Unity (x, y, z) 对应 glTF (x, y, −z)。世界和房子模型的正面要转 −90°。

**界面**

- `AttachmentPanel` 的父实体被禁用过，面板就再也不出现。要隐藏就把父实体缩放到 0.0001。
- `attachments` 这层 lambda 里不能直接调用 `remember`（编译报错），状态先在 Composable 主体里算好（见 `doorStage`）。
- `EulerAngles` 同时给俯仰和偏航可能带出滚转，用 `setQuaternion`（`Quat` 在 `com.pico.spatial.core.math`）。
- 每次进出世界都要新建实体，`MoodiumJourney` 用 `key(visit)` 保证，不要缓存根实体复用。

**模拟器**

- logcat 看不到 `Log.d`，调试用 `Log.i`。
- 普通 `adb screencap` 是黑的，用 `pico-cli capture screenshot --spatial`。
- 虚拟房间的墙会挡住后面的内容，所以"身处泡泡世界"的画面只能在真机看。
- 跑久了会变慢或挂起，重启模拟器即可。长流程放后台跑。
- 没有手部和房间扫描。调试包里有隐形按钮 "Grow a vine where I look" 和一面替代墙，只在 debug 生效。

**资源命名**

- 糖果模型叫 `Mini*`，因为 macOS 不分大小写，会和旧的 `chocolate.glb` 冲突。
