# MQTT 节点使用指南

FlowEngine 提供两个 MQTT 节点，基于 Eclipse Paho MQTT v3 客户端（MQTT 3.1.1）：

| 节点 | 输入 | 输出 | 作用 |
| --- | --- | --- | --- |
| **MQTT In** | 0 | 1 | 部署时订阅 broker，收到消息后注入流程 |
| **MQTT Out** | 1 | 0 | 把 `msg.payload` 发布到 broker |

两者都在 **Network** 分类中。broker 配置直接放在节点里，不依赖额外的配置节点。

![MQTT In node and inspector](mqtt-node.png)

## 快速体验

### 1. 准备 broker

本地用 Docker 启动 Mosquitto：

```bash
docker run --rm -p 1883:1883 eclipse-mosquitto:2
```

或使用已有 broker，例如 `tcp://broker.emqx.io:1883`。生产环境请使用自己的 broker 和认证。

### 2. 搭建订阅流程

```text
MQTT In (flowengine/demo/#)
        │
        ▼
    Debug (payload)
```

操作：

1. 从 palette 拖入 **MQTT In**；
2. Broker URL 填 `tcp://localhost:1883`；
3. Topic filter 填 `flowengine/demo/#`；
4. 连接 Debug 节点；
5. Deploy；
6. 用任意 MQTT 客户端发布：

```bash
mosquitto_pub -h localhost -t flowengine/demo/hello \
  -m '{"message":"hello mqtt","value":42}'
```

Debug 面板会显示：

```json
{
  "payload": { "message": "hello mqtt", "value": 42 },
  "topic": "flowengine/demo/hello",
  "qos": 0,
  "retain": false,
  "mqtt": {
    "broker": "tcp://localhost:1883",
    "clientId": "fe-s-1001-...",
    "topic": "flowengine/demo/hello"
  }
}
```

### 3. 搭建发布流程

```text
Inject ──► Change (payload.message = "hello") ──► MQTT Out
```

MQTT Out 配置：

- Broker URL：`tcp://localhost:1883`
- Topic：`flowengine/out`
- QoS：0
- Retain：关闭

Deploy 后触发 Inject 即可发布。也可以由 HTTP In 触发：

```text
HTTP In (POST /publish) ──► MQTT Out
```

## 字段说明

### 通用字段

| 字段 | 说明 |
| --- | --- |
| `Broker URL` | `tcp://host:1883`、`ssl://host:8883`、`ws://host:8083/mqtt`、`wss://...` |
| `Client ID` | 建议留空自动生成；显式设置时必须保证同一 broker 下唯一 |
| `Username` / `Password` | 可选认证信息；密码保存在 SQLite 节点配置中 |
| `QoS` | 0 / 1 / 2 |
| `Topic` | MQTT In 是 topic filter（支持 `+`、`#`）；MQTT Out 是发布 topic |

### MQTT In

| 字段 | 默认值 | 说明 |
| --- | --- | --- |
| Broker URL | `tcp://localhost:1883` | |
| Topic filter | `flowengine/#` | 例如 `sensors/+/temperature` |
| QoS | 0 | 订阅 QoS |
| Client ID | 空 | 自动生成 `fe-s-...` |
| Clean session | true | 断开后是否丢弃会话 |
| Parse JSON payloads | true | 能解析为 JSON 时写入对象/数组，否则保留字符串 |

### MQTT Out

| 字段 | 默认值 | 说明 |
| --- | --- | --- |
| Broker URL | `tcp://localhost:1883` | |
| Topic | `flowengine/out` | 支持 `{{msg.path}}` 模板；留空则使用 `msg.topic` |
| QoS | 0 | 发布 QoS |
| Retain | false | 是否保留最后一条消息 |
| Client ID | 空 | 自动生成 `fe-p-...` |

## Topic 模板

MQTT Out 的 topic 支持消息插值：

```text
sensors/{{payload.deviceId}}/state
```

保存时模板里应保留 `{{...}}`，运行时由 `Templates.render` 解析。留空时使用 `msg.topic`，因此一个 MQTT Out 节点可以转发多个主题。

## Payload 规则

MQTT Out：

| `msg.payload` 类型 | 发布内容 |
| --- | --- |
| `byte[]` | 原样发送 |
| `String` | UTF-8 字符串 |
| `Map` / `List` | JSON 序列化 |
| `Number` / `Boolean` | 字符串形式 |
| `null` | 空 payload |

MQTT In：

- 若 `Parse JSON payloads` 开启且 payload 是合法 JSON，则 `msg.payload` 是对象或数组；
- 否则 `msg.payload` 是字符串；
- `msg.topic`、`msg.qos`、`msg.retain`、`msg.mqtt` 都会设置。

## 连接与部署生命周期

- 点击 Deploy 时，所有启用的 MQTT In 节点会异步连接 broker 并订阅。
- broker 不可达不会阻塞部署；约 5 秒后节点变红，Debug 面板显示连接错误。
- 修复 broker 后重新 Deploy 即可重试。
- 重新 Deploy 或 Stop Runtime 会关闭旧部署的所有 MQTT 客户端。
- Paho 自动重连开启；连接恢复后会自动重新订阅。
- MQTT Out 在第一次发布时建立连接，之后复用该客户端。

**Client ID 冲突**：如果两个节点显式配置了相同 Client ID，broker 会断开其中一个。建议留空让 FlowEngine 自动生成。

## 认证与 TLS

用户名/密码字段会传给 Paho `MqttConnectOptions`。

> 安全提示：密码会以节点配置 JSON 的形式保存在 SQLite 数据库 `data/flowengine.db` 中。请限制数据库文件权限；生产环境建议使用只读权限的 broker 账号，并配合网络 ACL。

`ssl://` / `wss://` 使用 JVM 默认 TrustStore。企业内网自签证书可通过启动参数配置：

```bash
java -Djavax.net.ssl.trustStore=/path/to/truststore.jks \
     -Djavax.net.ssl.trustStorePassword=changeit \
     -jar backend/target/flowengine-1.0.0.jar
```

WebSocket 的 path 要写完整，例如：

```text
ws://broker.example.com:8083/mqtt
```

## 常见问题

**节点一直显示 connecting / 红色**
- 检查 broker URL、端口、网络和防火墙；
- 查看右侧 Debug 面板的 MQTT 错误；
- 检查用户名/密码和 Client ID 是否冲突；
- 部署成功后节点状态应为 `subscribed` 绿色。

**发布成功但收不到**
- 检查 Topic filter 是否匹配，MQTT 通配符规则：`+` 匹配单层，`#` 匹配多层；
- QoS 0 在 broker 繁忙时可能丢失；
- 如果使用了不同的 Client ID，broker 不会把消息发给另一个客户端。

**修改插件/节点配置后不生效**
- MQTT 订阅在 Deploy 时建立，修改节点后必须重新 Deploy；
- 只保存草稿不会重启 MQTT 连接。

## 测试覆盖

`MqttServiceTest` 使用嵌入式 Moquette broker 验证：

- 订阅 `flowengine/test/#`；
- 发布 JSON 字符串到 `flowengine/test/demo`；
- 校验 payload 被解析为对象、topic/QoS 正确；
- broker URL、topic、QoS 配置校验。

运行：

```powershell
cd backend
.\mvnw.cmd -Dtest=MqttServiceTest test
```
