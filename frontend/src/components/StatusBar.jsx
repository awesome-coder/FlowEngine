import { Divider, Layout, Tag } from 'antd';
import { Activity, AlertTriangle, Cable, CircleDot, Cpu, GitBranch, MessageSquare, Wifi, WifiOff } from 'lucide-react';
import { formatNumber, formatUptime } from '../utils';

export function StatusBar({ wsState, snapshot, flowName, nodeCount, edgeCount, dirty, selectedLabel }) {
    const connectionColor = wsState === 'online' ? 'green' : wsState === 'connecting' ? 'orange' : 'red';
    return (<Layout.Footer className="statusbar">
      <div className="statusbar-left">
        <Tag color={connectionColor} variant="filled" className={`statusbar-connection statusbar-${wsState}`}>
          {wsState === 'online' ? <Wifi size={12}/> : <WifiOff size={12}/>}
          {wsState === 'online' ? 'Connected' : wsState === 'connecting' ? 'Connecting…' : 'Disconnected'}
        </Tag>
        <Divider orientation="vertical"/>
        <Tag color={snapshot?.deployed ? 'blue' : 'default'} variant="filled" className={`statusbar-runtime ${snapshot?.deployed ? 'statusbar-runtime-live' : ''}`}>
          <CircleDot size={12}/>
          {snapshot?.deployed ? `Deployment #${snapshot.deploymentId}` : 'Not deployed'}
        </Tag>
        <Divider orientation="vertical"/>
        <span>
          <GitBranch size={12}/> {flowName}
        </span>
        <span>
          <Cable size={12}/> {nodeCount} nodes · {edgeCount} wires
        </span>
        {selectedLabel ? (<span className="statusbar-selected">
            <MessageSquare size={12}/> {selectedLabel}
          </span>) : null}
      </div>
      <div className="statusbar-right">
        {dirty ? <Tag color="orange" variant="filled" className="statusbar-dirty">Unsaved changes</Tag> : null}
        {snapshot?.deployed ? (<>
            <span>
              <Activity size={12}/> {formatNumber(snapshot.messagesProcessed)} messages
            </span>
            {snapshot.errors > 0 ? (<span className="statusbar-errors">
                <AlertTriangle size={12}/> {formatNumber(snapshot.errors)} errors
              </span>) : null}
            <span>up {formatUptime(snapshot.uptimeMs)}</span>
            <Divider orientation="vertical"/>
          </>) : null}
        <span className="statusbar-brand">
          <Cpu size={12}/> FlowEngine 1.0
        </span>
      </div>
    </Layout.Footer>);
}
