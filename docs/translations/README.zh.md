<div align="center">

<img src="../icon.svg" width="96" alt="Wplayer" />

# Wplayer

![Android 10+](https://img.shields.io/badge/Android-10%2B-3DDC84)
[![GPL v3+](https://img.shields.io/badge/License-GPLv3%2B-blue.svg)](../../LICENSE)

[English](../../README.md) · [한국어](README.ko.md) · 中文

</div>

Wplayer 是一个基于 libmpv 的 Android 视频播放器。可以播放本机文件，也可以通过 SMB、NFS、FTP
和 WebDAV 浏览 NAS 上的视频。手机、平板和 Android TV 都能用。

## 下载

从 [GitHub Releases](https://github.com/rapidrabbit76/Wplayer/releases/latest) 下载 APK。
需要 Android 10 或更高版本，支持 64 位和 32 位 ARM 设备。

Android TV 请用 `adb install` 或侧载工具安装。
可以在「设置 → 更新」中检查更新。

## 截图

<img src="../screenshots/player.jpg" width="100%" alt="视频播放" />

<table>
  <tr>
    <td width="50%"><img src="../screenshots/browser.jpg" alt="文件夹浏览" /></td>
    <td width="50%"><img src="../screenshots/settings.jpg" alt="设置" /></td>
  </tr>
</table>

视频：[赛博朋克：边缘行者 —— 官方预告片](https://www.youtube.com/watch?v=ax5YUmkWf_Y)，Netflix。

## 功能

- 通过 libmpv、FFmpeg 和 dav1d 进行硬件解码与软件解码。
- SMB 2/3、NFSv3、FTP/FTPS、WebDAV 和本地存储。
- 列表、缩略图和多栏三种文件夹视图，以及按文件名搜索。
- 续播、播放列表、随机播放、循环播放和 A-B 循环。
- 滑动跳转，或调整亮度和音量。双击跳转，长按快进。
- 跳转时显示帧预览。
- ASS、SRT 和 SMI 字幕，支持编码检测、样式和延迟调整。
- 用 whisper.cpp 在本机生成字幕。
- HDR 色调映射，以及 FSR、RAVU、FSRCNNX 和 Anime4K 放大。
- 后台播放声音、画中画、耳机按键和电视遥控器支持。
- 网络缓存、可断点续传的下载，以及用设备认证锁定文件夹。
- 英语、韩语、中文和越南语界面。深色、纯黑和壁纸取色主题。

## 构建

需要 JDK 21、Android SDK platform 37.1、NDK `30.0.16248370`、stable Rust 和 `cargo-ndk`。
还要加上 Rust 目标 `aarch64-linux-android` 和 `armv7-linux-androideabi`。

原生库需要 `meson`、`ninja`、`cmake`、`nasm`、`pkg-config`、`git` 和 `libclang`。
Ubuntu 上：`sudo apt-get install ninja-build nasm pkg-config cmake libclang-dev`，以及 `pipx install meson`。

```sh
cd android
source ./env.sh
native/build.sh
./gradlew :app:assembleDebug
```

在 `android/env.sh` 中按你的机器设置 SDK 和 JDK 路径。
Gradle 会编译 Rust 核心并生成 Kotlin 绑定。
原生库版本固定在 [`android/native/versions.env`](../../android/native/versions.env)。

发布版签名请在仓库根目录放一个不提交的 `keystore.properties`，写入 `storeFile`、`storePassword`、
`keyAlias` 和 `keyPassword`。没有这个文件时，发布版会用调试密钥签名。

## 参与贡献

开发、测试和翻译方式见 [CONTRIBUTING.md](../../CONTRIBUTING.md)。
Bug 请提到 [Issues](https://github.com/rapidrabbit76/Wplayer/issues)，
安全问题请按 [SECURITY.md](../../SECURITY.md) 中的方式反馈。

## 许可证

[GPL-3.0-or-later](../../LICENSE)。第三方库的许可证见
[THIRD_PARTY_NOTICES.md](../../THIRD_PARTY_NOTICES.md) 和「设置 → 关于」。
