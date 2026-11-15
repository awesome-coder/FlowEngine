import { useMemo, useState } from 'react';
import {
  AlertTriangle,
  Bug,
  ChevronDown,
  ChevronRight,
  Eraser,
  Radio,
  Search,
  Terminal,
} from 'lucide-react';
import type { RuntimeEvent } from '../types';
import { cn, formatTime, prettyJson } from '../utils';
import { Badge } from './Primitives';

interface Props {
  events: RuntimeEvent[];
  onClear: () => void;
  wsState: string;
}

type Filter = 'all' | 'debug' | 'errors' | 'logs';

export function DebugPanel({ events, onClear, wsState }: Props) {
  const [filter, setFilter] = useState<Filter>('all');
  const [search, setSearch] = useState('');

  const filtered = useMemo(() => {
    const term = search.trim().toLowerCase();
    return events.filter((event) => {
      if (filter === 'debug' && event.type !== 'debug') return false;
      if (filter === 'errors' && event.type !== 'error' && event.level !== 'error') return false;
      if (filter === 'logs' && event.type !== 'log' && event.type !== 'error') return false;
      if (!term) return true;
      return (
        (event.nodeName ?? '').toLowerCase().includes(term) ||
        (event.message ?? '').toLowerCase().includes(term) ||
        JSON.stringify(event.data ?? {}).toLowerCase().includes(term)
      );
    });
  }, [events, filter, search]);

  const errorCount = events.filter((event) => event.type === 'error' || event.level === 'error').length;

  return (
    <div className="debug-panel">
      <div className="debug-toolbar">
        <div className="debug-filters">
          {(
            [
              ['all', 'All'],
              ['debug', 'Messages'],
              ['errors', 'Errors'],
              ['logs', 'Logs'],
            ] as const
          ).map(([value, label]) => (
            <button
              key={value}
              type="button"
              className={cn('debug-filter', filter === value && 'debug-filter-active')}
              onClick={() => setFilter(value)}
            >
              {label}
              {value === 'errors' && errorCount > 0 ? <span>{errorCount}</span> : null}
            </button>
          ))}
        </div>
        <div className="debug-live">
          <span className={cn('live-dot', wsState === 'online' && 'live-dot-on')} />
          {wsState === 'online' ? 'Live' : 'Offline'}
        </div>
      </div>

      <div className="debug-search">
        <Search size={14} />
        <input
          value={search}
          onChange={(event) => setSearch(event.target.value)}
          placeholder="Filter debug output…"
          aria-label="Filter debug output"
        />
        <button type="button" onClick={onClear} title="Clear debug output">
          <Eraser size={13} />
          Clear
        </button>
      </div>

      <div className="debug-list">
        {filtered.length === 0 ? (
          <div className="panel-empty">
            <span className="panel-empty-icon">
              <Radio size={22} />
            </span>
            <strong>{events.length ? 'No matching messages' : 'Waiting for messages'}</strong>
            <p>
              {events.length
                ? 'Adjust the filter or clear the search to see more output.'
                : 'Deploy the workspace and trigger a flow. Debug nodes will stream messages here in real time.'}
            </p>
            <div className="panel-empty-hint">
              <Terminal size={12} />
              WebSocket /ws/events
            </div>
          </div>
        ) : (
          filtered.map((event, index) => <EventCard key={event.id ?? `${event.timestamp}-${index}`} event={event} />)
        )}
      </div>

      <div className="debug-footer">
        <span>
          <Bug size={12} /> {filtered.length} event{filtered.length === 1 ? '' : 's'}
        </span>
        <span>Retained in memory · last 200</span>
      </div>
    </div>
  );
}

function EventCard({ event }: { event: RuntimeEvent }) {
  const [open, setOpen] = useState(false);
  const isError = event.type === 'error' || event.level === 'error';
  const isLog = event.type === 'log';
  const value = event.data?.value;
  const isStructured = value !== null && typeof value === 'object';
  const stringValue = typeof value === 'string' ? value : '';
  const long = isStructured ? JSON.stringify(value).length > 260 : stringValue.length > 180;

  return (
    <article className={cn('debug-card', isError && 'debug-card-error', isLog && 'debug-card-log')}>
      <header className="debug-card-head">
        <span className={cn('debug-card-icon', isError && 'debug-card-icon-error', isLog && 'debug-card-icon-log')}>
          {isError ? <AlertTriangle size={13} /> : isLog ? <Terminal size={13} /> : <Bug size={13} />}
        </span>
        <strong>{event.nodeName ?? (isLog ? 'Runtime' : 'System')}</strong>
        {event.data?.property ? <span className="debug-property">{event.data.property}</span> : null}
        <time>{formatTime(event.timestamp)}</time>
      </header>

      {event.type === 'error' ? (
        <p className="debug-message">{event.message}</p>
      ) : isLog ? (
        <p className={cn('debug-message', event.level === 'warn' && 'debug-message-warn')}>{event.message}</p>
      ) : (
        <>
          {value === undefined ? (
            <p className="debug-message debug-message-muted">No value</p>
          ) : isStructured ? (
            <div className={cn('debug-json-wrap', !open && long && 'debug-json-clamped')}>
              <JsonBlock value={value} />
            </div>
          ) : stringValue === '' ? (
            <p className="debug-message debug-message-muted">(empty string)</p>
          ) : (
            <p className={cn('debug-message', !open && long && 'debug-message-clamped')}>{stringValue}</p>
          )}
          {long ? (
            <button type="button" className="debug-expand" onClick={() => setOpen((current) => !current)}>
              {open ? <ChevronDown size={12} /> : <ChevronRight size={12} />}
              {open ? 'Show less' : 'Show full message'}
            </button>
          ) : null}
          {open && event.data?.msg ? (
            <div className="debug-full-message">
              <span className="debug-full-label">
                <Badge tone="neutral">msg</Badge>
              </span>
              <JsonBlock value={event.data.msg} />
            </div>
          ) : null}
        </>
      )}

      {isError ? (
        <footer className="debug-card-foot">
          <Badge tone="red">error</Badge>
          {event.flowId ? <span>flow {event.flowId.slice(0, 12)}</span> : null}
        </footer>
      ) : null}
    </article>
  );
}

function JsonBlock({ value }: { value: unknown }) {
  const html = useMemo(() => highlightJson(prettyJson(value)), [value]);
  return <pre className="json-block" dangerouslySetInnerHTML={{ __html: html }} />;
}

function highlightJson(json: string): string {
  const escaped = json
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;');
  return escaped.replace(
    /("(?:\\u[a-fA-F0-9]{4}|\\[^u]|[^\\"])*"(\s*:)?|\b(true|false|null)\b|-?\d+(?:\.\d*)?(?:[eE][+-]?\d+)?)/g,
    (match) => {
      let className = 'json-number';
      if (/^"/.test(match)) {
        className = /:$/.test(match) ? 'json-key' : 'json-string';
      } else if (/true|false/.test(match)) {
        className = 'json-boolean';
      } else if (/null/.test(match)) {
        className = 'json-null';
      }
      return `<span class="${className}">${match}</span>`;
    },
  );
}
