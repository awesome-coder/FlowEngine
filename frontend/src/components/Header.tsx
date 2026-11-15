import {
  CircleHelp,
  Cloud,
  Command,
  PanelLeft,
  PanelRight,
  Rocket,
  Save,
  Settings2,
  Sparkles,
} from 'lucide-react';
import type { WsState } from '../types';
import { cn } from '../utils';
import { Spinner, StatusDot } from './Primitives';

interface Props {
  workspaceName: string;
  wsState: WsState;
  deployed: boolean;
  dirty: boolean;
  saving: boolean;
  deploying: boolean;
  onSave: () => void;
  onDeploy: () => void;
  onOpenHelp: () => void;
  onOpenSettings: () => void;
  onTogglePalette: () => void;
  onToggleRight: () => void;
  paletteOpen: boolean;
  rightOpen: boolean;
}

export function Header({
  workspaceName,
  wsState,
  deployed,
  dirty,
  saving,
  deploying,
  onSave,
  onDeploy,
  onOpenHelp,
  onOpenSettings,
  onTogglePalette,
  onToggleRight,
  paletteOpen,
  rightOpen,
}: Props) {
  const initials = workspaceName
    .split(/\s+/)
    .filter(Boolean)
    .slice(0, 2)
    .map((part) => part[0]?.toUpperCase() ?? '')
    .join('') || 'FE';
  return (
    <header className="topbar">
      <div className="brand">
        <div className="brand-mark" aria-hidden="true">
          <span className="brand-node brand-node-a" />
          <span className="brand-node brand-node-b" />
          <span className="brand-node brand-node-c" />
          <span className="brand-wire brand-wire-a" />
          <span className="brand-wire brand-wire-b" />
        </div>
        <div className="brand-copy">
          <span className="brand-name">FlowEngine</span>
          <span className="brand-sub">Visual Automation Studio</span>
        </div>
      </div>

      <div className="topbar-divider" />

      <button type="button" className="workspace-chip" onClick={onOpenSettings}>
        <span className="workspace-avatar">{initials}</span>
        <span className="workspace-copy">
          <span className="workspace-label">Workspace</span>
          <strong>{workspaceName}</strong>
        </span>
        <Settings2 size={14} className="workspace-cog" />
      </button>

      <div className="topbar-spacer" />

      <div className="runtime-pill" title={`WebSocket ${wsState}`}>
        <StatusDot
          color={wsState === 'online' ? (deployed ? '#22c55e' : '#f59e0b') : wsState === 'connecting' ? '#f59e0b' : '#ef4444'}
          pulse={wsState === 'online' && deployed}
        />
        <span>{wsState === 'online' ? (deployed ? 'Runtime live' : 'Draft mode') : wsState === 'connecting' ? 'Connecting' : 'Offline'}</span>
      </div>

      <button type="button" className="icon-button topbar-icon mobile-only" onClick={onTogglePalette} title="Toggle node palette">
        <PanelLeft size={18} />
      </button>

      <div className="topbar-actions">
        <button
          type="button"
          className={cn('save-button', dirty && 'save-button-dirty')}
          onClick={onSave}
          disabled={saving || deploying}
          title="Save draft (Ctrl+S)"
        >
          {saving ? <Spinner size={15} /> : <Save size={15} />}
          <span>{saving ? 'Saving' : dirty ? 'Save changes' : 'Saved'}</span>
          {dirty && !saving ? <span className="save-dot" /> : null}
        </button>
        <button type="button" className="deploy-button" onClick={onDeploy} disabled={deploying || saving}>
          {deploying ? <Spinner size={15} /> : <Rocket size={16} />}
          <span>{deploying ? 'Deploying…' : 'Deploy'}</span>
          <kbd>⌘↵</kbd>
        </button>
      </div>

      <div className="topbar-divider" />

      <div className="topbar-tools">
        <button type="button" className="icon-button topbar-icon" onClick={onOpenHelp} title="Help & shortcuts">
          <CircleHelp size={18} />
        </button>
        <button
          type="button"
          className={cn('icon-button topbar-icon', rightOpen && 'icon-button-active')}
          onClick={onToggleRight}
          title="Toggle inspector"
        >
          <PanelRight size={18} />
        </button>
        <button type="button" className="profile-button" title="FlowEngine 1.0">
          <span className="profile-avatar">
            <Sparkles size={15} />
          </span>
        </button>
      </div>

      <div className="topbar-cloud" title="Java + Spring Boot runtime">
        <Cloud size={13} />
        <span>Java 25</span>
        <Command size={11} />
      </div>
    </header>
  );
}
