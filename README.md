# Only Bluetooth Touchpad

Android 手机蓝牙触控板，专注低延迟和自然的单指、双指操作。

Only Bluetooth Touchpad 是一个基于 Bluetooth Classic HID 的 Android 触控板项目。它把手机变成 Windows 电脑的无线触控板，通过蓝牙直接发送标准 HID 鼠标事件，不需要 Wi‑Fi，也不需要 Windows 端配套客户端。

本项目是在既有开源项目基础上的二次修改与功能裁剪版本：界面只保留触控板与必要设置，手势部分保留已验证的单指、双指行为，未增加新的手势逻辑。

## 功能

| 操作 | 功能 |
|---|---|
| 单指滑动 | 移动电脑鼠标 |
| 单指轻点 | 鼠标左键单击 |
| 单指连续轻点两次 | 鼠标双击 |
| 单指轻点后再次按住移动 | 鼠标拖动 |
| 双指点击 | 鼠标右键 |
| 双指滑动 | 鼠标滚动 |
| 拖动判定设置 | 可调节轻点拖动间隔 |

- 轻点后再次按下形成拖动或双击的判定间隔默认 **180ms**。
- 可在连接蓝牙之前进入「设置」页面调整，范围 **100～400ms**，步长 **20ms**。
- 双击由目标电脑按标准鼠标双击处理；拖动采用 libinput Tap-and-Drag 思路，第一次轻点即保持左键按下，第二次触摸不重复发送按下事件。

## 设计特点

- 使用 Android `BluetoothHidDevice`，手机作为标准蓝牙 HID 鼠标设备。
- 主要针对 Windows 电脑的触控板使用场景。
- 强制竖屏、全屏触控板界面，暗色主题，底部保留必要操作按钮。
- 未连接蓝牙时也可进入设置页面。
- 不依赖网络、不需要在电脑上安装额外软件。

## 使用说明

1. 在手机上安装 APK，并开启手机蓝牙。
2. 在 Android 系统蓝牙设置或电脑蓝牙设置中完成手机与 Windows 电脑的配对。
3. 打开应用，在设备列表中选择已配对的电脑并连接。
4. 连接成功后进入全屏触控板界面。
5. 使用单指滑动/轻点、双指点击/滑动操作电脑。

如果设备列表中没有目标电脑，可先在系统中完成配对；应用内的设备列表分为「已配对设备」和「可用设备」。设置入口在未连接状态与设备列表页均可使用。

## Download

[下载 OnlyBluetoothTouchpad.apk](https://github.com/zhy95489/Only_Bluetooth_touchpad/releases/download/v1.0.0/OnlyBluetoothTouchpad.apk)

[查看全部 Releases](https://github.com/zhy95489/Only_Bluetooth_touchpad/releases)

当前 1.0.0 附件为 **Debug 构建**（未创建新的签名密钥，沿用已测试的 debug 构建类型）。

## 项目构建

从 v1.0.0 之后，项目改为**单仓库自包含**结构：完整的 Android 源码直接位于 `src/`，不再依赖子模块或补丁。每次发布的源码都会随提交和标签一起保存。

环境要求：

- JDK 21
- Android SDK（compileSdk 36 / targetSdk 36），已安装对应 Build Tools
- Git

```bash
git clone https://github.com/zhy95489/Only_Bluetooth_touchpad.git
cd Only_Bluetooth_touchpad
./build.sh
```

也可以手动构建：

```bash
cd src
./gradlew assembleDefaultDebug
```

Windows PowerShell：

```powershell
git clone https://github.com/zhy95489/Only_Bluetooth_touchpad.git
cd Only_Bluetooth_touchpad
.\src\gradlew.bat assembleDefaultDebug
```

构建产物：

```text
src/app/build/outputs/apk/default/debug/app-default-debug.apk
```

说明：

- `patches/` 目录保留为 v1.0.0 及之前的历史补丁存档，**当前构建不再使用**。
- `local.properties` 不会被提交。本地构建请自行配置 `sdk.dir`，或设置 `ANDROID_HOME` 环境变量。
- 版本号 `versionName` / `versionCode` 直接在 `src/app/build.gradle.kts` 中维护；发版时随提交一起修改并打标签。
- 第三方依赖保持各自原有许可证，详见 [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)。

## 版本与源码

所有发布版本都用 Git 标签标记，标签对应的提交包含该版本的完整源码：

```bash
git tag -l                 # 查看所有版本
git show v1.0.0            # 查看某个版本的提交信息
git checkout v1.0.0        # 切换到该版本的源码
```

- `v1.0.0`：最初上传到本仓库的稳定版本，使用当时的 Submodule + patches 结构构建。该标签保持原样，可随时检出。
- 自包含源码结构之后的版本：直接切换到对应标签即可读到当版全部源码，无需执行任何补丁脚本。

开发新功能时直接在当前分支修改 `src/` 下的源码，提交后继续迭代；准备发版时更新版本号、打 `vX.Y.Z` 标签并推送即可。

## Credits

- [jqssun](https://github.com/jqssun/android-bt-remote)：
  Bluetooth HID Remote for Android 上游项目作者。
- [Atharok](https://gitlab.com/Atharok/BtRemote)：
  原始 BT Remote 项目作者。

感谢以上作者及开源社区的贡献。

本项目基于 jqssun 的 Bluetooth HID Remote for Android
及 Atharok 的原始 BT Remote 项目进行二次开发。

感谢原作者提供的开源项目。

本项目的修改部分由 zhy95489 整理和维护。
原项目及相关贡献者的版权声明均予以保留。

## License

This project is licensed under the GNU General Public License v3.0 only.

See [LICENSE](LICENSE) for details.
