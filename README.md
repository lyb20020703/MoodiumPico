# Moodium Android / PICO Spatial

现有 Unity/visionOS Moodium 的原生 Kotlin + Compose + PICO Spatial SDK 迁移工程，**完整复刻尚未完成**。

主流程已接入开场、世界转盘、心情选择、三种捏袋模式、Moodi 救援、房间生长、传送门和四个泡泡世界。交接记录中的 debug 主流程已在模拟器走通；手部、房间扫描、声音和性能仍需真机验证。完整功能与缺项见 [交接基准](docs/HANDOFF.md)。

使用 Android Studio 打开本目录。原始官方示例说明保存在 `docs/UPSTREAM_README*.md`；其中家具和房间资源是参考内容，不是 Moodium 的完成内容。

12 月发布验证和当前机器的构建方式见 [发布验证记录](docs/RELEASE_VALIDATION.md)。[迁移记录](docs/MIGRATION.md) 是 11 月历史记录，不能作为当前完成情况。

## 构建

需兼容 Gradle 8.10.2 的 JDK（建议 17）、Android SDK 35、Build Tools 35，以及可访问的 PICO/Google/Maven 仓库。

```sh
sh tools/build-android.sh
# 如需使用本机代理：MOODIUM_PROXY_PORT=7897 sh tools/build-android.sh
```

Android SDK 安装需要用户接受 Google SDK 许可。`local.properties` 为本机路径，不提交版本管理。

## Release 测试包

```sh
sh tools/build-release.sh
# 可选本机代理：MOODIUM_PROXY_PORT=7897 sh tools/build-release.sh
sh tools/sign-release-test.sh
```

第一步执行 release 单元测试、R8 混淆和构建，输出未签名 APK、混淆映射与 `validation.json`。第二步使用本机已有的 Android debug key 签署独立测试副本，不生成密钥，不配置正式签名。每次重新构建会清除上一次的测试副本，需重新签署。

测试包位置：`dist/release/Moodium-PICO-release-test.apk`。此目录不入仓库；测试签名包不能作为正式发布包。

## 来源

基础工程：https://github.com/Pico-Developer/PICO-Spatial-SDK-Sample-WelcomeSpace

保留官方代码和资源许可；详见 LICENSE.txt 和上游说明。

`dist/Moodium-PICO-native-preview.apk` 是早期预览，不用于本次验收或比赛提交。
