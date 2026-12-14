import { useMemo, useState } from 'react';
import { Button, Collapse, Empty, Input, Tag, Tooltip } from 'antd';
import { BulbOutlined, DragOutlined, PlusOutlined, SearchOutlined } from '@ant-design/icons';
import { categoryOrder, cn } from '../utils';
import { iconFor } from '../icons';

export function Palette({ definitions, onAdd, onOpenHelp, open }) {
    const [search, setSearch] = useState('');
    const [collapsed, setCollapsed] = useState([]);
    const grouped = useMemo(() => {
        const term = search.trim().toLowerCase();
        const filtered = definitions.filter((definition) => {
            if (!term)
                return true;
            return (definition.name.toLowerCase().includes(term) ||
                definition.type.toLowerCase().includes(term) ||
                definition.category.toLowerCase().includes(term) ||
                (definition.keywords ?? []).some((keyword) => keyword.toLowerCase().includes(term)));
        });
        const map = new Map();
        for (const definition of filtered) {
            const list = map.get(definition.category) ?? [];
            list.push(definition);
            map.set(definition.category, list);
        }
        return [...map.entries()].sort((a, b) => categoryOrder(a[0]) - categoryOrder(b[0]));
    }, [definitions, search]);
    const total = definitions.length;
    const shown = grouped.reduce((count, [, list]) => count + list.length, 0);
    const collapseItems = grouped.map(([category, nodes]) => ({
        key: category,
        label: (<span className="palette-group-head">
            <span>{category}</span>
            <Tag variant="filled">{nodes.length}</Tag>
          </span>),
        children: (<div className="palette-items">
          {nodes.map((definition) => {
                const Icon = iconFor(definition.icon);
                return (<Button key={definition.type} type="text" className="palette-node" draggable onDragStart={(event) => {
                        event.dataTransfer.setData('application/flowengine-node', definition.type);
                        event.dataTransfer.setData('text/plain', definition.type);
                        event.dataTransfer.effectAllowed = 'copy';
                    }} onClick={() => onAdd(definition)} title={definition.description} block>
              <span className="palette-node-icon" style={{ background: `${definition.color}18`, color: definition.color }}>
                <Icon size={17} strokeWidth={2}/>
              </span>
              <span className="palette-node-copy">
                <span className="palette-node-title">
                  {definition.name}
                  {definition.badge ? <em>{definition.badge}</em> : null}
                </span>
                <span className="palette-node-sub">{definition.description}</span>
              </span>
              <DragOutlined className="palette-grip"/>
              <PlusOutlined className="palette-add"/>
            </Button>);
            })}
        </div>),
    }));
    return (<aside className={cn('palette', open && 'palette-open')} aria-label="Node palette">
      <div className="palette-head">
        <div>
          <h2>Node palette</h2>
          <p>{search ? `${shown} of ${total} nodes` : `${total} nodes ready`}</p>
        </div>
        <Tag color="purple" variant="filled" icon={<BulbOutlined/>}>Drag</Tag>
      </div>

      <div className="palette-search">
        <Input value={search} onChange={(event) => setSearch(event.target.value)} placeholder="Search nodes…" spellCheck={false} aria-label="Search nodes" prefix={<SearchOutlined/>} allowClear/>
      </div>

      <div className="palette-list">
        {grouped.length ? (<Collapse className="palette-collapse" ghost activeKey={collapsed.length === 0 ? grouped.map(([category]) => category) : grouped.map(([category]) => category).filter((category) => !collapsed.includes(category))} items={collapseItems} onChange={(keys) => {
                const all = grouped.map(([category]) => category);
                setCollapsed(all.filter((category) => !keys.includes(category)));
            }}/>) : (<div className="palette-empty">
            <Empty image={Empty.PRESENTED_IMAGE_SIMPLE} description="No nodes found"/>
          </div>)}
      </div>

      <Tooltip title="Build a custom node">
        <Button type="text" className="palette-footer" onClick={onOpenHelp} block>
          <span className="palette-footer-icon">
            <BulbOutlined/>
          </span>
          <span>
            <strong>Build a custom node</strong>
            <small>Java SPI or drop-in JavaScript</small>
          </span>
          <span className="palette-footer-arrow">→</span>
        </Button>
      </Tooltip>
    </aside>);
}

