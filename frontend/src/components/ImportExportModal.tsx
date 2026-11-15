import { useMemo, useRef, useState } from 'react';
import { Check, Clipboard, Download, FileJson, Upload, TriangleAlert } from 'lucide-react';
import type { Workspace } from '../types';
import { downloadJson } from '../utils';
import { Modal } from './Modal';

type Mode = 'import' | 'export';

export function ImportExportModal({
  mode: initialMode,
  workspace,
  onImport,
  onClose,
}: {
  mode: Mode;
  workspace: Workspace;
  onImport: (workspace: Workspace) => void;
  onClose: () => void;
}) {
  const [mode, setMode] = useState<Mode>(initialMode);
  const [importText, setImportText] = useState('');
  const [error, setError] = useState<string | null>(null);
  const [copied, setCopied] = useState(false);
  const fileRef = useRef<HTMLInputElement>(null);
  const exported = useMemo(() => JSON.stringify(workspace, null, 2), [workspace]);

  const copy = async () => {
    try {
      await navigator.clipboard.writeText(exported);
      setCopied(true);
      window.setTimeout(() => setCopied(false), 1400);
    } catch {
      setCopied(false);
    }
  };

  const parseImport = (text: string): Workspace | null => {
    try {
      const parsed = JSON.parse(text) as Workspace;
      if (!parsed || typeof parsed !== 'object') throw new Error('Expected a JSON object');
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
    } catch (exception) {
      setError(exception instanceof Error ? exception.message : 'Invalid JSON');
      return null;
    }
  };

  const importValue = () => {
    const parsed = parseImport(importText);
    if (parsed) onImport(parsed);
  };

  const readFile = async (file: File) => {
    const text = await file.text();
    setImportText(text);
    parseImport(text);
  };

  return (
    <Modal
      title={mode === 'import' ? 'Import workspace' : 'Export workspace'}
      subtitle={
        mode === 'import'
          ? 'Replace the current canvas with a FlowEngine JSON document.'
          : 'Portable JSON includes every flow, node configuration and wire.'
      }
      icon={mode === 'import' ? 'box' : 'braces'}
      accent={mode === 'import' ? '#0EA5E9' : '#8B5CF6'}
      size="lg"
      onClose={onClose}
      footer={
        <>
          <span className="modal-footer-note">
            <FileJson size={13} /> {workspace.flows.length} flow(s) · {workspace.flows.reduce((sum, flow) => sum + flow.nodes.length, 0)} nodes
          </span>
          <span className="modal-footer-spacer" />
          {mode === 'export' ? (
            <>
              <button type="button" className="button" onClick={copy}>
                {copied ? <Check size={13} /> : <Clipboard size={13} />} {copied ? 'Copied' : 'Copy JSON'}
              </button>
              <button
                type="button"
                className="button button-primary"
                onClick={() => downloadJson(`${workspace.name.replace(/\s+/g, '-').toLowerCase()}.json`, workspace)}
              >
                <Download size={13} /> Download
              </button>
            </>
          ) : (
            <>
              <button type="button" className="button" onClick={onClose}>
                Cancel
              </button>
              <button
                type="button"
                className="button button-primary"
                onClick={importValue}
                disabled={!importText.trim()}
              >
                <Upload size={13} /> Replace workspace
              </button>
            </>
          )}
        </>
      }
    >
      <div className="ie-tabs">
        <button
          type="button"
          className={mode === 'import' ? 'ie-tab-active' : ''}
          onClick={() => {
            setMode('import');
            setError(null);
          }}
        >
          <Upload size={14} /> Import
        </button>
        <button
          type="button"
          className={mode === 'export' ? 'ie-tab-active' : ''}
          onClick={() => {
            setMode('export');
            setError(null);
          }}
        >
          <Download size={14} /> Export
        </button>
      </div>

      {mode === 'import' ? (
        <div className="import-view">
          <div className="file-drop" onClick={() => fileRef.current?.click()}>
            <Upload size={22} />
            <strong>Choose a workspace JSON file</strong>
            <span>or paste the document below</span>
            <input
              ref={fileRef}
              type="file"
              accept="application/json,.json"
              hidden
              onChange={(event) => {
                const file = event.target.files?.[0];
                if (file) void readFile(file);
              }}
            />
          </div>
          <textarea
            className="import-textarea"
            value={importText}
            onChange={(event) => {
              setImportText(event.target.value);
              if (event.target.value.trim()) parseImport(event.target.value);
              else setError(null);
            }}
            placeholder={'{\n  "name": "My workspace",\n  "flows": [ … ]\n}'}
            spellCheck={false}
            rows={14}
          />
          {error ? (
            <div className="import-error">
              <TriangleAlert size={14} />
              <span>{error}</span>
            </div>
          ) : importText.trim() ? (
            <div className="import-ok">
              <Check size={14} /> Valid workspace JSON
            </div>
          ) : null}
        </div>
      ) : (
        <div className="export-view">
          <div className="export-summary">
            <div>
              <span>Workspace</span>
              <strong>{workspace.name}</strong>
            </div>
            <div>
              <span>Flows</span>
              <strong>{workspace.flows.length}</strong>
            </div>
            <div>
              <span>Nodes</span>
              <strong>{workspace.flows.reduce((sum, flow) => sum + flow.nodes.length, 0)}</strong>
            </div>
            <div>
              <span>Wires</span>
              <strong>{workspace.flows.reduce((sum, flow) => sum + flow.edges.length, 0)}</strong>
            </div>
          </div>
          <textarea className="export-textarea" value={exported} readOnly spellCheck={false} rows={18} />
        </div>
      )}
    </Modal>
  );
}
