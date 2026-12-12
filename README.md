<h1 align="center">小哆啦 · GameBoost</h1>

<p align="center">面向 Supercell 国际服的 Android 游戏加速客户端，使用自研 Duola Core。</p>

<p align="center">
  <a href="https://github.com/yanbinlti-glitch/gameboost-client/releases/latest"><img alt="GitHub Release" src="https://img.shields.io/github/v/release/yanbinlti-glitch/gameboost-client"></a>
  <a href="#下载安装"><img alt="Android 8.0+" src="https://img.shields.io/badge/Android-8.0%2B-3DDC84?logo=android&logoColor=white"></a>
  <a href="https://github.com/yanbinlti-glitch/duola-core"><img alt="Duola Core v0.0.1" src="https://img.shields.io/badge/Duola_Core-v0.0.1-2878F0"></a>
</p>

<p align="center">
  <a href="https://github.com/yanbinlti-glitch/gameboost-client/releases/latest">下载安装</a> ·
  <a href="#从源码构建">从源码构建</a> ·
  <a href="https://github.com/yanbinlti-glitch/duola-core">Duola Core</a>
</p>

<p align="center">
  <img src="docs/images/android-home.png" alt="Android 加速首页" width="245">
  <img src="docs/images/android-games.png" alt="Android 游戏列表" width="245">
  <img src="docs/images/android-dark.png" alt="Android 深色主题" width="245">
</p>

## 下载安装

首个公开版本为 **v2.0.7**，Android 内部版本号为 `179`，包名为 `cn.xiaoduola.gameboost`。

1. 打开 [Android 首发 Release](https://github.com/yanbinlti-glitch/gameboost-client/releases/tag/v2.0.7)，在 **Assets** 下载 `GameBoost-v2.0.7-android.apk`。
2. 安装后登录账号，在「游戏」中选择已安装的国际服。回到「加速」，选择线路、开始加速并授权 Android VPN。
3. 如需核对下载文件，使用同页的 `SHA256SUMS.txt`。

安装包要求 Android 8.0（API 26）或更高版本，包含 `arm64-v8a`、`armeabi-v7a`、`x86_64` 和 `x86`。公开下载目前提供 Android 版。

## 支持的游戏和功能

- 部落冲突、皇室战争、荒野乱斗、卡通农场，均为国际服。
- 选择节点与线路，使用 Duola Core 的路径探测、切换和故障恢复。
- 邮箱登录、设备中心、会员卡密兑换、订单与在线客服。
- 浅色／深色主题及 Supercell 官方网页入口。

本仓库包含 Android 客户端。加速服务需要账号和配套服务节点，本版本对应服务端 0.9.1。

## 从源码构建

准备 JDK 17 和 Android SDK Platform 35，设置 `JAVA_HOME` 和 `ANDROID_HOME`。仓库包含 Gradle Wrapper 与构建所需的 Duola AAR。

**Windows 构建与检查**

```powershell
./Build-Apk.ps1
./Build-Apk.ps1 -Test -Lint
```

Windows 脚本支持通过 `-ToolsRoot` 或 `GAMEBOOST_TOOLS_ROOT` 指定共享工具目录。调试 APK 默认生成在 `output/apk/`，签名密钥由本机保管。`-Offline` 适用于依赖已缓存的环境。

**通过 Gradle Wrapper 构建未签名的 Release APK**

```bash
./gradlew assembleRelease
```

Windows 上对应命令为 `./gradlew.bat assembleRelease`。产物位于 `app/build/outputs/apk/release/`。发布时使用发行方的签名，源码仓库不包含签名文件。

客户端通过 `app/libs/duola-kernel-v2.aar` 使用 Duola Core。项目内的 Android 对接补丁见 [内核接入](内核接入)，内核源码维护于 [duola-core](https://github.com/yanbinlti-glitch/duola-core)。

## 第三方声明

[第三方声明](third_party/THIRD-PARTY-NOTICES.md) · [游戏图标来源](app/src/main/assets/game-icon-sources.txt)

小哆啦是独立项目，与 Supercell 无官方关联。游戏名称与图标用于标识所支持的游戏。
