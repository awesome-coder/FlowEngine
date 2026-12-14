import { Button, Descriptions, Input, Tag } from 'antd';
import { CopyOutlined, DeleteOutlined, FileTextOutlined, InfoCircleOutlined, PlayCircleOutlined } from '@ant-design/icons';
import { effectiveInputs, effectiveOutputs, nodeStatusColor } from '../utils';
import { iconFor } from '../icons';
import { Badge } from './Primitives';
import { Modal } from './Modal';
import { NodeConfigForm } from './NodeConfigForm';
import { PortConfigurator } from './PortConfigurator';

export function NodeSettingsModal({ node, definition, status, onClose, onChangeName, onChangeConfig, onChangePorts, onDelete, onDuplicate, onTrigger, deployed }) {
    const Icon = iconFor(definition.icon);
    const isJs = definition.source === 'javascript' || node.type === 'function';
    return (<Modal title={`${definition.name} node`} subtitle="Changes are applied to the draft immediately." icon={definition.icon} accent={definition.color} size="xl" onClose={onClose} footer={<>
          <Button danger type="text" icon={<DeleteOutlined/>} onClick={onDelete}>Delete</Button>
          <Button icon={<CopyOutlined/>} onClick={onDuplicate}>Duplicate</Button>
          <span className="modal-footer-spacer"/>
          {node.type === 'inject' ? (<Button icon={<PlayCircleOutlined/>} onClick={onTrigger} disabled={!deployed}>Trigger</Button>) : null}
          <Button type="primary" onClick={onClose}>Done</Button>
        </>}>
      <div className="node-settings-layout">
        <div className="node-settings-main">
          <div className="node-settings-title">
            <span className="node-settings-icon" style={{ background: `${definition.color}18`, color: definition.color }}>
              <Icon size={24}/>
            </span>
            <div>
              <label htmlFor="settings-node-name">Node name</label>
              <Input id="settings-node-name" value={node.name} onChange={(event) => onChangeName(event.target.value)} placeholder={definition.name}/>
              <span>
                {definition.category} · <code>{node.id}</code>
              </span>
            </div>
            <div className="node-settings-status">
              {status ? (<Badge tone={status.fill === 'red' ? 'red' : status.fill === 'green' ? 'green' : 'neutral'}>
                  <span className="badge-dot" style={{ background: nodeStatusColor(status.fill) }}/>
                  {status.text || status.fill}
                </Badge>) : (<Badge tone="neutral">idle</Badge>)}
            </div>
          </div>

          <PortConfigurator node={node} definition={definition} onChange={onChangePorts} compact/>

          <NodeConfigForm node={node} definition={definition} onChange={onChangeConfig} layout="modal"/>
        </div>

        <aside className="node-settings-aside">
          <div className="aside-card">
            <h3>
              <InfoCircleOutlined/> About this node
            </h3>
            <p>{definition.description}</p>
            <Descriptions size="small" column={1} items={[
                { key: 'inputs', label: 'Inputs', children: effectiveInputs(node, definition) },
                { key: 'outputs', label: 'Outputs', children: effectiveOutputs(node, definition) },
                { key: 'source', label: 'Source', children: definition.source === 'javascript' ? 'JavaScript plugin' : 'Java / Spring' },
                ...(definition.plugin ? [{ key: 'file', label: 'File', children: <code>{definition.plugin}</code> }] : []),
            ]}/>
          </div>

          {isJs ? (<div className="aside-card aside-card-dark">
              <h3>
                <FileTextOutlined/> Script API
              </h3>
              <div className="api-chips">
                {['msg', 'node.send()', 'node.status()', 'node.warn()', 'context.get/set', 'flow.get/set', 'global.get/set', 'env.get'].map((item) => (<Tag key={item} variant="filled">{item}</Tag>))}
              </div>
              <p className="aside-note">
                Scripts execute in Sandboxed Rhino on the JVM. Return a message or call <code>node.send()</code> for
                fan-out. Infinite loops are stopped by an instruction budget.
              </p>
            </div>) : null}

          <div className="aside-card aside-card-muted">
            <h3>Runtime behavior</h3>
            <p>
              Deploying replaces the running flow atomically. Existing in-flight messages can finish, while delayed
              timers from the previous deployment are cancelled.
            </p>
          </div>
        </aside>
      </div>
    </Modal>);
}
