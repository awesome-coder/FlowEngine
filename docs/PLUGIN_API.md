# FlowEngine 节点扩展开发指南

FlowEngine 的节点是数据驱动的：后端注册一个 `NodeModule`，返回 `NodeDefinition`，前端自动生成调色板条目和配置表单。新增节点不需要改 React 代码。

三种扩展方式：

| 方式 | 放置位置 | 是否重启 | 适用场景 |
| --- | --- | --- | --- |
| JavaScript 插件 | `data/plugins/*.js` | 否，点击 Reload 即可 | 消息转换、轻量集成、原型验证 |
| Spring Bean | `backend/src/main/java/**` | 是 | 需要注入 Spring 服务、连接池、复杂逻辑 |
| Java JAR | `data/plugins/*.jar` | 是（或 Reload） | 独立分发、团队内复用、二进制插件 |

## 前后端如何衔接

自定义节点不需要写 React 组件，前后端通过 `NodeDefinition` 元数据衔接：

```text
NodeModule.definition()
        │
        ▼
NodeRegistry（内置 + Java JAR + JavaScript）
        │
        ▼
GET /api/node-types
        │
        ▼
React App 启动时读取 catalog
        │
        ├── Palette：按 category 分组，显示 name/color/icon/description
        ├── Canvas：按 inputs/outputs/maxInputs/maxOutputs 生成端口
        ├── Inspector：按 fields 自动生成配置表单
        └── 保存/部署：节点 config 原样提交给后端 execute()
```

前端只读取**元数据**，不会执行后端代码。运行时仍由后端 `NodeModule.execute()` 处理消息。

### 必须提供的元数据

| 字段 | 说明 |
| --- | --- |
| `type` | 唯一节点类型，前端和后端都用它关联节点 |
| `name` | 调色板显示名称 |
| `category` | 分组名，`Custom` 会出现在自定义分组 |
| `color` | 节点主色，例如 `#DB2777` |
| `icon` | lucide 图标名，未知时回退为 `Box` |
| `inputs` / `outputs` | 默认输入/输出端口数 |
| `maxInputs` / `maxOutputs` | 可选，端口配置上限；默认 8 |
| `fields` 或 `defaults` | 配置表单 schema，推荐数组形式 |
| `outputLabels` / `keywords` | 可选，输出端口标签和搜索关键词 |

### 配置字段类型

前端支持：

`text`、`textarea`、`code`、`number`、`boolean`、`select`、`json`、`password`

例如：

```javascript
defaults: [
  { name: "property", label: "Property", type: "text", defaultValue: "payload" },
  { name: "mode", label: "Mode", type: "select", defaultValue: "fast",
    options: [{ value: "fast", label: "Fast" }, { value: "safe", label: "Safe" }] },
  { name: "enabled", label: "Enabled", type: "boolean", defaultValue: true }
]
```

前端会根据 `fields` 自动渲染表单；保存时这些字段进入 `node.config`，后端在 `execute()` 中通过 `node.getConfig()` 读取。

### 刷新与排查

- **JavaScript 插件**：放入 `data/plugins/*.js`，点击 Runtime 面板的 **Reload plugins**，前端会重新请求 `/api/node-types`。
- **Spring Bean**：新增或修改后重启后端。
- **Java JAR**：放入 `data/plugins/*.jar` 后重启或 Reload。
- 节点没出现时，先检查：
  - `GET /api/node-types` 是否包含该 `type`；
  - `GET /api/plugins` 中的 `status` / `warnings`；
  - `type` 是否唯一，是否匹配 `[a-z][a-z0-9-]{1,48}`；
  - 是否与已有节点类型冲突（冲突节点会被跳过）。
- 自定义节点字段为空时，检查 `defaults` / `fields` 是否确实返回在 `/api/node-types` 的 `fields` 数组中。

---

## 一、JavaScript 插件

### 1. 完整示例

```javascript
// data/plugins/compact.js
module.exports = {
  type: "compact",                 // 必填，小写字母/数字/短横线
  name: "Compact",                 // 调色板显示名称
  category: "Custom",              // 分组
  color: "#DB2777",                // 节点主色
  icon: "puzzle",                  // lucide 图标名，未知则显示 Box
  description: "Compact a message property into a JSON string.",
  inputs: 1,                       // 输入端口数，0 或 1
  outputs: 1,                     // 输出端口数
  outputLabels: ["out"],
  keywords: ["json", "compact"],

  // 配置表单。可以直接写数组（推荐），也可以写 { property: "payload" } 简写。
  defaults: [
    {
      name: "property",
      label: "Property",
      type: "text",
      defaultValue: "payload",
      help: "Dot path of the value to compact.",
      required: true
    }
  ],

  // 每个消息调用一次，必须同步返回。
  execute: function (msg, config, node) {
    var value = msg[config.property || "payload"];
    msg.payload = JSON.stringify(value);
    node.status({ fill: "green", shape: "dot", text: "compacted" });
    return msg;
  }
};
```

放入文件后：

1. Runtime 面板 → **Reload**；
2. 新节点出现在 palette 的 `Custom` 分组；
3. 拖入画布、配置、Deploy。

也可以直接调用：

```bash
curl -X POST http://localhost:8080/api/plugins/reload
```

### 2. 配置字段 schema

`defaults` / `fields` 数组中的每一项：

| 字段 | 类型 | 说明 |
| --- | --- | --- |
| `name` | string | 配置 key，必填 |
| `label` | string | 表单标签，默认取 name |
| `type` | string | `text` `textarea` `code` `number` `boolean` `select` `json` `password` |
| `defaultValue` / `default` | any | 默认值 |
| `options` | `[{value,label}]` 或 `string[]` | `select` 选项 |
| `placeholder` | string | 输入占位符 |
| `help` | string | 字段说明 |
| `required` | boolean | 是否必填 |
| `min` / `max` | number | 数字范围 |
| `rows` | number | 文本/代码行数 |
| `language` | string | 代码编辑器语言标签 |

`json` 字段会自动校验 JSON 并格式化为对象；`code` 字段带行号、Tab 缩进和语法检查（language 含 `javascript` 时）。

### 3. 运行时 API

```javascript
module.exports = {
  type: "my-node",
  name: "My Node",
  inputs: 1,
  outputs: 2,
  defaults: {},
  execute(msg, config, node) {
    node.send(msg, 0);              // 发到输出 0
    node.send({ payload: "side" }, 1); // 发到输出 1

    node.status({ fill: "green", shape: "dot", text: "ok" });
    node.log("hello");
    node.warn("careful");
    node.error("something went wrong");

    context.set("count", (context.get("count") || 0) + 1);
    flow.set("last", msg.payload);
    global.set("started", true);

    return null;                    // 已经 node.send，无需 return
  }
};
```

在插件执行函数中可直接使用：

| 名称 | 说明 |
| --- | --- |
| `msg` | 消息对象 |
| `config` | 合并默认值后的节点配置 |
| `node.send(msg, output?)` | 发送消息 |
| `node.status({fill, shape, text})` | 更新节点状态 |
| `node.log/warn/error/debug` | 日志与 Debug 面板 |
| `context` / `flow` / `global` | 节点 / Flow / Runtime 级持久上下文 |
| `env.get(name)` | 环境变量 |
| `console` | 日志 |

返回值的处理规则：

- 返回一个对象：发送到输出 0；
- 返回对象数组：依次发送到输出 0；
- 返回二维数组：`[[m1], [m2]]` 映射到多个输出；
- 返回 `null` / `undefined`：不因返回值发送（`node.send` 仍生效）。

### 4. 限制

- Rhino 提供 ES6 附近语法（`const`、箭头函数、模板字符串、解构、Map/Set 等），不是 Node.js 22 的完整语义。
- 无 `require`、`fs`、`child_process`、网络模块、`setTimeout`。
- 同步执行；脚本执行有指令预算（默认 2500 万条）。死循环会被中断并显示错误。
- `Packages`、`java` 等 Java 访问被禁用；脚本只能使用注入的 API。
- 每个消息重新创建插件模块作用域；需要状态请用 `context/flow/global`。
- 插件顶部代码在加载时也会执行一次以读取元数据，请保持无副作用。

---

## 二、Spring Bean Java 节点

### 1. 实现接口

```java
package dev.flowengine.nodes;

import dev.flowengine.model.*;
import dev.flowengine.runtime.*;
import org.springframework.stereotype.Component;

import java.util.Map;

@Component
public class SlugifyNode implements NodeModule {

    private static final NodeDefinition DEFINITION = NodeDefinition.builder("slugify", "Slugify")
            .category("Custom")
            .color("#0EA5E9")
            .icon("type")
            .description("Turn a string into a URL-safe slug.")
            .inputs(1)
            .outputs(1)
            .fields(
                    FieldDefinition.text("property", "Property", "payload")
            )
            .build();

    @Override
    public String type() {
        return "slugify";
    }

    @Override
    public NodeDefinition definition() {
        return DEFINITION;
    }

    @Override
    public void execute(NodeExecutionContext ctx, FlowNode node, Map<String, Object> msg) {
        String property = String.valueOf(node.getConfig().getOrDefault("property", "payload"));
        Object value = dev.flowengine.util.PropertyPath.get(msg, property);
        String slug = String.valueOf(value)
                .toLowerCase()
                .replaceAll("[^a-z0-9]+", "-")
                .replaceAll("(^-|-$)", "");
        dev.flowengine.util.PropertyPath.set(msg, property, slug);
        ctx.status("green", "slugified");
        ctx.send(msg);
    }
}
```

放在 `dev.flowengine` 子包下（Spring Boot 默认扫描范围），启动后自动注册。若放在外部包，需要在主应用上增加 `@ComponentScan`。

### 2. `NodeModule` 接口

```java
public interface NodeModule {
    String type();
    NodeDefinition definition();

    void execute(NodeExecutionContext ctx, FlowNode node, Map<String, Object> msg) throws Exception;
}
```

`NodeExecutionContext` 主要方法：

```java
String flowId();
String nodeId();
String nodeName();
Map<String, Object> config();

void send(Map<String, Object> msg);
void send(Map<String, Object> msg, int output);
void status(NodeStatus status);
void status(String fill, String text);
void log(String level, String message);
void emitDebug(String level, Object data, String format);
void error(String message);
boolean respond(int statusCode, Map<String, String> headers, Object body);

Map<String, Object> nodeContext();
Map<String, Object> flowContext();
Map<String, Object> globalContext();

boolean isCancelled();
void schedule(long delayMs, Runnable action);
Map<String, Object> copyMessage(Map<String, Object> msg);
```

- 需要异步/延时用 `ctx.schedule(...)`，不要 `Thread.sleep`。
- 需要 HTTP 响应时调用 `ctx.respond(...)`，并确保节点部署在 HTTP In 之后。
- 抛异常会被运行时捕获：写 Debug、把节点标红、给 HTTP 请求返回 500。

### 3. `NodeDefinition` 构建器

```java
NodeDefinition.builder("my-node", "My Node")
    .category("Custom")        // Input/Common/Function/Network/Output/Custom
    .color("#8B5CF6")
    .icon("sparkles")
    .badge("JS")
    .description("...")
    .inputs(1)
    .outputs(2)
    .maxInputs(8)              // 可选，默认 8；0 表示该方向不可配置
    .maxOutputs(8)
    .outputLabels("ok", "error")
    .keywords("demo", "custom")
    .fields(
        FieldDefinition.text("property", "Property", "payload"),
        FieldDefinition.select("mode", "Mode", "fast",
                FieldDefinition.FieldOption.of("fast", "Fast"),
                FieldDefinition.FieldOption.of("safe", "Safe")),
        FieldDefinition.code("code", "Script", "...", "javascript")
    )
    .build();
```

字段工厂：`text`、`textarea`、`code`、`number`、`bool`、`select`、`json`、`secret`，复杂字段用 `FieldDefinition.builder(...)`。

节点级端口覆盖由 `FlowNode.inputCount/outputCount` 保存。节点实现应使用 `ctx.outputCount()` 判断当前允许的输出端口数，例如：

```java
if (ctx.outputCount() > 1) {
    ctx.send(msg, 1);
}
```

JavaScript 插件和 Function 节点可以直接使用 `node.send(msg, outputIndex)`，端口上限会自动取自 effective count。

Function 节点还支持多输入聚合：当 effective input count > 1 时，默认 `inputMode=auto` 会按端口索引收集消息，集齐后执行一次脚本。脚本可通过 `msg.inputs[0].payload` 等读取，`msg.payload` 是按输入端口排序的 payload 数组；超时未集齐时 `msg.incomplete=true` 且缺失槽位为 null。

### 4. JavaScript 插件端口元数据

如果需要自定义端口上限：

```javascript
module.exports = {
  type: "multi-out",
  name: "Multi Out",
  inputs: 1,
  outputs: 2,
  maxInputs: 4,
  maxOutputs: 8,
  outputLabels: ["ok", "error"],
  defaults: [],
  execute(msg, config, node) {
    node.send(msg, 0);
    if (node.outputCount > 1) node.send({ ...msg, error: true }, 1);
    return null;
  }
};
```

`node.outputCount` 在脚本中表示当前节点实际配置的输出数量。实际可获得的最大值由插件的 `maxOutputs` 与节点覆盖值共同限制。

---

## 三、Java JAR 插件

适合独立分发。服务提供者接口是 `dev.flowengine.runtime.NodeModule`。

### 1. 插件项目

`pom.xml`：

```xml
<project>
  <modelVersion>4.0.0</modelVersion>
  <groupId>com.example</groupId>
  <artifactId>flowengine-demo-nodes</artifactId>
  <version>1.0.0</version>

  <properties>
    <maven.compiler.release>21</maven.compiler.release>
  </properties>

  <dependencies>
    <dependency>
      <groupId>dev.flowengine</groupId>
      <artifactId>flowengine</artifactId>
      <version>1.0.0</version>
      <scope>provided</scope>
    </dependency>
  </dependencies>
</project>
```

先把主工程安装到本地仓库：

```powershell
cd backend
.\mvnw.cmd -DskipTests install
```

插件类：

```java
package com.example;

import dev.flowengine.model.*;
import dev.flowengine.runtime.*;
import java.util.Map;

public class HelloNode implements NodeModule {
    private static final NodeDefinition DEFINITION = NodeDefinition.builder("hello-jar", "Hello JAR")
            .category("Custom")
            .color("#22C55E")
            .inputs(1)
            .outputs(1)
            .build();

    public String type() { return "hello-jar"; }
    public NodeDefinition definition() { return DEFINITION; }

    public void execute(NodeExecutionContext ctx, FlowNode node, Map<String, Object> msg) {
        msg.put("payload", "Hello from a Java JAR");
        ctx.send(msg);
    }
}
```

注册服务文件：

```text
src/main/resources/META-INF/services/dev.flowengine.runtime.NodeModule
```

内容：

```text
com.example.HelloNode
```

### 2. 打包与安装

```powershell
mvn package
Copy-Item target\flowengine-demo-nodes-1.0.0.jar ..\data\plugins\
```

重启后端，或在 Runtime 面板点击 **Reload**。

注意：

- 插件 JAR 使用独立 `URLClassLoader`，父加载器是应用类加载器；主工程依赖由父加载器提供。
- 如果插件需要第三方库，请打成 shaded/fat JAR（但不要打包主工程依赖）。
- Windows 下运行时会持有 JAR 文件句柄，替换前先停止服务。
- 插件类必须有无参构造函数（ServiceLoader 要求）。
- 同一个 `type` 冲突时，内置节点优先，插件被跳过并在 Runtime 面板显示警告。

---

## 四、开发与测试建议

```powershell
# 后端单元/集成测试
cd backend
.\mvnw.cmd test

# 前端类型检查与构建
cd ..\frontend
npm.cmd run typecheck
npm.cmd run build
```

新增内置节点时建议：

1. 在 `backend/src/main/java/dev/flowengine/nodes/` 新建 `@Component`；
2. 在 `default-workspace.json` 增加一个演示节点（可选）；
3. 在 RuntimeIntegrationTest 覆盖执行路径；
4. 确认 `GET /api/node-types` 已返回新定义；
5. 用浏览器验证配置表单与连线。

## 五、HTTP 与消息语义

- 消息是 `Map<String,Object>`，脚本中表现为普通对象。
- 每个输出端口可以连接多条线，运行时为每条线深拷贝消息。
- 节点可在一次执行中 `send` 多次；异步 Delays 不会阻塞其他消息。
- 最大跳数 256，超过后丢弃并报错，避免环路打爆线程。
- 顶层 HTTP In 的执行链必须到达 HTTP Response；否则 15 秒后返回 504。
- `req` 包含 `method/path/remoteAddress/headers/query/params`；`payload` 为解析后的请求体。
- HTTP Response 的 `headers` 配置会与 `msg.headers` 合并，body 为对象时自动 JSON 序列化。
