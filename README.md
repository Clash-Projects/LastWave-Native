# LastWave · 个人汉化测试 Fork

本仓库基于 [Clash-Projects/LastWave-Native](https://github.com/Clash-Projects/LastWave-Native) 的安卓源码，由本人修改并构建，主要用于简体中文适配和个人测试。原项目及功能开发归功于上游作者与贡献者；功能介绍、使用方法和官方发布请查看上游。

这里提供的是修改后的非官方测试包，不是上游官方发布的安装包。本仓库与 Google、YouTube、YouTube Music、Spotify 等服务的运营方无关联，也未获得其授权或背书；相关名称与商标属于各自权利人。

## 源码与下载

- `main` 用于跟随上游；本次汉化源码位于 [汉化测试分支](https://github.com/masivoTosan/LastWave-Native/tree/test/zh-latest-20261130)。
- [Releases 发布页](https://github.com/masivoTosan/LastWave-Native/releases/tag/5.3.0-zh-test-20261130)：提供 APK、对应源码、许可证和校验文件。
- [标准测试版 APK（推荐）](https://github.com/masivoTosan/LastWave-Native/releases/download/5.3.0-zh-test-20261130/LastWave-v5.3.0-zh-standard-debug-arm64.apk)：独立包名 `com.lastwave.app.zhdebug`。
- [vivo 对比版 APK](https://github.com/masivoTosan/LastWave-Native/releases/download/5.3.0-zh-test-20261130/LastWave-v5.3.0-zh-vivo-origin-debug-arm64.apk)：仅用于对比，注意下方包名冲突说明。

## 注意事项

- 当前安装包适用于 Android 10 及以上、arm64 设备，使用 Debug 签名。
- vivo 对比版保留 `com.tencent.qqmusic` 包名，会与 QQ 音乐冲突。
- 不同批次测试包的签名可能不同；更换或卸载前请先备份数据。
- 汉化相关测试已通过，但尚未逐页实机验收；仍有一项未改动的上游 DAC 音频回退测试未通过，详见 [构建记录](https://github.com/masivoTosan/LastWave-Native/actions/runs/46421363070)。
- 使用中遇到问题，请先区分本 Fork 的修改与上游功能，并遵守所使用服务的条款。

保留原项目的 [许可证](LICENSE)、版权信息及 [第三方说明](https://github.com/masivoTosan/LastWave-Native/blob/test/zh-latest-20261130/THIRD_PARTY_NOTICES.md)。更多项目来源与致谢请查看 [上游 README](https://github.com/Clash-Projects/LastWave-Native#acknowledgements)。
