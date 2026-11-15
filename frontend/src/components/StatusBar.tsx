import { Activity, AlertTriangle, Cable, CircleDot, Cpu, GitBranch, MessageSquare, Wifi, WifiOff } from 'lucide-react';
import type { RuntimeSnapshot, WsState } from '../types';
import { formatNumber, formatUptime } from '../utils';

interface Props {
  wsState: WsState;
  snapshot: RuntimeSnapshot | null;
  flowName: string;
  nodeCount: number;
  edgeCount: number;
  dirty: boolean;
  selectedLabel: string | null;
}

export function StatusBar({ wsState, snapshot, flowName, nodeCount, edgeCount, dirty, selectedLabel }: Props) {
  return (
    <footer className="statusbar">
      <div className="statusbar-left">
        <span className={`statusbar-connection statusbar-${wsState}`}>
          {wsState === 'online' ? <Wifi size={12} /> : <WifiOff size={12} />}
          {wsState === 'online' ? 'Connected' : wsState === 'connecting' ? 'Connecting…' : 'Disconnected'}
        </span>
        <span className="statusbar-sep" />
        <span className={`statusbar-runtime ${snapshot?.deployed ? 'statusbar-runtime-live' : ''}`}>
          <CircleDot size={12} />
          {snapshot?.deployed ? `Deployment #${snapshot.deploymentId}` : 'Not deployed'}
        </span>
        <span className="statusbar-sep" />
        <span>
          <GitBranch size={12} /> {flowName}
        </span>
        <span>
          <Cable size={12} /> {nodeCount} nodes · {edgeCount} wires
        </span>
        {selectedLabel ? (
          <span className="statusbar-selected">
            <MessageSquare size={12} /> {selectedLabel}
          </span>
        ) : null}
      </div>
      <div className="statusbar-right">
        {dirty ? <span className="statusbar-dirty">Unsaved changes</span> : null}
        {snapshot?.deployed ? (
          <>
            <span>
              <Activity size={12} /> {formatNumber(snapshot.messagesProcessed)} messages
            </span>
            {snapshot.errors > 0 ? (
              <span className="statusbar-errors">
                <AlertTriangle size={12} /> {formatNumber(snapshot.errors)} errors
              </span>
            ) : null}
            <span>up {formatUptime(snapshot.uptimeMs)}</span>
            <span className="statusbar-sep" />
          </>
        ) : null}
        <span className="statusbar-brand">
          <Cpu size={12} /> FlowEngine 1.0
        </span>
      </div>
    </footer>
  );
}
