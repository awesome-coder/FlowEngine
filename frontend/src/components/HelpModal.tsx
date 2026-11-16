import { useState } from 'react';
import { BookOpen, Boxes, Braces, Check, Copy, ExternalLink, Puzzle, Rocket, Terminal, Wrench } from 'lucide-react';
import { Modal } from './Modal';
import { cn } from '../utils';

type HelpTab = 'start' | 'javascript' | 'extend';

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

export function HelpModal({ onClose }: { onClose: () => void }) {
  const [tab, setTab] = useState<HelpTab>('start');

  return (
    <Modal
      title="FlowEngine field guide"
      subtitle="Everything you need to build, run and extend visual flows."
      icon="sparkles"
      accent="#6366F1"
      size="xl"
      onClose={onClose}
      footer={
        <>
          <span className="modal-footer-note">
            <BookOpen size={13} /> Docs live in README.md and docs/PLUGIN_API.md
          </span>
          <span className="modal-footer-spacer" />
          <button type="button" className="button button-primary" onClick={onClose}>
            Got it
          </button>
        </>
      }
    >
      <div className="help-layout">
        <nav className="help-nav">
          <button type="button" className={cn(tab === 'start' && 'help-nav-active')} onClick={() => setTab('start')}>
            <Rocket size={15} />
            <span>
              <strong>Getting started</strong>
              <small>Build your first flow</small>
            </span>
          </button>
          <button type="button" className={cn(tab === 'javascript' && 'help-nav-active')} onClick={() => setTab('javascript')}>
            <Braces size={15} />
            <span>
              <strong>JavaScript</strong>
              <small>Function node API</small>
            </span>
          </button>
          <button type="button" className={cn(tab === 'extend' && 'help-nav-active')} onClick={() => setTab('extend')}>
            <Puzzle size={15} />
            <span>
              <strong>Extend</strong>
              <small>Java & JS modules</small>
            </span>
          </button>
        </nav>

        <div className="help-content">
          {tab === 'start' ? <StartHelp /> : tab === 'javascript' ? <JavaScriptHelp /> : <ExtendHelp />}
        </div>
      </div>
    </Modal>
  );
}

function StartHelp() {
  return (
    <div className="help-section">
      <h2>From canvas to live automation in three steps.</h2>
      <div className="step-grid">
        <div className="step-card">
          <span className="step-number">01</span>
          <Boxes size={19} />
          <h3>Add and wire nodes</h3>
          <p>Drag from the palette, then drag from a right-side port into the next node's left port.</p>
        </div>
        <div className="step-card">
          <span className="step-number">02</span>
          <Rocket size={19} />
          <h3>Deploy the workspace</h3>
          <p>The Java runtime compiles all flows into an immutable deployment and starts HTTP endpoints.</p>
        </div>
        <div className="step-card">
          <span className="step-number">03</span>
          <Terminal size={19} />
          <h3>Trigger and observe</h3>
          <p>Press play on an Inject node or call /hook/hello, then watch the Debug panel stream results.</p>
        </div>
      </div>

      <h3 className="help-subhead">Keyboard shortcuts</h3>
      <div className="shortcut-grid">
        <Shortcut keys="Ctrl / ⌘ + S" label="Save draft" />
        <Shortcut keys="Ctrl / ⌘ + Enter" label="Deploy workspace" />
        <Shortcut keys="Delete / Backspace" label="Delete selection" />
        <Shortcut keys="Ctrl / ⌘ + Z" label="Undo last change" />
        <Shortcut keys="Ctrl / ⌘ + Shift + Z" label="Redo" />
        <Shortcut keys="Double-click node" label="Open full node editor" />
      </div>

      <div className="help-callout">
        <Wrench size={16} />
        <div>
          <strong>HTTP endpoints are mounted under /hook</strong>
          <p>
            An HTTP In node with path <code>/hello</code> is available at <code>/hook/hello</code>. Connect it to an
            HTTP Response node so requests complete with a status, headers and body.
          </p>
        </div>
      </div>
    </div>
  );
}

function JavaScriptHelp() {
  return (
    <div className="help-section">
      <h2>Write behavior, not boilerplate.</h2>
      <p className="help-lede">
        Function nodes execute JavaScript inside the Spring Boot process using Rhino. Messages are plain JSON objects;
        no Node.js sidecar is required.
      </p>
      <CodeBlock title="Transform a message" code={JS_SNIPPET} />
      <CodeBlock title="Send, fan-out and persist state" code={SEND_SNIPPET} />
      <div className="help-table">
        <div>
          <code>msg</code>
          <span>The current message object. Mutate and return it.</span>
        </div>
        <div>
          <code>node.send(msg, output?)</code>
          <span>Emit one or many messages independently of the return value.</span>
        </div>
        <div>
          <code>node.status({'{'}fill, shape, text{'}'})</code>
          <span>Show live status on the node in the editor.</span>
        </div>
        <div>
          <code>msg.inputs</code>
          <span>With multiple Function inputs, an array of messages ordered by input port index.</span>
        </div>
        <div>
          <code>context</code>
          <span>Persistent key/value store scoped to this node instance.</span>
        </div>
        <div>
          <code>flow</code>
          <span>Persistent store shared by nodes in the same flow.</span>
        </div>
        <div>
          <code>global</code>
          <span>Shared by every deployed flow until the runtime stops.</span>
        </div>
        <div>
          <code>env.get(name)</code>
          <span>Read an environment variable from the host process.</span>
        </div>
      </div>
      <div className="help-callout help-callout-amber">
        <Terminal size={16} />
        <div>
          <strong>Execution guardrails</strong>
          <p>
            Scripts are synchronous and limited to a 25M instruction budget. Use the Delay node for waiting, and the
            HTTP Request node for outbound calls.
          </p>
        </div>
      </div>
    </div>
  );
}

function ExtendHelp() {
  return (
    <div className="help-section">
      <h2>Two ways to add a node type.</h2>
      <p className="help-lede">
        JavaScript plugins are hot-loaded from <code>data/plugins/*.js</code>. Java modules implement the same
        <code> NodeModule </code> interface and are discovered as Spring beans or loaded from JARs via
        <code> META-INF/services </code>.
      </p>
      <div className="extension-options">
        <div className="extension-card">
          <span className="extension-badge">Fast path</span>
          <h3>
            <Puzzle size={17} /> JavaScript plugin
          </h3>
          <p>Drop a file, reload plugins, then deploy. Perfect for glue logic and message transforms.</p>
        </div>
        <div className="extension-card">
          <span className="extension-badge extension-badge-java">JVM path</span>
          <h3>
            <Boxes size={17} /> Java node module
          </h3>
          <p>Full access to Spring services, connection pools and the typed runtime context. Package it as a Spring bean or a ServiceLoader JAR.</p>
        </div>
      </div>
      <CodeBlock title="Drop-in JavaScript plugin" code={PLUGIN_SNIPPET} />
      <CodeBlock title="Java extension point" code={JAVA_SNIPPET} />
      <div className="help-callout">
        <ExternalLink size={16} />
        <div>
          <strong>Full schema reference</strong>
          <p>
            See <code>docs/PLUGIN_API.md</code> for the field schema, lifecycle, NodeModule interface and packaging
            guidance.
          </p>
        </div>
      </div>
    </div>
  );
}

function Shortcut({ keys, label }: { keys: string; label: string }) {
  return (
    <div className="shortcut">
      <kbd>{keys}</kbd>
      <span>{label}</span>
    </div>
  );
}

function CodeBlock({ title, code }: { title: string; code: string }) {
  const [copied, setCopied] = useState(false);
  const copy = async () => {
    try {
      await navigator.clipboard.writeText(code);
      setCopied(true);
      window.setTimeout(() => setCopied(false), 1400);
    } catch {
      setCopied(false);
    }
  };
  return (
    <div className="help-code">
      <div className="help-code-head">
        <span>{title}</span>
        <button type="button" onClick={copy}>
          {copied ? <Check size={12} /> : <Copy size={12} />} {copied ? 'Copied' : 'Copy'}
        </button>
      </div>
      <pre>
        <code>{code}</code>
      </pre>
    </div>
  );
}
