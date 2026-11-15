# 架构说明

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
│       │              │                 ├── 12 built-in  │        │
│       │              │                 ├── JS plugins   │        │
│       │              │                 └── JAR plugins  │        │
│       │              │                                          │
│       │              ├── Deployment snapshot                    │
│       │              ├── Message dispatcher (virtual threads)   │
│       │              ├── ScheduledExecutor (delay / inject)     │
│       │              └── HTTP exchange registry                 │
│       │                                                         │
│  WorkspaceStore ──► data/workspace.json                         │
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
| `nodes` | 12 个内置节点实现 |
| `plugins` | JavaScript 文件插件、Java JAR ServiceLoader |
| `runtime` | 部署快照、消息分发、HTTP exchange、上下文、定时器 |
| `service` | 节点注册表、工作区 JSON 持久化 |
| `util` | 属性路径、模板渲染、配置读取 |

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
5. 旧部署 `active=false`，取消其 Delay / Inject 定时器；新部署原子替换。
6. 启动 Inject 的 interval/once 定时器，发布 `runtime`/`deploy` 事件。
7. 新消息只进入新部署；旧部署已开始执行的节点可自然结束。

如果构建阶段校验失败，抛出 `DeploymentException`，旧部署继续运行，API 返回 400 与错误列表。

## 消息执行

```text
Inject / HTTP In / Timer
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
- Delay / interval 使用 `ScheduledExecutorService`，`ScheduledFuture` 挂在当前部署上，重新部署时取消。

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

## 持久化

- `WorkspaceStore` 读写单个 JSON 文件，使用临时文件 + 原子移动。
- 损坏文件会备份为 `workspace.corrupt-<timestamp>.json` 并回退到 classpath 默认演示工作区。
- 数据目录包含 `workspace.json` 与 `plugins/`。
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
4. `WorkspaceStore`：替换为数据库。
5. `RuntimeEventPublisher`：替换为 SSE/Redis PubSub。
6. 前端 `NodeConfigForm`：新增字段类型或自定义节点 UI。
