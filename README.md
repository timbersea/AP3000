# AP3000 设备通信服务

基于友电 AP3000 硬件协议文档、使用 Netty + Spring Boot 实现的 TCP 服务器后端：

- Netty TCP 服务接收充电桩/充电柜设备连接，解析 `DNY` 协议帧并处理心跳、注册、刷卡、结算、功率心跳等上报指令。
- 通过 HTTP 接口向业务系统暴露设备控制能力（开始/停止充电、参数查询与设置、固件升级、EEPROM 读写等）。
- 支持多设备连接管理、请求 `pileCode + messageId` 路由、命令匹配校验与超时控制。

## 环境要求

- JDK 17
- Maven 3.8+
- 主要依赖：Spring Boot 3.5.7、Netty 4.2.5.Final、Lombok、Knife4j OpenAPI 3

## 快速开始

```bash
# 编译
mvn clean compile

# 启动（会同时启动 HTTP 服务和 TCP 设备服务）
mvn spring-boot:run

# 或打包后运行
mvn clean package
java -jar target/AP3000-1.0-SNAPSHOT.jar
```

### 端口与配置

| 服务       | 默认端口   | 说明                                                                  |
|----------|--------|---------------------------------------------------------------------|
| TCP 设备服务 | `8888` | 设备主动连接；端口当前在 `AP3000TCPServer` 中配置                                  |
| HTTP 服务  | `9122` | 配置在 `src/main/resources/application.yml`，`context-path` 为 `/iotApi` |

HTTP 基础地址：`http://localhost:9122/iotApi`

其他配置：

- `src/main/resources/application.yml`：HTTP 端口、context-path、字符编码等
- `src/main/resources/logback.xml`：控制台/文件日志输出配置（`AP3000.log`）
- `doc/`：协议文档与硬件对接说明

## 通信协议要点

协议文档见下文“文档参考”。代码中的关键约定：

- 帧格式：`DNY`(3 字节) + `长度`(2 字节，小端) + `物理ID`(4 字节) + `消息ID`(2 字节) + `命令`(1 字节) + `数据`(n 字节) +
  `校验`(2 字节)
- 长度字段包含 `物理ID + 消息ID + 命令 + 数据 + 校验`，单包长度不超过 `256`
- 无特殊说明时均采用小端字节序
- 校验为包头到数据的字节无符号累加后取低 16 位
- 连接建立后设备可能先发送 20 字节 SIM 卡号（`38393836...`），以及 `link`（`6C696E6B`）保活数据；由 `AP3000Codec` 自动识别/跳过
- 物理 ID 的高字节为设备类型，低 3 字节为设备编号（`pileCode`）
- 设备主动上报指令会按 `messageId` 与等待中的 HTTP 请求响应匹配；HTTP 调用默认等待 5 秒
- `0x01`、`0x21`、`0x06`、`0x42` 等设备上报无需业务应答的指令仅记录日志；需要 ACK 的指令由 `MessageHandler` 回复 `0`

## HTTP 接口

所有接口均为 `POST`，无鉴权，仅供内部网络调用；业务耗时操作返回 `Callable`，由独立线程池异步执行。

统一响应包装（`ApiResponse`）：

```json
{
  "code": 0,
  "message": "ok",
  "data": {}
}
```

异常由 `GlobalExceptionController` 统一处理，返回 HTTP 500，响应体 `code = 500`、`message` 为异常信息。DTO 中的 `byte[]` 字段按
Jackson 默认规则以 Base64 字符串传输。

### 接口列表

| 路径                                          | 参数/请求体                                 | 说明                                      |
|---------------------------------------------|----------------------------------------|-----------------------------------------|
| `/send`                                     | query: `pileCode`、`command`；body: 原始字节 | 发送任意协议指令并返回设备应答数据（`data` 为 Base64）      |
| `/syncDeviceStatus`                         | query: `pileCode`、`command`            | 异步下发指令，不等待设备应答                          |
| `/startChargeCommand`                       | JSON `StartCharge`                     | 服务器开始/停止充电（`0x82`），返回 `StartChargeResp` |
| `/modifyChargePara`                         | JSON `ModifyChargeParam`               | 修改充电时长/电量（`0x8A`）                       |
| `/powerSettings1`                           | JSON `PowerSettings1`                  | 设置运行参数 1.1（`0x83`）                      |
| `/powerSettings2`                           | JSON `PowerSettings2`                  | 设置运行参数 1.2（`0x84`）                      |
| `/setMaxChargeTimePower`                    | JSON `MaxTimePower`                    | 设置最大充电时长/功率（`0x85`）                     |
| `/setUserCard`                              | JSON `UserCard`                        | 设置用户卡参数（`0x86`）                         |
| `/resetAndRestart`                          | query: `pileCode`                      | 复位重启设备（`0x87`）                          |
| `/romClean`                                 | query: `pileCode`                      | 存储器清零（`0x88`）                           |
| `/playVoice`                                | JSON `Voice`                           | 播放语音（`0x89`）                            |
| `/setDeviceWorkMode`                        | query: `pileCode`、`p`                  | 设置设备工作模式（`0x8D`）                        |
| `/deviceUpdatePackage`                      | JSON `FirmwareUpdate`                  | 固件升级（`0xE0/0xE1/0xE2`）                  |
| `/deviceUpdatePackageF8`                    | JSON `FirmwareUpdateF8`                | 旧版本固件升级（`0xF8`）                         |
| `/query90` `/query91` `/query92` `/query93` | query: `pileCode`                      | 查询运行参数/用户卡参数（`0x90`~`0x93`）             |
| `/query94`                                  | query: `pileCode`                      | 已废弃，返回 `null`                           |
| `/readEEPROM`                               | JSON `ReadEEPROM`                      | 读取 EEPROM（`0x8B`）                       |
| `/writeEEPROM`                              | JSON `WriteEEPROM`                     | 写入 EEPROM（`0x8C`）                       |
| `/modifyQRCode`                             | JSON `QRCode`                          | 修改二维码地址（`0x8E`）                         |
| `/setTCMode`                                | query: `pileCode`、`mode`               | 设置 TC 刷卡模式（`0x8F`）                      |
| `/stopCharge`                               | JSON `StopCharge`                      | 充电柜停止充电（`0x72`）                         |
| `/temporaryQRCode`                          | query: `pileCode`；body: 原始字节           | 临时二维码（`0x95`）                           |
| `/searchDevice`                             | query: `pileCode`、`p`                  | 声光寻找设备（`0x96`）                          |
| `/mute`                                     | query: `pileCode`、`p`                  | 设置运行参数 1.3（`0x97`）                      |
| `/mutiFunction`                             | JSON `MutiFunction`                    | 多功能指令（`0x98`）                           |
| `/reserveCommand`                           | JSON `Reserve`                         | 保留占位指令（`0xFE`）                          |

## 包结构

- `com.an.net`：Netty TCP 服务、协议编解码、连接上下文与消息处理
    - `AP3000TCPServer`：Netty 服务启动与连接管理
    - `AP3000Codec`：`DNY` 帧编解码、粘包/分包、校验与 SIM/link 前缀处理
    - `MessageHandler`：设备上报指令解析与应答
    - `GlobalContext`：在线连接映射与请求-响应等待队列
    - `UDianPackage`：协议帧数据结构与工具方法
- `com.an.service`：业务层，封装设备控制指令与应答解析
- `com.an.controller`：HTTP 接口暴露
- `com.an.dto`：请求/响应数据结构
- `com.an.common`：统一响应 `ApiResponse`、全局异常处理与响应包装
- `com.an.config`：Web MVC 异步线程池配置

## 测试

```bash
# 运行全部单元测试（日志较详细时可重定向查看汇总）
mvn clean test

# 生成 Surefire 测试报告
mvn surefire-report:report

# 测试阶段同时生成 JaCoCo 覆盖率报告：target/site/jacoco/index.html
```

Surefire 报告位于 `target/surefire-reports/`。

## 文档参考

### 本地

- [AP3000第二版-设备与服务器通信协议.pdf](doc/AP3000%E7%AC%AC%E4%BA%8C%E7%89%88-%E8%AE%BE%E5%A4%87%E4%B8%8E%E6%9C%8D%E5%8A%A1%E5%99%A8%E9%80%9A%E4%BF%A1%E5%8D%8F%E8%AE%AE.pdf)
- [第3版——主机-服务器通信协议.pdf](doc/%E7%AC%AC3%E7%89%88%E2%80%94%E2%80%94%E4%B8%BB%E6%9C%BA-%E6%9C%8D%E5%8A%A1%E5%99%A8%E9%80%9A%E4%BF%A1%E5%8D%8F%E8%AE%AE.pdf)
- [对接硬件问答.docx](doc/%E5%AF%B9%E6%8E%A5%E7%A1%AC%E4%BB%B6%E9%97%AE%E7%AD%94.docx)

### 在线文档（可能会失效）

- [AP3000第二版-设备与服务器通信协议](https://docs.qq.com/doc/DRVdoeFFRaWFQUnRp)
- [电动自行车：第3版——主机-服务器通信协议指南](https://docs.qq.com/doc/DRUloVUJ0a2paUFJF)
- [对接硬件问答](http://xiaoyaoji.cn/project/1ayCUxqdawz/1ayCUzvDssC?st=1jJuMeEX0m8&sid=1jJuMeEX0m8)

## 看懂代码的关键点

1. Netty 编解码器与 TCP 流式数据的粘包/分包处理
2. 协议帧字段的小端字节序与无符号累加和校验
3. 设备连接上下文（`pileCode`）与请求/应答的 `messageId` 匹配
