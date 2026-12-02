# 小米耳机控制 / MiBuds Control

Android 端的 REDMI Buds 8 Pro 控制器。协议依据实机抓包与 RE 报告独立实现，
界面按 Material 3 Expressive（MD3）规范实现。

```
app/src/main/java/dev/mibuds/control/
  protocol/             成帧、SAFER+ 鉴权、8 Pro 编解码（纯 Kotlin，可单测）
  session/              握手状态机 + 推送回执 + 交互约束
  transport/            RFCOMM 通道
  data/                 状态模型与仓库
  service/              前台服务（connectedDevice）
  ui/                   Compose MD3 界面
docs/                   协议档案、架构、工具链偏差、UI 合规、8 Pro 实现映射
refs/                   本机设计调研资料（不参与构建，不随项目分发）
tools/btlog/            真机 HCI 抓包 + 解析 + SAFER+ 复算（selftest 11 项全 PASS）
toolchain/              本地 JDK 21 与 Gradle 9.9.1（不随仓库分发）
```

协议逆向报告与抓包日志属于内部资料，不随仓库分发；仓库内文档对它们的引用仅作来源标注。

## 已实现

- 连接：已配对设备 → RFCOMM(SPP, `0000fd2d`) → 双向 SAFER+ 握手 → 设备信息/运行信息/批量读配置
- 环境声：模式（关闭/降噪/通透）、**0..19 连续降噪档位**、通透档位、智能降噪（锁定手动档位）、通勤场景
- 音效：自适应听感、音效模式（`0x36`）
- 状态：三路电量、佩戴/盒盖 5 位掩码、双耳 MAC、产品串
- 约束：每条推送回空 RESPONSE、状态只以通知为准、场景期间拒发模式、档位只在降噪模式可信
- 未解项：原始字节只读保留（`extraConfigs`），不伪造语义

## 构建

```powershell
$env:JAVA_HOME='D:\小米耳机\toolchain\jdk21'
.\gradlew.bat :app:assembleDebug
.\gradlew.bat :app:testDebugUnitTest
```

## 许可

原创代码使用 [MIT](LICENSE)，第三方依赖按各自许可证使用，见 [NOTICE](NOTICE)。
后端替换来源与验证见 [clean room 验收](docs/90-clean-room验收.md)。
本机工具链和调研资料不随项目分发；业主提供 logo 的授权尚待补充。
