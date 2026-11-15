import { useEffect, useRef, useState } from 'react';
import { Download, Plus, Upload } from 'lucide-react';
import type { FlowModel } from '../types';
import { cn } from '../utils';

interface Props {
  flows: FlowModel[];
  activeFlowId: string;
  dirty: boolean;
  onSelect: (id: string) => void;
  onAdd: () => void;
  onRename: (id: string, name: string) => void;
  onImport: () => void;
  onExport: () => void;
}

export function FlowTabs({ flows, activeFlowId, dirty, onSelect, onAdd, onRename, onImport, onExport }: Props) {
  const [editingId, setEditingId] = useState<string | null>(null);
  const [draft, setDraft] = useState('');
  const inputRef = useRef<HTMLInputElement>(null);
  const committingRef = useRef(false);

  useEffect(() => {
    if (editingId) inputRef.current?.focus();
  }, [editingId]);

  const beginRename = (flow: FlowModel) => {
    setEditingId(flow.id);
    setDraft(flow.name);
  };

  const commit = () => {
    if (!editingId || committingRef.current) return;
    committingRef.current = true;
    const name = draft.trim();
    if (name) onRename(editingId, name);
    setEditingId(null);
    window.requestAnimationFrame(() => {
      committingRef.current = false;
    });
  };

  return (
    <div className="flow-tabs-bar">
      <div className="flow-tabs" role="tablist" aria-label="Flows">
        {flows.map((flow, index) => {
          const active = flow.id === activeFlowId;
          return (
            <button
              key={flow.id}
              type="button"
              role="tab"
              aria-selected={active}
              className={cn('flow-tab', active && 'flow-tab-active')}
              onClick={() => onSelect(flow.id)}
              onDoubleClick={() => beginRename(flow)}
              title={`${flow.name} — double-click to rename`}
            >
              <span className={cn('flow-tab-dot', active && 'flow-tab-dot-active')} />
              {editingId === flow.id ? (
                <input
                  ref={inputRef}
                  className="flow-tab-input"
                  value={draft}
                  onChange={(event) => setDraft(event.target.value)}
                  onBlur={commit}
                  onClick={(event) => event.stopPropagation()}
                  onKeyDown={(event) => {
                    if (event.key === 'Enter') commit();
                    if (event.key === 'Escape') setEditingId(null);
                  }}
                />
              ) : (
                <span className="flow-tab-name">{flow.name}</span>
              )}
              {active && dirty ? <span className="flow-tab-dirty" title="Unsaved changes" /> : null}
              <span className="flow-tab-count">{flow.nodes.length}</span>
              {index < 9 ? <span className="flow-tab-shortcut">{index + 1}</span> : null}
            </button>
          );
        })}
        <button type="button" className="flow-tab-add" onClick={onAdd} title="Add flow">
          <Plus size={15} />
        </button>
      </div>

      <div className="flow-tabs-actions">
        <span className="tabs-hint">Flow designer</span>
        <button type="button" className="tab-action" onClick={onImport} title="Import workspace JSON">
          <Upload size={15} />
          <span>Import</span>
        </button>
        <button type="button" className="tab-action" onClick={onExport} title="Export workspace JSON">
          <Download size={15} />
          <span>Export</span>
        </button>
      </div>
    </div>
  );
}
