import { Badge, Button, Tabs, Tooltip } from 'antd';
import { BugOutlined, CloseOutlined, DashboardOutlined, SlidersOutlined } from '@ant-design/icons';

export function RightPanel({ activeTab, onTab, onClose, debugCount, errorCount, children }) {
    const label = (text, icon, badge) => (<span className="right-tab-label">
      {icon}
      {text}
      {badge ? <Badge count={badge} size="small" color={errorCount > 0 ? '#dc2626' : '#4f46e5'}/> : null}
    </span>);
    const items = [
        { key: 'inspector', label: label('Inspector', <SlidersOutlined/>), children: activeTab === 'inspector' ? children : null },
        { key: 'debug', label: label('Debug', <BugOutlined/>, debugCount), children: activeTab === 'debug' ? children : null },
        { key: 'runtime', label: label('Runtime', <DashboardOutlined/>), children: activeTab === 'runtime' ? children : null },
    ];
    return (<aside className="right-panel">
      <Tabs className="antd-right-tabs" activeKey={activeTab} items={items} onChange={onTab} tabBarGutter={2} tabBarExtraContent={{
            right: (<Tooltip title="Hide panel">
                <Button type="text" shape="circle" size="small" icon={<CloseOutlined/>} onClick={onClose}/>
              </Tooltip>),
        }}/>
    </aside>);
}
