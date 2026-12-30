<h1 align="center">Duola加速器</h1>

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

当前源码版本为 **v2.1.5**，Android 内部版本号为 `187`，包名为 `cn.xiaoduola.gameboost`。公开安装包以发行页为准。

1. 打开 [Android Releases](https://github.com/yanbinlti-glitch/gameboost-client/releases/latest)，在 **Assets** 下载 `GameBoost-v<版本号>-android.apk`。
2. 安装后登录账号，在「游戏」中选择已安装的国际服。回到「加速」，选择线路、开始加速并授权 Android VPN。
3. 如需核对下载文件，使用同页的 `SHA256SUMS.txt`。

安装包要求 Android 8.0（API 26）或更高版本，包含 `arm64-v8a`、`armeabi-v7a`、`x86_64` 和 `x86`。公开下载目前提供 Android 版。

## v2.1.5 更新内容

按通道与路径代际统计回巢失败，排除撤销与迟到回调。两处线路列表统一显示维护和入口状态。

## v2.1.4 更新内容

- 修复连接预热超时后仍可能显示已连接的问题。达到 10 秒期限后停止本轮预热探测，迟到的回复不再计入连接成功条件。

## v2.1.3 更新内容

- **游戏中断时可以标记现场。** 悬浮窗分开显示加速隧道、当前网络和游戏收发。游戏提示掉线时，点「记录掉线」保存时间，继续留在游戏里。标记不会触发切线或发送客服消息。
- **连接失败时更容易查原因。** 补充 VPN 启动、入口握手和 UDP 预热诊断，区分探测发送失败、未收到回包、回包无效和有效回包未达到预热条件。在「设置 → 日志与诊断」可复制诊断编号。
- **只把选中的异常发给客服。** 在「在线客服」选择「发送诊断」，预览最近 7 天的异常或手动标记，确认后发送对应记录的引用。正常日志和原始封包不会随消息发送。
- **悬浮窗可以单独关闭。** 在「设置 → 启动设置」切换「游戏悬浮窗」，关闭时仍可继续加速。

游戏收发判断依赖系统和游戏连接的可识别性。近期有双向收发也无法证明对局仍在线。完整的跨端诊断和客服联动需要服务端 v1.0.0 配合。

## 支持的游戏和功能

- 支持部落冲突、皇室战争、荒野乱斗、卡通农场、海岛奇兵国际服。每款游戏都可单独加速，也可加入多游戏加速。
- 选择线路时查看负载和地区国旗，使用 Duola Core 的路径探测、切换和故障恢复。
- 支持多游戏加速，可在悬浮窗切换已加入的游戏。
- 邮箱登录、设备中心、会员卡密兑换、订单与在线客服。
- 浅色／深色主题、Supercell 官方网页及 IP 纯净度查询。

本仓库包含 Android 客户端。加速服务需要账号和配套服务节点，本版本配套服务端 v1.0.0。

## 从源码构建

准备 JDK 17 和 Android SDK Platform 35，设置 `JAVA_HOME` 和 `ANDROID_HOME`。仓库包含 Gradle Wrapper 与构建所需的 Duola AAR。

**Windows 构建与检查**

```powershell
./Build-Apk.ps1
```

```powershell
./Build-Apk.ps1 -Release -Test -Lint
```

安装包默认归档至 `安装包/v<版本号>/`。使用 `-Release` 会以本机保管的原客户端签名生成可覆盖更新的 APK，常规运行会生成调试 APK。可以通过 `-ApkOutput` 临时指定输出目录。Windows 脚本支持 `-ToolsRoot` 和 `GAMEBOOST_TOOLS_ROOT`，依赖已缓存时可加 `-Offline`。

**通过 Gradle Wrapper 构建未签名的 Release APK**

```bash
./gradlew assembleRelease
```

Windows 上对应命令为 `./gradlew.bat assembleRelease`。产物位于 `app/build/outputs/apk/release/`。发布时使用发行方的签名，源码仓库不包含签名文件。

客户端通过 `app/libs/duola-kernel-v2.aar` 使用 Duola Core。项目内的 Android 对接补丁见 [内核接入](内核接入)，内核源码维护于 [duola-core](https://github.com/yanbinlti-glitch/duola-core)。

## 第三方声明

[第三方声明](third_party/THIRD-PARTY-NOTICES.md) · [游戏图标来源](app/src/main/assets/game-icon-sources.txt)

小哆啦是独立项目，与 Supercell 无官方关联。游戏名称与图标用于标识所支持的游戏。
