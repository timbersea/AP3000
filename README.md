# 以前你要懂TCP，会 Netty,才能写，现在交给AI就行了，比人快，比人便宜，这一版代码是deepseek写的，我之前的人工写的在develop分支上
# AP3000 通信协议服务器（第二版设备协议 + 第三版主机协议）

依据工作区中的两份文档实现：

- [第3版——主机-服务器通信协议.pdf](doc/第3版——主机-服务器通信协议.pdf)
- [AP3000第二版-设备与服务器通信协议.pdf](doc/AP3000第二版-设备与服务器通信协议.pdf)

技术栈：

- Java 17
- Maven
- Netty `4.2.22.Final`
- Logback `1.5.20`

同一个 TCP 服务端同时处理第三版主机协议和第二版设备协议，两种协议共用一套 DNY 帧编解码器。

## 帧结构对比结论

两份文档的帧基础结构完全一致，因此没有创建 `AP300-NEW` 目录，而是在现有工程上扩展：

| 项目 | 第三版（主机-服务器） | 第二版（设备-服务器） |
| --- | --- | --- |
| 包头 | `DNY`，3 字节 | `DNY`，3 字节 |
| 长度 | 2 字节小端，物理 ID+消息 ID+命令+数据+校验和 | 相同 |
| 物理 ID | 4 字节 | 4 字节 |
| 消息 ID | 2 字节 | 2 字节 |
| 命令 | 1 字节 | 1 字节 |
| 数据 | n 字节 | n 字节 |
| 校验和 | 2 字节小端，从包头到数据的无符号累加 | 相同 |
| 字节序 | 默认小端 | 默认小端 |
| 超时/重发 | 默认 15 秒、最多重发 1 次 | 相同 |
| 粘包/拆包 | 需要处理 | 相同 |
| 服务器发送间隔 | 同一设备命令间至少 0.5 秒 | 相同 |
| 通讯模块接入 | 发送 ICCID，空闲发送 `link` | 相同 |

两版的区别在命令集合和物理 ID 含义，而不在帧结构：

- 第三版物理 ID 是主机/设备的物理 ID，文档示例的字面值按小端解析为 `0x09D62684`。
- 第二版物理 ID 有额外编码规则：数值最高字节是设备识别码，低 3 字节是设备编号。例如二维码 `40aace04` 对应大端 `04ceaa40`
  ，即识别码 `0x04`、设备编号 `0xCEAA40`（十进制 13544000）。
- 两版命令码不重叠，因此可共享同一个 DNY 解码器和同一个 TCP 端口。

## 物理 ID 解码、设备编号与主动控制入口

### 物理 ID 解码

新增 `DeviceIdentity`，按第二版注 8 解释物理 ID：

- 物理 ID 的 4 个字节在帧内按小端传输；
- 转成大端数值后，最高字节是识别码，低 3 字节是 24 位设备编号；
- 二维码内容就是这 4 个物理 ID 字节的小端十六进制文本。

文档示例：

```text
二维码内容 40aace04
物理 ID   0x04CEAA40
识别码    0x04（双路插座）
设备编号  13544000
```

`DeviceIdentity` 同时支持从物理 ID 数值和二维码十六进制文本解析：

```java
DeviceIdentity identity = DeviceIdentity.fromPhysicalId(0x04AB373BL);
// identificationCode=0x04, label=双路插座, deviceNumber=11220795, qrCodeHex=3B37AB04

DeviceIdentity same = DeviceIdentity.fromQrCodeHex("40aace04");
// physicalId=0x04CEAA40, 识别码=0x04, 设备编号=13544000
```

服务端在首次识别一个连接的物理 ID 时打印日志，并在物理 ID 变化时再次打印：

```text
设备身份: 物理 ID=0x4ab373b, 识别码=0x04(双路插座), 设备编号=11220795, 二维码内容=3B37AB04
```

除此之外，连接断开、心跳、刷卡、结算、主动命令超时重发、升级、心跳超时等设备相关日志也都会同时输出 `物理 ID` 和 `设备编号`。

### 控制入口解耦

主动控制 API 已从 `ProtocolServer` 移出，`ProtocolServer` 现在只负责 Netty 生命周期、监听、连接管理和诊断，控制入口通过
`server.control()` 提供：

- `DeviceControlService`：解析目标设备；
- `DeviceControl`：面向单个已连接设备的命令入口。

```java
DeviceControl device = server.control().byPhysicalId(0x04AB373BL);
device.resetDevice();

// 按二维码下方的十进制设备编号
DeviceControl byNumber = server.control().byDeviceNumber(11220795);
byNumber.setWorkMode(1);

// 设备编号可能被不同识别码复用，冲突时用识别码精确定位
DeviceControl typed = server.control().byDeviceNumber(11220795, 0x04);

// 第三版主机 0x09D62684：设备编号 14034564，识别码 0x09
DeviceControl host = server.control().byDeviceNumber(14_034_564, 0x09);
host.rebootHost();
```

设备编号只有 24 位，不同识别码可能使用相同编号。`byDeviceNumber(int)` 遇到多个候选时会抛出 `IllegalStateException`，此时应使用
`byDeviceNumber(deviceNumber, identificationCode)`。`findAllByDeviceNumber(int)` 可用于查看候选连接。

这样拆分的理由：

- `ProtocolServer` 专注网络服务器生命周期，不再堆积三十多个业务控制方法；
- `DeviceControl` 是一个“某台已连接设备”的句柄，按物理 ID 和按设备编号最终都得到同一个操作接口；
- 同一套控制方法不必为物理 ID 和设备编号各复制一遍；
- 控制逻辑可以与服务器启动/关闭分开测试和演进。

原有的 `server.rebootHost(...)`、`server.setNetwork(...)`、`server.charge(...)` 等便捷委托方法已移除，统一改用
`server.control()` 返回的 `DeviceControl`。`ProtocolServer#findSession` 仍保留，仅作为只读诊断入口。

## 心跳超时与连接保活

服务端现在为每个连接维护独立的心跳截止时间，超时后主动关闭连接。规则如下：

- **`link` 算设备心跳**，收到后立即刷新心跳截止时间。
- 第三版 `0x11`、`0x17`，第二版 `0x01`、`0x20`、`0x21`、`0x06`、`0x41` 算心跳/保活。
- 升级过程的 `0x05`、`0x15`、`0xFA`、`0xF9`、`0xE0`、`0xE1`、`0xE2`、`0xF8` 报文也算保活。
- 普通的时间同步请求、控制应答等不会被当作心跳，不会延长心跳截止时间。
- 尚未识别协议版本时按第二版较短的阈值处理；收到 `0x11`/`0x17` 后切换到第三版阈值。

默认阈值来自文档：

| 配置 | 默认值 | 含义 |
| --- | --- | --- |
| `secondEditionHeartbeatInterval` | 3 分钟 | 第二版心跳周期 |
| `thirdEditionHeartbeatInterval` | 30 分钟 | 第三版心跳周期 |
| `heartbeatMissed` | 2 | 允许错过的周期数 |
| `heartbeatGrace` | 30 秒 | 宽限期 |

超时时间公式为 `心跳周期 × 允许错过次数 + 宽限期`，默认即第二版约 6 分 30 秒、第三版约 60 分 30 秒。第二版收到 `0x83`
的成功应答或 `0x90` 的查询结果后，会用其中的 `heartbeatInterval` 动态更新心跳周期。

```java
ProtocolServerConfig config = ProtocolServerConfig.builder()
        .secondEditionHeartbeatInterval(Duration.ofMinutes(3))
        .thirdEditionHeartbeatInterval(Duration.ofMinutes(30))
        .heartbeatMissed(2)
        .heartbeatGrace(Duration.ofSeconds(30))
        .build();
```

超时会话会标记为心跳超时、记录日志、关闭 TCP 通道，并由连接关闭流程让未完成的命令 Future
和升级流程失败。实现位于 [DeviceSession.java](src/main/java/com/ap3000/protocol/server/DeviceSession.java) 的
`markHeartbeat`、`markLinkHeartbeat`、`setSecondEditionHeartbeatInterval` 和 `onHeartbeatTimeout`。

## 快速开始

```bash
mvn clean test
mvn clean package
java -jar target/ap3000-protocol-server-1.0.0.jar --port 8888
```

带第三版固件与 FSK 配置运行：

```bash
java -jar target/ap3000-protocol-server-1.0.0.jar \
  --port 8888 \
  --firmware ./firmware/host.bin \
  --fsk-frequency 470 \
  --fsk-sub-ids 1001,1002,1003
```

命令行参数：

| 参数 | 说明 |
| --- | --- |
| `--port` | TCP 监听端口，默认 `8888` |
| `--firmware` | 第三版 0xFA / 0xF9 升级使用的固件文件 |
| `--fsk-frequency` | 0x3B 请求时通过 0x3A 下发的主机频率（MHz） |
| `--fsk-sub-ids` | 0x3A 携带的分机物理 ID，逗号分隔的十进制无符号 32 位值 |
| `--help` | 显示帮助 |

第二版 E0/E1/E2/F8 升级、刷卡授权和主动控制指令通过 `server.control()` 返回的 Java API 接入，见下文。

默认日志同时输出到控制台和 `logs/ap3000-protocol.log`（按天、按大小滚动，UTF-8）。

## 第三版：主机-服务器协议

### 连接接入

通讯模块连接后发送 ASCII ICCID（文档为 20 位）和固定字符串 `link`。服务端对应答规则如下：

- ICCID 与 `link` 都不回包，只更新会话状态；
- ASCII 文本、二进制 DNY 帧可以在同一个 TCP 段中任意混排；
- 解码器优先识别 `DNY` 帧，并处理帧被拆分到多个 TCP 段的情况。

### DNY 帧示例

```text
主机请求服务器时间：
44 4E 59 09 00 84 26 D6 09 05 00 12 94 02

服务器应答（时间戳 1604934878，2020-11-09 23:14:38 北京时间）：
44 4E 59 0D 00 84 26 D6 09 05 00 12 DE 5C A9 5F DA 04
```

`0x34` 文档示例也已逐字节验证：

```text
44 4E 59 3B 00 70 08 BE 76 00 00 34 B8 22 03 01
62 61 69 64 75 2E 63 6F 6D 00 ...（补零到 46 字节地址字段）
56 07
```

### 第三版指令覆盖

| 指令 | 方向 | 数据 | 实现行为 |
| --- | --- | --- | --- |
| `0x00` | 主机 ↔ 分机 | 485 内部轮询 | 文档说明不发给服务器，服务端忽略 |
| `0x11` | 主机 → 服务器 | 32B（示例）或 71B（完整表） | 解析并保存；不应答 |
| `0x12` | 主机 → 服务器 | 0B | 返回 4B 小端 Unix 时间戳；使用请求的消息 ID |
| `0x15` | 主机 → 服务器 | 0B | 回复 `0x15 + 1B 结果`；固件可用时启动 F9 升级 |
| `0x17` | 主机 → 服务器 | 23B | 解析全部状态字段；不应答 |
| `0x31` | 服务器 → 主机 | 0B | API `rebootHost` |
| `0x32` | 服务器 → 主机 | 0B | API `rebootCommunicationModule` |
| `0x33` | 服务器 → 主机 | 0B | API `clearUpgradeData`；兼容 0x32 应答笔误 |
| `0x34` | 服务器 → 主机 | 50B | API `setNetwork` |
| `0x35` | 主机 → 服务器 | `1 + 8N` | 解析分机类型/版本；不应答 |
| `0x3A` | 服务器 → 主机 | `6 + 4N` | API `setFskHostConfig`；也响应 0x3B |
| `0x3B` | 主机 → 服务器 | 2B | 请求后通过 0x3A 下发 FSK 配置 |
| `0xF9` | 服务器 → 主机 | `4 + 256` | 老版本升级数据包 |
| `0xFA` | 双向 | 触发 0B；数据 `4 + 200`；应答 3B | 新版本升级 |

### 第三版主动 API

```java
ProtocolServer server = new ProtocolServer(config, firmwareProvider, fskConfigProvider).start();

DeviceControl host = server.control().byPhysicalId(physicalId);
CompletableFuture<CommandAck> reboot = host.rebootHost();
CompletableFuture<CommandAck> rebootModule = host.rebootCommunicationModule();
CompletableFuture<CommandAck> clearData = host.clearUpgradeData();
CompletableFuture<CommandAck> network = host.setNetwork(
        new NetworkConfig(8888, 3, true, "baidu.com"));
CompletableFuture<CommandAck> fsk = host.setFskHostConfig(
        new FskHostConfig(470, List.of(1001L, 1002L)));
CompletableFuture<Void> upgrade = host.triggerFirmwareUpgrade();
```

默认 15 秒无应答后用相同消息 ID 重发一次；同一设备收到的服务器命令之间默认间隔 500ms。

### 第三版固件升级

- `0xFA`：服务端先发触发命令，收到主机 `0xFA + 结果 + 0000` 后从第 1 包开始发 200 字节包；每包 30 秒超时，默认最多重发 3 次。
- `0xF9`：主机发 `0x15` 后服务端启动，256 字节包，默认最多重发 2 次。
- 最后一包不足固定长度时默认补 `0xFF`。

## 第二版：设备-服务器协议

### 第二版上传解析

| 指令 | 数据长度 | 服务端行为 |
| --- | --- | --- |
| `0x01` | `9 + 5n` 或 `10 + 5n` | 解析旧版心跳（端口状态、当前功率、峰值功率等），应答 1 字节 |
| `0x02` | 8 或 12 | 解析刷卡请求，通过 `CardSwipeHandler` 生成授权结果并回 11 字节响应 |
| `0x03` | 31、35 或 37 | 解析结算信息，应答 1 字节 |
| `0x04` | 24 | 解析订单确认，回 `端口号 + 结果` |
| `0x05` | 0 | 设备请求 F8 升级；重启/启动 F8 流程，无单独应答 |
| `0x06` | 41、45 或 47 | 解析功率心跳；不应答 |
| `0x09` | — | 分机内部测试，文档说明不发给服务器，忽略 |
| `0x0A` | — | 分机内部设置地址，文档说明不发给服务器，忽略 |
| `0x20` | 8 或 10 | 解析注册包，应答 1 字节 |
| `0x21` | `5 + n` | 解析新版心跳，应答 1 字节 |
| `0x22` | 0 | 回 4 字节服务器时间戳 |
| `0x41` | 9 | 解析充电柜心跳；不应答 |
| `0x42` | 1 | 解析报警类型；不应答 |
| `0x43` | 29 | 解析充电完成通知；不应答 |
| `0x44` | 18 | 解析端口推送；不应答 |
| `0xE0` / `0xE1` / `0xE2` / `0xF8` | 3 | 升级应答（结果 + 当前包） |

解析结果保存在 `DeviceSession` 的 `lastXxx` 字段中，例如 `lastDeviceHeartbeat01()`、`lastSettlement03()`、
`lastPowerHeartbeat06()`。卡片 ID 按 4 字节小端保存为无符号 `long`；16 字节订单编号使用 `OrderNumber`，可通过原始字节或十六进制构造。

02 指令的业务数据（账户状态、费率、余额/有效期）无法从协议本身推断，因此必须通过业务回调配置：

```java
CardSwipeHandler cardHandler = (session, swipe) ->
        new CardSwipeResponse(swipe.cardId(), 0, 2, 12345, swipe.port());

ProtocolServer server = new ProtocolServer(config,
        firmwareProvider, fskConfigProvider, cardHandler,
        SecondEditionFirmwareProvider.empty()).start();
```

没有配置时会使用安全默认策略：`accountStatus = 1`（未注册卡），余额 0，不会在无授权的情况下允许充电。

### 第二版服务器下发

| 指令                       | 数据 | `DeviceControl` API |
|--------------------------| --- | --- |
| `0x81` 查询联网状态            | 0 | `queryDeviceStatus`，设备随后主动发 0x20/0x01/0x21 |
| `0x82` 开始/停止充电           | 34 或 36 | `charge`，应答 20 字节 |
| `0x8A` 修改充电时长/电量         | 4 | `modifyCharge` |
| `0x83` 设置运行参数 1.1        | 11 | `setRuntimeParams11` |
| `0x84` 设置运行参数 1.2        | 23 | `setRuntimeParams12` |
| `0x85` 设置最大充电参数          | 4 | `setMaxChargeParams` |
| `0x86` 设置用户卡参数           | 13 | `setCardParams` |
| `0x87` 复位重启              | 0 | `resetDevice` |
| `0x88` 存储器清零             | 0 | `clearMemory` |
| `0x89` 播放语音（保留）          | `2 + N` | `playVoice` |
| `0x8B` 读 EEPROM          | 3 | `readEeprom`，应答最多 32B |
| `0x8C` 写 EEPROM          | `3 + x` | `writeEeprom` |
| `0x8D` 设置工作模式            | 1 | `setWorkMode` |
| `0x8E` 修改二维码地址           | 76 | `setQrCode` |
| `0x8F` 设置 TC 刷卡模式        | 1 | `setTcMode` |
| `0x90` 查询运行参数 1.1        | 0 | `queryRuntimeParams11` |
| `0x91` 查询运行参数 1.2        | 0 | `queryRuntimeParams12` |
| `0x92` 查询运行参数 2          | 0 | `queryRuntimeParams2`，返回原始字节 |
| `0x93` 查询用户卡参数           | 0 | `queryCardParams` |
| `0x94` 查询免费充电参数          | 0 | `queryFreeChargeParams`，返回原始字节 |
| `0x95` 临时二维码             | 200 | `sendTemporaryQr` |
| `0x96` 声光寻找设备            | 1 | `locateDevice` |
| `0x72` 充电柜停止但不开门         | 17 | `stopCabinetCharge`，应答包含订单编号 |
| `0xE0` / `0xE1` / `0xE2` | `4 + 200` | `startSecondEditionUpgrade` |
| `0xF8`                   | `4 + 256` | `startSecondEditionUpgrade` |

```java
DeviceControl device = server.control().byDeviceNumber(11_220_795);

ChargeCommand command = new ChargeCommand(
        0, 356, 1, 1, 0, orderNumber,
        28800, 5000, 1, 0, 0, 0, null, null);
CompletableFuture<ChargeCommandAck> charge = device.charge(command);

RuntimeParams11 params = RuntimeParams11.defaults();
CompletableFuture<CommandAck> setParams = device.setRuntimeParams11(params);

CompletableFuture<RuntimeParams11> current = device.queryRuntimeParams11();
CompletableFuture<EepromReadResponse8B> eeprom = device.readEeprom(0x1234, 16);
CompletableFuture<CommandAck> locate = device.locateDevice(5);
```

`ChargeCommand` 的 34 字节基础字段严格按 82 表格编码；表中注 17/18 提到“不判断用户拔出”和“强制带充满自停”，但没有给出字节长度，模型用两个可选的
`Integer` 承载，两者同时提供时追加到末尾形成 36 字节。

### 第二版固件升级

`E0/E1/E2`：

- 分包大小 200 字节，第 1 包直接启动，不需要第三版 0xFA 那样的触发握手。
- 主机回复 `命令 + 1B 结果 + 2B 当前包`。
- 30 秒无应答重发当前包，默认最多 3 次。
- 可选校验包追加为最后一包：8 字节头 `A1 A2 A3 A4 A5 A6 A7 A8`、4 字节固件字节累加和（小端）、1 字节设备类型、2 字节固件版本号，剩余补
  0，共 200 字节；总包数加 1。

`F8`：

- 分包大小 256 字节，默认最多重传 2 次。
- 设备发送 `0x05` 时从第 1 包重新开始。
- 设备也可以主动发送空数据的 `E0/E1/E2` 请求升级；可通过 `SecondEditionFirmwareProvider` 为其选择镜像。

```java
SecondEditionUpgradeSpec spec = SecondEditionUpgradeSpec.e0(
        new FirmwareImage("sub.bin", firmwareBytes), 0x21, 0x0102, true);
DeviceControl device = server.control().byPhysicalId(physicalId);
CompletableFuture<Void> upgrade = device.startSecondEditionUpgrade(spec);
```

`SecondEditionFirmwareProvider` 在设备主动请求升级且当前没有 API 启动的升级任务时使用；命令行默认未配置该 provider，但可以在
Java 中配置：

```java
SecondEditionFirmwareProvider provider = SecondEditionFirmwareProvider.fixed(
        SecondEditionUpgradeSpec.f8(new FirmwareImage("legacy.bin", bytes)));
```

## 文档歧义与实现取舍

### 第三版

1. **6.3 节命令码**：标题为 `0x33`，表格写成 `0x32`。服务端下发采用 `0x33`，同时兼容主机回复 `0x32`。
2. **6.6 节命令码**：标题和应答为 `0x3A`，服务器下发表格写成 `0x98`。采用 `0x3A`。
3. **0x11 示例报文**：文档示例只有 32 字节数据，完整表为 71 字节。解析器两者都接受。
4. **0xF9 长度与“每包最多 256 字节”**：0xF9 自身需要 274 字节整帧。默认帧体上限设为 512 字节，以同时支持 0xF9/F8。
5. **最后一包填充**：文档未定义，默认补 `0xFF`，可配置。
6. **0x15 的 1 字节应答**：文档未定义各值含义，当前返回 0。
7. **目录中缺失的章节**：第三版目录列出的 4.8–4.F 和 5.1–5.6 不在提供的 10 页正文中，未猜测实现。
8. **第二版和第三版不同命令码**：例如第三版 `0x12` 与第二版 `0x22` 都用于时间同步，服务端分别处理。

### 第二版

1. **0x01 和“删除工作模式”**：V8.6 版本说明称删除 01 的工作模式，但表格和示例仍有该字节。解析器接受 `9 + 5n` 和 `10 + 5n`
   两种长度。
2. **0x20 长度**：表格合计 8 字节数据，示例是 10 字节。解析器同时接受；10 字节形式多出的 2 字节保存在 `extension`
   中，不擅自赋予字段名。
3. **0x02 长度**：当前表为 12 字节（含余额卡金额、时间戳），示例还是 8 字节旧格式。解析器两者都接受；响应按 11 字节表输出。
4. **0x03 / 0x06 长度**：当前表分别增加了时间戳和占位时长；示例是旧长度。解析器支持 0x03 的 31/35/37 字节和 0x06 的
   41/45/47 字节。
5. **0x82 长度**：当前表显式字段合计 34 字节；示例是 29 字节旧格式；注 17/18 的两个 1 字节标志没有写进表格。解析器接受
   29/34/36 字节，编码器按调用方是否提供两个可选标志输出 34 或 36 字节。
6. **0x92 / 0x94**：“运行参数 2”和“免费充电参数”的字段定义在这份 23 页正文中没有给出，因此查询 API 返回原始字节，不做猜测解析。
7. **0x73 / 0xFB**：版本历史提到，但正文没有字段定义，未实现对应命令。
8. **0x89**：正文标注为保留指令，仍按已有格式提供数据模型和 API，但设备是否支持取决于固件。
9. **0xE0 校验包**：文档未说明“固件包和校验”是否包含补齐字节。实现按实际固件字节求和，校验包中的固件版本号使用 API
   传入的目标版本号。
10. **反向控制/业务存储**：结算、订单确认、功率心跳等解析结果保存在会话中，没有自动落库；刷卡授权和升级镜像选择提供回调扩展点。

## 项目结构

```text
src/main/java/com/ap3000/protocol
├── ProtocolServerApplication.java
├── frame                              # 两版共用
│   ├── DnyFrame.java
│   ├── DnyFrameCodec.java
│   ├── DnyFrameEncoder.java
│   ├── ProtocolFrameDecoder.java
│   └── ...
├── command
│   ├── Command.java                   # 两版全部已实现命令码
│   ├── PayloadCodec.java              # 第三版命令数据
│   └── ...
├── model                              # 第三版数据结构和 DeviceIdentity
├── second
│   ├── codec
│   │   └── SecondEditionPayloadCodec.java
│   └── model                          # 第二版上传/下发数据结构
└── server
    ├── ProtocolServer.java            # 仅传输、生命周期和诊断
    ├── DeviceControlService.java      # 按物理 ID / 设备编号解析目标
    ├── DeviceControl.java             # 单设备控制句柄
    ├── ProtocolServerHandler.java     # 第三版分发 + 第二版路由
    ├── SecondEditionProtocolService.java
    ├── SecondEditionUpgradeManager.java
    ├── HeartbeatPolicy.java
    ├── CardSwipeHandler.java
    ├── PendingRequestManager.java     # 支持原始应答/复杂应答
    ├── FirmwareUpgradeManager.java    # 第三版 0xFA/0xF9
    └── ...
```

## 测试

```bash
mvn test
```

测试覆盖两份文档的原始示例报文、字段长度变体、校验和、粘包/拆包、ICCID 与 `link` 混排、第三版 0xFA/0xF9 升级、第二版
0x01/0x20/0x21/0x22/0x02/0x03/0x04/0x06/0x41–0x44 上传，0x82/0x83/0x8B/0x90 等下发，以及 E0 校验包、F8 升级、`link`
保活、心跳超时关闭、第三版独立阈值、0x83 动态心跳间隔、心跳超时后待应答 Future 失败、物理 ID/设备编号/二维码转换、按设备编号控制和设备编号歧义。

## 注意

- 当前项目是协议适配层，不含数据库、鉴权、HTTP 管理接口和持久化。
- 物理 ID 使用 `long` 保存完整无符号 32 位值，并用 `DeviceIdentity` 拆分识别码和 24 位设备编号；日志会打印二维码内容和十进制设备编号。
- 帧头、长度或校验和错误会关闭连接，避免流解析错位；字段级错误会记录日志并丢弃当前帧，不影响后续完整帧。
- 第二版刷卡和固件升级的业务策略通过回调/Provider 接入；没有配置时刷卡默认拒绝，升级不会猜测镜像。
