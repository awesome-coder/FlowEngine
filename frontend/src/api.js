export class ApiError extends Error {
    status;
    errors;
    code;
    constructor(message, status, errors = [], code) {
        super(message);
        this.name = 'ApiError';
        this.status = status;
        this.errors = errors;
        this.code = code;
    }
}
async function request(path, init) {
    const response = await fetch(path, {
        ...init,
        headers: {
            'content-type': 'application/json',
            ...(init?.headers ?? {}),
        },
    });
    const text = await response.text();
    let body = null;
    if (text) {
        try {
            body = JSON.parse(text);
        }
        catch {
            body = text;
        }
    }
    if (!response.ok) {
        const record = (body ?? {});
        const errors = Array.isArray(record.errors)
            ? record.errors.map(String)
            : [];
        const message = typeof record.message === 'string'
            ? record.message
            : typeof body === 'string' && body
                ? body
                : `Request failed with ${response.status}`;
        throw new ApiError(message, response.status, errors, typeof record.error === 'string' ? record.error : undefined);
    }
    return body;
}
export const api = {
    workspace: () => request('/api/workspace'),
    saveWorkspace: (workspace) => request('/api/workspace', {
        method: 'PUT',
        body: JSON.stringify(workspace),
    }),
    deploy: (workspace) => request('/api/workspace/deploy', {
        method: 'POST',
        body: JSON.stringify(workspace),
    }),
    nodeCatalog: () => request('/api/node-types'),
    runtimeStatus: () => request('/api/runtime/status'),
    trigger: (flowId, nodeId) => request(`/api/flows/${encodeURIComponent(flowId)}/nodes/${encodeURIComponent(nodeId)}/trigger`, { method: 'POST' }),
    debugEvents: (limit = 150) => request(`/api/runtime/debug?limit=${limit}`),
    clearDebug: () => request('/api/runtime/debug', { method: 'DELETE' }),
    stopRuntime: () => request('/api/runtime/stop', { method: 'POST' }),
    reloadPlugins: () => request('/api/plugins/reload', {
        method: 'POST',
    }),
    plugins: () => request('/api/plugins'),
    validateScript: (code) => request('/api/script/validate', { method: 'POST', body: JSON.stringify({ code }) }),
    previewCron: (expression) => request('/api/cron/preview', {
        method: 'POST',
        body: JSON.stringify({ expression }),
    }),
    health: () => request('/api/health'),
};
export function websocketUrl() {
    const protocol = window.location.protocol === 'https:' ? 'wss:' : 'ws:';
    return `${protocol}//${window.location.host}/ws/events`;
}
export function endpointUrl(url) {
    return `${window.location.origin}${url}`;
}
export function eventStatus(status) {
    if (!status)
        return null;
    return {
        fill: status.fill ?? 'grey',
        shape: status.shape ?? 'dot',
        text: status.text ?? '',
    };
}
