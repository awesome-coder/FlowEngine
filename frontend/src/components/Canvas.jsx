import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { Background, BackgroundVariant, Handle, MiniMap, Panel, Position, ReactFlow, SelectionMode, getBezierPath, useReactFlow, useUpdateNodeInternals } from '@xyflow/react';
import '@xyflow/react/dist/style.css';
import { Button, Tag, Tooltip } from 'antd';
import { BoxSelect, Crosshair, Maximize2, Minus, MousePointer2, Play, Plus, Sparkles, Trash2, Workflow, X } from 'lucide-react';
import { cn, effectiveInputs, effectiveOutputs, nodeStatusColor, summarizeNode } from '../utils';
import { iconFor } from '../icons';
const nodeTypes = { flowNode: FlowNodeCard };
const edgeTypes = { flowEdge: FlowEdgeView };
export function Canvas({ flow, definitions, statuses, activeNodes, selectedNodeId, selectedEdgeId, selectionIds, deployed, onMoveNode, onBeginNodeDrag, onRemoveNodes, onRemoveEdges, onConnect, onSelectNode, onSelectEdge, onSelectionChange, onOpenNode, onAddNodeAt, onTrigger, }) {
    const { fitView, zoomIn, zoomOut, screenToFlowPosition, getViewport } = useReactFlow();
    const updateNodeInternals = useUpdateNodeInternals();
    const [dropActive, setDropActive] = useState(false);
    const [viewportZoom, setViewportZoom] = useState(1);
    const [nodeSizes, setNodeSizes] = useState({});
    const [selectMode, setSelectMode] = useState(false);
    const previousFlow = useRef(null);
    const previousPortSignature = useRef('');
    const nodes = useMemo(() => flow.nodes.map((model) => {
        const definition = definitions[model.type];
        return {
            id: model.id,
            type: 'flowNode',
            position: { x: model.x, y: model.y },
            selected: model.id === selectedNodeId || selectionIds.includes(model.id),
            measured: nodeSizes[model.id],
            data: {
                model,
                definition: definition ??
                    {
                        type: model.type,
                        name: model.type,
                        category: 'Unknown',
                        color: '#94A3B8',
                        icon: 'box',
                        inputs: 1,
                        outputs: 1,
                        fields: [],
                        description: 'Unknown node type',
                    },
                status: statuses[model.id] ?? null,
                active: Boolean(activeNodes[model.id] && Date.now() - activeNodes[model.id] < 1200),
                deployed,
                onTrigger,
            },
        };
    }), [flow.nodes, definitions, selectedNodeId, selectionIds, statuses, activeNodes, onTrigger, nodeSizes, deployed]);
    const edges = useMemo(() => flow.edges.map((model) => ({
        id: model.id,
        source: model.source,
        target: model.target,
        sourceHandle: `out-${model.sourcePort}`,
        targetHandle: `in-${model.targetPort}`,
        type: 'flowEdge',
        selected: model.id === selectedEdgeId,
        data: {
            active: Boolean(activeNodes[model.source] && Date.now() - activeNodes[model.source] < 1200),
            port: model.sourcePort,
        },
    })), [flow.edges, selectedEdgeId, activeNodes]);
    useEffect(() => {
        if (previousFlow.current === flow.id)
            return;
        previousFlow.current = flow.id;
        setNodeSizes({});
        const timer = window.setTimeout(() => {
            fitView({ padding: 0.22, duration: 450, maxZoom: 1.05 });
            setViewportZoom(getViewport().zoom);
        }, 40);
        return () => window.clearTimeout(timer);
    }, [flow.id, fitView, getViewport]);
    const portSignature = useMemo(() => flow.nodes
        .map((node) => {
        const definition = definitions[node.type];
        return `${node.id}:${effectiveInputs(node, definition)}:${effectiveOutputs(node, definition)}`;
    })
        .join('|'), [flow.nodes, definitions]);
    useEffect(() => {
        if (previousPortSignature.current === portSignature)
            return;
        previousPortSignature.current = portSignature;
        const update = () => {
            flow.nodes.forEach((node) => updateNodeInternals(node.id));
        };
        const frame = window.requestAnimationFrame(update);
        const delayed = window.setTimeout(update, 180);
        return () => {
            window.cancelAnimationFrame(frame);
            window.clearTimeout(delayed);
        };
    }, [portSignature, flow.nodes, updateNodeInternals]);
    useEffect(() => {
        const timer = window.setTimeout(() => {
            flow.nodes.forEach((node) => updateNodeInternals(node.id));
        }, 60);
        return () => window.clearTimeout(timer);
    }, [selectedNodeId, updateNodeInternals]);
    const handleNodesChange = useCallback((changes) => {
        const removed = [];
        const selection = new Set(selectionIds);
        let selectionChanged = false;
        for (const change of changes) {
            if (change.type === 'position' && change.position) {
                onMoveNode(change.id, change.position.x, change.position.y);
            }
            else if (change.type === 'remove') {
                removed.push(change.id);
            }
            else if (change.type === 'select') {
                if (change.selected) {
                    if (!selection.has(change.id)) {
                        selection.add(change.id);
                        selectionChanged = true;
                    }
                }
                else if (selection.delete(change.id)) {
                    selectionChanged = true;
                }
            }
            else if (change.type === 'dimensions' && change.dimensions) {
                setNodeSizes((current) => {
                    const existing = current[change.id];
                    if (existing && existing.width === change.dimensions.width && existing.height === change.dimensions.height) {
                        return current;
                    }
                    return {
                        ...current,
                        [change.id]: { width: change.dimensions.width, height: change.dimensions.height },
                    };
                });
            }
        }
        if (selectionChanged)
            onSelectionChange([...selection]);
        if (removed.length)
            onRemoveNodes(removed);
        if (changes.some((change) => change.type === 'dimensions')) {
            setViewportZoom(getViewport().zoom);
        }
    }, [onMoveNode, onRemoveNodes, getViewport, selectionIds, onSelectionChange]);
    const handleEdgesChange = useCallback((changes) => {
        const removed = changes.filter((change) => change.type === 'remove').map((change) => change.id);
        if (removed.length)
            onRemoveEdges(removed);
    }, [onRemoveEdges]);
    const hasNodes = flow.nodes.length > 0;
    return (<div className={cn('canvas-shell', dropActive && 'canvas-drop-active')} onDragOver={(event) => {
            if (!event.dataTransfer.types.includes('application/flowengine-node'))
                return;
            event.preventDefault();
            event.dataTransfer.dropEffect = 'copy';
            setDropActive(true);
        }} onDragLeave={(event) => {
            if (event.currentTarget.contains(event.relatedTarget))
                return;
            setDropActive(false);
        }} onDrop={(event) => {
            event.preventDefault();
            setDropActive(false);
            const type = event.dataTransfer.getData('application/flowengine-node') ||
                event.dataTransfer.getData('text/plain');
            if (!type)
                return;
            const point = screenToFlowPosition({ x: event.clientX, y: event.clientY });
            onAddNodeAt(type, { x: point.x - 110, y: point.y - 44 });
        }}>
      <ReactFlow nodes={nodes} edges={edges} nodeTypes={nodeTypes} edgeTypes={edgeTypes} onNodesChange={handleNodesChange} onEdgesChange={handleEdgesChange} onConnect={onConnect} onNodeClick={(_, node) => {
            onSelectEdge(null);
            onSelectNode(node.id);
        }} onNodeDoubleClick={(_, node) => onOpenNode(node.id)} onNodeDragStart={onBeginNodeDrag} onEdgeClick={(_, edge) => {
            onSelectNode(null);
            onSelectEdge(edge.id);
        }} onPaneClick={() => {
            onSelectNode(null);
            onSelectEdge(null);
        }} onMoveEnd={(_, viewport) => setViewportZoom(viewport.zoom)} fitView fitViewOptions={{ padding: 0.22, maxZoom: 1.05 }} minZoom={0.3} maxZoom={1.8} snapToGrid snapGrid={[8, 8]} deleteKeyCode={null} selectionOnDrag={selectMode} selectionKeyCode={null} multiSelectionKeyCode={null} selectionMode={SelectionMode.Partial} panOnDrag={selectMode ? [1, 2] : true} onSelectionDragStart={onBeginNodeDrag} panOnScroll={false} zoomOnDoubleClick={false} defaultEdgeOptions={{ type: 'flowEdge' }} proOptions={{ hideAttribution: false }} className="flow-canvas">
        <Background variant={BackgroundVariant.Dots} gap={22} size={1.4} color="#c7d2e4"/>
        <MiniMap className="canvas-minimap" pannable zoomable nodeStrokeWidth={2} nodeColor={(node) => node.data.definition?.color ?? '#94a3b8'} nodeBorderRadius={5} maskColor="rgba(241, 245, 249, 0.72)"/>
        <Panel position="top-left" className="canvas-panel canvas-context">
          <span className="canvas-flow-icon">
            <Workflow size={15}/>
          </span>
          <div className="canvas-context-copy">
            <strong>{flow.name}</strong>
            <span>
              {flow.nodes.length} node{flow.nodes.length === 1 ? '' : 's'} · {flow.edges.length} wire
              {flow.edges.length === 1 ? '' : 's'}
            </span>
          </div>
          <span className={cn('canvas-live', deployed ? 'canvas-live-on' : 'canvas-live-off')}>
            <Tag color={deployed ? 'green' : 'default'} variant="filled">{deployed ? 'Live' : 'Draft'}</Tag>
          </span>
        </Panel>

        <Panel position="top-right" className="canvas-panel canvas-tools">
          <Tooltip title={selectMode ? 'Exit box select' : 'Box select: drag on the canvas to select several nodes'}>
            <Button type="text" size="small" className={cn(selectMode && 'canvas-tool-active')} icon={<BoxSelect size={14}/>} onClick={() => setSelectMode((current) => !current)} aria-pressed={selectMode}/>
          </Tooltip>
          <span className="canvas-tools-divider"/>
          <Tooltip title="Fit to view">
            <Button type="text" size="small" icon={<Maximize2 size={14}/>} onClick={() => fitView({ padding: 0.22, duration: 350, maxZoom: 1.05 })}/>
          </Tooltip>
          <span className="canvas-tools-divider"/>
          <Tooltip title="Zoom out">
            <Button type="text" size="small" icon={<Minus size={14}/>} onClick={() => {
                zoomOut({ duration: 180 });
                setViewportZoom(getViewport().zoom);
            }}/>
          </Tooltip>
          <span className="canvas-zoom">{Math.round(viewportZoom * 100)}%</span>
          <Tooltip title="Zoom in">
            <Button type="text" size="small" icon={<Plus size={14}/>} onClick={() => {
                zoomIn({ duration: 180 });
                setViewportZoom(getViewport().zoom);
            }}/>
          </Tooltip>
          <span className="canvas-tools-divider"/>
          <Tooltip title="Center canvas">
            <Button type="text" size="small" icon={<Crosshair size={14}/>} onClick={() => fitView({ padding: 0.28, duration: 350, maxZoom: 1 })}/>
          </Tooltip>
        </Panel>

        {!hasNodes ? (<div className="canvas-empty">
            <div className="canvas-empty-glow"/>
            <span className="canvas-empty-icon">
              <Workflow size={30}/>
            </span>
            <h2>Start building your flow</h2>
            <p>Drag a node from the palette, or add one to begin wiring automation together.</p>
            <div className="canvas-empty-tip">
              <MousePointer2 size={13}/>
              Tip: double-click any node to open its full editor
            </div>
          </div>) : null}

        {selectionIds.length > 0 ? (<Panel position="bottom-center" className="canvas-panel canvas-selection">
            <span className="canvas-selection-count">
              <strong>{selectionIds.length}</strong> node{selectionIds.length === 1 ? '' : 's'} selected
            </span>
            <Button danger size="small" icon={<Trash2 size={12}/>} onClick={() => onRemoveNodes(selectionIds)}>Delete</Button>
            <Button type="text" size="small" icon={<X size={12}/>} onClick={() => onSelectionChange([])}>Clear</Button>
          </Panel>) : null}

        <Panel position="bottom-left" className="canvas-panel canvas-hint">
          <span className="canvas-hint-key">⇧</span>
          <span>Drag to connect</span>
          <span className="canvas-hint-dot"/>
          <span className="canvas-hint-key">⌫</span>
          <span>Delete</span>
          <span className="canvas-hint-dot"/>
          <span className="canvas-hint-key">⌘↵</span>
          <span>Deploy</span>
          <span className="canvas-hint-dot"/>
          <BoxSelect size={11}/>
          <span>Box select</span>
        </Panel>
      </ReactFlow>

      {dropActive ? (<div className="canvas-drop-overlay">
          <div>
            <Sparkles size={22}/>
            <strong>Drop to add node</strong>
            <span>The node will land exactly where you release it.</span>
          </div>
        </div>) : null}
    </div>);
}
function FlowNodeCard({ data, selected }) {
    const { model, definition, status, active, deployed, onTrigger } = data;
    const Icon = iconFor(definition.icon);
    const accent = definition.color;
    const isComment = model.type === 'comment';
    const summary = summarizeNode(model, definition);
    const inputs = effectiveInputs(model, definition);
    const outputs = effectiveOutputs(model, definition);
    if (isComment) {
        return (<div className={cn('comment-node', selected && 'comment-node-selected', active && 'comment-node-active')} style={{ '--accent': accent }}>
        <div className="comment-pin"/>
        <div className="comment-head">
          <span className="comment-icon">
            <Icon size={14}/>
          </span>
          <strong>{model.name}</strong>
        </div>
        <p>{String(model.config?.text ?? summary)}</p>
      </div>);
    }
    return (<div className={cn('flow-node', selected && 'flow-node-selected', active && 'flow-node-active', model.disabled && 'flow-node-disabled')} style={{ '--accent': accent }}>
      <div className="flow-node-accent"/>
      <div className="flow-node-head">
        <span className="flow-node-icon">
          <Icon size={17} strokeWidth={2.1}/>
        </span>
        <div className="flow-node-title">
          <strong title={model.name}>{model.name || definition.name}</strong>
          <span>{definition.name}</span>
        </div>
        {status ? (<span className="flow-node-status" title={status.text || status.fill} style={{ background: nodeStatusColor(status.fill) }}/>) : (<span className="flow-node-status flow-node-status-idle"/>)}
      </div>

      <div className={cn('flow-node-body', model.type === 'function' && 'flow-node-body-code')}>{summary}</div>

      <div className="flow-node-foot">
        <span className="flow-node-category" style={{ color: accent, background: `${accent}14` }}>
          {definition.badge ?? definition.category}
        </span>
        {definition.source === 'javascript' ? <span className="flow-node-plugin">plugin</span> : null}
        {status?.text ? (<span className="flow-node-statelabel" title={status.text}>
            {status.text}
          </span>) : null}
        {model.type === 'inject' ? (<Tooltip title={deployed ? 'Trigger this inject node' : 'Deploy the workspace first'}>
            <Button type="primary" shape="circle" size="small" className="node-trigger" icon={<Play size={11} fill="currentColor"/>} disabled={!deployed} onPointerDown={(event) => event.stopPropagation()} onClick={(event) => {
                event.stopPropagation();
                onTrigger(model.id);
            }} aria-label="Trigger inject node"/>
          </Tooltip>) : null}
      </div>

      {Array.from({ length: inputs }, (_, index) => {
            const top = inputs === 1 ? '50%' : `${((index + 1) / (inputs + 1)) * 100}%`;
            return (<div key={`in-${index}`}>
            <Handle type="target" position={Position.Left} id={`in-${index}`} className="flow-handle flow-handle-in" style={{ top }}/>
            {inputs > 1 ? (<span className="flow-port-label flow-port-label-in" style={{ top }}>
                {index + 1}
              </span>) : null}
          </div>);
        })}

      {Array.from({ length: outputs }, (_, index) => {
            const top = outputs === 1 ? '50%' : `${((index + 1) / (outputs + 1)) * 100}%`;
            const label = definition.outputLabels?.[index] ?? String(index + 1);
            return (<div key={index}>
            <Handle type="source" position={Position.Right} id={`out-${index}`} className="flow-handle flow-handle-out" style={{ top }}/>
            {outputs > 1 ? (<span className="flow-port-label" style={{ top }}>
                {label}
              </span>) : null}
          </div>);
        })}

      {model.disabled ? <span className="flow-node-disabled-label">Disabled</span> : null}
    </div>);
}
function FlowEdgeView({ id, sourceX, sourceY, targetX, targetY, sourcePosition, targetPosition, selected, data, }) {
    const [path] = getBezierPath({
        sourceX,
        sourceY,
        targetX,
        targetY,
        sourcePosition,
        targetPosition,
        curvature: 0.28,
    });
    return (<>
      <path d={path} className={cn('flow-edge-path', selected && 'flow-edge-selected', data?.active && 'flow-edge-active')} fill="none"/>
      <path d={path} className={cn('flow-edge-hit', selected && 'flow-edge-selected')} fill="none"/>
      {data?.active ? <path d={path} className="flow-edge-packet" fill="none"/> : null}
    </>);
}
