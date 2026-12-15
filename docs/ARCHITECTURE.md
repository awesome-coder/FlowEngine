# 架构说明

## 项目分析

FlowEngine 是一个类 Node-RED 的可视化流程自动化平台：

- React 负责流程画布、节点配置和实时状态展示。
- Java 与 Spring Boot 负责工作区持久化、流程部署、消息调度和外部协议。
- Rhino 在 JVM 内执行 JavaScript Function 节点及 JavaScript 插件。
- SQLite 保存工作区、Flow、节点和连线。
- WebSocket 将运行状态、节点状态、调试消息和错误推送到编辑器。

项目包含 `frontend` 和 `backend` 两个模块，生产构建完成后由 Spring Boot 提供前端静态资源和后端接口。

### 后端入口

`FlowEngineApplication` 位于：

```text
backend/src/main/java/dev/flowengine/FlowEngineApplication.java
```

该入口使用 `@SpringBootApplication` 启动应用，并通过 `SpringApplication.run(...)` 初始化 Spring 容器、REST 接口、WebSocket 和运行时组件。后端默认监听 `8080`，Java 目标版本为 21。

应用启动后会：

1. 扫描并注册 Spring 组件。
2. 初始化 SQLite 工作区存储。
3. 加载内置节点、Java 插件和 JavaScript 插件。
4. 根据配置决定是否自动部署当前工作区。
5. 启动 HTTP、WebSocket 和 MQTT 服务。

### 核心调用链

```text
React 工作区编辑
  -> /api/workspace/deploy
  -> WorkspaceController
  -> FlowRuntime.deploy()
  -> NodeRegistry 查找节点类型
  -> Deployment / FlowPlan
  -> WorkspaceStore.save()
  -> RuntimeEventPublisher
  -> /ws/events
```

```text
Inject / HTTP In / MQTT In
  -> FlowRuntime
  -> NodeModule.execute()
  -> NodeExecutionContext.send()
  -> 根据“源节点 ID + 输出端口”查找 FlowEdge
  -> 目标节点异步执行
```

### 核心服务

| 服务 | 职责 |
| --- | --- |
| `FlowRuntime` | 流程部署、消息分发、定时任务、HTTP 和运行状态 |
| `NodeRegistry` | 聚合内置节点、Java 插件和 JavaScript 插件 |
| `WorkspaceStore` | 规范化工作区并通过 SQLite 事务持久化 |
| `MqttService` | 管理 MQTT 连接、订阅和发布 |
| `RuntimeEventPublisher` | 保存并广播调试、日志、状态和运行事件 |
| `JavaScriptEngine` | 在受限 Rhino 环境中执行 Function 和插件脚本 |

## 总览

```text
┌──────────────────────────── Browser ────────────────────────────┐
│  React 19 + @xyflow/react + Vite                                 │
│                                                                  │
│  Palette ──┐                                                     │
│            ├── Canvas (nodes / wires / selection / minimap)       │
│  Inspector ┘                                                     │
│  Debug panel ◄──── WebSocket /ws/events ────────────────────┐    │
│  Runtime panel                                              │    │
└───────────────┬─────────────────────────────────────────────┼────┘
                │ REST /api                                   │
┌───────────────▼─────────────────────────────────────────────┴────┐
│  Spring Boot 3.5                                                 │
│                                                                  │
│  Controllers ──► FlowRuntime ──► NodeRegistry ──► NodeModule      │
│       │              │                 │                │        │
│       │              │                 ├── 15 built-in  │        │
│       │              │                 ├── JS plugins   │        │
│       │              │                 └── JAR plugins  │        │
│       │              │                                          │
│       │              ├── Deployment snapshot                    │
│       │              ├── Message dispatcher (virtual threads)   │
│       │              ├── ScheduledExecutor (delay / inject)     │
│       │              └── HTTP exchange registry                 │
│       │                                                         │
│  WorkspaceStore ──► SQLite (data/flowengine.db)                 │
│  MqttService ──► Paho clients (MQTT In / MQTT Out)              │
│  RuntimeEventPublisher ──► WebSocket sessions / debug history   │
└──────────────────────────────────────────────────────────────────┘
```

## 后端包结构

| 包 | 职责 |
| --- | --- |
| `api` | REST 控制器、HTTP Hook 控制器、统一异常处理 |
| `config` | CORS、WebSocket 配置 |
| `events` | WebSocket 会话管理、事件发布、Debug 历史 |
| `js` | Rhino 沙箱、JavaScript API bridge、脚本异常 |
| `model` | Workspace / Flow / FlowNode / FlowEdge / NodeDefinition / NodeStatus |
| `mqtt` | Paho 客户端池、订阅生命周期、MQTT 配置解析 |
| `nodes` | 15 个内置节点实现 |
| `plugins` | JavaScript 文件插件、Java JAR ServiceLoader |
| `runtime` | 部署快照、消息分发、HTTP exchange、MQTT 调度、上下文、定时器 |
| `service` | 节点注册表、SQLite 工作区存储 |
| `util` | 属性路径、模板渲染、配置读取、Cron 解析、MathExpression |

## 部署生命周期

1. `POST /api/workspace/deploy` 收到工作区 JSON。
2. `FlowRuntime.deploy` 规范化所有节点，合并 `NodeDefinition` 默认配置。
3. 校验：
   - flow id / node id 唯一；
   - 节点类型已注册；
   - 边的源/目标存在，端口号在 `outputs` / `inputs` 范围内；
   - HTTP 路由不冲突。
4. 构建不可变 `Deployment`：
   - `FlowPlan` 按 flow 保存节点索引、出边索引和上下文；
   - 收集 HTTP 路由；
   - 记录警告。
5. 旧部署 `active=false`，取消其 Delay / Inject 定时器，关闭旧 MQTT 客户端；新部署原子替换。
6. 启动 Inject 的 interval/once/cron 定时器，异步连接 MQTT In，发布 `runtime`/`deploy` 事件。
7. 新消息只进入新部署；旧部署已开始执行的节点可自然结束。

如果构建阶段校验失败，抛出 `DeploymentException`，旧部署继续运行，API 返回 400 与错误列表。

## 消息执行

```text
Inject / HTTP In / MQTT In / Timer
        │
        ▼
FlowMessage(data, httpExchange, traceId, hops)
        │
        ▼
RuntimeContext.executeNode
        │
        ├── NodeModule.execute(ctx, node, msg)
        │       ├── ctx.send(msg, output)
        │       │       ├── 深拷贝消息
        │       │       └── 对该 output 的每条出边提交虚拟线程
        │       └── ctx.respond(...)（HTTP 场景）
        │
        └── 异常：Debug + 节点红色 + HTTP 500
```

- Worker 使用 Java 21 虚拟线程，HTTP/延时不会阻塞主线程。
- 每个输出端口可为多条边分别深拷贝，避免分支间共享可变对象。
- `hops` 最大 256，检测 Flow 环路。
- 每个 Node 有独立的 `NodeContext`，Flow 有 `flowContext`，Runtime 有全局 `globalContext`；都在 `ConcurrentHashMap` 中。
- Delay / interval / cron 使用 `ScheduledExecutorService`，`ScheduledFuture` 挂在当前部署上，重新部署时取消。Cron 使用 Spring `CronExpression` 计算下一次运行时间，5 段表达式会转换为 6 段（秒位补 0）；每次触发后重新计算下一次。

## 端口数量

- `NodeDefinition.inputs/outputs` 是默认端口数，`maxInputs/maxOutputs` 是上限（默认各 8；默认值为 0 的方向固定为 0）。
- `FlowNode.inputCount/outputCount` 是可选的节点级覆盖；为空时使用定义默认值。
- 后端 `FlowRuntime` 在所有关键路径使用 effective count：部署校验、边端口校验、`RuntimeContext` 的发送校验、Function/JS 插件的 `node.send` 端口上限。
- 前端 `PortConfigurator` 提供步进器和数字输入，修改时自动删除超出范围的边；画布按 effective count 渲染输入/输出 Handle。
- 多输入节点会把来自任意输入端口的上游消息都执行同一个节点；多输出节点只有实际调用 `ctx.send(msg, index)` 的输出才会发出消息。
- Function 节点在 effective input count > 1 且 mode 为 `auto/combine` 时，按输入端口积累消息；集齐后以端口索引顺序生成 `msg.inputs`、`msg.payload`、`msg.topics` 数组，只执行一次脚本。未集齐时在 `combineTimeout` 后以 null 槽位和 `msg.incomplete=true` 执行。输入端口通过 `FlowMessage.inputPort` 传递。
- Calculate 节点同样按输入端口积累数值；配置的每个输入端口都到达后，用固定 `+ − × ÷` 运算或 `MathExpression` 安全算术解析器（支持 `a/b/c...`、`input1/input2...` 变量、括号、运算符）计算结果。等待超时会写入 Debug 错误，不会使用缺失输入继续计算。
- 端口数量写入 SQLite 的 `nodes.input_count` / `nodes.output_count`。

## HTTP In / Response

- `HookController` 捕获 `/hook/**` 所有方法。
- 解析 query、headers、body；JSON 自动 parse，表单转 Map，其余作为文本。
- 匹配 `HookRoute`，支持静态路径、`:param`、`*`。
- 创建 `HttpExchange`，把它挂在消息信封上（不会进入 `msg`）。
- 流程执行到 `HTTP Response` 节点时调用 `ctx.respond(status, headers, body)`，完成 future。
- Controller 等待 future（默认 15s），超时返回 504 JSON。
- 流程异常时该 exchange 返回 500；自定义状态码支持 100–599。

## JavaScript 沙箱

- 每个脚本执行创建新的 `Context` 和 `initSafeStandardObjects` 作用域。
- `ClassShutter` 拒绝所有 Java 类；不暴露 `Packages`。
- 脚本入口包装为函数参数：
  `msg, node, context, flow, global, env, console`。
- Java API 以 Rhino `BaseFunction` 注入，不直接暴露 Java 对象。
- 指令计数 observer 限制执行预算，防止死循环。
- 脚本返回值通过递归 `fromJs` 转成 Map/List/基本类型，再走消息分发。
- 编译后的 `Script` 按源码 hash 缓存，避免重复编译。

## 扩展加载

### JavaScript

`JsPluginLoader` 扫描 `data/plugins/*.js`：

1. 首次启动且目录为空时，复制 classpath 下的示例插件；
2. 用 Rhino 读取 `module.exports` 元数据；
3. `defaults/fields` 转成 `FieldDefinition`；
4. 生成 `JsPluginModule` 加入 `NodeRegistry`；
5. Reload 时重新构建注册表。

### Java JAR

`JavaPluginLoader` 扫描 `data/plugins/*.jar`：

1. 为每个 JAR 创建 `URLClassLoader`（父加载器为应用类加载器）；
2. `ServiceLoader.load(NodeModule.class, loader)`；
3. 读取 `NodeDefinition`，检查 type 冲突；
4. 保留 classloader 引用，运行期间不能关闭。

## MQTT

- `MqttSettings` 从节点配置解析 broker URL、topic、QoS、retain、认证和 JSON 解析开关。
- 部署时 `FlowRuntime` 扫描 `mqttIn` 节点，构造 `MqttInSpec` 列表并调用 `MqttService.activate`。
- 每个 MQTT In 节点使用独立 Paho 客户端，在虚拟线程中异步连接并订阅，避免 broker 不可达时阻塞部署。
- 订阅成功/失败/重连通过 `RuntimeEventPublisher` 更新节点状态并写入 Debug。
- MQTT Out 在首次收到消息时懒加载发布客户端；topic 支持 `{{msg.path}}` 模板，空白时回退到 `msg.topic`。
- 消息解析：MQTT In 默认尝试 JSON 解析，失败则保留字符串；写入 `payload/topic/qos/retain/mqtt`。
- 重新部署或停止 Runtime 会关闭当前部署的全部 MQTT 客户端。

## 持久化

- `WorkspaceStore` 使用 `sqlite-jdbc`，数据库默认 `data/flowengine.db`。
- 表结构：`workspaces`、`flows`、`nodes`、`edges`；节点配置以 JSON 列保存。
- 保存时在单个事务内 upsert 工作区、替换该工作区的 flows/nodes/edges。
- 启用 `PRAGMA journal_mode=WAL`、`foreign_keys=ON`、`busy_timeout=5000`。
- 首次启动若数据库为空，会读取 `data/workspace.json` 并导入，成功后归档为 `workspace.json.migrated`。
- 数据目录包含 `flowengine.db`、`plugins/` 和（迁移时）旧 JSON 备份。
- 工作区保存失败会让 API 返回 500，前端保留未保存状态。

## 前端状态

- `App` 持有 `workspace`（唯一事实源），React Flow 节点/边由 `FlowModel` 派生。
- 拖动时通过 `onNodesChange` 更新 model 坐标；`measured` 尺寸单独缓存，保证 MiniMap 与连线正确。
- 修改操作维护本地 undo/redo 快照，配置输入也进入历史。
- WebSocket 事件合并进 `debugEvents`，按 id/时间戳去重，最多保留 250 条。
- 节点运行时状态按 `flowId:nodeId` 存储，支持多 Flow 同时显示。
- 部署后清空旧的节点状态，避免误显示。

## 可扩展点

1. `NodeModule` / `NodeDefinition`：新增节点类型。
2. `ScriptHost`：自定义 JavaScript API 暴露面。
3. `FlowRuntime`：替换 Worker 调度、加入持久化队列。
4. `WorkspaceStore`：替换为 PostgreSQL/MySQL，或增加多工作区 API。
5. `RuntimeEventPublisher`：替换为 SSE/Redis PubSub。
6. `MqttService`：替换为共享客户端池、连接重试策略或 MQTT 5。
7. 前端 `NodeConfigForm`：新增字段类型或自定义节点 UI。
