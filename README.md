# E1 录音笔助手（Android 9+，离线版）

基于对 `sglyzs_29978.apk`（搜狗录音助手 3.9.6）的逆向结果重写：**E1/S1（S1E1 协议）的 BLE 遥控 + 离线转写/翻译**。
不含 OTA、账号云同步。

> 重要前提（逆向结论）：E1 的 BLE 协议**不传音频、不传文件、不对时**，只有控制/状态/电平包。
> 所以实时转写用**手机麦克风**；笔内录音用 **U 盘模式导出 `.WAV`** 后在“文件”页转写。

---

## 1. 功能对照

| E1 原 App 功能 | 本程序 | 实现位置 |
|---|---|---|
| 扫描（1910 服务 + 名称） | ✅ | `ble/BleCentral.kt` |
| 连接 / MTU 256 / 开通知 | ✅ | `ble/BleCentral.kt` |
| 两步握手 + 笔上确认绑定 | ✅ | `device/E1Repository.kt` |
| SN / 固件 / 电量 / 状态（U盘/隐私/按键） | ✅ | `protocol/E1Parser.kt` + `ui/RemoteScreen.kt` |
| 遥控录音：开始/暂停/继续/停止 | ✅ | `protocol/E1Commands.kt` |
| 录音类型（普通/采访/演讲/备忘/音乐/会议/手机/听课） | ✅ | `E1RecordType` |
| 录音模式 / 降噪 / 格式设置 | ✅ | `E1Mode/E1Noise/E1Format` |
| 录音电平/波形显示 | ✅ | `ui/RemoteScreen.kt`（Canvas） |
| 打标记 | ✅ | `E1Commands.mark()` |
| 同步会话库（SYNC_DB） | ✅ 发送命令 | `E1Commands.syncDb()` |
| 解绑 | ✅ | `E1Commands.depair()` |
| 文件列表/下载 | ❌ 协议不支持 | 用 U 盘导出 |
| OTA / 云同步 | ❌ 按要求不做 | — |
| 实时转写（离线） | ✅ 手机麦克风 + Vosk | `live/LiveSession.kt` |
| 同传（识别+翻译） | ✅ | `LiveSession` + `MlKitTranslator` |
| 文件批量转写（离线） | ✅ `.WAV` | `live/FileTranscriber.kt` |
| 翻译 | ✅ ML Kit（首次下载后离线） | `ai/MlKitTranslator.kt` |

---

## 2. 构建

### 2.1 一键构建（GitHub Codespaces / GitHub Actions）

推送到 GitHub 后：

- **GitHub Actions**：`.github/workflows/android.yml` 会在 push 时自动
  「装 JDK17 + Android SDK → 跑协议单元测试 → 构建 debug APK」，
  APK 在 Actions 页面的 Artifacts 里下载（`E1Pen-debug`）。
- **GitHub Codespaces**：用浏览器 Create codespace（`.devcontainer/devcontainer.json`），
  容器会自动装 Android SDK 34 + Gradle 8.9、生成 `gradlew` 并完成首次构建，
  之后在终端跑 `bash build-apk.sh` 即可。

> 仓库没有提交 `gradle-wrapper.jar`（二进制无法离线生成），由上面的流程首次生成；
> 生成后建议把 `gradlew*` 和 `gradle/wrapper/gradle-wrapper.jar` 一并 commit，之后任何环境都能 `./gradlew` 直跑。

### 2.2 本地构建

环境：Android Studio Ladybug+、JDK 17、Android SDK 34。

```bash
# 用 Android Studio 打开 e1pen 目录，等待 Gradle Sync，然后 Run
# 或命令行（需本机有 Gradle 8.7+）：
bash build-apk.sh
```

> 没有附带 `gradlew`（离线环境无法下载 wrapper），用 Android Studio 自带的 Gradle 或本机 gradle 即可。
> 本仓库代码是在**无 Android SDK / 无 Gradle 的离线环境**里写的，未做过编译验证；
> 首次 Sync 若有个别 API 版本差异，按 IDE 提示微调即可（协议逻辑已用 Python 参考实现对齐）。

第一次运行排错：
1. 扫描列表为空 → 确认已授予蓝牙/定位权限；确认广播含 `1910`；部分手机需打开“位置信息”。
2. 连上但握手失败 → 看 Logcat `E1Repo/E1Ble`：`mtu=...`、`handshake stage=...`；
   确认手机名和 80 字节填充、MD5 大小写（见第 7 节）。
3. 设置/录音无反应 → 设备可能处于 U 盘模式（状态里 uDisk=true）或正在录音。

依赖版本（可自行调整）：
- AGP 8.5.2 / Kotlin 2.0.20 / Compose BOM 2024.09.02
- `com.alphacephei:vosk-android:0.3.47`
- `com.google.mlkit:translate:17.0.3`

---

## 3. 离线模型

### 3.1 语音识别（Vosk，必须）

1. 下载中文模型（如 `vosk-model-small-cn-0.22`，约 42MB）：
   <https://alphacephei.com/vosk/models>
2. 解压后把**模型目录内容**推到 App 的私有目录，目录名必须是 `vosk-cn`：

```bash
adb push vosk-model-small-cn-0.22/. /sdcard/Android/data/com.dsh.e1pen/files/vosk-cn/
```

要换成英文/日文，把目录命名成 `vosk-en` / `vosk-ja` 并在代码里 `VoskModels.find(ctx, "en")`
（当前默认 `cn`，可在 `MainViewModel.createAsr()` 改）。

模型目录里应能看到 `am/`、`conf/`、`graph/` 等。

### 3.2 翻译（ML Kit）

首次选择某个语言对时会自动下载模型（需要一次网络），之后**完全离线**。
若要“安装包内置”而不联网，把 `MlKitTranslator` 换成 ONNX Runtime + Opus-MT 的实现即可（接口不变）。

---

## 4. 使用流程

1. 打开录音笔（不要在 U 盘模式）。
2. 授予蓝牙/定位/录音权限。
3. “设备”页 → 扫描 → 点连接。
4. 若提示“请在笔上确认连接”：在笔上进入 设置 → 网络和连接 → 蓝牙 → 连接手机 APP 遥控录音，确认；或点 App 里的“我已在笔上确认”。
5. 握手成功后可：读状态、遥控录音、改设置、打标记、同步会话库。
6. “转写”页：手机麦克风实时识别 + 翻译（同传）。
7. “文件”页：数据线连笔 → 系统文件选择器进入笔的 U 盘 → 选 `.WAV` → 离线转写 → 可再翻译。

---

## 5. 协议实现要点（与逆向文档一致）

GATT：
- `00001910` 服务，`2BB1` 写（WRITE_TYPE_DEFAULT），`2BB0` 通知
- `0000180F/2A19` 电量
- 连接后 `requestMtu(256)`；原 App 不写 CCCD，这里 best-effort 写一次

帧：
```
命令: 01 | cmd(2B LE) | 参数(1/2/4B LE)
数据: 05 | sessionId(4B) | offset(4B) | size(1) | db(1) | dbMax(1) | degrees(2) | 10x幅度
```

命令字：`1` 握手、`3` 状态、`5` 解绑、`20/21/22/23` 录音、`32` 设置、`33` 同步库、`34` 标记。

握手（关键）：
```
stage0: 01 01 00 | 02 03 00 | 80B 手机名 | 16B MD5(accountId)hex
stage1: 01 01 00 | 02 03 01 | 80B 手机名 | 16B MD5(accountId)hex
```
本程序用本地生成的 UUID 作为 accountId（无账号体系，避免与云端耦合）。
若真机绑定失败，可把 `E1Commands.accountBytes` 改成大写 hex 再试（原 App 的 MD5Util 大小写未确认）。

设置：`01 20 00 02 <mode> <noise> <format>`
- mode: 1 会议 / 2 采访 / 3 听课 / 4 音乐
- noise: 0 真实 / 1 人声增强 / 2 纯净人声
- format: 2 MP3-192 / 3 MP3-256 / 5 PCM48k16 / 10 PCM48k24 / 7 PCM96k24

---

## 6. 代码结构

```
app/src/main/java/com/dsh/e1pen/
├── E1App.kt / MainActivity.kt / MainViewModel.kt
├── ble/         BleCentral.kt（扫描/连接/MTU/通知/串行写）、E1Names.kt
├── protocol/    E1Uuids / E1Codec / E1Commands / E1Events / E1Parser
├── device/      E1Repository（状态机+握手）、DeviceState
├── audio/       Wav.kt（WAV 解码+重采样）、MicSource.kt
├── ai/          AsrEngine / VoskAsr / Translator / MlKitTranslator
├── live/        LiveSession（实时识别+翻译）、FileTranscriber
└── ui/          Theme / AppRoot / ScanScreen / RemoteScreen / LiveScreen / FilesScreen
```

协议字节级参考实现（Python，可直接跑）：`../tools/e1_protocol.py`

单元测试（JVM，不需要设备）：`app/src/test/java/com/dsh/e1pen/E1CodecTest.kt`

---

## 7. 已知限制 / 需真机验证

1. **E1 不通过 BLE 传音频**：`type=5` 只解析出 dB/波形；若你的固件实际带音频（包长 >24），
   程序会把整包存到 `filesDir/probe/`（最多 200 个），可 dump 出来确认；
   确认有音频后再把 `24..` 的字节接到 `LiveSession`（当前未做）。
2. **文件**：只支持 `.WAV`；`.AVC` 是压缩格式，需先转码。U 盘目录结构参考 `business/otg/`：
   `<录音类型>/<yyyyMMdd>/<HH_mm_ss>.AVC|.WAV|.DAT`。
3. **握手**：`MD5(accountId)` 大小写、`stage` 字节、笔上确认的触发方式需按真机行为微调。
4. **电量**：部分固件只在连接时 notify 一次；可点“刷新状态”后再看。
5. **应用未做前台服务**：息屏后实时转写可能被系统冻结，长录音建议保持亮屏或自行加前台服务。
6. **Vosk 模型语言**：默认中文；英文/日文需另放模型目录并改 `createAsr()`。
