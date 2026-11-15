import { useMemo, useState } from 'react';
import { ChevronDown, ChevronRight, GripVertical, Plus, Search, Sparkles, X } from 'lucide-react';
import type { NodeDefinition } from '../types';
import { categoryOrder, cn } from '../utils';
import { iconFor } from '../icons';

interface Props {
  definitions: NodeDefinition[];
  onAdd: (definition: NodeDefinition) => void;
  onOpenHelp: () => void;
  open: boolean;
}

export function Palette({ definitions, onAdd, onOpenHelp, open }: Props) {
  const [search, setSearch] = useState('');
  const [collapsed, setCollapsed] = useState<Set<string>>(new Set());

  const grouped = useMemo(() => {
    const term = search.trim().toLowerCase();
    const filtered = definitions.filter((definition) => {
      if (!term) return true;
      return (
        definition.name.toLowerCase().includes(term) ||
        definition.type.toLowerCase().includes(term) ||
        definition.category.toLowerCase().includes(term) ||
        (definition.keywords ?? []).some((keyword) => keyword.toLowerCase().includes(term))
      );
    });
    const map = new Map<string, NodeDefinition[]>();
    for (const definition of filtered) {
      const list = map.get(definition.category) ?? [];
      list.push(definition);
      map.set(definition.category, list);
    }
    return [...map.entries()].sort((a, b) => categoryOrder(a[0]) - categoryOrder(b[0]));
  }, [definitions, search]);

  const toggle = (category: string) => {
    setCollapsed((current) => {
      const next = new Set(current);
      if (next.has(category)) next.delete(category);
      else next.add(category);
      return next;
    });
  };

  const total = definitions.length;
  const shown = grouped.reduce((count, [, list]) => count + list.length, 0);

  return (
    <aside className={cn('palette', open && 'palette-open')} aria-label="Node palette">
      <div className="palette-head">
        <div>
          <h2>Node palette</h2>
          <p>{search ? `${shown} of ${total} nodes` : `${total} nodes ready`}</p>
        </div>
        <span className="palette-kicker">
          <Sparkles size={12} /> Drag
        </span>
      </div>

      <div className="palette-search">
        <Search size={15} />
        <input
          value={search}
          onChange={(event) => setSearch(event.target.value)}
          placeholder="Search nodes…"
          spellCheck={false}
          aria-label="Search nodes"
        />
        {search ? (
          <button type="button" onClick={() => setSearch('')} aria-label="Clear search">
            <X size={13} />
          </button>
        ) : (
          <kbd>/</kbd>
        )}
      </div>

      <div className="palette-list">
        {grouped.map(([category, nodes]) => {
          const isCollapsed = collapsed.has(category);
          return (
            <section key={category} className="palette-group">
              <button type="button" className="palette-group-head" onClick={() => toggle(category)}>
                {isCollapsed ? <ChevronRight size={13} /> : <ChevronDown size={13} />}
                <span>{category}</span>
                <span className="palette-group-count">{nodes.length}</span>
              </button>
              {!isCollapsed ? (
                <div className="palette-items">
                  {nodes.map((definition) => {
                    const Icon = iconFor(definition.icon);
                    return (
                      <button
                        key={definition.type}
                        type="button"
                        className="palette-node"
                        draggable
                        onDragStart={(event) => {
                          event.dataTransfer.setData('application/flowengine-node', definition.type);
                          event.dataTransfer.setData('text/plain', definition.type);
                          event.dataTransfer.effectAllowed = 'copy';
                        }}
                        onClick={() => onAdd(definition)}
                        title={definition.description}
                      >
                        <span
                          className="palette-node-icon"
                          style={{ background: `${definition.color}18`, color: definition.color }}
                        >
                          <Icon size={17} strokeWidth={2} />
                        </span>
                        <span className="palette-node-copy">
                          <span className="palette-node-title">
                            {definition.name}
                            {definition.badge ? <em>{definition.badge}</em> : null}
                          </span>
                          <span className="palette-node-sub">{definition.description}</span>
                        </span>
                        <GripVertical size={13} className="palette-grip" />
                        <span className="palette-add">
                          <Plus size={13} />
                        </span>
                      </button>
                    );
                  })}
                </div>
              ) : null}
            </section>
          );
        })}
        {grouped.length === 0 ? (
          <div className="palette-empty">
            <Search size={22} />
            <strong>No nodes found</strong>
            <span>Try another search term.</span>
          </div>
        ) : null}
      </div>

      <button type="button" className="palette-footer" onClick={onOpenHelp}>
        <span className="palette-footer-icon">
          <Sparkles size={14} />
        </span>
        <span>
          <strong>Build a custom node</strong>
          <small>Java SPI or drop-in JavaScript</small>
        </span>
        <span className="palette-footer-arrow">→</span>
      </button>
    </aside>
  );
}
