import { Alert, Badge as AntBadge, Button, Descriptions, Input, Statistic, Switch, Tag, Tooltip } from 'antd';
import { ArrowRight, Cable, Database, ExternalLink, GitBranch, Info, Link2, Trash2, TriangleAlert } from 'lucide-react';
import { CopyOutlined, DeleteOutlined, PlayCircleOutlined, SettingOutlined } from '@ant-design/icons';
import { endpointUrl } from '../api';
import { effectiveInputs, effectiveOutputs, nodeStatusColor } from '../utils';
import { iconFor } from '../icons';
import { Badge } from './Primitives';
import { NodeConfigForm } from './NodeConfigForm';
import { PortConfigurator } from './PortConfigurator';

export function Inspector({ workspace, flow, node, definition, edge, status, deployed, endpoints, onChangeNode, onChangeConfig, onChangePorts, onDeleteNode, onDuplicateNode, onOpenNodeSettings, onTrigger, onDeleteEdge, onRenameFlow, onRenameWorkspace, onDeleteFlow }) {
    if (node && definition) {
        return (<NodeInspector node={node} definition={definition} status={status} deployed={deployed} onChangeNode={onChangeNode} onChangeConfig={onChangeConfig} onChangePorts={onChangePorts} onDeleteNode={onDeleteNode} onDuplicateNode={onDuplicateNode} onOpenNodeSettings={onOpenNodeSettings} onTrigger={onTrigger}/>);
    }
    if (edge) {
        return (<EdgeInspector edge={edge} flow={flow} onDelete={onDeleteEdge}/>);
    }
    return (<FlowInspector workspace={workspace} flow={flow} endpoints={endpoints} deployed={deployed} onRenameFlow={onRenameFlow} onRenameWorkspace={onRenameWorkspace} onDeleteFlow={onDeleteFlow}/>);
}

function NodeInspector({ node, definition, status, deployed, onChangeNode, onChangeConfig, onChangePorts, onDeleteNode, onDuplicateNode, onOpenNodeSettings, onTrigger }) {
    const Icon = iconFor(definition.icon);
    return (<div className="inspector">
      <div className="inspector-node-head" style={{ borderColor: `${definition.color}44` }}>
        <span className="inspector-node-icon" style={{ background: `${definition.color}17`, color: definition.color }}>
          <Icon size={20}/>
        </span>
        <div className="inspector-node-title">
          <Input className="inspector-name-input" value={node.name} onChange={(event) => onChangeNode({ name: event.target.value })} placeholder={definition.name} aria-label="Node name"/>
          <div className="inspector-node-meta">
            <span>{definition.name}</span>
            <span className="meta-divider">·</span>
            <code>{node.id}</code>
          </div>
        </div>
        <Tooltip title={status?.text ?? 'No runtime status'}>
          <AntBadge color={status ? nodeStatusColor(status.fill) : '#cbd5e1'}/>
        </Tooltip>
      </div>

      {status?.text ? (<div className="inspector-status">
          <span style={{ background: nodeStatusColor(status.fill) }}/>
          {status.text}
        </div>) : null}

      <div className="inspector-pills">
        <Tag variant="filled" icon={<Link2 size={12}/>}>{effectiveInputs(node, definition)} in / {effectiveOutputs(node, definition)} out</Tag>
        <Tag variant="filled">{definition.source === 'javascript' ? 'JavaScript plugin' : 'Built-in'}</Tag>
        {deployed ? <Badge tone="green">live</Badge> : <Badge tone="amber">draft</Badge>}
      </div>

      <p className="inspector-description">{definition.description}</p>

      <PortConfigurator node={node} definition={definition} onChange={onChangePorts}/>

      <div className="inspector-divider">
        <span>Configuration</span>
        <Button type="text" size="small" icon={<SettingOutlined/>} onClick={onOpenNodeSettings}>Full editor</Button>
      </div>

      <NodeConfigForm node={node} definition={definition} onChange={onChangeConfig} layout="inspector" onExpandCode={onOpenNodeSettings}/>

      <div className="inspector-toggle-row">
        <div>
          <strong>Node enabled</strong>
          <span>Disabled nodes stay wired but stop processing.</span>
        </div>
        <Switch checked={!node.disabled} onChange={(enabled) => onChangeNode({ disabled: !enabled })} aria-label="Node enabled"/>
      </div>

      <div className="inspector-actions">
        {node.type === 'inject' ? (<Button type="primary" icon={<PlayCircleOutlined/>} onClick={onTrigger} disabled={!deployed}>Trigger</Button>) : null}
        <Button icon={<CopyOutlined/>} onClick={onDuplicateNode}>Duplicate</Button>
        <Button danger icon={<DeleteOutlined/>} onClick={onDeleteNode}>Delete</Button>
      </div>
    </div>);
}

function EdgeInspector({ edge, flow, onDelete }) {
    const source = flow.nodes.find((node) => node.id === edge.source);
    const target = flow.nodes.find((node) => node.id === edge.target);
    return (<div className="inspector">
      <div className="inspector-section-title">
        <span className="inspector-section-icon">
          <Cable size={17}/>
        </span>
        <div>
          <h2>Wire</h2>
          <p>A message connection between two nodes.</p>
        </div>
      </div>

      <div className="wire-card">
        <div className="wire-node">
          <span className="wire-node-dot" style={{ background: '#6366F1' }}/>
          <div>
            <strong>{source?.name ?? edge.source}</strong>
            <span>Output {edge.sourcePort + 1}</span>
          </div>
        </div>
        <div className="wire-line">
          <span />
          <ArrowRight size={15}/>
        </div>
        <div className="wire-node wire-node-target">
          <span className="wire-node-dot" style={{ background: '#22C55E' }}/>
          <div>
            <strong>{target?.name ?? edge.target}</strong>
            <span>Input {edge.targetPort + 1}</span>
          </div>
        </div>
      </div>

      <Descriptions size="small" column={1} className="wire-meta" items={[
            { key: 'id', label: 'Wire id', children: <code>{edge.id}</code> },
            { key: 'ports', label: 'Ports', children: `out-${edge.sourcePort} → in` },
        ]}/>

      <div className="inspector-actions">
        <Button danger icon={<DeleteOutlined/>} onClick={onDelete}>Delete wire</Button>
      </div>
    </div>);
}

function FlowInspector({ workspace, flow, endpoints, deployed, onRenameFlow, onRenameWorkspace, onDeleteFlow }) {
    const flowEndpoints = endpoints.filter((endpoint) => endpoint.flowId === flow.id);
    return (<div className="inspector">
      <div className="inspector-section-title">
        <span className="inspector-section-icon">
          <GitBranch size={17}/>
        </span>
        <div>
          <h2>Flow settings</h2>
          <p>Nothing selected. Inspect the active canvas.</p>
        </div>
      </div>

      <div className="field">
        <label htmlFor="flow-name">Flow name</label>
        <Input id="flow-name" value={flow.name} onChange={(event) => onRenameFlow(event.target.value)}/>
      </div>
      <div className="field">
        <label htmlFor="workspace-name">Workspace name</label>
        <Input id="workspace-name" value={workspace.name} onChange={(event) => onRenameWorkspace(event.target.value)}/>
      </div>

      <div className="flow-stats">
        <div>
          <Database size={15}/>
          <Statistic title="Nodes" value={flow.nodes.length}/>
        </div>
        <div>
          <Cable size={15}/>
          <Statistic title="Wires" value={flow.edges.length}/>
        </div>
        <div>
          <ExternalLink size={15}/>
          <Statistic title="Endpoints" value={flowEndpoints.length}/>
        </div>
      </div>

      <div className="inspector-divider">
        <span>Deployment</span>
        {deployed ? <Badge tone="green">live</Badge> : <Badge tone="amber">draft</Badge>}
      </div>
      <Alert className="flow-deploy-note" type="info" showIcon icon={<Info size={14}/>} title={deployed
            ? 'This flow is running. Deploy again after edits to publish a new runtime snapshot.'
            : 'Press Deploy in the header to publish all flows to the Java runtime.'}/>

      {flowEndpoints.length ? (<div className="flow-endpoints">
          {flowEndpoints.map((endpoint) => (<a key={endpoint.nodeId} href={endpoint.url} target="_blank" rel="noreferrer">
              <Tag color="blue" variant="filled">{endpoint.method}</Tag>
              <code>{endpointUrl(endpoint.url)}</code>
              <ExternalLink size={12}/>
            </a>))}
        </div>) : null}

      <div className="inspector-divider">
        <span>Workspace</span>
      </div>
      <Alert className="inspector-file-card" type="info" showIcon icon={<Database size={17}/>} title="SQLite storage" description="Flows are saved transactionally in data/flowengine.db."/>

      <div className="danger-zone">
        <div>
          <strong>
            <TriangleAlert size={13}/> Delete this flow
          </strong>
          <span>Cannot be undone. At least one flow must remain.</span>
        </div>
        <Button danger icon={<DeleteOutlined/>} onClick={onDeleteFlow} disabled={workspace.flows.length <= 1}>Delete</Button>
      </div>
    </div>);
}
