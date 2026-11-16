import {
  ArrowRight,
  Cable,
  Copy,
  Database,
  ExternalLink,
  GitBranch,
  Info,
  Link2,
  Play,
  Settings2,
  Trash2,
  TriangleAlert,
} from 'lucide-react';
import type {
  EndpointInfo,
  FlowEdgeModel,
  FlowModel,
  FlowNodeModel,
  NodeDefinition,
  NodeStatus,
  Workspace,
} from '../types';
import { endpointUrl } from '../api';
import { cn, effectiveInputs, effectiveOutputs, nodeStatusColor } from '../utils';
import { iconFor } from '../icons';
import { Badge } from './Primitives';
import { NodeConfigForm } from './NodeConfigForm';
import { PortConfigurator } from './PortConfigurator';

interface Props {
  workspace: Workspace;
  flow: FlowModel;
  node: FlowNodeModel | null;
  definition: NodeDefinition | null;
  edge: FlowEdgeModel | null;
  status: NodeStatus | null;
  deployed: boolean;
  endpoints: EndpointInfo[];
  onChangeNode: (patch: Partial<FlowNodeModel>) => void;
  onChangeConfig: (name: string, value: unknown) => void;
  onChangePorts: (inputCount: number, outputCount: number) => void;
  onDeleteNode: () => void;
  onDuplicateNode: () => void;
  onOpenNodeSettings: () => void;
  onTrigger: () => void;
  onDeleteEdge: () => void;
  onRenameFlow: (name: string) => void;
  onRenameWorkspace: (name: string) => void;
  onDeleteFlow: () => void;
}

export function Inspector({
  workspace,
  flow,
  node,
  definition,
  edge,
  status,
  deployed,
  endpoints,
  onChangeNode,
  onChangeConfig,
  onChangePorts,
  onDeleteNode,
  onDuplicateNode,
  onOpenNodeSettings,
  onTrigger,
  onDeleteEdge,
  onRenameFlow,
  onRenameWorkspace,
  onDeleteFlow,
}: Props) {
  if (node && definition) {
    return (
      <NodeInspector
        node={node}
        definition={definition}
        status={status}
        deployed={deployed}
        onChangeNode={onChangeNode}
        onChangeConfig={onChangeConfig}
        onChangePorts={onChangePorts}
        onDeleteNode={onDeleteNode}
        onDuplicateNode={onDuplicateNode}
        onOpenNodeSettings={onOpenNodeSettings}
        onTrigger={onTrigger}
      />
    );
  }

  if (edge) {
    return (
      <EdgeInspector
        edge={edge}
        flow={flow}
        onDelete={onDeleteEdge}
      />
    );
  }

  return (
    <FlowInspector
      workspace={workspace}
      flow={flow}
      endpoints={endpoints}
      deployed={deployed}
      onRenameFlow={onRenameFlow}
      onRenameWorkspace={onRenameWorkspace}
      onDeleteFlow={onDeleteFlow}
    />
  );
}

function NodeInspector({
  node,
  definition,
  status,
  deployed,
  onChangeNode,
  onChangeConfig,
  onChangePorts,
  onDeleteNode,
  onDuplicateNode,
  onOpenNodeSettings,
  onTrigger,
}: {
  node: FlowNodeModel;
  definition: NodeDefinition;
  status: NodeStatus | null;
  deployed: boolean;
  onChangeNode: (patch: Partial<FlowNodeModel>) => void;
  onChangeConfig: (name: string, value: unknown) => void;
  onChangePorts: (inputCount: number, outputCount: number) => void;
  onDeleteNode: () => void;
  onDuplicateNode: () => void;
  onOpenNodeSettings: () => void;
  onTrigger: () => void;
}) {
  const Icon = iconFor(definition.icon);
  return (
    <div className="inspector">
      <div className="inspector-node-head" style={{ borderColor: `${definition.color}44` }}>
        <span className="inspector-node-icon" style={{ background: `${definition.color}17`, color: definition.color }}>
          <Icon size={20} />
        </span>
        <div className="inspector-node-title">
          <input
            className="inspector-name-input"
            value={node.name}
            onChange={(event) => onChangeNode({ name: event.target.value })}
            placeholder={definition.name}
            aria-label="Node name"
          />
          <div className="inspector-node-meta">
            <span>{definition.name}</span>
            <span className="meta-divider">·</span>
            <code>{node.id}</code>
          </div>
        </div>
        <span
          className="inspector-status-dot"
          title={status?.text ?? 'No runtime status'}
          style={{ background: status ? nodeStatusColor(status.fill) : '#cbd5e1' }}
        />
      </div>

      {status?.text ? (
        <div className="inspector-status">
          <span style={{ background: nodeStatusColor(status.fill) }} />
          {status.text}
        </div>
      ) : null}

      <div className="inspector-pills">
        <span className="inspector-pill">
          <Link2 size={12} /> {effectiveInputs(node, definition)} in / {effectiveOutputs(node, definition)} out
        </span>
        <span className="inspector-pill">{definition.source === 'javascript' ? 'JavaScript plugin' : 'Built-in'}</span>
        {deployed ? <Badge tone="green">live</Badge> : <Badge tone="amber">draft</Badge>}
      </div>

      <p className="inspector-description">{definition.description}</p>

      <PortConfigurator node={node} definition={definition} onChange={onChangePorts} />

      <div className="inspector-divider">
        <span>Configuration</span>
        <button type="button" onClick={onOpenNodeSettings} title="Open full editor">
          <Settings2 size={13} /> Full editor
        </button>
      </div>

      <NodeConfigForm
        node={node}
        definition={definition}
        onChange={onChangeConfig}
        layout="inspector"
        onExpandCode={onOpenNodeSettings}
      />

      <div className="inspector-toggle-row">
        <div>
          <strong>Node enabled</strong>
          <span>Disabled nodes stay wired but stop processing.</span>
        </div>
        <button
          type="button"
          role="switch"
          aria-checked={!node.disabled}
          className={cn('switch', !node.disabled && 'switch-on')}
          onClick={() => onChangeNode({ disabled: !node.disabled })}
        >
          <span className="switch-thumb" />
        </button>
      </div>

      <div className="inspector-actions">
        {node.type === 'inject' ? (
          <button type="button" className="button button-primary" onClick={onTrigger} disabled={!deployed}>
            <Play size={13} fill="currentColor" /> Trigger
          </button>
        ) : null}
        <button type="button" className="button" onClick={onDuplicateNode}>
          <Copy size={13} /> Duplicate
        </button>
        <button type="button" className="button button-danger" onClick={onDeleteNode}>
          <Trash2 size={13} /> Delete
        </button>
      </div>
    </div>
  );
}

function EdgeInspector({
  edge,
  flow,
  onDelete,
}: {
  edge: FlowEdgeModel;
  flow: FlowModel;
  onDelete: () => void;
}) {
  const source = flow.nodes.find((node) => node.id === edge.source);
  const target = flow.nodes.find((node) => node.id === edge.target);
  return (
    <div className="inspector">
      <div className="inspector-section-title">
        <span className="inspector-section-icon">
          <Cable size={17} />
        </span>
        <div>
          <h2>Wire</h2>
          <p>A message connection between two nodes.</p>
        </div>
      </div>

      <div className="wire-card">
        <div className="wire-node">
          <span className="wire-node-dot" style={{ background: '#6366F1' }} />
          <div>
            <strong>{source?.name ?? edge.source}</strong>
            <span>Output {edge.sourcePort + 1}</span>
          </div>
        </div>
        <div className="wire-line">
          <span />
          <ArrowRight size={15} />
        </div>
        <div className="wire-node wire-node-target">
          <span className="wire-node-dot" style={{ background: '#22C55E' }} />
          <div>
            <strong>{target?.name ?? edge.target}</strong>
            <span>Input {edge.targetPort + 1}</span>
          </div>
        </div>
      </div>

      <dl className="wire-meta">
        <div>
          <dt>Wire id</dt>
          <dd>
            <code>{edge.id}</code>
          </dd>
        </div>
        <div>
          <dt>Ports</dt>
          <dd>
            out-{edge.sourcePort} → in
          </dd>
        </div>
      </dl>

      <div className="inspector-actions">
        <button type="button" className="button button-danger" onClick={onDelete}>
          <Trash2 size={13} /> Delete wire
        </button>
      </div>
    </div>
  );
}

function FlowInspector({
  workspace,
  flow,
  endpoints,
  deployed,
  onRenameFlow,
  onRenameWorkspace,
  onDeleteFlow,
}: {
  workspace: Workspace;
  flow: FlowModel;
  endpoints: EndpointInfo[];
  deployed: boolean;
  onRenameFlow: (name: string) => void;
  onRenameWorkspace: (name: string) => void;
  onDeleteFlow: () => void;
}) {
  const flowEndpoints = endpoints.filter((endpoint) => endpoint.flowId === flow.id);
  return (
    <div className="inspector">
      <div className="inspector-section-title">
        <span className="inspector-section-icon">
          <GitBranch size={17} />
        </span>
        <div>
          <h2>Flow settings</h2>
          <p>Nothing selected. Inspect the active canvas.</p>
        </div>
      </div>

      <div className="field">
        <label htmlFor="flow-name">Flow name</label>
        <input id="flow-name" value={flow.name} onChange={(event) => onRenameFlow(event.target.value)} />
      </div>
      <div className="field">
        <label htmlFor="workspace-name">Workspace name</label>
        <input
          id="workspace-name"
          value={workspace.name}
          onChange={(event) => onRenameWorkspace(event.target.value)}
        />
      </div>

      <div className="flow-stats">
        <div>
          <Database size={15} />
          <strong>{flow.nodes.length}</strong>
          <span>Nodes</span>
        </div>
        <div>
          <Cable size={15} />
          <strong>{flow.edges.length}</strong>
          <span>Wires</span>
        </div>
        <div>
          <ExternalLink size={15} />
          <strong>{flowEndpoints.length}</strong>
          <span>Endpoints</span>
        </div>
      </div>

      <div className="inspector-divider">
        <span>Deployment</span>
        <Badge tone={deployed ? 'green' : 'amber'}>{deployed ? 'live' : 'draft'}</Badge>
      </div>
      <div className="flow-deploy-note">
        <Info size={14} />
        <p>
          {deployed
            ? 'This flow is running. Deploy again after edits to publish a new runtime snapshot.'
            : 'Press Deploy in the header to publish all flows to the Java runtime.'}
        </p>
      </div>

      {flowEndpoints.length ? (
        <div className="flow-endpoints">
          {flowEndpoints.map((endpoint) => (
            <a key={endpoint.nodeId} href={endpoint.url} target="_blank" rel="noreferrer">
              <span>{endpoint.method}</span>
              <code>{endpointUrl(endpoint.url)}</code>
              <ExternalLink size={12} />
            </a>
          ))}
        </div>
      ) : null}

      <div className="inspector-divider">
        <span>Workspace</span>
      </div>
      <div className="inspector-file-card">
        <Database size={17} />
        <div>
          <strong>SQLite storage</strong>
          <span>Flows are saved transactionally in data/flowengine.db.</span>
        </div>
      </div>

      <div className="danger-zone">
        <div>
          <strong>
            <TriangleAlert size={13} /> Delete this flow
          </strong>
          <span>Cannot be undone. At least one flow must remain.</span>
        </div>
        <button type="button" onClick={onDeleteFlow} disabled={workspace.flows.length <= 1}>
          <Trash2 size={13} /> Delete
        </button>
      </div>
    </div>
  );
}
