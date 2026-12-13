import type {
  CronPreview,
  DeployResult,
  NodeCatalog,
  NodeStatus,
  PluginInfo,
  RuntimeEvent,
  RuntimeSnapshot,
  Workspace,
} from './types';

export class ApiError extends Error {
  status: number;
  errors: string[];
  code?: string;

  constructor(message: string, status: number, errors: string[] = [], code?: string) {
    super(message);
    this.name = 'ApiError';
    this.status = status;
    this.errors = errors;
    this.code = code;
  }
}

async function request<T>(path: string, init?: RequestInit): Promise<T> {
  const response = await fetch(path, {
    ...init,
    headers: {
      'content-type': 'application/json',
      ...(init?.headers ?? {}),
    },
  });

  const text = await response.text();
  let body: unknown = null;
  if (text) {
    try {
      body = JSON.parse(text);
    } catch {
      body = text;
    }
  }

  if (!response.ok) {
    const record = (body ?? {}) as Record<string, unknown>;
    const errors = Array.isArray(record.errors)
      ? (record.errors as unknown[]).map(String)
      : [];
    const message =
      typeof record.message === 'string'
        ? record.message
        : typeof body === 'string' && body
          ? body
          : `Request failed with ${response.status}`;
    throw new ApiError(message, response.status, errors, typeof record.error === 'string' ? record.error : undefined);
  }
  return body as T;
}

export const api = {
  workspace: () => request<Workspace>('/api/workspace'),

  saveWorkspace: (workspace: Workspace) =>
    request<Workspace>('/api/workspace', {
      method: 'PUT',
      body: JSON.stringify(workspace),
    }),

  deploy: (workspace: Workspace) =>
    request<{ workspace: Workspace; result: DeployResult }>('/api/workspace/deploy', {
      method: 'POST',
      body: JSON.stringify(workspace),
    }),

  nodeCatalog: () => request<NodeCatalog>('/api/node-types'),

  runtimeStatus: () => request<RuntimeSnapshot>('/api/runtime/status'),

  trigger: (flowId: string, nodeId: string) =>
    request<{ triggered: boolean }>(
      `/api/flows/${encodeURIComponent(flowId)}/nodes/${encodeURIComponent(nodeId)}/trigger`,
      { method: 'POST' },
    ),

  debugEvents: (limit = 150) =>
    request<{ events: RuntimeEvent[]; count: number }>(`/api/runtime/debug?limit=${limit}`),

  clearDebug: () => request<{ cleared: boolean }>('/api/runtime/debug', { method: 'DELETE' }),

  stopRuntime: () => request<RuntimeSnapshot>('/api/runtime/stop', { method: 'POST' }),

  reloadPlugins: () =>
    request<{ plugins: PluginInfo[]; warnings: string[]; count: number }>('/api/plugins/reload', {
      method: 'POST',
    }),

  plugins: () =>
    request<{ directory: string; plugins: PluginInfo[]; warnings: string[] }>('/api/plugins'),

  validateScript: (code: string) =>
    request<{ valid: boolean; error?: string; line?: number; message?: string }>(
      '/api/script/validate',
      { method: 'POST', body: JSON.stringify({ code }) },
    ),

  previewCron: (expression: string) =>
    request<CronPreview>('/api/cron/preview', {
      method: 'POST',
      body: JSON.stringify({ expression }),
    }),

  health: () => request<{ status: string; deployed: boolean; uptimeMs: number }>('/api/health'),
};

export function websocketUrl(): string {
  const protocol = window.location.protocol === 'https:' ? 'wss:' : 'ws:';
  return `${protocol}//${window.location.host}/ws/events`;
}

export function endpointUrl(url: string): string {
  return `${window.location.origin}${url}`;
}

export function eventStatus(status: NodeStatus | null | undefined): NodeStatus | null {
  if (!status) return null;
  return {
    fill: status.fill ?? 'grey',
    shape: status.shape ?? 'dot',
    text: status.text ?? '',
  };
}
