import type { ReactNode } from 'react';
import { Activity, Bug, SlidersHorizontal, X } from 'lucide-react';
import type { RightTab } from '../types';
import { cn } from '../utils';

interface Props {
  activeTab: RightTab;
  onTab: (tab: RightTab) => void;
  onClose: () => void;
  debugCount: number;
  errorCount: number;
  children: ReactNode;
}

export function RightPanel({ activeTab, onTab, onClose, debugCount, errorCount, children }: Props) {
  return (
    <aside className="right-panel">
      <div className="right-panel-tabs">
        <button
          type="button"
          className={cn('right-tab', activeTab === 'inspector' && 'right-tab-active')}
          onClick={() => onTab('inspector')}
        >
          <SlidersHorizontal size={14} /> Inspector
        </button>
        <button
          type="button"
          className={cn('right-tab', activeTab === 'debug' && 'right-tab-active')}
          onClick={() => onTab('debug')}
        >
          <Bug size={14} /> Debug
          {debugCount > 0 ? <span className={cn('right-tab-badge', errorCount > 0 && 'right-tab-badge-error')}>{debugCount}</span> : null}
        </button>
        <button
          type="button"
          className={cn('right-tab', activeTab === 'runtime' && 'right-tab-active')}
          onClick={() => onTab('runtime')}
        >
          <Activity size={14} /> Runtime
        </button>
        <button type="button" className="icon-button right-panel-close" onClick={onClose} title="Hide panel">
          <X size={15} />
        </button>
      </div>
      <div className="right-panel-content">{children}</div>
    </aside>
  );
}
