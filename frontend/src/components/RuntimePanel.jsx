import { useState } from 'react';
import { Alert, Button, Descriptions, Empty, Flex, Space, Statistic, Tag, Tooltip } from 'antd';
import { ApiOutlined, ClockCircleOutlined, CloudServerOutlined, CopyOutlined, DashboardOutlined, DisconnectOutlined, LineChartOutlined, LinkOutlined, LoadingOutlined, ReloadOutlined, RocketOutlined, ThunderboltOutlined, WarningOutlined } from '@ant-design/icons';
import { endpointUrl } from '../api';
import { formatDate, formatNumber, formatUptime } from '../utils';

export function RuntimePanel({ snapshot, catalog, plugins, pluginDirectory, reloading, onReloadPlugins, onStop, onOpenHelp }) {
    const [copied, setCopied] = useState(null);
    const copy = async (url) => {
        try {
            await navigator.clipboard.writeText(endpointUrl(url));
            setCopied(url);
            window.setTimeout(() => setCopied(null), 1400);
        }
        catch {
            setCopied(null);
        }
    };
    const deployed = snapshot?.deployed ?? false;
    const errorRate = snapshot && snapshot.messagesProcessed > 0 ? (snapshot.errors / snapshot.messagesProcessed) * 100 : 0;
    return (<div className="runtime-panel">
      <div className={`runtime-hero ${deployed ? 'runtime-hero-live' : 'runtime-hero-idle'}`}>
        <div className="runtime-hero-top">
          <span className="runtime-hero-icon">
            <CloudServerOutlined/>
          </span>
          <div>
            <strong>{deployed ? 'Runtime is live' : 'Runtime is idle'}</strong>
            <span>
              {deployed
                ? `Deployment #${snapshot?.deploymentId} · started ${formatDate(snapshot?.deployedAt ?? 0)}`
                : 'Deploy a flow to start processing messages.'}
            </span>
          </div>
          <Tag color={deployed ? 'green' : 'default'} variant="filled" className="runtime-pulse">
            {deployed ? 'LIVE' : 'OFF'}
          </Tag>
        </div>
        <div className="runtime-stats">
          <Statistic title="Flows" value={snapshot?.flows ?? 0} prefix={<DashboardOutlined/>}/>
          <Statistic title="Nodes" value={snapshot?.nodes ?? 0} prefix={<ThunderboltOutlined/>}/>
          <Statistic title="Messages" value={formatNumber(snapshot?.messagesProcessed)} prefix={<LineChartOutlined/>}/>
          <Statistic title="Errors" value={formatNumber(snapshot?.errors)} prefix={<WarningOutlined/>} styles={{ content: { color: snapshot?.errors ? '#dc2626' : undefined } }}/>
        </div>
        <Space wrap className="runtime-meta">
          <span><ClockCircleOutlined/> Uptime {formatUptime(snapshot?.uptimeMs ?? 0)}</span>
          <span><LineChartOutlined/> Error rate {errorRate.toFixed(1)}%</span>
          <span><CloudServerOutlined/> Java 25 · Spring Boot 3.5</span>
        </Space>
      </div>

      <section className="runtime-section">
        <div className="runtime-section-head">
          <div>
            <h3>
              <ApiOutlined/> HTTP endpoints
            </h3>
            <p>Mounted under <code>/hook</code> and ready for requests.</p>
          </div>
          <Tag color={snapshot?.endpoints ? 'green' : 'default'} variant="filled">{snapshot?.endpoints ?? 0}</Tag>
        </div>
        {snapshot?.endpointList?.length ? (<Flex vertical gap={5} className="endpoint-list">
            {snapshot.endpointList.map((endpoint) => (<div className="endpoint-card" key={`${endpoint.flowId}-${endpoint.nodeId}`}>
                <div className="endpoint-head">
                  <Tag color={endpoint.method === 'GET' ? 'blue' : 'purple'} variant="filled">{endpoint.method}</Tag>
                  <code>{endpointUrl(endpoint.url)}</code>
                </div>
                <div className="endpoint-meta">
                  <span>{endpoint.flowName}</span>
                  <span>·</span>
                  <span>{endpoint.nodeName}</span>
                </div>
                <div className="endpoint-actions">
                  <Button size="small" type="text" icon={<CopyOutlined/>} onClick={() => copy(endpoint.url)}>
                    {copied === endpoint.url ? 'Copied' : 'Copy'}
                  </Button>
                  <Button size="small" type="link" icon={<LinkOutlined/>} href={endpoint.url} target="_blank">Open</Button>
                </div>
              </div>))}
          </Flex>) : (<Empty image={Empty.PRESENTED_IMAGE_SIMPLE} description="No HTTP In nodes are deployed. Add one to expose an API endpoint."/>)}
      </section>

      <section className="runtime-section">
        <div className="runtime-section-head">
          <div>
            <h3>
              <ThunderboltOutlined/> Node extensions
            </h3>
            <p>
              <strong>{catalog?.count ?? 0}</strong> types in the palette · JavaScript and Java plugins are loaded from disk.
            </p>
          </div>
          <Button size="small" icon={reloading ? <LoadingOutlined spin/> : <ReloadOutlined/>} onClick={onReloadPlugins} disabled={reloading} loading={reloading}>
            {reloading ? 'Reloading' : 'Reload'}
          </Button>
        </div>

        <Alert className="plugin-directory" type="info" showIcon title={<Space><span>Plugin directory</span><code>{pluginDirectory || 'data/plugins'}</code></Space>}/>

        {plugins.length ? (<Flex vertical gap={4} className="plugin-list">
            {plugins.map((plugin) => (<div className="plugin-row" key={plugin.file}>
                <Tag color={plugin.status === 'loaded' ? 'green' : 'red'} variant="filled" icon={plugin.status === 'loaded' ? <ThunderboltOutlined/> : <WarningOutlined/>}>{plugin.status}</Tag>
                <div>
                  <strong>{plugin.name ?? plugin.type ?? plugin.file}</strong>
                  <span>
                    {plugin.kind === 'java' ? 'Java JAR' : 'JavaScript'} · {plugin.type ?? 'invalid'} · {plugin.file}
                  </span>
                  {plugin.error ? <em>{plugin.error}</em> : null}
                </div>
              </div>))}
          </Flex>) : (<Empty image={Empty.PRESENTED_IMAGE_SIMPLE} description="Drop a .js file into the plugin directory and reload."/>)}
      </section>

      <section className="runtime-section runtime-section-compact">
        <div className="runtime-section-head">
          <div>
            <h3>
              <DashboardOutlined/> Deployment health
            </h3>
            <p>Runtime errors surface in the Debug panel instantly.</p>
          </div>
        </div>
        <Descriptions className="runtime-health" size="small" column={1} items={[
            { key: 'deployments', label: 'Deployments', children: snapshot?.deployments ?? 0 },
            { key: 'clients', label: 'Connected editors', children: snapshot?.connectedClients ?? 0 },
            { key: 'warnings', label: 'Warnings', children: snapshot?.warnings?.length ?? 0 },
        ]}/>
        {snapshot?.warnings?.length ? (<Space direction="vertical" className="runtime-warnings" size={6}>
            {snapshot.warnings.map((warning) => (<Alert key={warning} type="warning" showIcon title={warning}/>))}
          </Space>) : null}
      </section>

      <div className="runtime-actions">
        <Tooltip title={!deployed ? 'Deploy a flow first' : undefined}>
          <Button danger icon={<DisconnectOutlined/>} onClick={onStop} disabled={!deployed}>Stop runtime</Button>
        </Tooltip>
        <Button type="link" icon={<RocketOutlined/>} onClick={onOpenHelp}>Extension guide</Button>
      </div>
    </div>);
}

