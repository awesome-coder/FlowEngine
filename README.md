# FlowEngine

FlowEngine 是一个类 Node-RED 的可视化流程自动化平台：React 负责流程画布，Java + Spring Boot 负责运行时、消息调度与 HTTP / MQTT 服务，JavaScript 函数节点和插件直接运行在 JVM 内的 Rhino 沙箱中，不需要 Node.js 侧车进程。

![FlowEngine Studio](docs/screenshot.png)

## 核心能力

- **可视化编排**：拖拽节点、端口连线、节点/连线选择与删除、缩放、MiniMap、自动适配画布。
- **可配置端口**：每个节点可在 Inspector / 完整编辑器中调整输入与输出数量（0–8，Node-RED 风格），Function 节点可向任意输出端口发送消息。
- **多 Flow 工作区**：顶部标签管理多个流程，可新建、重命名、删除、导入和导出。
- **数据驱动配置**：节点表单由后端 `NodeDefinition` 生成，支持文本、数字、开关、下拉、JSON、代码编辑器，插件新增字段无需改前端。
- **完整运行时**：部署快照、异步消息分发、连线多路复用、防止环路、延时调度、节点状态与 Debug 实时推送。
- **JavaScript Function 节点**：`msg`、`node.send/status/warn/error`、`context/flow/global`、`env`，有指令数上限与 Java 类访问隔离。
- **逻辑计算节点 Calculate**：多个输入可分别设置系数，并按端口顺序配置 `+ − × ÷` 运算符，结果写入 `payload`。
- **Logic 节点**：支持最多 8 个布尔输入，可为每个输入选择 AND、OR 或 XOR，按端口顺序组合逻辑（AND 优先于 XOR，XOR 优先于 OR），结果写入 `payload`。
- **Compare 节点**：比较两个输入端口上指定的消息属性，支持大于、大于等于、小于、小于等于、等于和不等于，布尔结果写入 `payload`。
- **Compare 节点**：将指定消息属性与配置值进行比较，支持大于、大于等于、小于、小于等于、等于和不等于，比较结果以布尔值写入 `payload`。
- **HTTP 工作流**：`HTTP In` / `HTTP Response` / `HTTP Request`，支持 JSON、表单、query、`:path` 参数和跨域调用。
- **MQTT 节点**：`MQTT In` / `MQTT Out`，支持 tcp/ssl/ws/wss、QoS 0/1/2、retain、认证、JSON 自动解析和自动重连。
- **SQLite 持久化**：工作区、Flow、节点与连线规范化写入 SQLite，保存事务化，旧版 `workspace.json` 自动迁移。
- **实时调试**：WebSocket `/ws/events` 推送 debug、日志、运行状态和节点状态；断线自动重连。
- **可二次开发**：
  - 将 `.js` 文件放入 `data/plugins`，点击 Reload 即热加载新节点。
  - Java 类实现 `NodeModule` 并在 Spring 容器中注册。
  - 也可以把 Java 节点打成 JAR，通过 `META-INF/services` 放入 `data/plugins` 动态加载。
- **工程化**：`mvn test`（JUnit 5）、React JSX / JavaScript、Vite 生产构建、Maven Wrapper、一键启动脚本。
- **演示数据**：内置三条示例 Flow，覆盖 Function、HTTP 和 JavaScript 插件。

## 技术栈

| 层 | 技术 |
| --- | --- |
| 前端 | React 19、Ant Design 6、JavaScript / JSX、Vite、@xyflow/react、lucide-react |
| 后端 | Java 21+、Spring Boot 3.5、Spring Web / WebSocket |
| 脚本 | Mozilla Rhino 1.9（JVM 内嵌 JavaScript） |
| MQTT | Eclipse Paho MQTT v3（MQTT 3.1.1） |
| 存储 | SQLite（`data/flowengine.db`，sqlite-jdbc + WAL） |
| 构建 | Maven Wrapper、npm |

> 本机验证环境：Java 25、Node 24、Windows 11、Microsoft Edge。代码编译目标为 Java 21。

## 快速开始

前置要求：

- Java 21 或更新版本
- Node.js 20.19+ 与 npm
- 不需要预先安装 Maven（仓库内包含 `mvnw`）

### 一键构建并启动（Windows）

```bat
build.cmd
start.cmd
```

如果 PowerShell 执行策略允许，也可以直接运行 `.\build.ps1` 和 `.\start.ps1`。

浏览器打开 <http://localhost:8080>。

`build` 会先安装前端依赖并把生产包写入 `backend/src/main/resources/static`，再打包可执行 JAR。`start` 使用 `data/` 作为数据目录并启动 JAR。

### 手动构建

```powershell
cd frontend
npm.cmd install
npm.cmd run build

cd ..\backend
.\mvnw.cmd -DskipTests package

java -jar target\flowengine-1.0.0.jar --flowengine.data-dir=..\data
```

Linux / macOS：

```bash
./build.sh
./start.sh
```

### 前端开发模式

后端：

```powershell
cd backend
.\mvnw.cmd spring-boot:run
```

前端：

```powershell
cd frontend
npm.cmd install
npm.cmd run dev
```

访问 <http://127.0.0.1:5173>。Vite 已将 `/api`、`/hook`、`/ws` 代理到 `8080`。

## 使用说明

1. **添加节点**：从左侧 Node palette 点击或拖拽节点到画布。
2. **连线**：从节点右侧输出端口拖到另一个节点左侧输入端口。
3. **配置**：单击节点在右侧 Inspector 编辑；双击打开完整编辑器。
4. **部署**：点击右上角 **Deploy**，后端保存工作区并原子替换运行中的流程。
5. **触发**：
   - 点击 Inject 节点右下角的播放按钮；
   - 或访问 HTTP In 节点生成的 `/hook/...` 地址。
6. **观察**：右侧 **Debug** 面板会通过 WebSocket 实时显示消息和错误，节点会显示状态颜色。

默认演示 Flow：

- **Getting Started**：Inject → Function → Debug。
- **HTTP Endpoint**：`GET /hook/hello?name=Studio` → Template → HTTP Response。
- **Plugin Demo**：Inject → `uppercase`（`data/plugins/uppercase.js`）→ Debug。

快捷键：

| 快捷键 | 功能 |
| --- | --- |
| `Ctrl/⌘ + S` | 保存草稿 |
| `Ctrl/⌘ + Enter` | 部署 |
| `Delete` / `Backspace` | 删除选中节点或连线 |
| `Ctrl/⌘ + Z` | 撤销 |
| `Ctrl/⌘ + Shift + Z` | 重做 |
| `1` – `9` | 切换 Flow |
| 双击节点 | 打开完整编辑器 |

## JavaScript Function 节点

函数节点中的代码是同步执行的，返回一个消息，或调用 `node.send()` 主动发送：

```javascript
const name = typeof msg.payload === "string" ? msg.payload : "world";

msg.topic = "greeting";
msg.payload = {
  message: `Hello, ${name}!`,
  at: new Date().toISOString()
};

node.status({ fill: "green", shape: "dot", text: "enriched" });
return msg;
```

可用 API：

| API | 说明 |
| --- | --- |
| `msg` | 当前消息的普通 JavaScript 对象 |
| `node.send(msg, output?)` | 发送到指定输出端口；`node.send([m1, m2])` 可发送多条 |
| `node.status({ fill, shape, text })` | 更新画布节点状态 |
| `node.warn/log/error(message)` | 写入运行时日志与 Debug 面板 |
| `context.get/set` | 节点实例级持久上下文 |
| `flow.get/set` | 当前 Flow 内共享 |
| `global.get/set` | 当前 Runtime 内共享 |
| `env.get(name)` | 读取后端环境变量 |
| `console.log/warn/error` | 写入运行时日志 |

JavaScript 由 Rhino 在 JVM 内执行，默认限制 2500 万条指令，并禁止访问 Java 类。它不是完整的 Node.js 运行时：没有 `require`、`fs`、`http`，也没有异步 `setTimeout`；需要等待时请使用 **Delay** 节点，需要发请求时使用 **HTTP Request** 节点。

## 端口数量配置

选中任意节点后，Inspector 中会出现 **Ports** 区域；双击节点打开的完整编辑器里也有同样的控件。

- **Inputs**：0–8，新增的输入端口都可以接收上游消息并触发该节点执行。
- **Outputs**：0–8，Function / JavaScript 插件节点可以通过 `node.send(msg, outputIndex)` 使用新增输出端口，返回值数组也能映射到多个输出。
- 点击 `−` / `+` 或直接输入数字；减少端口会同步删除超出新范围的连线。
- 默认端口为 0 的方向固定不可增加，例如 Inject 没有输入，HTTP Response 没有输出。
- 端口数量随节点保存在 SQLite 中（`input_count` / `output_count`），重新加载后保持。
- 后端部署时会校验端口范围和连线端口，非法配置会拒绝部署。

Function 多输出示例：

```javascript
// 设置 Outputs = 3 后：
node.send({ payload: "ok" }, 0);
node.send({ payload: "warning" }, 1);
node.send({ payload: "failed" }, 2);
return null;
```

![Configurable ports](docs/ports.png)

## 多输入 Function：按端口合并为数组

当 Function 配置了多个输入端口（例如 3 个）并且 `Input mode` 保持默认的 `Auto — combine when multiple inputs` 时，FlowEngine 会等待每个输入端口都收到一条消息，然后只执行一次函数。

消息按 **输入端口索引** 排序后放入：

- `msg.inputs`：完整消息数组，例如 `msg.inputs[0]`、`msg.inputs[1]`、`msg.inputs[2]`
- `msg.payload`：各输入消息的 payload 数组
- `msg.topics`：各输入消息的 topic 数组
- `msg.inputCount`：输入端口数量

示例：

```javascript
// Function Inputs = 3，Input mode = Auto / Combine
const first = msg.inputs[0];
const second = msg.inputs[1];
const third = msg.inputs[2];

msg.payload = {
  first: first.payload,
  second: second.payload,
  third: third.payload,
  topics: msg.topics
};
return msg;
```

说明：

- 每个上游节点必须连接到 **不同的输入端口**；连接到同一个端口的多条线只会保留最后一条。
- 等待期间节点状态显示 `waiting 1/3`、`waiting 2/3`；集齐后状态为 `combined 3/3`。
- 默认等待超时为 5 秒。超时后会以已到达的数据执行一次，缺失槽位为 `null`，并设置 `msg.incomplete = true`。
- 如果希望每个输入消息独立执行，将 `Input mode` 改为 `Each message separately`。
- 超时时间可在 Function 节点属性中通过 `Combine timeout (ms)` 调整。

## Calculate 逻辑计算节点

`Calculate` 节点位于 **Logic** 分组，默认有 2 个输入端口（可在 Ports 中配置为最多 8 个），用于对多个上游节点的数值做计算。

每个输入端口都必须接收一条上游消息。每个输入都可以设置系数（默认 `1`）；第 2 个及之后的输入还可以选择 `+ − × ÷`。计算遵循常规数学优先级：乘除优先于加减，同级运算按从左到右执行。若要使用固定数值，可通过 **Static Value** 节点提供输入。

例如：

```text
输入 1: 上游发来 2，系数 1
输入 2: 上游发来 3，系数 2，operator +
输入 3: 上游发来 4，系数 1，operator +

计算过程：2 + (2 × 3) + 4 = 12
```

三个上游节点分别连接 input 1、input 2、input 3 即可。每个输入值先乘以自己的系数，再按运算符优先级计算。最终结果始终写入 `msg.payload`，连接 Debug 节点即可看到。

### 配置项

- **Input property**：从输入消息读取数值的属性路径，默认 `payload`。
- **Inputs**：可视化编辑每个输入的系数和运算符；输入值来自连接到对应端口的消息。
- **Decimal places**：结果保留小数位，默认 `2`；设为 `-1` 保留完整精度。
- **Wait timeout (ms)**：等待所有输入端口的最长时间，默认 `5000`。

### 运行规则

- 节点会等待所有输入端口各收到一条消息后再计算。
- 同一输入端口在等待期间重复收到消息时，以最后一条为准。
- 上游节点必须连接到不同的输入端口。
- 非数字输入、除零或等待超时会在 Debug 面板产生错误。
- 输出消息保留第一个输入消息的其他属性，并附带：
  - `msg.values`：按端口顺序解析出的数值数组
  - `msg.coefficients`：按端口顺序应用的系数数组
  - `msg.inputs`：按端口顺序的原始消息数组
  - `msg.operators`：第 2 个输入起使用的运算符数组

![Calculate node](docs/calculate.png)

## Inject 的 Cron 定时

Inject 的 **Schedule** 支持两种模式：

- **Repeat every N seconds**：原有的固定间隔模式。
- **Cron / calendar schedule**：按日历时间运行，例如每天 09:00、工作日 09:00、每月 1 日。

选择 Cron 后，Inspector 会显示一个友好的可视化编辑器，不需要先记住 Cron 语法：

- **常用预设**：每分钟、每小时、每天 09:00、工作日 09:00、每周一 09:00、每月 1 日 09:00。
- **运行频率**：每隔几分钟、每隔几小时、每天、每周、每月。
- 每周模式可以直接点选星期几；每月模式直接选择日期。
- 编辑器会实时显示生成的 Cron 表达式、中文说明和接下来 3 次运行时间。
- 高级用户可以切换到 **高级：直接填写 Cron**，使用标准 5 段表达式：

```text
分钟 小时 日 月 星期
0    9    *  *  1,2,3,4,5
```

例如：

- `0 9 * * *`：每天 09:00
- `0 9 * * 1,2,3,4,5`：工作日 09:00
- `*/15 * * * *`：每 15 分钟
- `0 9 1 * *`：每月 1 日 09:00

说明：

- 时区使用应用服务器本地时区。
- 非法 Cron 会在部署时被拒绝，并在编辑器内提前提示错误。
- 重新部署会取消旧部署的 Cron 定时器，不会重复触发。
- “Send once on deploy” 仍然可用：勾选后部署时会立即发送一次，然后继续按 Cron 计划执行。

![Inject cron schedule](docs/cron-inject.png)

## HTTP API 与工作流端点

工作流内的 HTTP In 节点挂载在 `/hook` 下：

```bash
curl "http://localhost:8080/hook/hello?name=Studio"
```

MQTT 节点在部署时建立连接。MQTT In 订阅成功后会把消息注入流程；MQTT Out 在每条消息到达时发布。详见 [docs/MQTT.md](docs/MQTT.md)。

```text
sensors/+/temperature ──► MQTT In ──► Function ──► Debug
HTTP In /ingest ──► Change ──► MQTT Out (flowengine/out)
```

平台管理 API：

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| GET | `/api/health` | 健康检查 |
| GET | `/api/workspace` | 读取工作区 |
| PUT | `/api/workspace` | 保存草稿 |
| POST | `/api/workspace/deploy` | 保存并部署 |
| POST | `/api/flows/{flowId}/nodes/{nodeId}/trigger` | 触发 Inject 等节点 |
| POST | `/api/cron/preview` | 校验 Cron 并返回接下来 3 次运行时间 |
| GET | `/api/runtime/status` | 部署、消息数、错误、端点、客户端 |
| GET | `/api/runtime/debug?limit=100` | 最近的 Debug 历史 |
| DELETE | `/api/runtime/debug` | 清空 Debug 历史 |
| POST | `/api/runtime/stop` | 停止运行时 |
| GET | `/api/node-types` | 节点定义与插件目录 |
| GET | `/api/plugins` | 插件列表 |
| POST | `/api/plugins/reload` | 重新扫描 JS / Java JAR 插件 |
| POST | `/api/script/validate` | 校验 JavaScript 语法 |
| WS | `/ws/events` | 实时事件流 |

## 二次开发

详见 [docs/PLUGIN_API.md](docs/PLUGIN_API.md)。

最简单的 JavaScript 插件：

```javascript
// data/plugins/uppercase.js
module.exports = {
  type: "uppercase",
  name: "Uppercase",
  category: "Custom",
  color: "#DB2777",
  icon: "case-upper",
  inputs: 1,
  outputs: 1,
  defaults: [
    { name: "property", label: "Property", type: "text", defaultValue: "payload" }
  ],
  execute(msg, config, node) {
    msg.payload = String(msg.payload).toUpperCase();
    node.status({ fill: "green", text: "upper" });
    return msg;
  }
};
```

将文件放入 `data/plugins`，在运行时面板点击 **Reload**，新节点会立即出现在调色板中。

Java 节点实现 `dev.flowengine.runtime.NodeModule`，注册为 Spring Bean 后重启即可；也可以打成 JAR 放入 `data/plugins`，通过 `META-INF/services/dev.flowengine.runtime.NodeModule` 被加载。

## 目录结构

```text
FlowEngine/
├── backend/                  Spring Boot 运行时与 REST/WS API
│   ├── src/main/java/dev/flowengine/
│   │   ├── api/              控制器
│   │   ├── events/           WebSocket 事件发布
│   │   ├── js/               Rhino 沙箱与 JS API
│   │   ├── model/            工作区、节点、定义模型
│   │   ├── nodes/            15 个内置节点（含 MQTT In/Out、Calculate）
│   │   ├── mqtt/             MQTT 客户端、连接生命周期、订阅
│   │   ├── plugins/          JS / Java JAR 插件加载
│   │   ├── runtime/          部署、调度、消息引擎
│   │   ├── service/          节点目录、SQLite 工作区存储
│   │   └── util/
│   └── src/test/java/        JUnit 测试
├── frontend/                 React 可视化编辑器
│   └── src/components/       画布、调色板、Inspector、Debug、Runtime
├── data/
│   ├── flowengine.db         SQLite 数据库（首次启动自动创建）
│   ├── workspace.json        旧版 JSON（存在时自动迁移并归档）
│   └── plugins/              JS / JAR 插件目录
├── docs/
├── build.ps1 / build.cmd / build.sh
├── start.ps1 / start.cmd / start.sh
└── LICENSE / README.md
```

## 配置

| 环境变量 | 默认值 | 说明 |
| --- | --- | --- |
| `PORT` | `8080` | HTTP 端口 |
| `FLOWENGINE_DATA_DIR` | `./data` | 数据目录 |
| `FLOWENGINE_DB_PATH` | 空 | 自定义 SQLite 文件；空则使用 `<data-dir>/flowengine.db` |
| `FLOWENGINE_AUTO_DEPLOY` | `true` | 启动时是否自动部署上次工作区 |
| `FLOWENGINE_CORS_ORIGINS` | `*` | API / Hook 允许的来源，逗号分隔 |
| `FLOWENGINE_HTTP_REQUEST_TIMEOUT_MS` | `15000` | HTTP In 等待 Response 节点的时间 |
| `FLOWENGINE_MQTT_CONNECT_TIMEOUT_MS` | `5000` | MQTT 初始连接超时 |
| `FLOWENGINE_MQTT_KEEPALIVE_SECONDS` | `60` | MQTT keep-alive 秒数 |

示例：

```powershell
$env:PORT=9090
$env:FLOWENGINE_DATA_DIR="D:\flow-data"
java -jar backend\target\flowengine-1.0.0.jar
```

## 测试

```powershell
cd backend
.\mvnw.cmd test

cd ..\frontend
npm.cmd run build
```

测试覆盖：

- Rhino 脚本变换、`node.send`、上下文持久化、插件、死循环熔断、Java 访问隔离。
- 工作区部署、HTTP In/Response、Debug 事件、JavaScript 插件、未知节点校验、REST API。
- SQLite 建表、事务保存、重新加载、旧 JSON 迁移和自定义数据库路径。
- 可配置端口：Function 多输出路由、端口数量持久化、非法端口拒绝部署。
- MQTT 配置校验、内置 Moquette broker 的订阅/发布、JSON payload 解析。
- `PropertyPath` 与 Mustache 模板。
- Java ServiceLoader 插件 JAR 加载。

## 设计与限制

- 工作区存储在单个 SQLite 文件中，适合本地/单实例；多实例部署需要共享数据库和分布式调度。
- SQLite 已启用 WAL 与事务写入；数据库文件默认是 `data/flowengine.db`。
- MQTT In 在部署时异步连接 broker；broker 不可达时节点变红并在 Debug 面板显示错误，修复后重新 Deploy 即可重连。
- MQTT Out 使用独立客户端，首次发布时建立连接；重新部署/停止 Runtime 会关闭旧客户端。
- 端口默认最大 8 个；额外输出是否产生消息取决于具体节点实现，Function 和 JavaScript 插件支持任意输出索引。
- 消息节点异步执行，不保证跨分支的严格顺序；同一节点内保持顺序。
- 部署会取消旧部署的 Delay/定时器；进行中的节点可以自然结束，新消息只进入新部署。
- HTTP In 必须最终到达 HTTP Response 节点，否则请求会在超时后返回 504。
- JavaScript 是本地可信扩展模型：有指令数限制和 Java 类隔离，但不是操作系统级安全边界。
- 本项目默认无认证，适合本地/内网使用；对外暴露前请加反向代理认证、HTTPS 与网络访问控制。
- Java JAR 插件在 Windows 上会持有 `.jar` 文件句柄，替换插件前先停止服务。

## License

MIT。可自由用于学习、内部工具和二次开发。
