# 2026-12-01 发布验证

> 本文记录首轮视频压缩基准。后续功能增量见 FEATURE_PORT_2026-12-01.md；dist/release 中的包已由后续构建替换，体积与哈希以当前 validation.json 为准。

本轮基于 `pico-1to1-port` 的 `98359b2`，变更尚未提交。用户要求暂时跳过真机验证，不将获奖资格作为开发卡点，并明确同意使用已有调试密钥签署 release 测试副本。

## 构建与签名

- JDK 17、Android SDK 35、Build Tools 35.0.0，Spatial SDK 6.2.8。
- `sh tools/build-release.sh` 执行 release 单元测试与 `assembleRelease`。R8 和 lintVital 通过；92 项测试，0 失败、0 错误、0 跳过。第二次构建复用了未变更代码的测试结果。
- `sh tools/sign-release-test.sh` 使用已有 `~/.android/debug.keystore` 生成单独测试副本，`apksigner verify` 通过。release 的混淆与非 debuggable 配置保持启用。
- `dist/release/` 保存未签名包、测试签名包、SHA-256、R8 映射和机器可读构建报告，不入仓库。构建脚本先清理生成的 APK 打包目录，避免增量打包空洞，并清除旧测试包，防止误装。
- 正式发布签名尚未配置。应用版本仍沿用上游 `versionName=6.2.8 / versionCode=1`，正式提交前需设置产品版本。

当前机器位于 `~/Desktop/appcontest2026/Moodium_Android`。交接基准中 `~/SpaceProgram/cache` 的外部脚本在此机器不存在，改用仓库内构建脚本。Android Studio 自带 JDK 25 不适合当前 Gradle 8.10.2，构建脚本会选择 JDK 17。

## 首项体积优化

| 项目 | 优化前 | 优化后 |
|---|---:|---:|
| VideoPLUS.mp4 | 48,514,020 字节（46.27 MiB） | 19,867,937 字节（18.95 MiB） |
| 未签名 release APK | 256,866,739 字节（244.97 MiB） | 228,220,655 字节（217.65 MiB） |

视频减少 59.0%，APK 减少 11.2%。这里使用两次清理打包目录后的实际文件字节比较，不与交接文档中历史 debug 包直接比较。

编码设置：FFmpeg 9 / libx265，preset medium，CRF 23，hvc1，yuv420p，音轨 copy，faststart。保留 1920 × 1218、30 fps、134.20 秒、BT.709，以及上 2/3 预乘颜色、下 1/3 alpha 的排列。未改变播放器或开场时间线。

检查结果：

- 候选全片解码无错误。
- AAC 元素流 SHA-256 前后一致：`e0a8a07042a10fd473df54c08be2aeae963404b5c217b8799fcdc88120872309`。
- 抽取 8、30、65、95、125 秒，按播放器的 alpha 阈值和预乘颜色规则近似合成棋盘背景，逐项目视对比。未发现明显透明边缘劣化；这是有损编码抽样检查，不能代表全片完全无差异或真机显示一致。
- 本地对比图与指标在 `dist/release/video-qa/`。CRF 27 候选未采用，以更保守的 CRF 23 作为最终资产。
- 原始资产仍可从当前 Git 基准恢复。本轮未压缩点云颜色图、天空贴图和其他视频，需各自对比后再处理。

## 模拟器与剩余验收

使用 PICO Emulator 6.2.1 / `PICO_6.2`。原视频的 release 测试包已成功覆盖安装并显示开场糖果、Moodi 和感官袋选择。没有发现 AndroidRuntime 崩溃日志。

压缩视频的最终测试包也已覆盖安装成功，观察到透明糖果、Moodi、语言选择和感官袋选择，中文分支可推进，并到达糖果/自然世界转盘，模型和入口面板显示正常。未发现播放器或 AndroidRuntime 错误日志。最终测试签名包 SHA-256：`13b2cac081a357e2c7dc7552a7363dce4a5045895f462f6dab11f75f9f2667e0`。

本轮尚不能将阶段一标记为完成：模拟器的自动鼠标拖动未能触发“滑动进入”，不能据此判定应用的滑动实现失效。仍需从转盘进入世界，并完整走通 release 的捏袋、救援、进出泡泡和退出。交接记录中的 debug 流程通过不能替代这项 release 验收。release 不包含 debug 的隐形藤蔓按钮和替代墙，模拟器也不能验证真手与真实房间。

真机验证按用户要求暂缓。阶段二的洒落按钮、旁白/BGM、房间内容隐藏、帮助卡和按心情选择泡泡世界仍待实现。未新增未完成入口，未提交或推送。
