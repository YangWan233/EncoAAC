# Enco AAC

让 Wear OS 手表在蓝牙耳机重连后自动切到 **AAC**。适用于手表明明显示耳机已连接，音乐却仍从扬声器播放，且排查发现系统选中了 LHDCv5 的情况。

**[下载 v1.2.1 APK](https://github.com/YangWan233/EncoAAC/releases/download/v1.2.1/EncoAAC-v1.2.1.apk)** · [安装与配置](docs/setup.md) · [版本说明与校验文件](https://github.com/YangWan233/EncoAAC/releases/tag/v1.2.1)

<p align="center">
  <img src="Status.png" width="206" alt="手表显示已关联耳机的名称、AAC、44.1 kHz 和 16 bit">
  <img src="Scrolled.png" width="206" alt="向上滚动后，自动 AAC 开关和右侧滚动指示器清晰可见">
  <img src="Idle.png" width="206" alt="停止滚动后，设备名称不会被时间遮挡">
</p>

> [!IMPORTANT]
> **首次使用需要 ADB 配置。** 先确认手表能用 SBC 正常播放，再为应用关联一副耳机。装好 APK 后直接打开，可能只会看到「未关联」。日常使用无需电脑、无线调试或 Shizuku 常驻。

## 为什么先用 SBC

在 Pixel Watch 4 与 OPPO Enco Free4（丹拿版）的实测中，蓝牙协商选中了 LHDCv5，但手表的媒体输出不接受这个编码。系统日志记录了 `APM failed to make available A2DP device`，播放器最终选中了内置扬声器。手动切到 AAC 可以出声，重连后又会选回 LHDCv5。

解决办法分两步。

1. **手表先用 SBC 建立媒体输出。** 给这副耳机保存 SBC 偏好，避免刚连接就选到 LHDCv5。这个偏好由系统保存，应用本身不会写入它。
2. **应用在连接成功后请求 AAC。** 收到已关联耳机的 A2DP 连接事件后，等待约 550 毫秒，检查 AAC 是否可选，再请求 44.1 kHz、16 bit、立体声。界面会重新读取实际编码。即使应用没有运行，系统仍保留 SBC 作为后备。

在手表应用列表打开 **Enco AAC** 即可查看当前编码、采样率和位深。关闭「自动 AAC」会向已连接的耳机请求 SBC，同时停止后续自动切换。重新开启会立即尝试 AAC。

## 兼容性

| 项目 | 实测或要求 |
| --- | --- |
| 手表 | Google Pixel Watch 4，Android 17 / API 37，系统版本 `CP3A.260905.002` |
| 耳机 | OPPO Enco Free4（丹拿版），经典蓝牙 A2DP |
| 验证结果 | 结束应用进程后，单独重连 A2DP 和完整断开重连均能自动切到 AAC。原播放器的音乐输出指向耳机 |
| 安装要求 | API 35 及以上的 Wear OS 手表，支持蓝牙及伴生设备关联 |
| 界面 | Wear Compose Material 3，支持触摸、表冠滚动、系统动态配色和设备别名 |

仅验证了表中这组设备。编码读取与切换依赖系统蓝牙接口，其他系统版本、厂商定制系统或 OTA 更新可能限制这些调用。安装成功不代表系统允许切换。应用处理一副已关联的经典蓝牙耳机，不处理 LE Audio。尚未验证手表重启后首次连接的表现。

## 安装要点

1. 在手表上配对耳机，用电脑通过无线 ADB 连接手表。
2. 按[配置指南](docs/setup.md)确认 SBC 可用。手表没有高清音频开关时，可选用仓库中的 [SBC 偏好工具](tools/sbc.sh)。
3. 安装 APK，授予蓝牙连接权限，用 Android 伴生设备管理器关联耳机。
4. 打开应用并重连耳机，确认页面显示 **AAC**，再用手表上的播放器低音量试听。

若出现外放、始终显示 SBC、设备未关联或签名冲突，请查看[排查与恢复](docs/setup.md#排查与恢复)。

## 权限与数据

- 应用只请求蓝牙连接运行时权限 `BLUETOOTH_CONNECT`，没有联网权限，也没有常驻前台服务。
- 根据 Android 保存的唯一伴生设备关联匹配蓝牙地址。界面优先显示本地别名，其次显示设备名称。改名不会改变匹配结果。
- 应用仅在本地保存自动切换开关，不在源码中写入耳机地址，不改全局编码优先级。可选的 ADB 工具单独运行，只操作命令中指定的已配对、已连接的耳机。

## 从源码构建

需要 Android SDK Platform 37.0、Build Tools 36.0.0 和能运行 Gradle 9.4.1 的 JDK。项目使用 Java 17 编译目标，仓库已包含 Gradle Wrapper。

```bash
git clone https://github.com/YangWan233/EncoAAC.git
cd EncoAAC
export ANDROID_HOME="$HOME/Android/Sdk"
./build.sh
```

脚本会在仓库根目录生成 `EncoAAC.apk`。也可以使用 `./gradlew assembleRelease` 或 Windows 下的 `gradlew.bat assembleRelease`，产物位于 `build/outputs/apk/release/`。

此版本供侧载测试，使用构建机本地的 Android 调试证书签名。自行构建的 APK 通常无法直接覆盖下载版。卸载重装前请记录耳机关联及偏好，详见[更新与卸载](docs/setup.md#更新与卸载)。

## 代码入口

| 文件 | 作用 |
| --- | --- |
| [OnConnect.java](src/main/java/local/enco/aac/OnConnect.java) | 接收媒体连接事件，在后台完成一次切换 |
| [Codec.java](src/main/java/local/enco/aac/Codec.java) | 匹配设备、读取编码能力、请求切换并核对结果 |
| [Status.kt](src/main/java/local/enco/aac/Status.kt) | 显示耳机名称和实际编码，处理开关与滚动 |
| [SbcPreference.java](tools/SbcPreference.java) | 通过已授权的 ADB 会话读取或设置单副耳机的初始偏好，独立于 APK |
