# 抓蓝牙连接日志 · Redmi Buds 8 Pro

目标：拿到「App ↔ 耳机」这条链路上的**明文**控制帧，从而还原连接逻辑。

> 已经完成一次完整还原，结论在 **[redmi-buds-8-pro.md](redmi-buds-8-pro.md)**：8 Pro 与 5 Pro 帧层/认证完全相同，认证双向各一轮且 SAFER+ 一字未改，配置层是 `[len][cat]` TLV。

---

## 0. 先看结论

1. 参照 `refs/gadgetbridge/.../redmibuds5pro` 的实现，小米耳机这条控制通道是**经典蓝牙 RFCOMM（SPP，服务 UUID `0000fd2d`）**，不是 BLE GATT。
2. BR/EDR 链路在**控制器里**加密，空中抓包只能拿到密文（要 link key 才能解）。**主机侧 HCI 抓包在 host↔controller 之间，是明文** —— 所以正确入口是手机自己的 `btsnoop_hci.log`，不是 BLE 嗅探器。
3. 帧格式固定，长度自带：`FE DC BA | type | opcode | len(BE 2B) | [0x00 仅响应] | seq | payload | EF`，整帧长 = `8 + len`。所以日志一到手就能逐帧切开。
4. 认证是 **SAFER+ 8 轮变体，且没有预共享密钥**（challenge 自己当 key schedule 输入）。这意味着 `0x50/0x51` 可以在电脑上离线复算/离线伪造 —— `tools/btlog/auth.py` 已经和 Java 参考实现对齐（4 组向量全中）。

---

## 0.5 三分钟自检：那三条命令在验什么

`make_demo_capture.py` / `parse_btlog.py` / `verify_auth.py` 这三个**碰不到你的耳机**，验的是「工具链」，不是「8 Pro 的事实」。

为什么值得先跑：真机采集要插线、开选项、重启蓝牙、反复配对，一轮 5~10 分钟。如果解析器有 bug，你会把「代码坏了」误判成「抓包没拿到」，然后去改一个本来正确的采集流程。

一键版（11 项逐条判 PASS/FAIL，一个命令给结论）：

```powershell
cd D:\小米耳机\tools\btlog
.\selftest.ps1          # 全 PASS 再动手抓真机
.\selftest.ps1 -KeepDemo
```

| 命令 | 在验什么 | 该看到什么 |
|---|---|---|
| `make_demo_capture.py` | 按真机层次造一份假抓包：HCI ACL → L2CAP(PSM 3) → RFCOMM(UIH) → `FE DC BA` 帧，还塞了一条 300B 跨分片大包和一条 BLE ATT 噪声 | `wrote demo_btsnoop_hci.log`，约 1.2 KB |
| `parse_btlog.py` | btsnoop 读取、L2CAP 重组、RFCOMM 流上切帧、opcode 名字表 | `psm=0x0003`、6 条控制帧、`len=300` 的一条完整、`cid=0x0004` 的 ATT 不出现 |
| `verify_auth.py` | 「从抓包里取 0x50/0x51 → 复算 → 比对」这条链路 | `[MATCH] payload[1:17]（refs 的切法）` |

两点必须分清：

- **真正的算法验证是 `python auth.py`**：它拿 4 组 challenge/response 和 `toolchain/verify/VectorMain.java` 的输出对齐。demo 上的 `[MATCH]` 只说明「取帧 + 复算 + 比对」的管道通，因为那份 response 本来就是同一份代码算出来的（自证）。
- demo 文件是**一次性假数据**，读懂就删，别拿它当「8 Pro 长这样」的证据。

---

## 1. 三层采集，选一层

| 层 | 手段 | 拿到什么 | 成本 | 适用 |
|---|---|---|---|---|
| **主机侧 HCI**（推荐） | 开发者选项 → 蓝牙 HCI 信息收集日志，`btsnoop_hci.log` | **明文** HCI + 明文 RFCOMM 载荷，含 SDP/L2CAP/RFCOMM/认证全流程 | 低，无需 root（取文件看 ROM） | 首选 |
| 应用层 | Frida / 重打包，hook `BluetoothSocket` 流 | App 实际 write/read 的字节，最干净 | 需 root 或 patchapk | 只关心业务帧时 |
| 空中 | nRF52 + nRF Sniffer / Ellisys | BLE 广播（配对 solicitation） | 中 | 只看广播；BR/EDR 控制面是密文，基本白抓 |

一句话：**要控制逻辑，抓主机侧；要广播/广播里的厂商字段，才抓空中。**

---

## 2. 手机侧：开开关 → 复现 → 取文件

### 2.1 打开抓包

UI：`设置 → 系统 → 开发者选项 → 启用蓝牙 HCI 信息收集日志`（HyperOS/MIUI 在 `设置 → 更多设置 → 开发者选项`）。
打开后**关一次蓝牙再打开**（协议栈要重启才读这个开关）。

命令行核对（本机 adb 位置：`C:\Users\AnemoVenti26\AppData\Local\Android\Sdk\platform-tools\adb.exe`，不在 PATH 里，用全路径或先加 PATH）：

```powershell
$adb = "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe"
& $adb devices -l
& $adb shell getprop persist.bluetooth.btsnooplogmode      # 期望 full
& $adb shell dumpsys bluetooth_manager | findstr /i snoop   # 看落盘路径与状态
```

`persist.bluetooth.btsnooplogmode` 是本机判断抓包是否开启的**常用**依据，但**不能当唯一判据**：有的 ROM（本次实测的 Redmi K60 / AOSP 16 就是）根本不写这个属性，值一直为空，而抓包其实在工作。

判断顺序应该是：

```powershell
# 1) 属性只是参考
& $adb shell getprop persist.bluetooth.btsnooplogmode

# 2) 有 root：直接看文件在不在、多大、几点更新（唯一可信）
& $adb shell "su 0 ls -l /data/misc/bluetooth/logs"

# 3) 没 root：bugreport 里翻（本机实测包含 FS/data/misc/bluetooth/logs/btsnoop_hci.log）
.\pull_btlog.ps1 -Tag probe
```

`setprop persist.*` 在普通机器上必然失败（没权限），只能靠开发者选项那个开关。

### 2.2 复现剧本（一次只做一件事，靠 `-Tag` 区分）

| 剧本 | 动作 | 想确认什么 |
|---|---|---|
| A 冷启动 | 系统设置里「忘记」耳机 → 开 App → 完整配对 | SDP 查服务、RFCOMM 建链、认证 `0x50/0x51`、初始配置全量拉取 |
| B 热连接 | 耳机在盒外 → App 点连接 | 复用认证还是重新握手；最小连接序列 |
| C 单功能 | 只切一次 ANC（关→开） | `0x08` 的 payload 编码（模式、强度） |
| D 单功能 | 只改一次 EQ 预设 | `0xF2` 的 TLV 里哪几个字节是 EQ |
| E 断开 | App 里断开 / 耳机回盒 | 谁先断、有没有告别帧 |

每个剧本单独跑一次、单独存目录，后面才能做字节级 diff。

### 2.3 取日志（一键）

```powershell
cd D:\小米耳机\tools\btlog
.\pull_btlog.ps1 -Tag anc-on
```

脚本做的事：找 adb → 校验抓包开关 → 等你复现 → 依次尝试 root 直取 `/data/misc/bluetooth/logs` 和 `adb bugreport` 解包 → 存到 `captures\<tag>\` 并写 `metadata.json` → 自动跑解析器生成 `decoded.txt`。

无 root 时的备选，按省事排序：

1. **换一台 AOSP/类原生系统手机**复现（bugreport 一定带 `btsnoop`）。很多定制 ROM 的 dumpstate 会剥掉 `/data/misc/bluetooth`。
2. 手机侧用能读 `/data/misc/bluetooth/logs` 的抓包 App（需 root 或 Shizuku 授权）。
3. 不动手机：**Linux + BlueZ** 直连耳机，`sudo btmon -w capture.btsnoop`（输出就是本仓库解析器的输入格式），期间用 `bluetoothctl` 配对连接。
4. Windows：外接 USB 蓝牙适配器 + **USBPcap**（Wireshark 安装时自带）抓 HCI over USB，在 Wireshark 里看 `bthci` / `btl2cap`。

---

## 2.4 本机实测记录（Redmi K60 / AOSP 16 / SukiSU）

环境：`23013RK75C`，`BP4A.251205.006`，`mondrian-user`，Android 16 (SDK 36)，无 MIUI 包（类原生 ROM），SukiSU Ultra 已装且 Shell(UID 2000) 已授权。

| 事项 | 实测结论 |
|---|---|
| 抓包开关 | 开发者选项「启用蓝牙 HCI 信息收集日志」选「已启用」后**确实在写**，文件 `/data/misc/bluetooth/logs/btsnoop_hci.log` 持续增长 |
| `persist.bluetooth.btsnooplogmode` | **一直为空**，`dumpsys` 里 `sSnoopLogSettingAtEnable = EMPTY` —— 这套 ROM 不用它，别拿它判断 |
| `adb root` | **会挂死**（无输出、不返回，5 秒超时后必须 kill）。脚本里已禁止调用 |
| root 取文件 | `adb shell "su 0 id"` → `uid=0`；`su -c` 不认。取日志用 `su 0 cp ... /data/local/tmp/` 再 `adb pull` |
| 目录权限 | `/data/misc/bluetooth` 是 0770 bluetooth:bluetooth，shell 不可遍历；文件本身 0666，但得先能进目录 |
| `bugreport` | **包含** `FS/data/misc/bluetooth/logs/btsnoop_hci.log` 与 `.last`（12.9 MB 的 zip 里就有），无 root 时可作兜底 |
| 日志轮转 | 重启蓝牙会轮转：当前 `btsnoop_hci.log`，旧的变 `btsnoop_hci.log.last` —— 两个都要取 |
| 控制 App | `com.mi.earphone`（小米耳机 v1.39.0）。按 `earbud/headset/bud/xiaomi` 搜包名搜不到，要搜 `com.mi` |
| 耳机 | `REDMI Buds 8 Pro`（日志里 `RemoteNameReqComplete` 能直接读到名字） |

对应的一行命令：

```powershell
# 只看状态（不采集，秒回）
.\pull_btlog.ps1 -StatusOnly

# 采集：耳机出盒上电、App 里点连接之后
.\pull_btlog.ps1 -Tag A-pair -NoPrompt

# 已经用 MT 管理器复制到 sdcard 的情况
.\pull_btlog.ps1 -FromSdcard /sdcard/Download/btsnoop_hci.log -Tag A-pair
```

---

## 3. Wireshark 人工复核

Wireshark 能直接打开 `btsnoop_hci.log`（文件类型 Btsnoop）。常用的几条过滤器：

```
btsdp                                   # SDP 查询：找 UUID 0xFD2D 的服务记录，确认用的是哪个 RFCOMM 通道
btl2cap.psm == 0x0003                   # L2CAP 上的 RFCOMM 建链
btrfcomm                                # RFCOMM 帧（SABM/UA/UIH），看 DLCI
frame contains fe:dc:ba                 # 直接筛小米控制帧，最快的一条
btl2cap.cid == 0x0040                   # 只看那一条动态通道（号以你日志里实际为准）
btatt                                   # 对比用：如果控制流量都在 ATT 上，说明这代改了 GATT
```

导出给文本分析：`File → Export Packet Dissections → As Plain Text`（勾 Selected packets only）。

---

## 4. 本仓库工具

| 文件 | 作用 |
|---|---|
| `pull_btlog.ps1` | 一键采集 + 解析（Windows） |
| `btsnoop.py` | btsnoop 读取 → HCI 重组 → L2CAP 分流 → RFCOMM 流上扫 `FE DC BA` 帧 |
| `parse_btlog.py` | 人读时序 / `--json` / `--explore` 聚类未知 opcode / `--opcode 0x50` 过滤 |
| `verify_auth.py` | 用抓到的 `0x50/0x51` 验证算法是否仍是 SAFER+ 变体 |
| `analyze.py` | 把控制帧读成功能表：方向/cid、收发统计、配置 id 与取值、ANC 模式、内嵌字符串 |
| `redmi-buds-8-pro.md` | **实测还原的 8 Pro 连接逻辑**（时序、认证、TLV、配置 id 表、与 5 Pro 的差异） |
| `auth.py` | SAFER+ 8 轮实现（与 `toolchain/verify/VectorMain.java` 对齐） |
| `make_demo_capture.py` | 造一份合成 btsnoop，验工具链不用等真机 |
| `selftest.ps1` | 一键自检（11 项 PASS/FAIL），抓真机前先跑 |
| `..\frida\rfcomm_trace.js` | 应用层旁路（可选，需 root） |

自测三连（不需要耳机，先确认工具链是通的）：

```powershell
cd D:\小米耳机\tools\btlog
python make_demo_capture.py demo_btsnoop_hci.log      # 造样本
python parse_btlog.py demo_btsnoop_hci.log            # 应看到 AUTH_CHALLENGE -> AUTH_CONFIRM ...
python verify_auth.py demo_btsnoop_hci.log            # 应打印 [MATCH]
```

真机日志到手后：

```powershell
python parse_btlog.py captures\anc-on\btsnoop_hci.log
python parse_btlog.py captures\anc-on\btsnoop_hci.log --explore
python verify_auth.py  captures\A-pair\btsnoop_hci.log
```

`--explore` 的输出是「啃未知机型」的主视图：每种 `(type, opcode, payload 长度)` 一行，带出现次数、首帧时间和样本字节。把它和 A/C/D 三个剧本的日志并排看，就能定位哪个 opcode 对应哪个功能。

---

## 5. 判读：把日志读成「连接逻辑」

一条完整连接按顺序应该长这样（5 Pro 的实现里是这样，8 Pro 若沿用则一致）：

| 阶段 | 日志里的特征 | 对应实现 |
|---|---|---|
| ① 发现/配对 | HCI `ConnectionComplete`(BR/EDR)、`SimplePairingComplete`、`RemoteNameReqComplete` 拿到 `Redmi Buds ...` | 系统层 |
| ② 查服务 | `btsdp` 里有 Attribute 请求/响应，出现 UUID `0000fd2d` | `UUID_DEVICE_CTRL` |
| ③ 建通道 | `btl2cap.psm == 0x0003` → Connection Request/Response；随后 RFCOMM `SABM`/`UA`（DLCI 0 及数据 DLCI） | `BtClassicIoThread` + `getUuidToConnect()` |
| ④ 认证 | `FE DC BA C4 50 ...` （`0x01`+16B challenge）→ `FE DC BA 04 51 ...`（16B response） | `encodeStartAuthentication()` / `Authentication` |
| ⑤ 拉配置 | `0x02 GET_DEVICE_INFO`、`0xF3 GET_CONFIG`、`0xC7 0xF4 NOTIFY_CONFIG` 连续出现 | 初始化完成后批量读 |
| ⑥ 稳态 | 只有 `0x0E REPORT_STATUS`、`0xF4` 这类通知，和主动操作时的 `0xF2 SET_CONFIG` / `0x08 ANC` | 事件驱动 |

判读技巧：
- 先 `--cid` 过滤出控制通道，`--explore` 看聚类，再按时间顺序重排读一遍，就是完整状态机。
- 一帧的长度 `len` 一定要和实际一致，否则说明中间丢了 L2CAP 分片（抓包被截断/`filtered` 模式），重新抓。
- `seq` 单调递增，是丢包检测的好指标；同一 `seq` 的重发说明 App 在重试。

---

## 6. A/B 实验矩阵

每次只改一个变量，比较同一 opcode 前后的 payload 差异：

| 变量 | 固定部分 | 变的部分 | 结论 |
|---|---|---|---|
| ANC 关 / 开 | type/opcode/前 2 字节 | 之后 1-2 字节 | ANC 模式字段偏移 |
| ANC 强度 1/2/3 | 同上 | 强度字节 | 强度枚举值 |
| EQ 预设 0..N | `0xF2` 里的 TLV 头 | TLV value | EQ 字段偏移 |
| 双设备连接 开/关 | — | `0xF2` 某个 TLV | 功能开关 id |
| 入耳检测 开/关 | — | 同上 | 同上 |
| 左/右耳单击换功能 | — | 手势 TLV | 手势表结构 |

做两轮就能把 `0xF2 SET_CONFIG` 的 TLV 结构（id + len + value）摸出来，剩下的就是查表。

---

## 7. 如果 8 Pro 换了协议

判定条件（满足任意一条就要改方向）：

- 日志里**没有** `0000fd2d` 的 SDP 记录，也没有 `FE DC BA`；
- 控制流量出现在 `btatt`（GATT 上），或全是 `0xFEE0/0xFE95/0xFD2D` 之外的自定义 UUID；
- 有 `FE DC BA` 但 `opcode` 全落在未知区（`parse_btlog.py --explore` 里显示 `0x..`）。

应对：

1. 用 `--explore` 把未知 opcode 全列出来，按剧本标注功能；
2. 写一个 `labels.json` 覆盖名字表，迭代：

```json
{
  "opcodes": { "0x0A": "SET_SPATIAL_AUDIO", "0x33": "GET_FIRMWARE" },
  "types":   { "0xC8": "EARBUDS_EVENT" }
}
```

```powershell
python parse_btlog.py captures\A-pair\btsnoop_hci.log --labels labels.json --explore
```

3. 若是 GATT：`adb shell dumpsys bluetooth_manager` 里能看到 GATT 服务缓存，配合 `btatt` 日志直接读 handle→UUID→value，不再需要 RFCOMM 那套。

---

## 8. 认证：为什么能离线复算

`refs/.../Authentication.java` 的 `computeChallengeResponse(challenge)` 把 **challenge 自身**当初值喂进 key schedule，然后加密固定串 `SEQ = 1122 3333 2211 1122 3333 2211 1122 3333`。也就是说 response 是 challenge 的确定性函数，没有设备密钥参与。

已对齐的向量（`python auth.py` 会打印）：

```
000102030405060708090a0b0c0d0e0f -> 8713913c41434e091cad794a1b5d95c4
ffffffffffffffffffffffffffffffff -> f26249f9a7bc42731feb945fd9e8d06f
11a1b2c3d4e5f60718293a4b5c6d7e8f -> 8909cd5ba83754455bba4d034a2bee5b
deadbeefcafebabe0123456789abcdef -> 73df5267d07f701f90f4eae06810046e
```

所以拿到 8 Pro 的第一条 `0x50/0x51`，跑 `verify_auth.py`：
- `[MATCH]` → 认证逻辑可直接复用，`MiBudsControl` 里照抄即可；
- `[MISMATCH]` → 算法或初始向量变了，把 `auth.py` 的 `SEQ` / `PATTERN` / 轮数当参数扫一遍（4 组已知向量当回归测试），通常能定位改的是哪一处。

---

## 9. 常见坑

| 现象 | 原因 | 处理 |
|---|---|---|
| `btsnoop_hci.log` 很小或不存在 | 开关没生效 / 没重启蓝牙 | 关开蓝牙，再看 `persist.bluetooth.btsnooplogmode` |
| bugreport 里没有 btsnoop | ROM 的 dumpstate 剥了 `/data/misc/bluetooth` | 换 AOSP 机器 / root / Linux + btmon |
| 日志很大（几百 MB） | 长时间开着开关 | `adb shell rm /data/misc/bluetooth/logs/btsnoop_hci.log` 后重新复现，只抓 30 秒 |
| 只有 `btatt` 没有 `btrfcomm` | 这代走 GATT，或你看的不是耳机那条链路 | 先按 BD_ADDR 过滤设备 |
| 帧切不开 / `len` 对不上 | 抓包被截断（`filtered` 模式、buffer 溢出） | 改 `full`，缩短采集时间 |
| 有两次 `0x50` 无 `0x51` | 认证失败重试 | 看 `0x0E REPORT_STATUS`，可能耳机侧拒绝 |
| 中文路径报错 | 某些工具不吃非 ASCII 路径 | 用 `D:\mi-buds` 之类的纯 ASCII 目录放抓包 |
