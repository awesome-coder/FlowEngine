import { useState } from 'react';
import {
  Activity,
  ArrowUpRight,
  Clock3,
  Copy,
  Cpu,
  ExternalLink,
  Gauge,
  PlugZap,
  Puzzle,
  RefreshCw,
  Server,
  Square,
  TriangleAlert,
  Zap,
} from 'lucide-react';
import type { NodeCatalog, PluginInfo, RuntimeSnapshot } from '../types';
import { endpointUrl } from '../api';
import { formatDate, formatNumber, formatUptime } from '../utils';
import { Badge, Spinner } from './Primitives';

interface Props {
  snapshot: RuntimeSnapshot | null;
  catalog: NodeCatalog | null;
  plugins: PluginInfo[];
  pluginDirectory: string;
  reloading: boolean;
  onReloadPlugins: () => void;
  onStop: () => void;
  onOpenHelp: () => void;
}

export function RuntimePanel({
  snapshot,
  catalog,
  plugins,
  pluginDirectory,
  reloading,
  onReloadPlugins,
  onStop,
  onOpenHelp,
}: Props) {
  const [copied, setCopied] = useState<string | null>(null);

  const copy = async (url: string) => {
    try {
      await navigator.clipboard.writeText(endpointUrl(url));
      setCopied(url);
      window.setTimeout(() => setCopied(null), 1400);
    } catch {
      setCopied(null);
    }
  };

  const deployed = snapshot?.deployed ?? false;
  const errorRate =
    snapshot && snapshot.messagesProcessed > 0 ? (snapshot.errors / snapshot.messagesProcessed) * 100 : 0;

  return (
    <div className="runtime-panel">
      <div className={`runtime-hero ${deployed ? 'runtime-hero-live' : 'runtime-hero-idle'}`}>
        <div className="runtime-hero-top">
          <span className="runtime-hero-icon">
            <Server size={18} />
          </span>
          <div>
            <strong>{deployed ? 'Runtime is live' : 'Runtime is idle'}</strong>
            <span>
              {deployed
                ? `Deployment #${snapshot?.deploymentId} · started ${formatDate(snapshot?.deployedAt ?? 0)}`
                : 'Deploy a flow to start processing messages.'}
            </span>
          </div>
          <span className={`runtime-pulse ${deployed ? 'runtime-pulse-on' : ''}`}>
            <span />
            {deployed ? 'LIVE' : 'OFF'}
          </span>
        </div>
        <div className="runtime-stats">
          <div>
            <span>Flows</span>
            <strong>{snapshot?.flows ?? 0}</strong>
          </div>
          <div>
            <span>Nodes</span>
            <strong>{snapshot?.nodes ?? 0}</strong>
          </div>
          <div>
            <span>Messages</span>
            <strong>{formatNumber(snapshot?.messagesProcessed)}</strong>
          </div>
          <div>
            <span>Errors</span>
            <strong className={snapshot?.errors ? 'runtime-errors' : ''}>{formatNumber(snapshot?.errors)}</strong>
          </div>
        </div>
        <div className="runtime-meta">
          <span>
            <Clock3 size={12} /> Uptime {formatUptime(snapshot?.uptimeMs ?? 0)}
          </span>
          <span>
            <Activity size={12} /> Error rate {errorRate.toFixed(1)}%
          </span>
          <span>
            <Cpu size={12} /> Java 25 · Spring Boot 3.5
          </span>
        </div>
      </div>

      <section className="runtime-section">
        <div className="runtime-section-head">
          <div>
            <h3>
              <PlugZap size={15} /> HTTP endpoints
            </h3>
            <p>Mounted under <code>/hook</code> and ready for requests.</p>
          </div>
          <Badge tone={snapshot?.endpoints ? 'green' : 'neutral'}>{snapshot?.endpoints ?? 0}</Badge>
        </div>
        {snapshot?.endpointList?.length ? (
          <div className="endpoint-list">
            {snapshot.endpointList.map((endpoint) => (
              <div className="endpoint-card" key={`${endpoint.flowId}-${endpoint.nodeId}`}>
                <div className="endpoint-head">
                  <span className={`method-badge method-${endpoint.method.toLowerCase()}`}>{endpoint.method}</span>
                  <code>{endpointUrl(endpoint.url)}</code>
                </div>
                <div className="endpoint-meta">
                  <span>{endpoint.flowName}</span>
                  <span>·</span>
                  <span>{endpoint.nodeName}</span>
                </div>
                <div className="endpoint-actions">
                  <button type="button" onClick={() => copy(endpoint.url)}>
                    <Copy size={12} /> {copied === endpoint.url ? 'Copied' : 'Copy'}
                  </button>
                  <a href={endpoint.url} target="_blank" rel="noreferrer">
                    <ExternalLink size={12} /> Open
                  </a>
                </div>
              </div>
            ))}
          </div>
        ) : (
          <div className="runtime-empty">
            <ArrowUpRight size={17} />
            <span>No HTTP In nodes are deployed. Add one to expose an API endpoint.</span>
          </div>
        )}
      </section>

      <section className="runtime-section">
        <div className="runtime-section-head">
          <div>
            <h3>
              <Puzzle size={15} /> Node extensions
            </h3>
            <p>
              <strong>{catalog?.count ?? 0}</strong> types in the palette · JavaScript and Java plugins are loaded from
              disk.
            </p>
          </div>
          <button type="button" className="runtime-reload" onClick={onReloadPlugins} disabled={reloading}>
            {reloading ? <Spinner size={12} /> : <RefreshCw size={12} />}
            {reloading ? 'Reloading' : 'Reload'}
          </button>
        </div>

        <div className="plugin-directory">
          <span>Plugin directory</span>
          <code>{pluginDirectory || 'data/plugins'}</code>
        </div>

        {plugins.length ? (
          <div className="plugin-list">
            {plugins.map((plugin) => (
              <div className="plugin-row" key={plugin.file}>
                <span className={`plugin-status ${plugin.status === 'loaded' ? 'plugin-status-ok' : 'plugin-status-error'}`}>
                  {plugin.status === 'loaded' ? <Zap size={11} /> : <TriangleAlert size={11} />}
                </span>
                <div>
                  <strong>{plugin.name ?? plugin.type ?? plugin.file}</strong>
                  <span>
                    {plugin.kind === 'java' ? 'Java JAR' : 'JavaScript'} · {plugin.type ?? 'invalid'} · {plugin.file}
                  </span>
                  {plugin.error ? <em>{plugin.error}</em> : null}
                </div>
                <Badge tone={plugin.status === 'loaded' ? 'green' : 'red'}>{plugin.status}</Badge>
              </div>
            ))}
          </div>
        ) : (
          <div className="runtime-empty">
            <Puzzle size={17} />
            <span>Drop a .js file into the plugin directory and reload.</span>
          </div>
        )}
      </section>

      <section className="runtime-section runtime-section-compact">
        <div className="runtime-section-head">
          <div>
            <h3>
              <Gauge size={15} /> Deployment health
            </h3>
            <p>Runtime errors surface in the Debug panel instantly.</p>
          </div>
        </div>
        <dl className="runtime-health">
          <div>
            <dt>Deployments</dt>
            <dd>{snapshot?.deployments ?? 0}</dd>
          </div>
          <div>
            <dt>Connected editors</dt>
            <dd>{snapshot?.connectedClients ?? 0}</dd>
          </div>
          <div>
            <dt>Warnings</dt>
            <dd>{snapshot?.warnings?.length ?? 0}</dd>
          </div>
        </dl>
        {snapshot?.warnings?.length ? (
          <ul className="runtime-warnings">
            {snapshot.warnings.map((warning) => (
              <li key={warning}>
                <TriangleAlert size={12} /> {warning}
              </li>
            ))}
          </ul>
        ) : null}
      </section>

      <div className="runtime-actions">
        <button type="button" className="runtime-stop" onClick={onStop} disabled={!deployed}>
          <Square size={12} /> Stop runtime
        </button>
        <button type="button" className="runtime-docs" onClick={onOpenHelp}>
          Extension guide <ArrowUpRight size={12} />
        </button>
      </div>
    </div>
  );
}
