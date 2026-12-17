import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { useReactFlow } from '@xyflow/react';
import { RefreshCw, Workflow } from 'lucide-react';
import { App as AntdApp, Button, Layout, Result, Spin } from 'antd';
import { ApiError, api } from './api';
import { useRuntimeSocket } from './useRuntimeSocket';
import { deepClone, defaultConfig, effectiveInputs, effectiveOutputs, isTextTarget, uid } from './utils';
import { Header } from './components/Header';
import { FlowTabs } from './components/FlowTabs';
import { Palette } from './components/Palette';
import { Canvas } from './components/Canvas';
import { RightPanel } from './components/RightPanel';
import { Inspector } from './components/Inspector';
import { DebugPanel } from './components/DebugPanel';
import { RuntimePanel } from './components/RuntimePanel';
import { StatusBar } from './components/StatusBar';
import { NodeSettingsModal } from './components/NodeSettingsModal';
import { HelpModal } from './components/HelpModal';
import { ImportExportModal } from './components/ImportExportModal';
import { ConfirmDialog } from './components/ConfirmDialog';
const MAX_DEBUG_EVENTS = 250;

export default function App() {
    const { screenToFlowPosition } = useReactFlow();
    const [workspace, setWorkspace] = useState(null);
    const workspaceRef = useRef(null);
    const [catalog, setCatalog] = useState(null);
    const [snapshot, setSnapshot] = useState(null);
    const [debugEvents, setDebugEvents] = useState([]);
    const [statuses, setStatuses] = useState({});
    const [activeNodes, setActiveNodes] = useState({});
    const [wsState, setWsState] = useState('connecting');
    const [selectedNodeId, setSelectedNodeId] = useState(null);
    const [selectedEdgeId, setSelectedEdgeId] = useState(null);
    const [selectionIds, setSelectionIds] = useState([]);
    const [rightTab, setRightTab] = useState('inspector');
    const [rightOpen, setRightOpen] = useState(() => window.innerWidth > 1120);
    const [paletteOpen, setPaletteOpen] = useState(() => window.innerWidth > 1020);
    const [dirty, setDirty] = useState(false);
    const [saving, setSaving] = useState(false);
    const [deploying, setDeploying] = useState(false);
    const [reloadingPlugins, setReloadingPlugins] = useState(false);
    const [loading, setLoading] = useState(true);
    const [loadError, setLoadError] = useState(null);
    const [reloadKey, setReloadKey] = useState(0);
    const [plugins, setPlugins] = useState([]);
    const [pluginDirectory, setPluginDirectory] = useState('');
    const [modal, setModal] = useState(null);
    const [confirm, setConfirm] = useState(null);
    const { message: messageApi } = AntdApp.useApp();
    const historyRef = useRef({ past: [], future: [] });
    const definitions = useMemo(() => {
        const map = {};
        for (const definition of catalog?.nodes ?? [])
            map[definition.type] = definition;
        if (map.logic)
            map.booleanLogic = map.logic;
        return map;
    }, [catalog]);
    const activeFlow = useMemo(() => {
        if (!workspace)
            return null;
        return workspace.flows.find((flow) => flow.id === workspace.activeFlowId) ?? workspace.flows[0] ?? null;
    }, [workspace]);
    const selectedNode = useMemo(() => activeFlow?.nodes.find((node) => node.id === selectedNodeId) ?? null, [activeFlow, selectedNodeId]);
    const selectedEdge = useMemo(() => activeFlow?.edges.find((edge) => edge.id === selectedEdgeId) ?? null, [activeFlow, selectedEdgeId]);
    const flowStatuses = useMemo(() => {
        const result = {};
        if (!activeFlow)
            return result;
        for (const node of activeFlow.nodes) {
            const status = statuses[`${activeFlow.id}:${node.id}`];
            if (status)
                result[node.id] = status;
        }
        return result;
    }, [activeFlow, statuses]);
    const flowActivity = useMemo(() => {
        const result = {};
        if (!activeFlow)
            return result;
        for (const node of activeFlow.nodes) {
            const time = activeNodes[`${activeFlow.id}:${node.id}`];
            if (time)
                result[node.id] = time;
        }
        return result;
    }, [activeFlow, activeNodes]);
    const selectedStatus = selectedNode && activeFlow ? statuses[`${activeFlow.id}:${selectedNode.id}`] ?? null : null;
    const selectedDefinition = selectedNode ? definitions[selectedNode.type] ?? null : null;
    const selectedLabel = selectedNode?.name ?? (selectedEdge ? 'Wire selected' : null);
    const deployed = snapshot?.deployed ?? false;
    const addToast = useCallback((kind, title, detail) => {
        const type = kind === 'success' ? 'success' : kind === 'error' ? 'error' : kind === 'warning' ? 'warning' : 'info';
        messageApi.open({
            type,
            content: detail ? `${title} — ${detail}` : title,
            duration: 4,
        });
    }, [messageApi]);
    const describeError = (error) => {
        if (error instanceof ApiError) {
            if (error.errors.length)
                return `${error.message}: ${error.errors.slice(0, 3).join(' · ')}`;
            return error.message;
        }
        return error instanceof Error ? error.message : 'Unknown error';
    };
    const adoptWorkspace = useCallback((next, isDirty = false) => {
        workspaceRef.current = next;
        setWorkspace(next);
        setDirty(isDirty);
    }, []);
    const pushHistory = useCallback(() => {
        const current = workspaceRef.current;
        if (!current)
            return;
        const history = historyRef.current;
        history.past.push(deepClone(current));
        if (history.past.length > 50)
            history.past.shift();
        history.future = [];
    }, []);
    const applyWorkspace = useCallback((updater, options) => {
        const current = workspaceRef.current;
        if (!current)
            return;
        if (options?.record)
            pushHistory();
        const next = updater(current);
        workspaceRef.current = next;
        setWorkspace(next);
        if (options?.dirty !== false)
            setDirty(true);
    }, [pushHistory]);
    const updateActiveFlow = useCallback((updater, options) => {
        applyWorkspace((current) => ({
            ...current,
            updatedAt: Date.now(),
            flows: current.flows.map((flow) => (flow.id === current.activeFlowId ? updater(flow) : flow)),
        }), options);
    }, [applyWorkspace]);
    const refreshStatus = useCallback(async () => {
        try {
            const current = await api.runtimeStatus();
            setSnapshot(current);
        }
        catch {
            // Runtime status polling is best-effort; WebSocket events carry the live state.
        }
    }, []);
    const mergeEvents = useCallback((incoming) => {
        const clean = incoming.filter((event) => event.type !== 'hello' && event.type !== 'history');
        if (!clean.length)
            return;
        setDebugEvents((current) => {
            const map = new Map();
            const keyOf = (event) => event.id ??
                `${event.type}:${event.timestamp}:${event.nodeId ?? ''}:${event.message ?? ''}:${event.data?.property ?? ''}`;
            for (const event of [...clean, ...current]) {
                map.set(keyOf(event), event);
            }
            return [...map.values()].sort((a, b) => b.timestamp - a.timestamp).slice(0, MAX_DEBUG_EVENTS);
        });
    }, []);
    const handleRuntimeEvent = useCallback((event) => {
        switch (event.type) {
            case 'debug':
            case 'log':
            case 'error':
                mergeEvents([event]);
                if (event.type === 'error') {
                    const key = event.flowId && event.nodeId ? `${event.flowId}:${event.nodeId}` : null;
                    if (key) {
                        setStatuses((current) => ({ ...current, [key]: { fill: 'red', text: 'error' } }));
                    }
                }
                break;
            case 'node-status': {
                if (!event.flowId || !event.nodeId)
                    break;
                const key = `${event.flowId}:${event.nodeId}`;
                setStatuses((current) => {
                    const next = { ...current };
                    if (event.status)
                        next[key] = event.status;
                    else
                        delete next[key];
                    return next;
                });
                break;
            }
            case 'node-activity': {
                if (!event.flowId || !event.nodeId)
                    break;
                const key = `${event.flowId}:${event.nodeId}`;
                const now = Date.now();
                setActiveNodes((current) => ({ ...current, [key]: now }));
                break;
            }
            case 'history':
                if (event.events)
                    mergeEvents(event.events);
                break;
            case 'runtime':
                void refreshStatus();
                break;
            case 'hello':
            default:
                break;
        }
    }, [mergeEvents, refreshStatus]);
    useRuntimeSocket({ onEvent: handleRuntimeEvent, onState: setWsState });
    useEffect(() => {
        let cancelled = false;
        setLoading(true);
        setLoadError(null);
        (async () => {
            try {
                const [nextWorkspace, nextCatalog, nextStatus, debug, pluginInfo] = await Promise.all([
                    api.workspace(),
                    api.nodeCatalog(),
                    api.runtimeStatus(),
                    api.debugEvents(200),
                    api.plugins().catch(() => null),
                ]);
                if (cancelled)
                    return;
                adoptWorkspace(nextWorkspace, false);
                setCatalog(nextCatalog);
                setPlugins(nextCatalog.plugins);
                setSnapshot(nextStatus);
                setDebugEvents([...debug.events].sort((a, b) => b.timestamp - a.timestamp));
                if (pluginInfo) {
                    setPluginDirectory(pluginInfo.directory);
                    setPlugins(pluginInfo.plugins);
                }
                historyRef.current = { past: [], future: [] };
                setLoading(false);
            }
            catch (error) {
                if (cancelled)
                    return;
                setLoadError(describeError(error));
                setLoading(false);
            }
        })();
        return () => {
            cancelled = true;
        };
    }, [adoptWorkspace, reloadKey]);
    useEffect(() => {
        const timer = window.setInterval(() => {
            if (document.visibilityState === 'visible')
                void refreshStatus();
        }, 9000);
        return () => window.clearInterval(timer);
    }, [refreshStatus]);
    useEffect(() => {
        const timer = window.setInterval(() => {
            setActiveNodes((current) => {
                const now = Date.now();
                let changed = false;
                const next = {};
                for (const [key, time] of Object.entries(current)) {
                    if (now - time < 1500)
                        next[key] = time;
                    else
                        changed = true;
                }
                return changed ? next : current;
            });
        }, 700);
        return () => window.clearInterval(timer);
    }, []);
    useEffect(() => {
        if (!dirty)
            return;
        const handleUnload = (event) => {
            event.preventDefault();
            event.returnValue = '';
        };
        window.addEventListener('beforeunload', handleUnload);
        return () => window.removeEventListener('beforeunload', handleUnload);
    }, [dirty]);
    const save = useCallback(async () => {
        const current = workspaceRef.current;
        if (!current || saving)
            return;
        setSaving(true);
        try {
            const saved = await api.saveWorkspace(current);
            adoptWorkspace(saved, false);
            addToast('success', 'Draft saved', 'Workspace JSON is ready for deployment.');
        }
        catch (error) {
            addToast('error', 'Could not save draft', describeError(error));
        }
        finally {
            setSaving(false);
        }
    }, [adoptWorkspace, addToast, saving]);
    const deploy = useCallback(async () => {
        const current = workspaceRef.current;
        if (!current || deploying)
            return;
        setDeploying(true);
        try {
            const response = await api.deploy(current);
            adoptWorkspace(response.workspace, false);
            setStatuses({});
            setActiveNodes({});
            const status = await api.runtimeStatus();
            setSnapshot(status);
            const nodeCount = response.result.nodes;
            const endpointText = response.result.endpoints > 0 ? ` · ${response.result.endpoints} HTTP endpoint(s)` : '';
            addToast('success', 'Deployment live', `${nodeCount} nodes running${endpointText}.`);
            if (response.result.warnings.length) {
                addToast('info', 'Deployment warnings', response.result.warnings.slice(0, 2).join(' · '));
            }
        }
        catch (error) {
            addToast('error', 'Deployment failed', describeError(error));
            if (error instanceof ApiError && error.errors.length > 1) {
                window.setTimeout(() => {
                    addToast('info', 'Deployment details', error.errors.slice(1, 4).join(' · '));
                }, 150);
            }
        }
        finally {
            setDeploying(false);
        }
    }, [addToast, adoptWorkspace, deploying]);
    const undo = useCallback(() => {
        const history = historyRef.current;
        const current = workspaceRef.current;
        if (!current || history.past.length === 0) {
            addToast('info', 'Nothing to undo');
            return;
        }
        const previous = history.past.pop();
        history.future.push(deepClone(current));
        workspaceRef.current = previous;
        setWorkspace(previous);
        setDirty(true);
        setSelectedNodeId(null);
        setSelectedEdgeId(null);
        setSelectionIds([]);
        setModal(null);
        addToast('info', 'Undone');
    }, [addToast]);
    const redo = useCallback(() => {
        const history = historyRef.current;
        const current = workspaceRef.current;
        if (!current || history.future.length === 0) {
            addToast('info', 'Nothing to redo');
            return;
        }
        const next = history.future.pop();
        history.past.push(deepClone(current));
        workspaceRef.current = next;
        setWorkspace(next);
        setDirty(true);
        setSelectedNodeId(null);
        setSelectedEdgeId(null);
        setSelectionIds([]);
        setModal(null);
        addToast('info', 'Redone');
    }, [addToast]);
    const openSettings = () => {
        setSelectedNodeId(null);
        setSelectedEdgeId(null);
        setSelectionIds([]);
        setRightTab('inspector');
        setRightOpen(true);
    };
    const addNodeAt = useCallback((type, position) => {
        const definition = definitions[type];
        if (!definition)
            return;
        const flow = activeFlow;
        if (!flow)
            return;
        let point = position;
        if (!point) {
            const rect = document.querySelector('.canvas-shell')?.getBoundingClientRect();
            const base = rect
                ? screenToFlowPosition({ x: rect.left + rect.width / 2, y: rect.top + rect.height / 2 })
                : { x: 420, y: 260 };
            const offset = (flow.nodes.length % 5) * 24;
            point = { x: base.x - 110 + offset, y: base.y - 50 + offset };
        }
        const node = {
            id: `${type}-${uid().slice(0, 8)}`,
            type,
            name: definition.name,
            x: Math.round(point.x),
            y: Math.round(point.y),
            config: defaultConfig(definition),
        };
        updateActiveFlow((current) => ({ ...current, nodes: [...current.nodes, node] }), { record: true });
        setSelectedNodeId(node.id);
        setSelectedEdgeId(null);
        setRightTab('inspector');
        setRightOpen(true);
    }, [activeFlow, definitions, screenToFlowPosition, updateActiveFlow]);
    const addNodeFromPalette = useCallback((definition) => addNodeAt(definition.type), [addNodeAt]);
    const onChangeNode = useCallback((patch, record = true) => {
        if (!selectedNodeId)
            return;
        updateActiveFlow((flow) => ({
            ...flow,
            nodes: flow.nodes.map((node) => (node.id === selectedNodeId ? { ...node, ...patch } : node)),
        }), { record });
    }, [selectedNodeId, updateActiveFlow]);
    const onChangeConfig = useCallback((name, value) => {
        if (!selectedNodeId)
            return;
        updateActiveFlow((flow) => ({
            ...flow,
            nodes: flow.nodes.map((node) => node.id === selectedNodeId ? { ...node, config: { ...node.config, [name]: value } } : node),
        }), { record: true });
    }, [selectedNodeId, updateActiveFlow]);
    const deleteNode = useCallback((nodeId, record = true) => {
        updateActiveFlow((flow) => ({
            ...flow,
            nodes: flow.nodes.filter((node) => node.id !== nodeId),
            edges: flow.edges.filter((edge) => edge.source !== nodeId && edge.target !== nodeId),
        }), { record });
        setSelectedNodeId((current) => (current === nodeId ? null : current));
        setSelectionIds((current) => (current.includes(nodeId) ? current.filter((id) => id !== nodeId) : current));
        if (modal?.kind === 'node' && modal.nodeId === nodeId)
            setModal(null);
    }, [modal, updateActiveFlow]);
    const removeNodes = useCallback((nodeIds) => {
        if (!nodeIds.length)
            return;
        const set = new Set(nodeIds);
        updateActiveFlow((flow) => ({
            ...flow,
            nodes: flow.nodes.filter((node) => !set.has(node.id)),
            edges: flow.edges.filter((edge) => !set.has(edge.source) && !set.has(edge.target)),
        }), { record: true });
        setSelectedNodeId(null);
        setSelectionIds([]);
    }, [updateActiveFlow]);
    const removeEdges = useCallback((edgeIds) => {
        if (!edgeIds.length)
            return;
        const set = new Set(edgeIds);
        updateActiveFlow((flow) => ({ ...flow, edges: flow.edges.filter((edge) => !set.has(edge.id)) }), {
            record: true,
        });
        setSelectedEdgeId(null);
    }, [updateActiveFlow]);
    const connect = useCallback((connection) => {
        if (!connection.source || !connection.target || connection.source === connection.target)
            return;
        const sourcePort = Number(connection.sourceHandle?.replace('out-', '') ?? 0);
        let targetPort = Number(connection.targetHandle?.replace('in-', '') ?? 0);
        if (Number.isNaN(sourcePort) || Number.isNaN(targetPort))
            return;
        const sourceNode = activeFlow?.nodes.find((node) => node.id === connection.source);
        const targetNode = activeFlow?.nodes.find((node) => node.id === connection.target);
        const sourceDefinition = sourceNode ? definitions[sourceNode.type] : undefined;
        const targetDefinition = targetNode ? definitions[targetNode.type] : undefined;
        if (!sourceNode || !targetNode || !sourceDefinition || !targetDefinition)
            return;
        if (sourcePort < 0 || sourcePort >= effectiveOutputs(sourceNode, sourceDefinition))
            return;
        const inputCount = effectiveInputs(targetNode, targetDefinition);
        const combinesInputs = ['calculate', 'logic', 'booleanLogic', 'compare'].includes(targetNode.type)
            || (targetNode.type === 'function'
                && ['auto', 'combine'].includes(targetNode.config?.inputMode ?? 'auto'));
        if (combinesInputs) {
            const usedPorts = new Set(activeFlow.edges
                .filter((edge) => edge.target === targetNode.id)
                .map((edge) => edge.targetPort));
            if (activeFlow.edges.some((edge) => edge.source === connection.source
                && edge.target === connection.target
                && edge.sourcePort === sourcePort
                && edge.targetPort === targetPort))
                return;
            if (usedPorts.has(targetPort)) {
                const availablePort = Array.from({ length: inputCount }, (_, index) => index)
                    .find((port) => !usedPorts.has(port));
                if (availablePort === undefined)
                    return;
                targetPort = availablePort;
            }
        }
        if (targetPort < 0 || targetPort >= inputCount)
            return;
        updateActiveFlow((flow) => {
            const exists = flow.edges.some((edge) => edge.source === connection.source &&
                edge.target === connection.target &&
                edge.sourcePort === sourcePort &&
                edge.targetPort === targetPort);
            if (exists)
                return flow;
            const nextFlow = {
                ...flow,
                edges: [
                    ...flow.edges,
                    {
                        id: `edge-${uid().slice(0, 8)}`,
                        source: connection.source,
                        target: connection.target,
                        sourcePort,
                        targetPort,
                    },
                ],
            };
            return nextFlow;
        }, { record: true });
    }, [activeFlow, definitions, updateActiveFlow]);
    const changePorts = useCallback((inputCount, outputCount) => {
        if (!selectedNodeId)
            return;
        updateActiveFlow((flow) => ({
            ...flow,
            nodes: flow.nodes.map((node) => node.id === selectedNodeId ? { ...node, inputCount, outputCount } : node),
            edges: flow.edges.filter((edge) => {
                if (edge.source === selectedNodeId && edge.sourcePort >= outputCount)
                    return false;
                if (edge.target === selectedNodeId && edge.targetPort >= inputCount)
                    return false;
                return true;
            }),
        }), { record: true });
    }, [selectedNodeId, updateActiveFlow]);
    const duplicateNode = useCallback(() => {
        if (!selectedNode || !activeFlow)
            return;
        const copy = {
            ...deepClone(selectedNode),
            id: `${selectedNode.type}-${uid().slice(0, 8)}`,
            name: `${selectedNode.name} copy`,
            x: selectedNode.x + 36,
            y: selectedNode.y + 36,
        };
        updateActiveFlow((flow) => ({ ...flow, nodes: [...flow.nodes, copy] }), { record: true });
        setSelectedNodeId(copy.id);
        setModal(null);
    }, [activeFlow, selectedNode, updateActiveFlow]);
    const triggerNode = useCallback(async (nodeId) => {
        if (!activeFlow)
            return;
        try {
            await api.trigger(activeFlow.id, nodeId);
            setActiveNodes((current) => ({ ...current, [`${activeFlow.id}:${nodeId}`]: Date.now() }));
            const name = activeFlow.nodes.find((node) => node.id === nodeId)?.name ?? 'node';
            addToast('success', 'Inject triggered', name);
        }
        catch (error) {
            addToast('error', 'Trigger failed', describeError(error));
        }
    }, [activeFlow, addToast]);
    const addFlow = useCallback(() => {
        const current = workspaceRef.current;
        if (!current)
            return;
        const flow = {
            id: `flow-${uid().slice(0, 8)}`,
            name: `Flow ${current.flows.length + 1}`,
            nodes: [],
            edges: [],
        };
        applyWorkspace((ws) => ({ ...ws, flows: [...ws.flows, flow], activeFlowId: flow.id, updatedAt: Date.now() }), { record: true });
        setSelectedNodeId(null);
        setSelectedEdgeId(null);
        setRightTab('inspector');
    }, [applyWorkspace]);
    const selectFlow = useCallback((flowId) => {
        const current = workspaceRef.current;
        if (!current)
            return;
        const next = { ...current, activeFlowId: flowId };
        workspaceRef.current = next;
        setWorkspace(next);
        setSelectedNodeId(null);
        setSelectedEdgeId(null);
        setSelectionIds([]);
        setRightTab('inspector');
    }, []);
    const renameFlow = useCallback((name) => {
        updateActiveFlow((flow) => ({ ...flow, name }), { record: true });
    }, [updateActiveFlow]);
    const renameFlowById = useCallback((flowId, name) => {
        applyWorkspace((current) => ({
            ...current,
            updatedAt: Date.now(),
            flows: current.flows.map((flow) => (flow.id === flowId ? { ...flow, name } : flow)),
        }), { record: true });
    }, [applyWorkspace]);
    const renameWorkspace = useCallback((name) => {
        applyWorkspace((current) => ({ ...current, name, updatedAt: Date.now() }), { record: true });
    }, [applyWorkspace]);
    const requestDeleteFlow = useCallback((flowId = activeFlow?.id) => {
        const current = workspaceRef.current;
        if (!flowId || !current || current.flows.length <= 1)
            return;
        const targetFlow = current.flows.find((flow) => flow.id === flowId);
        if (!targetFlow)
            return;
        setConfirm({
            title: `Delete “${targetFlow.name}”?`,
            message: 'This removes the flow and all of its nodes and wires from the workspace. This action can be undone with Ctrl+Z.',
            confirmLabel: 'Delete flow',
            tone: 'danger',
            onConfirm: () => {
                const latest = workspaceRef.current;
                if (!latest || latest.flows.length <= 1 || !latest.flows.some((flow) => flow.id === flowId))
                    return;
                const remaining = latest.flows.filter((flow) => flow.id !== flowId);
                applyWorkspace(() => ({
                    ...latest,
                    flows: remaining,
                    activeFlowId: latest.activeFlowId === flowId ? remaining[0].id : latest.activeFlowId,
                    updatedAt: Date.now(),
                }), { record: true });
                if (latest.activeFlowId === flowId) {
                    setSelectedNodeId(null);
                    setSelectedEdgeId(null);
                    setSelectionIds([]);
                }
            },
        });
    }, [activeFlow?.id, applyWorkspace]);
    const deleteSelection = useCallback(() => {
        if (selectionIds.length) {
            removeNodes(selectionIds);
            setSelectedNodeId(null);
            setSelectedEdgeId(null);
            return;
        }
        if (selectedNodeId) {
            deleteNode(selectedNodeId);
            setSelectedEdgeId(null);
        }
        else if (selectedEdgeId) {
            removeEdges([selectedEdgeId]);
            setSelectedNodeId(null);
        }
    }, [deleteNode, removeEdges, removeNodes, selectedEdgeId, selectedNodeId, selectionIds]);
    const handleMoveNode = useCallback((nodeId, x, y) => {
        updateActiveFlow((flow) => ({
            ...flow,
            nodes: flow.nodes.map((node) => node.id === nodeId && (node.x !== Math.round(x) || node.y !== Math.round(y))
                ? { ...node, x: Math.round(x), y: Math.round(y) }
                : node),
        }));
    }, [updateActiveFlow]);
    const importWorkspace = useCallback((imported) => {
        pushHistory();
        adoptWorkspace({ ...imported, updatedAt: Date.now() }, true);
        setSelectedNodeId(null);
        setSelectedEdgeId(null);
        setSelectionIds([]);
        setModal(null);
        addToast('success', 'Workspace imported', `${imported.flows.length} flow(s) loaded. Deploy when ready.`);
    }, [addToast, adoptWorkspace, pushHistory]);
    const reloadPlugins = useCallback(async () => {
        if (reloadingPlugins)
            return;
        setReloadingPlugins(true);
        try {
            const result = await api.reloadPlugins();
            const nextCatalog = await api.nodeCatalog();
            setCatalog(nextCatalog);
            setPlugins(nextCatalog.plugins);
            setPluginDirectory((current) => current || 'data/plugins');
            addToast(result.warnings.length ? 'info' : 'success', 'JavaScript plugins reloaded', result.warnings.length ? result.warnings.slice(0, 2).join(' · ') : `${nextCatalog.count} node types available.`);
        }
        catch (error) {
            addToast('error', 'Plugin reload failed', describeError(error));
        }
        finally {
            setReloadingPlugins(false);
        }
    }, [addToast, reloadingPlugins]);
    const requestStopRuntime = useCallback(() => {
        setConfirm({
            title: 'Stop the runtime?',
            message: 'All deployed endpoints stop immediately. The workspace draft is kept and can be deployed again at any time.',
            confirmLabel: 'Stop runtime',
            tone: 'danger',
            onConfirm: () => {
                void (async () => {
                    try {
                        const next = await api.stopRuntime();
                        setSnapshot(next);
                        setStatuses({});
                        addToast('info', 'Runtime stopped', 'Deploy the workspace to make it live again.');
                    }
                    catch (error) {
                        addToast('error', 'Could not stop runtime', describeError(error));
                    }
                })();
            },
        });
    }, [addToast]);
    useEffect(() => {
        const onKeyDown = (event) => {
            const mod = event.metaKey || event.ctrlKey;
            if (mod && event.key.toLowerCase() === 's') {
                event.preventDefault();
                void save();
                return;
            }
            if (mod && event.key === 'Enter') {
                event.preventDefault();
                void deploy();
                return;
            }
            if (event.key === 'Escape') {
                if (modal) {
                    setModal(null);
                    return;
                }
                if (selectionIds.length) {
                    setSelectionIds([]);
                    return;
                }
            }
            if (isTextTarget(event.target) || modal)
                return;
            if (mod && event.key.toLowerCase() === 'z') {
                event.preventDefault();
                if (event.shiftKey)
                    redo();
                else
                    undo();
                return;
            }
            if (event.key === 'Delete' || event.key === 'Backspace') {
                if (selectionIds.length || selectedNodeId || selectedEdgeId) {
                    event.preventDefault();
                    deleteSelection();
                }
                return;
            }
            if (!mod && /^[1-9]$/.test(event.key) && workspace) {
                const flow = workspace.flows[Number(event.key) - 1];
                if (flow)
                    selectFlow(flow.id);
            }
        };
        window.addEventListener('keydown', onKeyDown);
        return () => window.removeEventListener('keydown', onKeyDown);
    }, [deleteSelection, deploy, modal, redo, save, selectedEdgeId, selectedNodeId, selectFlow, undo, workspace, selectionIds]);
    const openNodeModal = (nodeId) => {
        setSelectedNodeId(nodeId);
        setSelectedEdgeId(null);
        setRightTab('inspector');
        setRightOpen(true);
        setModal({ kind: 'node', nodeId });
    };
    const settingsNode = useMemo(() => {
        if (!modal || modal.kind !== 'node' || !activeFlow)
            return null;
        return activeFlow.nodes.find((node) => node.id === modal.nodeId) ?? null;
    }, [activeFlow, modal]);
    const settingsDefinition = settingsNode ? definitions[settingsNode.type] ?? null : null;
    if (loading) {
        return (<div className="boot-screen">
        <div className="boot-mark">
          <Workflow size={26}/>
        </div>
        <h1>FlowEngine</h1>
        <p>Starting the visual automation runtime…</p>
        <Spin size="middle"/>
        <span className="boot-hint">Connecting to Java + Spring Boot</span>
      </div>);
    }
    if (loadError || !workspace || !activeFlow) {
        return (<div className="boot-screen boot-error">
        <Result
          status="error"
          title="Runtime unavailable"
          subTitle={loadError ?? 'The workspace could not be loaded.'}
          extra={<Button type="primary" icon={<RefreshCw size={14}/>} onClick={() => setReloadKey((value) => value + 1)}>
          Retry connection
        </Button>}/>
        <span className="boot-hint">The Spring Boot API should be running on port 8080.</span>
      </div>);
    }
    const debugCount = debugEvents.length;
    const errorCount = debugEvents.filter((event) => event.type === 'error' || event.level === 'error').length;
    return (<Layout className="app-shell">
      <Header workspaceName={workspace.name} wsState={wsState} deployed={deployed} dirty={dirty} saving={saving} deploying={deploying} onSave={() => void save()} onDeploy={() => void deploy()} onOpenHelp={() => setModal({ kind: 'help' })} onOpenSettings={openSettings} onTogglePalette={() => setPaletteOpen((value) => !value)} onToggleRight={() => setRightOpen((value) => !value)} paletteOpen={paletteOpen} rightOpen={rightOpen}/>

      <FlowTabs flows={workspace.flows} activeFlowId={activeFlow.id} dirty={dirty} onSelect={selectFlow} onAdd={addFlow} onRename={renameFlowById} onDelete={requestDeleteFlow} onImport={() => setModal({ kind: 'import' })} onExport={() => setModal({ kind: 'export' })}/>

      <div className="workspace-body">
        <Palette definitions={catalog?.nodes ?? []} onAdd={addNodeFromPalette} onOpenHelp={() => setModal({ kind: 'help' })} open={paletteOpen}/>

        <main className="canvas-column">
          <Canvas flow={activeFlow} definitions={definitions} statuses={flowStatuses} activeNodes={flowActivity} selectedNodeId={selectedNodeId} selectedEdgeId={selectedEdgeId} selectionIds={selectionIds} deployed={deployed} onMoveNode={handleMoveNode} onBeginNodeDrag={pushHistory} onRemoveNodes={removeNodes} onRemoveEdges={removeEdges} onConnect={connect} onSelectNode={(nodeId) => {
            setSelectedNodeId(nodeId);
            setSelectedEdgeId(null);
            setSelectionIds([]);
            if (nodeId) {
                setRightTab('inspector');
                setRightOpen(true);
            }
        }} onSelectEdge={(edgeId) => {
            setSelectedEdgeId(edgeId);
            setSelectedNodeId(null);
            setSelectionIds([]);
            if (edgeId) {
                setRightTab('inspector');
                setRightOpen(true);
            }
        }} onSelectionChange={setSelectionIds} onOpenNode={openNodeModal} onAddNodeAt={addNodeAt} onTrigger={(nodeId) => void triggerNode(nodeId)}/>
        </main>

        {rightOpen ? (<RightPanel activeTab={rightTab} onTab={setRightTab} onClose={() => setRightOpen(false)} debugCount={debugCount} errorCount={errorCount}>
            {rightTab === 'inspector' ? (<Inspector workspace={workspace} flow={activeFlow} node={selectedNode} definition={selectedDefinition} edge={selectedEdge} status={selectedStatus} deployed={deployed} endpoints={snapshot?.endpointList ?? []} onChangeNode={onChangeNode} onChangeConfig={onChangeConfig} onChangePorts={changePorts} onDeleteNode={() => selectedNodeId && deleteNode(selectedNodeId)} onDuplicateNode={duplicateNode} onOpenNodeSettings={() => selectedNodeId && setModal({ kind: 'node', nodeId: selectedNodeId })} onTrigger={() => selectedNodeId && void triggerNode(selectedNodeId)} onDeleteEdge={() => selectedEdgeId && removeEdges([selectedEdgeId])} onRenameFlow={renameFlow} onRenameWorkspace={renameWorkspace} onDeleteFlow={requestDeleteFlow}/>) : rightTab === 'debug' ? (<DebugPanel events={debugEvents} wsState={wsState} onClear={() => {
                    setDebugEvents([]);
                    void api.clearDebug().catch(() => undefined);
                }}/>) : (<RuntimePanel snapshot={snapshot} catalog={catalog} plugins={plugins} pluginDirectory={pluginDirectory} reloading={reloadingPlugins} onReloadPlugins={() => void reloadPlugins()} onStop={requestStopRuntime} onOpenHelp={() => setModal({ kind: 'help' })}/>)}
          </RightPanel>) : null}
      </div>

      <StatusBar wsState={wsState} snapshot={snapshot} flowName={activeFlow.name} nodeCount={activeFlow.nodes.length} edgeCount={activeFlow.edges.length} dirty={dirty} selectedLabel={selectedLabel}/>

      {modal?.kind === 'help' ? <HelpModal onClose={() => setModal(null)}/> : null}
      {modal?.kind === 'import' || modal?.kind === 'export' ? (<ImportExportModal mode={modal.kind} workspace={workspace} onImport={importWorkspace} onClose={() => setModal(null)}/>) : null}
      {modal?.kind === 'node' && settingsNode && settingsDefinition ? (<NodeSettingsModal node={settingsNode} definition={settingsDefinition} status={statuses[`${activeFlow.id}:${settingsNode.id}`] ?? null} deployed={deployed} onClose={() => setModal(null)} onChangeName={(name) => {
                updateActiveFlow((flow) => ({
                    ...flow,
                    nodes: flow.nodes.map((node) => (node.id === settingsNode.id ? { ...node, name } : node)),
                }), { record: true });
            }} onChangeConfig={(name, value) => {
                updateActiveFlow((flow) => ({
                    ...flow,
                    nodes: flow.nodes.map((node) => node.id === settingsNode.id ? { ...node, config: { ...node.config, [name]: value } } : node),
                }), { record: true });
            }} onChangePorts={changePorts} onDelete={() => deleteNode(settingsNode.id)} onDuplicate={duplicateNode} onTrigger={() => void triggerNode(settingsNode.id)}/>) : null}
      {confirm ? <ConfirmDialog state={confirm} onClose={() => setConfirm(null)}/> : null}
    </Layout>);
}
