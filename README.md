# Moodium Android / PICO Spatial

现有 Unity/visionOS Moodium 的原生 Kotlin + Compose + PICO Spatial SDK 迁移工程，**完整复刻尚未完成**。

当前入口为明确标注的流程模拟界面。已移植情绪策略、世界阶段、能量阈值、挤压输入去重及呼吸计分规则，独立 Kotlin 测试和 Android 单元测试通过。新增原 Moodi 与胶囊模型的 Full Space 预览入口、资源打包和环境光照。APK 已编译成功并安装到 PICO 6.2 模拟器；旧预览已确认中文窗口和原 Moodi 3D 模型显示；最新贴图、胶囊尺寸与 Mixed 模式画面尚待复验。手部交互、现实追踪、完整世界场景与特效尚未迁移。

使用 Android Studio 打开本目录。原始官方示例说明保存在 `docs/UPSTREAM_README*.md`；其中家具和房间资源是参考内容，不是 Moodium 的完成内容。

功能清单、源码基线、环境阻塞与测试记录见 [迁移记录](docs/MIGRATION.md)。

## 构建

需兼容 Gradle 8.10.2 的 JDK（建议 17）、Android SDK 35、Build Tools 35，以及可访问的 PICO/Google/Maven 仓库。

```sh
sh tools/build-android.sh
# 如需使用本机代理：MOODIUM_PROXY_PORT=7897 sh tools/build-android.sh
```

Android SDK 安装需要用户接受 Google SDK 许可。`local.properties` 为本机路径，不提交版本管理。

## 来源

基础工程：https://github.com/Pico-Developer/PICO-Spatial-SDK-Sample-WelcomeSpace

保留官方代码和资源许可；详见 LICENSE.txt 和上游说明。

可安装预览包：`dist/Moodium-PICO-native-preview.apk`（约 34 MiB，debug 签名）。这是迁移验证版，尚未完成完整功能复刻。
