import { Copy, FileCode2, Info, Play, Trash2 } from 'lucide-react';
import type { FlowNodeModel, NodeDefinition, NodeStatus } from '../types';
import { effectiveInputs, effectiveOutputs, nodeStatusColor } from '../utils';
import { iconFor } from '../icons';
import { Badge } from './Primitives';
import { Modal } from './Modal';
import { NodeConfigForm } from './NodeConfigForm';
import { PortConfigurator } from './PortConfigurator';

interface Props {
  node: FlowNodeModel;
  definition: NodeDefinition;
  status: NodeStatus | null;
  onClose: () => void;
  onChangeName: (name: string) => void;
  onChangeConfig: (name: string, value: unknown) => void;
  onChangePorts: (inputCount: number, outputCount: number) => void;
  onDelete: () => void;
  onDuplicate: () => void;
  onTrigger: () => void;
  deployed: boolean;
}

export function NodeSettingsModal({
  node,
  definition,
  status,
  onClose,
  onChangeName,
  onChangeConfig,
  onChangePorts,
  onDelete,
  onDuplicate,
  onTrigger,
  deployed,
}: Props) {
  const Icon = iconFor(definition.icon);
  const isJs = definition.source === 'javascript' || node.type === 'function';

  return (
    <Modal
      title={`${definition.name} node`}
      subtitle="Changes are applied to the draft immediately."
      icon={definition.icon}
      accent={definition.color}
      size="xl"
      onClose={onClose}
      footer={
        <>
          <button type="button" className="button button-danger-ghost" onClick={onDelete}>
            <Trash2 size={13} /> Delete
          </button>
          <button type="button" className="button" onClick={onDuplicate}>
            <Copy size={13} /> Duplicate
          </button>
          <span className="modal-footer-spacer" />
          {node.type === 'inject' ? (
            <button type="button" className="button" onClick={onTrigger} disabled={!deployed}>
              <Play size={13} fill="currentColor" /> Trigger
            </button>
          ) : null}
          <button type="button" className="button button-primary" onClick={onClose}>
            Done
          </button>
        </>
      }
    >
      <div className="node-settings-layout">
        <div className="node-settings-main">
          <div className="node-settings-title">
            <span className="node-settings-icon" style={{ background: `${definition.color}18`, color: definition.color }}>
              <Icon size={24} />
            </span>
            <div>
              <label htmlFor="settings-node-name">Node name</label>
              <input
                id="settings-node-name"
                value={node.name}
                onChange={(event) => onChangeName(event.target.value)}
                placeholder={definition.name}
              />
              <span>
                {definition.category} · <code>{node.id}</code>
              </span>
            </div>
            <div className="node-settings-status">
              {status ? (
                <Badge tone={status.fill === 'red' ? 'red' : status.fill === 'green' ? 'green' : 'neutral'}>
                  <span className="badge-dot" style={{ background: nodeStatusColor(status.fill) }} />
                  {status.text || status.fill}
                </Badge>
              ) : (
                <Badge tone="neutral">idle</Badge>
              )}
            </div>
          </div>

          <PortConfigurator node={node} definition={definition} onChange={onChangePorts} compact />

          <NodeConfigForm
            node={node}
            definition={definition}
            onChange={onChangeConfig}
            layout="modal"
          />
        </div>

        <aside className="node-settings-aside">
          <div className="aside-card">
            <h3>
              <Info size={14} /> About this node
            </h3>
            <p>{definition.description}</p>
            <dl>
              <div>
                <dt>Inputs</dt>
                <dd>{effectiveInputs(node, definition)}</dd>
              </div>
              <div>
                <dt>Outputs</dt>
                <dd>{effectiveOutputs(node, definition)}</dd>
              </div>
              <div>
                <dt>Source</dt>
                <dd>{definition.source === 'javascript' ? 'JavaScript plugin' : 'Java / Spring'}</dd>
              </div>
              {definition.plugin ? (
                <div>
                  <dt>File</dt>
                  <dd>
                    <code>{definition.plugin}</code>
                  </dd>
                </div>
              ) : null}
            </dl>
          </div>

          {isJs ? (
            <div className="aside-card aside-card-dark">
              <h3>
                <FileCode2 size={14} /> Script API
              </h3>
              <div className="api-chips">
                <code>msg</code>
                <code>node.send()</code>
                <code>node.status()</code>
                <code>node.warn()</code>
                <code>context.get/set</code>
                <code>flow.get/set</code>
                <code>global.get/set</code>
                <code>env.get</code>
              </div>
              <p className="aside-note">
                Scripts execute in Sandboxed Rhino on the JVM. Return a message or call <code>node.send()</code> for
                fan-out. Infinite loops are stopped by an instruction budget.
              </p>
            </div>
          ) : null}

          <div className="aside-card aside-card-muted">
            <h3>Runtime behavior</h3>
            <p>
              Deploying replaces the running flow atomically. Existing in-flight messages can finish, while delayed
              timers from the previous deployment are cancelled.
            </p>
          </div>
        </aside>
      </div>
    </Modal>
  );
}
