export function cn(...values) {
    return values.filter(Boolean).join(' ');
}
export function uid() {
    if (typeof crypto !== 'undefined' && 'randomUUID' in crypto) {
        return crypto.randomUUID();
    }
    return `${Date.now().toString(36)}-${Math.random().toString(36).slice(2, 10)}`;
}
export function deepClone(value) {
    if (value === undefined || value === null)
        return value;
    return JSON.parse(JSON.stringify(value));
}
export function defaultConfig(definition) {
    const config = {};
    for (const field of definition.fields) {
        config[field.name] = field.defaultValue === undefined ? null : deepClone(field.defaultValue);
    }
    return config;
}
export function maxInputs(definition) {
    return definition.maxInputs ?? definition.inputs;
}
export function maxOutputs(definition) {
    return definition.maxOutputs ?? definition.outputs;
}
export function effectiveInputs(node, definition) {
    if (!definition)
        return 1;
    if (node.type === 'compare')
        return 2;
    const max = maxInputs(definition);
    const count = node.inputCount ?? definition.inputs;
    return Math.max(0, Math.min(count, max));
}
export function effectiveOutputs(node, definition) {
    if (!definition)
        return 1;
    const max = maxOutputs(definition);
    const count = node.outputCount ?? definition.outputs;
    return Math.max(0, Math.min(count, max));
}
export function truncate(value, length = 52) {
    if (value.length <= length)
        return value;
    return `${value.slice(0, length - 1)}…`;
}
export function summarizeNode(node, definition) {
    const config = node.config ?? {};
    const string = (key, fallback = '') => {
        const value = config[key];
        return value === undefined || value === null ? fallback : String(value);
    };
    switch (node.type) {
        case 'inject': {
            const type = string('payloadType', 'string');
            if (type === 'timestamp')
                return 'Current timestamp';
            if (type === 'none')
                return 'No payload';
            const payload = string('payload');
            const prefix = type === 'string' ? `“${truncate(payload, 34)}”` : truncate(payload, 40);
            const repeat = Number(config.repeat ?? 0);
            return repeat > 0 ? `${prefix} · every ${repeat}s` : prefix || 'Empty payload';
        }
        case 'staticValue': {
            const type = string('payloadType', 'string');
            const payload = string('payload');
            const prefix = type === 'string' ? `“${truncate(payload, 34)}”` : truncate(payload, 40);
            return prefix || 'Empty static value';
        }
        case 'httpIn':
            return `${string('method', 'GET')} ${string('path', '/hello')}`;
        case 'httpResponse':
            return `Status ${string('statusCode', '200')} · ${string('property', 'payload')}`;
        case 'function': {
            const code = string('code');
            const line = code
                .split('\n')
                .map((item) => item.trim())
                .find((item) => item && !item.startsWith('//'));
            return line ? truncate(line, 46) : 'Empty JavaScript';
        }
        case 'debug':
            return string('property') ? `msg.${string('property')}` : 'Whole message';
        case 'switch':
            return `${string('property', 'payload')} ${string('operator', 'eq')} ${string('value')}`;
        case 'compare': {
            const operator = {
                gt: '>',
                gte: '≥',
                lt: '<',
                lte: '≤',
                eq: '=',
                neq: '≠',
            }[string('operator', 'gt')] ?? string('operator');
            return `input 1: msg.${string('property', 'payload')} ${operator} input 2: msg.${string('property', 'payload')}`;
        }
        case 'logic':
        case 'booleanLogic': {
            const inputs = Array.isArray(config.inputs) ? config.inputs : [];
            return inputs.map((input, index) => {
                const operand = String.fromCharCode(97 + index);
                const operator = ['OR', 'XOR'].includes(input?.operator) ? input.operator : 'AND';
                return index === 0 ? operand : `${operator} ${operand}`;
            }).join(' ') || 'Boolean logic';
        }
        case 'change':
            return `${string('action', 'set')} msg.${string('property', 'payload')}`;
        case 'template':
            return truncate(string('template').replace(/\s+/g, ' '), 48) || 'Empty template';
        case 'json':
            return `${string('action', 'parse')} msg.${string('property', 'payload')}`;
        case 'delay':
            return `${string('delay', '1000')} ms delay`;
        case 'httpRequest':
            return `${string('method', 'GET')} ${truncate(string('url'), 36)}`;
        case 'mqttIn': {
            const broker = string('broker', 'tcp://localhost:1883').replace(/^[a-z]+:\/\//i, '');
            return `${string('topic', 'flowengine/#')} · ${broker}`;
        }
        case 'mqttOut': {
            const broker = string('broker', 'tcp://localhost:1883').replace(/^[a-z]+:\/\//i, '');
            return `${string('topic') || 'msg.topic'} → ${broker}`;
        }
        case 'comment':
            return truncate(string('text'), 140);
        default:
            return definition?.description ?? definition?.name ?? node.type;
    }
}
export function formatTime(timestamp) {
    return new Date(timestamp).toLocaleTimeString([], {
        hour: '2-digit',
        minute: '2-digit',
        second: '2-digit',
        hour12: false,
    });
}
export function formatDate(timestamp) {
    if (!timestamp)
        return '—';
    return new Date(timestamp).toLocaleString([], {
        month: 'short',
        day: 'numeric',
        hour: '2-digit',
        minute: '2-digit',
    });
}
export function formatUptime(ms) {
    if (!Number.isFinite(ms) || ms < 0)
        return '—';
    const totalSeconds = Math.floor(ms / 1000);
    const hours = Math.floor(totalSeconds / 3600);
    const minutes = Math.floor((totalSeconds % 3600) / 60);
    const seconds = totalSeconds % 60;
    if (hours > 0)
        return `${hours}h ${minutes}m`;
    if (minutes > 0)
        return `${minutes}m ${seconds}s`;
    return `${seconds}s`;
}
export function formatNumber(value) {
    return new Intl.NumberFormat().format(value ?? 0);
}
export function prettyJson(value) {
    try {
        return JSON.stringify(value, null, 2) ?? 'undefined';
    }
    catch {
        return String(value);
    }
}
export function compactJson(value, max = 120) {
    try {
        const text = JSON.stringify(value);
        if (!text)
            return String(value);
        return truncate(text, max);
    }
    catch {
        return String(value);
    }
}
export function isTextTarget(target) {
    if (!(target instanceof HTMLElement))
        return false;
    const tag = target.tagName.toLowerCase();
    return tag === 'input' || tag === 'textarea' || tag === 'select' || target.isContentEditable;
}
export function nodeStatusColor(fill) {
    switch (fill) {
        case 'green':
            return '#22c55e';
        case 'red':
            return '#ef4444';
        case 'yellow':
            return '#f59e0b';
        case 'blue':
            return '#3b82f6';
        case 'grey':
        default:
            return '#94a3b8';
    }
}
export function categoryOrder(category) {
    const order = ['Input', 'Common', 'Function', 'Logic', 'Network', 'Output', 'Custom'];
    const index = order.indexOf(category);
    return index < 0 ? order.length : index;
}
export function downloadJson(filename, value) {
    const blob = new Blob([JSON.stringify(value, null, 2)], { type: 'application/json' });
    const url = URL.createObjectURL(blob);
    const anchor = document.createElement('a');
    anchor.href = url;
    anchor.download = filename;
    anchor.click();
    URL.revokeObjectURL(url);
}
export function stripAnchor(url) {
    return url.replace(/^https?:\/\/[^/]+/i, '');
}
