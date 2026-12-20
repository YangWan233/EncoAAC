# 安装与配置

[返回项目首页](../README.md) · [下载 v1.2.1](https://github.com/YangWan233/EncoAAC/releases/tag/v1.2.1)

以下命令在 Pixel Watch 4 系统版本 `CP3A.260905.002` 上验证。命令示例使用 Bash。首次设置需要电脑、[Android SDK Platform Tools](https://developer.android.com/tools/releases/platform-tools) 和一副已经与手表配对的耳机。

> [!TIP]
> 已经显示 AAC 且重连后播放正常时，无需重新配置。若手表原本可以直接选择 AAC 并保留，也无需修改 SBC 偏好。

## 1. 连接手表

在手表的开发者选项中打开无线调试。电脑和手表连到同一局域网。首次配对打开「使用配对码配对设备」，按终端提示输入配对码。已配对的电脑可以跳过 `adb pair`。

```bash
# 将示例中的文字换成手表上显示的值。两处端口通常不同。
adb pair '手表IP:临时配对端口'
WATCH='手表IP:无线调试主页的连接端口'
adb connect "$WATCH"
adb devices -l
adb -s "$WATCH" shell getprop ro.product.model
```

确认型号是目标手表。如果设备列表只显示一串以 `_adb-tls-connect._tcp` 结尾的名称，将 `WATCH` 改为列表中对应设备第一列的完整内容。相关步骤见 [Wear OS 调试文档](https://developer.android.com/training/wearables/get-started/debugging) 和 [ADB 无线连接说明](https://developer.android.com/tools/adb#wireless)。

## 2. 确定耳机地址和当前编码

在手表上连接目标耳机，暂停播放。先查看这两项输出。

```bash
adb -s "$WATCH" shell dumpsys media_router | grep -E 'SystemMediaRoute2Provider|mSelectedRoutes'
adb -s "$WATCH" shell dumpsys bluetooth_manager | grep -E 'Current Codec:|Configured codec:|optional_codecs_enabled:'
```

在第一条命令的结果中找耳机名称对应的行，取 `SystemMediaRoute2Provider:` 后面、竖线前面的六组十六进制地址。部分系统会隐藏地址，此时可从蓝牙设备详情或配对设备记录中核对。请勿使用手表的 Wi-Fi 地址或被遮挡的地址。

```bash
# 示例地址，请替换为自己的耳机地址
HEADSET='AA:BB:CC:DD:EE:FF'
```

## 3. 让手表先用 SBC 建立输出

如果已经能用 SBC 正常播放并在重连后保留，直接进入第 4 步。若手表的耳机详情中有「高清音频」开关，先记下原状态，再尝试关闭并重连。此操作只在手表侧进行。

### 手表没有高清音频开关时

仓库提供可选的 [Bash 脚本](../tools/sbc.sh)和 [Java 源码](../tools/SbcPreference.java)。它通过当前已授权的 ADB 会话执行，使用系统蓝牙接口，只操作指定耳机。脚本会编译并临时推送一个 JAR，在退出时尝试清理。它不安装第二个应用，不会主动断开蓝牙。

需要完整仓库、Bash、JDK、SDK Platform 37.0 和 Build Tools 36.0.0。在仓库根目录执行。先读取偏好，核对设备名并记下原值。

```bash
export ANDROID_HOME="$HOME/Android/Sdk"
./tools/sbc.sh "$WATCH" "$HEADSET" status
```

| 原值 | 含义 | 恢复时使用的参数 |
| --- | --- | --- |
| `0` | 关闭可选编码，默认使用 SBC | `sbc` |
| `1` | 允许可选编码，系统可能再次选择 LHDCv5 | `optional` |
| `-1` | 未指定，交给系统决定 | `default` |

如果原值已经是 `0`，不用再写入。否则暂停播放约 15 秒，确认当前没有通话，然后执行以下命令。

```bash
./tools/sbc.sh "$WATCH" "$HEADSET" sbc
```

在手表上断开并重新连接这副耳机，**保留配对**。重新检查第 2 步的编码，确认 SBC 能让耳机出声。若 SBC 仍然外放，请先排查媒体输出设备，避免继续修改偏好。其他系统可能不允许 ADB 调用这些接口。

## 4. 安装并关联耳机

从 [Releases](https://github.com/YangWan233/EncoAAC/releases/tag/v1.2.1) 下载 `EncoAAC-v1.2.1.apk` 和 `SHA256SUMS`。在下载目录执行以下命令。若自行构建，将 APK 文件名替换成 `EncoAAC.apk`，跳过下载包校验。

```bash
sha256sum -c SHA256SUMS
adb -s "$WATCH" install -r -g EncoAAC-v1.2.1.apk
adb -s "$WATCH" shell cmd companiondevice list 0 | grep 'local.enco.aac'
```

首次安装时最后一条命令通常没有结果。若已经存在一条指向目标耳机的关联，跳过下一条命令。手表的系统蓝牙配对和应用的[伴生设备关联](https://developer.android.com/develop/connectivity/bluetooth/companion-device-pairing)是两个独立步骤。

```bash
adb -s "$WATCH" shell cmd companiondevice associate 0 local.enco.aac "$HEADSET"
```

这里的 `0` 指实测手表上的主用户。当前固件使用位置参数。其他版本的命令格式可能不同，可查看 `adb -s "$WATCH" shell cmd companiondevice help`。仅为本应用关联一副耳机。

## 5. 验证重连

```bash
adb -s "$WATCH" shell am start -n local.enco.aac/.Status
```

1. 确认页面上的耳机名称正确，「自动 AAC」已开启。安装时耳机若已经连着，请再断开并连接一次，触发媒体连接事件。
2. 等待几秒，查看页面上的实际编码。正常时显示 **AAC · 44.1 kHz · 16 bit**。
3. 用手表上的音乐应用低音量播放，确认耳机有声、手表没有外放。可以退出 Enco AAC 再重连一次。

可用以下命令交叉验证。播放期间应看到 `Current Codec: AAC` 和 `mIsPlaying: true`，所选媒体输出应指向耳机。系统里保存的 `optional_codecs_enabled: false` 与当前 AAC 可以同时存在，前者决定下次如何建立连接。

```bash
adb -s "$WATCH" shell dumpsys bluetooth_manager | grep -E 'Current Codec:|mIsPlaying:|optional_codecs_enabled:'
adb -s "$WATCH" shell dumpsys media_router | grep 'mSelectedRoutes='
adb disconnect "$WATCH"
```

完成后可以关闭无线调试。日常使用不需要电脑。

## 排查与恢复

| 现象 | 处理方式 |
| --- | --- |
| 显示「未关联」 | 检查第 4 步的关联列表。本应用需要恰好一条带耳机地址的关联。 |
| 显示「未授权」或「不可用」 | 检查附近设备权限和关联。若系统限制蓝牙接口，保留 SBC 兜底。 |
| 一直显示 SBC | 确认耳机支持 AAC 44.1 kHz 立体声，重新打开应用，再关闭并开启「自动 AAC」。被强行停止的应用需先手动打开。 |
| 显示 AAC 但仍然外放 | 暂停播放，先关闭「自动 AAC」，确认重连后 SBC 能在耳机上播放，再开启自动切换。单看编码无法确认实际输出。 |
| 安装提示签名冲突 | 先核对安装来源和签名。需要保留数据时，请用同一签名的 APK 更新。 |

要停用自动切换，关闭开关即可。要恢复原先的系统偏好，请关闭开关并暂停播放。若原先通过手表设置修改，在同一位置恢复。若使用了脚本，在重新连接 ADB 后按第 3 步记录的原值选择参数。下面的示例只适用于原值为 `1` 的情况。

```bash
./tools/sbc.sh "$WATCH" "$HEADSET" optional
```

恢复后重新连接耳机。如果原先存在 LHDCv5 外放问题，恢复旧偏好可能让问题再次出现。

## 更新与卸载

- 更新同签名版本时执行 `adb -s "$WATCH" install -r EncoAAC-v1.2.1.apk`，按实际版本替换文件名。
- 卸载前如需恢复原来的系统偏好，请按上节操作。卸载应用不会自动恢复通过系统设置或脚本写入的 SBC 偏好。
- 如需卸载，可在手表的应用设置中卸载 Enco AAC。重新安装后检查伴生设备关联。
- 报告问题时请提供手表型号、系统版本、耳机型号和实际编码。请隐藏蓝牙地址、IP、配对码等信息，无需公开完整日志。
