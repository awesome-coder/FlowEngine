import { useEffect, useRef, useState } from 'react';
import { Button, Input, Space, Tabs, Tooltip } from 'antd';
import { DeleteOutlined, DownloadOutlined, PlusOutlined, UploadOutlined } from '@ant-design/icons';

export function FlowTabs({ flows, activeFlowId, dirty, onSelect, onAdd, onRename, onDelete, onImport, onExport }) {
    const [editingId, setEditingId] = useState(null);
    const [draft, setDraft] = useState('');
    const inputRef = useRef(null);
    const committingRef = useRef(false);
    useEffect(() => {
        if (editingId)
            inputRef.current?.focus();
    }, [editingId]);
    const beginRename = (flow) => {
        setEditingId(flow.id);
        setDraft(flow.name);
    };
    const commit = () => {
        if (!editingId || committingRef.current)
            return;
        committingRef.current = true;
        const name = draft.trim();
        if (name)
            onRename(editingId, name);
        setEditingId(null);
        window.requestAnimationFrame(() => {
            committingRef.current = false;
        });
    };
    const items = flows.map((flow, index) => ({
        key: flow.id,
        label: (<span className="flow-tab-label" onDoubleClick={(event) => {
              event.stopPropagation();
              beginRename(flow);
          }} title={`${flow.name} — double-click to rename`}>
            <span className="flow-tab-dot"/>
            {editingId === flow.id ? (<Input ref={inputRef} size="small" className="flow-tab-input" value={draft} onChange={(event) => setDraft(event.target.value)} onBlur={commit} onClick={(event) => event.stopPropagation()} onKeyDown={(event) => {
                  if (event.key === 'Enter')
                      commit();
                  if (event.key === 'Escape')
                      setEditingId(null);
              }}/>) : (<span className="flow-tab-name">{flow.name}</span>)}
            {flow.id === activeFlowId && dirty ? (<Tooltip title="Unsaved changes">
                <span className="flow-tab-dirty"/>
              </Tooltip>) : null}
            <span className="flow-tab-count">{flow.nodes.length}</span>
            {index < 9 ? <span className="flow-tab-shortcut">{index + 1}</span> : null}
            <Tooltip title={flows.length <= 1 ? 'At least one flow must remain' : `Delete ${flow.name}`}>
              <Button
                type="text"
                size="small"
                className="flow-tab-delete"
                icon={<DeleteOutlined/>}
                aria-label={`Delete ${flow.name}`}
                disabled={flows.length <= 1}
                onClick={(event) => {
                    event.stopPropagation();
                    onDelete(flow.id);
                }}
                onDoubleClick={(event) => event.stopPropagation()}
              />
            </Tooltip>
          </span>),
    }));
    return (<div className="flow-tabs-bar">
      <Tabs className="antd-flow-tabs" activeKey={activeFlowId} items={items} onChange={onSelect} tabBarGutter={4} tabBarExtraContent={{
            right: (<Space size={6} className="flow-tabs-actions">
                <span className="tabs-hint">Flow designer</span>
                <Tooltip title="Add flow">
                  <Button size="small" type="text" icon={<PlusOutlined/>} onClick={onAdd}/>
                </Tooltip>
                <Tooltip title="Import workspace JSON">
                  <Button size="small" icon={<UploadOutlined/>} onClick={onImport}>Import</Button>
                </Tooltip>
                <Tooltip title="Export workspace JSON">
                  <Button size="small" icon={<DownloadOutlined/>} onClick={onExport}>Export</Button>
                </Tooltip>
              </Space>),
        }}/>
    </div>);
}
