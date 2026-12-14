import { useMemo, useState } from 'react';
import { Alert, Button, Input, Segmented, Space, Statistic, Upload } from 'antd';
import { CheckOutlined, CopyOutlined, DownloadOutlined, FileTextOutlined, InboxOutlined, UploadOutlined } from '@ant-design/icons';
import { downloadJson } from '../utils';
import { Modal } from './Modal';

export function ImportExportModal({ mode: initialMode, workspace, onImport, onClose }) {
    const [mode, setMode] = useState(initialMode);
    const [importText, setImportText] = useState('');
    const [error, setError] = useState(null);
    const [copied, setCopied] = useState(false);
    const exported = useMemo(() => JSON.stringify(workspace, null, 2), [workspace]);
    const copy = async () => {
        try {
            await navigator.clipboard.writeText(exported);
            setCopied(true);
            window.setTimeout(() => setCopied(false), 1400);
        }
        catch {
            setCopied(false);
        }
    };
    const parseImport = (text) => {
        try {
            const parsed = JSON.parse(text);
            if (!parsed || typeof parsed !== 'object')
                throw new Error('Expected a JSON object');
            if (!Array.isArray(parsed.flows) || parsed.flows.length === 0) {
                throw new Error('Workspace must contain a non-empty "flows" array');
            }
            for (const flow of parsed.flows) {
                if (!flow.id || !flow.name || !Array.isArray(flow.nodes) || !Array.isArray(flow.edges)) {
                    throw new Error('Every flow needs id, name, nodes and edges');
                }
            }
            if (!parsed.activeFlowId || !parsed.flows.some((flow) => flow.id === parsed.activeFlowId)) {
                parsed.activeFlowId = parsed.flows[0].id;
            }
            parsed.name = parsed.name || 'Imported workspace';
            parsed.version = parsed.version || 1;
            parsed.updatedAt = Date.now();
            setError(null);
            return parsed;
        }
        catch (exception) {
            setError(exception instanceof Error ? exception.message : 'Invalid JSON');
            return null;
        }
    };
    const importValue = () => {
        const parsed = parseImport(importText);
        if (parsed)
            onImport(parsed);
    };
    const readFile = async (file) => {
        const text = await file.text();
        setImportText(text);
        parseImport(text);
    };
    const exportFooter = (<>
      <span className="modal-footer-note">
        <FileTextOutlined/> {workspace.flows.length} flow(s) · {workspace.flows.reduce((sum, flow) => sum + flow.nodes.length, 0)} nodes
      </span>
      <span className="modal-footer-spacer"/>
      <Button icon={copied ? <CheckOutlined/> : <CopyOutlined/>} onClick={copy}>{copied ? 'Copied' : 'Copy JSON'}</Button>
      <Button type="primary" icon={<DownloadOutlined/>} onClick={() => downloadJson(`${workspace.name.replace(/\s+/g, '-').toLowerCase()}.json`, workspace)}>Download</Button>
    </>);
    const importFooter = (<>
      <span className="modal-footer-note">
        <FileTextOutlined/> {workspace.flows.length} flow(s) · {workspace.flows.reduce((sum, flow) => sum + flow.nodes.length, 0)} nodes
      </span>
      <span className="modal-footer-spacer"/>
      <Button onClick={onClose}>Cancel</Button>
      <Button type="primary" icon={<UploadOutlined/>} onClick={importValue} disabled={!importText.trim()}>Replace workspace</Button>
    </>);
    return (<Modal title={mode === 'import' ? 'Import workspace' : 'Export workspace'} subtitle={mode === 'import'
            ? 'Replace the current canvas with a FlowEngine JSON document.'
            : 'Portable JSON includes every flow, node configuration and wire.'} icon={mode === 'import' ? 'box' : 'braces'} accent={mode === 'import' ? '#0EA5E9' : '#8B5CF6'} size="lg" onClose={onClose} footer={mode === 'export' ? exportFooter : importFooter}>
      <Segmented className="ie-tabs" value={mode} options={[{ label: 'Import', value: 'import', icon: <UploadOutlined/> }, { label: 'Export', value: 'export', icon: <DownloadOutlined/> }]} onChange={(next) => {
            setMode(next);
            setError(null);
        }}/>

      {mode === 'import' ? (<div className="import-view">
          <Upload.Dragger className="file-drop" accept="application/json,.json" showUploadList={false} beforeUpload={(file) => {
                void readFile(file);
                return false;
            }}>
            <p className="ant-upload-drag-icon"><InboxOutlined/></p>
            <p className="ant-upload-text">Choose a workspace JSON file</p>
            <p className="ant-upload-hint">or paste the document below</p>
          </Upload.Dragger>
          <Input.TextArea className="import-textarea" value={importText} onChange={(event) => {
                setImportText(event.target.value);
                if (event.target.value.trim())
                    parseImport(event.target.value);
                else
                    setError(null);
            }} placeholder={'{\n  "name": "My workspace",\n  "flows": [ … ]\n}'} spellCheck={false} rows={14}/>
          {error ? (<Alert type="error" showIcon title={error}/>) : importText.trim() ? (<Alert type="success" showIcon title="Valid workspace JSON"/>) : null}
        </div>) : (<div className="export-view">
          <Space size={24} className="export-summary">
            <Statistic title="Workspace" value={workspace.name}/>
            <Statistic title="Flows" value={workspace.flows.length}/>
            <Statistic title="Nodes" value={workspace.flows.reduce((sum, flow) => sum + flow.nodes.length, 0)}/>
            <Statistic title="Wires" value={workspace.flows.reduce((sum, flow) => sum + flow.edges.length, 0)}/>
          </Space>
          <Input.TextArea className="export-textarea" value={exported} readOnly spellCheck={false} rows={18}/>
        </div>)}
    </Modal>);
}
