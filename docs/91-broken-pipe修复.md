# Broken pipe 重试修复

日期：2026-12-02；接续 clean room 工程验收后的实机问题。

## 已确认的原因

`artifacts/clean-room/broken-pipe-initial.log` 显示：

- 20:00:26 通道先报 `bt socket closed, read return: -1`。
- 20:01:24、20:01:50 点击刷新/重试仍只发送 `F3` 查询，随后报 `Broken pipe`。
- 期间没有建立新 socket，也没有 `50/51` 握手。

这是应用自身清理和重试路径的缺陷：Repository 将 link 置空，却没有撤销 session 的发送 sink，
transport 也保留了已经失效的 output。系统 ACL 仍在线时，Watcher 的去重集合不会再次通知接管。
刷新按钮原来只调用 `session.refreshConfigs()`，因此继续向旧流写入。
不能把这个缺陷归因于原厂 App 是否在前台运行。

## 修改

- 新增纯 Kotlin `transport/BudsStream.kt`，统一 EOF、写入异常和主动关闭的处理。
  断流先撤销写入资格并释放 socket，再通知上层；只通知一次，重复发送不再触碰旧输出流。
- `BudsLink` 使用这一流对象；主动关闭不再触发旧读循环的正常 EOF 通知。
  正在连接的候选 socket 也交由 link 持有，取消时可以关闭。
- Repository 在失败时立即解除 session sink、关闭 link；系统目标仍连接时按 1.5、3、4.5 秒退避重试，最多 3 次。
- 未就绪时，刷新/重试会创建新 socket 并重新握手；已就绪时才直接发送配置查询。
- 所有连接回调带 generation 检查；旧 socket 的消息、失败和延迟连接完成不会修改新会话。
  真正的系统断连会取消待执行重试和正在打开的连接，不主动配对或建立音频连接。

## 验证

- 全部 **79 条单元测试通过**，其中新增 5 条流生命周期测试覆盖 EOF 后发送、Broken pipe 后重复发送、
  主动关闭后的延迟回调、新旧流隔离及数据/EOF 顺序。
- `:app:assembleDebug` 成功，修复包已安装到 `1dae3dce`。
- 真机 `artifacts/clean-room/retry-live.log` 显示：20:06:19 发生真实通道读失败，
  20:06:20 触发第 1 次自动重连，创建新 RFCOMM socket，随后完成新的 `50/51` 双向握手、设备信息及配置查询。
- `retry-before.xml`、`retry-remote-close.xml`、`retry-after.xml` 均已保存。
  自动恢复先于手动点击完成，该次手动点击实际走的是已连接配置刷新路径；不将其声称为手动失败重连的实机覆盖。
- 最终包 SHA-256 与测试明细见 `artifacts/clean-room/verification.json`；构建日志见同目录 `build.log`。

原厂 App 的后台进程可能在没有前台界面时存在；测试过程中也确实观察到过。
本次修复独立解决失效输出流及无效重试问题，不修改原厂 App 的启用状态、数据或权限。
