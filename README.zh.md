# Camera Island

[English](README.md) | [한국어](README.ko.md) | [日本語](README.ja.md) | **中文**

一款在 Pixel 手机摄像头开孔周围显示类似 iPhone 灵动岛的 Android 应用。
你选择的应用的通知、正在播放的音乐，以及计时器等进行中的任务都会显示在岛上。
为 Pixel 8 Pro（Android 17）制作。应用支持中文、英语、韩语和日语。

## 显示内容
- 所选应用的新通知（聊天类通知会显示发送者和最新一条消息）
- 正在播放的音乐：专辑封面、歌名和波形。展开后显示播放进度和控制按钮
- 进行中的任务：计时器、下载、导航、通话（支持 Android 17 的计时器）
- 静音/振动/响铃切换、耳机连接
- 同时有两项在进行时，第二项会以小圆形显示在岛旁边
- 开启**关闭原有的弹出通知**后，使用岛时通知不再从屏幕顶部弹出（仍保留在通知栏中）。来电以及响起的闹钟和计时器会带着接听、拒接等按钮显示在岛上。全屏、横屏或关闭岛时，弹出通知会自动恢复。此功能会更改系统设置，因此需要下方“安装”中的 adb 权限。

被勿扰模式拦截的通知、静默通知以及屏幕关闭时收到的通知不会显示。
全屏视频、游戏以及横屏时，岛会自动隐藏。

## 安装
由于应用需要通知使用权，用浏览器下载的 APK 会被 Play 保护机制拦截，请在电脑上用 **adb** 安装。

1. **准备电脑**：下载 [SDK Platform-Tools](https://developer.android.com/tools/releases/platform-tools) 并解压。
2. **获取 APK**：从本仓库的 [Releases](https://github.com/kikicrew/PixelIsland/releases) 下载 `PixelIsland.apk`，放到同一文件夹。
3. **开启 USB 调试**（仅安装期间）：
   设置 → 关于手机 → 连续点按版本号 7 次 → 设置 → 系统 → 开发者选项 → USB 调试
4. **用 USB 连接**，在手机上出现“允许 USB 调试吗？”时点按允许。
5. **在电脑终端中运行**（在 platform-tools 文件夹内）：
   ```
   adb install -r PixelIsland.apk
   ```
   在 Windows 上请输入 `.\adb` 而不是 `adb`。
   如需在使用岛时关闭系统弹出通知（可选，只需一次）：
   ```
   adb shell pm grant com.my.island android.permission.WRITE_SECURE_SETTINGS
   ```
   如果在弹出通知关闭时卸载或强行停止应用，弹出通知可能会保持关闭。用 `adb shell settings put global heads_up_notifications_enabled 1` 重新开启。
   卸载前请先在应用中关掉**关闭原有的弹出通知**开关。
6. 安装完成后，可以关闭 USB 调试和开发者选项。

## 首次设置
1. 打开应用，点按**通知使用权**旁的**允许**，开启 Camera Island。
2. 点按**显示在其他应用上层**旁的**允许**并开启。
3. 在**接收通知的应用**中开启你想要的应用。
4. 点按**发送测试通知**并回到主屏幕，3 秒后岛上会出现卡片。

## 操作方法
岛位于状态栏内，而 Android 会把这个位置的触摸优先交给状态栏。
因此当岛上显示内容时，请**点按岛的正下方**进行操作。

- 点按 / 向下拉：展开（长按通知卡片可查看全文）
- 卡片中的按钮：打开应用、接听或拒接来电、暂停计时器等
- 向上滑 / 点按外部：收起
- 左右滑动：交换两个项目的位置

## 隐私
通知内容只在手机上、仅在岛上显示时使用，不会被保存或发送到任何地方。应用也没有网络权限。详见 [PRIVACY.md](PRIVACY.md)。

## 构建
每次 push 时，GitHub Actions 会构建 APK 并发布到 Releases（`build-N`）。
如需自行构建，请用 Android Studio 打开项目（AGP 8.10、Kotlin 2.0、compileSdk 36、minSdk 30，不使用 AndroidX）。
在 Windows 上，如果项目路径包含非 ASCII 字符，Android 构建工具会拒绝构建。

## 许可证
[PolyForm Noncommercial 1.0.0](LICENSE)：可自由用于个人、学习、研究等非商业用途，
不允许商业用途。
