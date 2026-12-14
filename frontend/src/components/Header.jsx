import { Avatar, Button, Layout, Tag, Tooltip } from 'antd';
import { CloudOutlined, CodeOutlined, MenuFoldOutlined, MenuUnfoldOutlined, QuestionCircleOutlined, RocketOutlined, SaveOutlined, SettingOutlined, ThunderboltOutlined } from '@ant-design/icons';
import { cn } from '../utils';
import { StatusDot } from './Primitives';

export function Header({ workspaceName, wsState, deployed, dirty, saving, deploying, onSave, onDeploy, onOpenHelp, onOpenSettings, onTogglePalette, onToggleRight, paletteOpen, rightOpen }) {
    const initials = workspaceName
        .split(/\s+/)
        .filter(Boolean)
        .slice(0, 2)
        .map((part) => part[0]?.toUpperCase() ?? '')
        .join('') || 'FE';
    const runtimeText = wsState === 'online' ? (deployed ? 'Runtime live' : 'Draft mode') : wsState === 'connecting' ? 'Connecting' : 'Offline';
    const runtimeColor = wsState === 'online' ? (deployed ? '#22c55e' : '#f59e0b') : wsState === 'connecting' ? '#f59e0b' : '#ef4444';
    return (<Layout.Header className="topbar">
      <div className="brand">
        <div className="brand-mark" aria-hidden="true">
          <span className="brand-node brand-node-a"/>
          <span className="brand-node brand-node-b"/>
          <span className="brand-node brand-node-c"/>
          <span className="brand-wire brand-wire-a"/>
          <span className="brand-wire brand-wire-b"/>
        </div>
        <div className="brand-copy">
          <span className="brand-name">FlowEngine</span>
          <span className="brand-sub">Visual Automation Studio</span>
        </div>
      </div>

      <div className="topbar-divider"/>

      <Button type="text" className="workspace-chip" onClick={onOpenSettings}>
        <Avatar size={28} className="workspace-avatar">{initials}</Avatar>
        <span className="workspace-copy">
          <span className="workspace-label">Workspace</span>
          <strong>{workspaceName}</strong>
        </span>
        <SettingOutlined className="workspace-cog"/>
      </Button>

      <div className="topbar-spacer"/>

      <Tooltip title={`WebSocket ${wsState}`}>
        <Tag className="runtime-pill" variant="filled">
          <StatusDot color={runtimeColor} pulse={wsState === 'online' && deployed}/>
          <span>{runtimeText}</span>
        </Tag>
      </Tooltip>

      <Tooltip title="Toggle node palette">
        <Button type="text" shape="circle" className="topbar-icon mobile-only" icon={paletteOpen ? <MenuFoldOutlined/> : <MenuUnfoldOutlined/>} onClick={onTogglePalette}/>
      </Tooltip>

      <div className="topbar-actions">
        <Tooltip title="Save draft (Ctrl+S)">
          <Button className={cn('save-button', dirty && 'save-button-dirty')} icon={<SaveOutlined/>} loading={saving} disabled={deploying} onClick={onSave}>
            {saving ? 'Saving' : dirty ? 'Save changes' : 'Saved'}
          </Button>
        </Tooltip>
        <Button type="primary" className="deploy-button" icon={<RocketOutlined/>} loading={deploying} disabled={saving} onClick={onDeploy}>
          Deploy <kbd>⌘↵</kbd>
        </Button>
      </div>

      <div className="topbar-divider"/>

      <div className="topbar-tools">
        <Tooltip title="Help & shortcuts">
          <Button type="text" shape="circle" className="topbar-icon" icon={<QuestionCircleOutlined/>} onClick={onOpenHelp}/>
        </Tooltip>
        <Tooltip title="Toggle inspector">
          <Button type="text" shape="circle" className={cn('topbar-icon', rightOpen && 'icon-button-active')} icon={<ThunderboltOutlined/>} onClick={onToggleRight}/>
        </Tooltip>
        <Tooltip title="FlowEngine 1.0">
          <Button type="text" shape="circle" className="profile-button" icon={<ThunderboltOutlined/>}/>
        </Tooltip>
      </div>

      <div className="topbar-cloud" title="Java + Spring Boot runtime">
        <CloudOutlined/>
        <span>Java 25</span>
        <CodeOutlined/>
      </div>
    </Layout.Header>);
}
