# Clean-room 审计（实测）

> 历史文档：本报告针对 2026-12-02 19:20 之前的代码，结论（尚不能 MIT）已被 [检查报告](92-检查报告.md) 取代。

审计时间：2026-12-02 · 方法：token 5-gram 重合率 + 标识符重合率，对照上游 Java 原文
（本次临时下载到 `%TEMP%\gb-audit`，**不进工作区**；`refs/gadgetbridge/` 已被删除）。

## 0. 结论

| 层面 | 结论 |
|---|---|
| **语法层**（是否逐句复制） | ✅ 已独立：所有文件 5-gram 重合 ≤ 1.7%，重合项均为协议/算法词汇 |
| **严格意义的 clean room** | ❌ 尚未成立：①实现者此前的实现读过上游源码（access 污染）；②`Buds8ProCodec.kt` 结构仍贴近上游；③`NOTICE` 仍写着 AGPL |
| **是否可立即改 MIT** | ❌ 不建议：先把第 3 节三件事做完 |

## 1. 实测数据

| 我们的文件 | 对照上游 | 5-gram 重合 | 标识符重合 | 判定 |
|---|---|---|---|---|
| `protocol/BudsFrame.kt` | `Message.java` | **0.4%** | 11% | 独立表达（`MessageType`/`fromCode`/`isRequest` 是协议词汇） |
| `protocol/BudsFrame.kt` | `MessageType.java` / `Opcode.java` | 0.1% | 4% | 同上 |
| `protocol/SaferAuth.kt` | `Authentication.java` | **1.7%** | 18% | 独立表达（`keySchedule`/`register`/`plaintext` 是算法词汇） |
| `protocol/SaferAuth.kt` | `AuthData.java` | **7.0%** | 4% | 仅"常量表和 SEQ"重合 |
| `protocol/Buds8ProCodec.kt` | `RedmiBuds5ProProtocol.java` | 0.5% | 22% | 词表相同、**命令组织仍近上游 → 待重写** |
| `session/BudsSession.kt` | 同上 | 0.3% | 18% | 独立（状态机自研） |
| `transport/BudsLink.kt` | `BtClassicIoThread.java` | 1.1% | 23% | 独立（`BluetoothSocket` 等为系统 API 名） |
| `tools/btlog/*.py` | 上游 Java | ≤ 0.2%（`auth.py` 0.7%，因常量表） | — | 研究脚本，不进 APK；`auth.py` 含同一常量表 |

判读：5-gram 重合率反映"句子级复制"。协议实现的最低重合项是常量表（7%），因为 16×16 线性层
矩阵与 16 字节 SEQ 是逐字节相同的——这是互操作必需的事实，不是可替换的表达。

## 2. 逐项风险

| 项 | 风险 | 说明 |
|---|---|---|
| `SaferAuth` 的线性矩阵 / SEQ | 🟡 低 | 属 SAFER+ 公开算法定义；已用 4 组参考向量 + 2 组真机向量验证。建议注释写明"源自算法规范"，不要写"抄自某某实现" |
| `Buds8ProCodec` 的命令方法集合与解析顺序 | 🟠 中 | 逐句未复制，但"每个命令一个方法 + 固定解析顺序"的组织方式来自上游习惯；要 MIT，建议按 docs/70 改成数据驱动 |
| `BudsSession` / `BudsLink` | 🟢 低 | 自研结构，指标支持 |
| `tools/btlog/auth.py` | 🟡 低 | 仓库内研究工具，不随 APK；若公开仓库并声明 MIT，需在 LICENSE 范围里排除 `tools/`，或重写该脚本 |
| 文档 `docs/10`、`docs/70` | 🟢 无 | 引用与事实描述，不构成代码复制 |

## 3. 让 MIT 站得住的三件事

1. **重写 `Buds8ProCodec.kt`**（唯一结构仍近上游的文件）
   - 命令构造：`Map<Int, ConfigCodec>` 数据驱动
   - 解析：`TlvCursor` 游标，替代"先 parse 成 List 再按下标取"
   - 验收：`Buds8ProCodecTest` 16 条保持绿
2. **补一次"未接触者"复核**
   - 让没有读过 Gadgetbridge 的人（人或模型）只看 `docs/10` + 抓包，复述一遍握手/配置语义，
     再对照我们的实现；差异只有"事实层"才算通过。
   - 做不到时，至少在仓库保留时间线（何时读过上游、何时重写、重写时用了哪些输入），
     这属于"尽力而为"的证据链，不等于 clean-room 证明。
3. **许可证落地**
   - 根目录 `LICENSE` = MIT（仅覆盖 `app/`、`tools/` 中自研部分）
   - `NOTICE` 删掉 AGPL 段落，改为"协议实现为独立实现；输入 = 抓包 + RE 报告 + SAFER+ 公开规范"
   - `docs/60-许可证审计.md` 同步更新

## 4. 时间线（证据链，建议保留）

1. 第一版协议层按 Gadgetbridge 移植（当时目标是"能用"，`refs/gadgetbridge/` 存了 19 个上游文件）。
2. 目标改为 MIT 后，删除 `refs/gadgetbridge/`，帧层与 SAFER+ 重写为独立表达（本轮）。
3. 上游源码仅在审计时临时下载到 `%TEMP%`，未进入工作区。
4. 剩余：`Buds8ProCodec.kt` 重写 + 未接触者复核 + LICENSE/NOTICE。
