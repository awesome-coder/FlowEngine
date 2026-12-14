import { useState } from 'react';
import { Alert, Button, Card, Table, Tabs, Tag } from 'antd';
import { AppstoreOutlined, BookOutlined, CheckOutlined, CodeOutlined, CopyOutlined, ExportOutlined, RocketOutlined, ToolOutlined } from '@ant-design/icons';
import { Modal } from './Modal';

const JS_SNIPPET = `const name = msg.payload?.name ?? "world";

msg.topic = "greeting";
msg.payload = {
  message: \`Hello, \${name}!\`,
  at: new Date().toISOString()
};

node.status({ fill: "green", shape: "dot", text: "sent" });
return msg;`;
const SEND_SNIPPET = `// Send to a specific output
node.send(msg, 0);

// Fan-out multiple messages
node.send([msgA, msgB]);

// Persistent context
context.set("counter", (context.get("counter") || 0) + 1);
flow.set("lastUser", msg.payload.id);
global.set("startedAt", Date.now());`;
const PLUGIN_SNIPPET = `// data/plugins/compact.js
module.exports = {
  type: "compact",
  name: "Compact",
  category: "Custom",
  color: "#DB2777",
  icon: "puzzle",
  inputs: 1,
  outputs: 1,
  defaults: [
    { name: "property", label: "Property",
      type: "text", defaultValue: "payload" }
  ],
  execute(msg, config, node) {
    msg.payload = JSON.stringify(msg[config.property]);
    node.status({ fill: "green", text: "compacted" });
    return msg;
  }
};`;
const JAVA_SNIPPET = `@Component
public class SlugifyNode implements NodeModule {

  public String type() { return "slugify"; }

  public NodeDefinition definition() {
    return NodeDefinition.builder("slugify", "Slugify")
        .category("Custom")
        .color("#0EA5E9")
        .inputs(1)
        .outputs(1)
        .fields(FieldDefinition.text("property", "Property", "payload"))
        .build();
  }

  public void execute(NodeExecutionContext ctx, FlowNode node,
                      Map<String, Object> msg) {
    // transform message...
    ctx.send(msg);
  }
}`;

export function HelpModal({ onClose }) {
    const items = [
        { key: 'start', label: (<span><RocketOutlined/> Getting started</span>), children: <StartHelp/> },
        { key: 'javascript', label: (<span><CodeOutlined/> JavaScript</span>), children: <JavaScriptHelp/> },
        { key: 'extend', label: (<span><AppstoreOutlined/> Extend</span>), children: <ExtendHelp/> },
    ];
    return (<Modal title="FlowEngine field guide" subtitle="Everything you need to build, run and extend visual flows." icon="sparkles" accent="#6366F1" size="xl" onClose={onClose} footer={<>
          <span className="modal-footer-note">
            <BookOutlined/> Docs live in README.md and docs/PLUGIN_API.md
          </span>
          <span className="modal-footer-spacer"/>
          <Button type="primary" onClick={onClose}>Got it</Button>
        </>}>
      <Tabs className="help-tabs" tabPosition="left" items={items}/>
    </Modal>);
}

function StartHelp() {
    return (<div className="help-section">
      <h2>From canvas to live automation in three steps.</h2>
      <div className="step-grid">
        <Card className="step-card" size="small">
          <Tag color="blue" variant="filled">01</Tag>
          <AppstoreOutlined/>
          <h3>Add and wire nodes</h3>
          <p>Drag from the palette, then drag from a right-side port into the next node's left port.</p>
        </Card>
        <Card className="step-card" size="small">
          <Tag color="purple" variant="filled">02</Tag>
          <RocketOutlined/>
          <h3>Deploy the workspace</h3>
          <p>The Java runtime compiles all flows into an immutable deployment and starts HTTP endpoints.</p>
        </Card>
        <Card className="step-card" size="small">
          <Tag color="green" variant="filled">03</Tag>
          <CodeOutlined/>
          <h3>Trigger and observe</h3>
          <p>Press play on an Inject node or call /hook/hello, then watch the Debug panel stream results.</p>
        </Card>
      </div>

      <h3 className="help-subhead">Keyboard shortcuts</h3>
      <div className="shortcut-grid">
        <Shortcut keys="Ctrl / ⌘ + S" label="Save draft"/>
        <Shortcut keys="Ctrl / ⌘ + Enter" label="Deploy workspace"/>
        <Shortcut keys="Delete / Backspace" label="Delete selection"/>
        <Shortcut keys="Ctrl / ⌘ + Z" label="Undo last change"/>
        <Shortcut keys="Ctrl / ⌘ + Shift + Z" label="Redo"/>
        <Shortcut keys="Double-click node" label="Open full node editor"/>
      </div>

      <Alert className="help-callout" type="info" showIcon icon={<ToolOutlined/>} title="HTTP endpoints are mounted under /hook" description={<>
          An HTTP In node with path <code>/hello</code> is available at <code>/hook/hello</code>. Connect it to an
          HTTP Response node so requests complete with a status, headers and body.
        </>}/>
    </div>);
}

function JavaScriptHelp() {
    const rows = [
        { key: 'msg', api: 'msg', description: 'The current message object. Mutate and return it.' },
        { key: 'node.send', api: 'node.send(msg, output?)', description: 'Emit one or many messages independently of the return value.' },
        { key: 'node.status', api: 'node.status({fill, shape, text})', description: 'Show live status on the node in the editor.' },
        { key: 'msg.inputs', api: 'msg.inputs', description: 'With multiple Function inputs, an array of messages ordered by input port index.' },
        { key: 'context', api: 'context', description: 'Persistent key/value store scoped to this node instance.' },
        { key: 'flow', api: 'flow', description: 'Persistent store shared by nodes in the same flow.' },
        { key: 'global', api: 'global', description: 'Shared by every deployed flow until the runtime stops.' },
        { key: 'env', api: 'env.get(name)', description: 'Read an environment variable from the host process.' },
    ];
    return (<div className="help-section">
      <h2>Write behavior, not boilerplate.</h2>
      <p className="help-lede">
        Function nodes execute JavaScript inside the Spring Boot process using Rhino. Messages are plain JSON objects;
        no Node.js sidecar is required.
      </p>
      <CodeBlock title="Transform a message" code={JS_SNIPPET}/>
      <CodeBlock title="Send, fan-out and persist state" code={SEND_SNIPPET}/>
      <Table size="small" pagination={false} className="help-table" columns={[
            { title: 'API', dataIndex: 'api', render: (value) => <code>{value}</code> },
            { title: 'Description', dataIndex: 'description' },
        ]} dataSource={rows}/>
      <Alert className="help-callout help-callout-amber" type="warning" showIcon icon={<CodeOutlined/>} title="Execution guardrails" description="Scripts are synchronous and limited to a 25M instruction budget. Use the Delay node for waiting, and the HTTP Request node for outbound calls."/>
    </div>);
}

function ExtendHelp() {
    return (<div className="help-section">
      <h2>Two ways to add a node type.</h2>
      <p className="help-lede">
        JavaScript plugins are hot-loaded from <code>data/plugins/*.js</code>. Java modules implement the same
        <code> NodeModule </code> interface and are discovered as Spring beans or loaded from JARs via
        <code> META-INF/services </code>.
      </p>
      <div className="extension-options">
        <Card className="extension-card" size="small">
          <Tag color="magenta" variant="filled">Fast path</Tag>
          <h3><AppstoreOutlined/> JavaScript plugin</h3>
          <p>Drop a file, reload plugins, then deploy. Perfect for glue logic and message transforms.</p>
        </Card>
        <Card className="extension-card" size="small">
          <Tag color="blue" variant="filled">JVM path</Tag>
          <h3><ToolOutlined/> Java node module</h3>
          <p>Full access to Spring services, connection pools and the typed runtime context. Package it as a Spring bean or a ServiceLoader JAR.</p>
        </Card>
      </div>
      <CodeBlock title="Drop-in JavaScript plugin" code={PLUGIN_SNIPPET}/>
      <CodeBlock title="Java extension point" code={JAVA_SNIPPET}/>
      <Alert className="help-callout" type="info" showIcon icon={<ExportOutlined/>} title="Full schema reference" description="See docs/PLUGIN_API.md for the field schema, lifecycle, NodeModule interface and packaging guidance."/>
    </div>);
}

function Shortcut({ keys, label }) {
    return (<div className="shortcut">
      <Tag variant="filled">{keys}</Tag>
      <span>{label}</span>
    </div>);
}

function CodeBlock({ title, code }) {
    const [copied, setCopied] = useState(false);
    const copy = async () => {
        try {
            await navigator.clipboard.writeText(code);
            setCopied(true);
            window.setTimeout(() => setCopied(false), 1400);
        }
        catch {
            setCopied(false);
        }
    };
    return (<Card className="help-code" size="small" title={title} extra={<Button size="small" type="text" icon={copied ? <CheckOutlined/> : <CopyOutlined/>} onClick={copy}>
          {copied ? 'Copied' : 'Copy'}
        </Button>}>
      <pre><code>{code}</code></pre>
    </Card>);
}
