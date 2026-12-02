# 后端独立实现与验收记录

日期：2026-12-02；工程：`D:\小米耳机`；设备：Redmi K60（`1dae3dce`）。

后续实机断流与重试修复见 [91-broken-pipe修复.md](91-broken-pipe修复.md)。下方 APK 校验值和测试总数已更新到该修复包。

## 实现范围与来源

本轮完成交接文档中剩余的配置编解码替换，并保留已有独立实现。

| 文件 | 动作 | 实现依据 |
|---|---|---|
| `protocol/Buds8ProCodec.kt` | 整体替换 | 报告 §4–8、原有行为测试、现有调用接口 |
| `protocol/ConfigDictionary.kt` | 新增 | 报告 §8–10；配置 id、值宽度、解码器组成 `Map<Int, ConfigCodec>` |
| `session/BudsSession.kt` | 保留自研行为，仅整理来源注释及限定名 | 按交接说明处理；未重新声称隔离重写 |
| `transport/BudsLink.kt` | 保留自研行为，仅更正来源注释 | 抓包中的 SDP 服务与 Android 标准 RFCOMM socket |
| 帧层、认证、状态模型、依赖及 UI 样式 | 保留 | 前一轮已完成或已有宽松许可 |
| 设置页协议归属文案 | 单句更正 | 去掉过时的“当前仍为 AGPL 移植”说明 |
| `data/SystemLinkWatcher.kt` | 修正广播注册标志及适配器关闭时的状态清理 | 实机开关蓝牙回归暴露的旧问题，见下文 |
| `data/BudsRepository.kt` | 增加一条通道关闭原因日志 | 区分实际 socket 关闭与 UI 消息消失，未改控制流程 |

新 codec 的配置写入统一走字典宽度检查及 TLV builder；解析使用 `TlvCursor`，
按已声明长度取完整记录，遇到截断或零长度停止，保留之前的有效记录。
未知配置和记录保留原始字节，短的已知配置不会错误吞掉下一条记录。
电量在状态包中按三路数据解读，不将首个电量字节误当作配置 id。

本轮没有打开 `refs/gadgetbridge/**`，已删除该目录。旧 codec 通过声明搜索取得兼容接口，
未沿用旧控制流或解析结构。输入为报告中的协议事实、原始抓包及既有行为测试。
报告本身记录了早期参考实现交叉验证；帧层与 SAFER+ 的重写来源继承上一轮交接记录。
因此这是可追溯的独立实现工程记录，不是严格双团队隔离 clean room 的认证。

## 测试与唯一断言修正

`:app:testDebugUnitTest`：**79 条全部通过，0 失败，0 错误**。

| 测试范围 | 数量 |
|---|---:|
| 帧层 / SAFER+ / 原 codec | 9 / 4 / 16 |
| 新配置边界与抓包回归 | 10 |
| 会话 | 13 |
| 设备匹配 / 佩戴 | 4 / 7 |
| 主题 | 11 |
| 后续流生命周期回归 | 5 |

旧测试仅修正会话令牌 TLV 长度断言 `05` → `06`，依据为原始帧：

```text
FE DC BA C4 F2 00 08 1D 06 00 28 6B 0F D9 F9 EF
```

在 `tools/btlog/captures/app-handshake/btsnoop_hci.log` 中直接找到，
也存在于报告列出的 `captures/manual-1641/btsnoop_hci.log`。
TLV 长度为 category(1) + id(1) + token(4) = 6。
新增测试另对以上完整抓包帧逐字节断言，未用新实现生成预期结果。
令牌功能仍为实验功能，不在连接时自动发送。

冷连接验证进一步补齐了报告摘要未明确区分的认证确认应答：
请求是 `01 00`，响应是 `01`。
`app-handshake` 中的完整向量分别为 `fedcbac4510003010100ef` 与
`fedcba04510003000101ef`。新增测试固定这一方向差异。

## 构建与设备证据

`:app:assembleDebug` 成功，新包已通过 `pm install -r` 安装。

- APK：`app/build/outputs/apk/debug/app-debug.apk`
- SHA-256：`CF58AACFFFE6E1874E45A362857A7B9B21CE38113B9773AAD45AAA18E9973AF1`
- 单测原始结果：`app/build/test-results/testDebugUnitTest/TEST-*.xml`
- 构建记录：`artifacts/clean-room/build.log`

| 真机检查 | 证据 |
|---|---|
| 双向挑战、确认、设备/运行信息及 13 项配置查询 | `installed.log`；`connected.xml` 显示已连接、产品串、13 条设备记录与双耳地址 |
| 电量与佩戴推送 | `connected.xml`：90% / 95% / 未知盒电量，左右佩戴；日志含 `0E` / `F4` 回执 |
| 通透 → 降噪，档位写 10，恢复 19 | `anc-active.xml`、`anc-level10.xml`、`restored19.xml`；`reconnect.log` 含 `04000b010a` 与 `04000b0113` 写入及对应通知回执 |
| 通透档位切换 | `transparency-voice.xml`；最终 `final-ambient.xml` 的通透/标准均 checked=true |
| 控制通道断开后重建 | 强停并重新启动本应用；`reconnect.log` 19:46:33 新进程重新握手，`reconnect.xml` 显示已连接 |
| 手机蓝牙关闭/开启后的自动接管 | 最终包 `acl-live.log`：19:59:08 再次建立 RFCOMM 并双向确认，`acl-live-off.xml` / `acl-live-on.xml` 记录断连与恢复 |

XML 用于行为和状态核验；视觉观感未作为本轮后端验收项。
电量在重连后先显示 `--`，等待耳机推送后出现，保留既有行为。
原厂 `com.mi.earphone` 已暂时强停以避免抢占控制通道；本机打开蓝牙会自动唤起它，
最终隔离回归期间持续强停该进程，测试结束后停止此操作。未更改其数据、权限或启用状态。
测试后模式恢复为通透、标准，降噪深度恢复 19。

首次系统蓝牙开关回归发现：系统已重新连接，但应用未收到 ACL 断连/连接广播，
内部 `seen` 集合仍认为目标已接管，轮询也因此不再发起检查。
接收器原来注册为 `RECEIVER_NOT_EXPORTED`。改为 `RECEIVER_EXPORTED`，
同时监听受系统保护的 `ACTION_STATE_CHANGED`，在 TURNING_OFF/OFF 清理接管记录并通知会话断连，
在 ON 重新查询系统连接。这台 ROM 关蓝牙时不保证逐设备发出 ACL_DISCONNECTED，
单改 exported 标志仍会留下 `seen` 集合，因此需要显式适配器生命周期清理。不增加配对行为。
依据：[Android 广播文档](https://developer.android.com/develop/background-work/background-tasks/broadcasts)，
Bluetooth 等特权进程并非 system UID，需要 exported 接收器才能完整收到广播。

## 本机验证环境

受当前执行环境目录权限影响，使用工作区内工具缓存，不改依赖版本：

1. Gradle 缓存复制到 `.local/gradle`，缓存制成 `.local/maven`，由 `.local/offline.init.gradle` 引入。
2. 必需 SDK platform 37.0 / build-tools 37.0.0 复制到 `.local/sdk`，`local.properties` 指向该目录。
3. Android 用户目录为 `.local/android`；Kotlin 使用 in-process 编译，避免在原用户目录创建 daemon 文件。
4. 本机重复验证命令见下方；`.local/run-build.ps1` 也保存了相同命令，执行需遵守本机脚本策略。
5. `adb.exe` 无法解析本环境用户目录，新增 `tools/verify_device.py` 使用已运行的本机 adb server 标准 smart-socket / sync 协议；不创建服务器、不读取认证密钥、不修改配对。

`.local/` 已加入 `.gitignore`；该目录含本机 SDK、缓存及调试签名材料，不应分发。

```powershell
$env:JAVA_HOME = 'D:\小米耳机\toolchain\jdk21'
$env:GRADLE_USER_HOME = 'D:\小米耳机\.local\gradle'
$env:ANDROID_USER_HOME = 'D:\小米耳机\.local\android'
& .\toolchain\gradle-9.9.1\bin\gradle.bat -I .local/offline.init.gradle '-Pkotlin.compiler.execution.strategy=in-process' :app:testDebugUnitTest :app:assembleDebug --offline --console=plain
```

## 授权边界

根 `LICENSE` 使用 MIT，`NOTICE` 保留现有第三方归属并记录独立后端来源。
`docs/60-许可证审计.md` 与 README 已更新；迁移前文档添加历史标记，未抹掉旧实现历史。
`refs/AndroidUI.skill`、工具链、历史调查脚本不因此重新授权；业主 logo 的授权仍未标注。
