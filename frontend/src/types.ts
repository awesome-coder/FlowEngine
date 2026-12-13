export type FieldType =
  | 'text'
  | 'textarea'
  | 'code'
  | 'number'
  | 'boolean'
  | 'select'
  | 'json'
  | 'password';

export interface FieldOption {
  value: string;
  label: string;
}

export interface FieldDefinition {
  name: string;
  label: string;
  type: FieldType;
  defaultValue?: unknown;
  options?: FieldOption[];
  placeholder?: string;
  help?: string;
  required?: boolean;
  min?: number;
  max?: number;
  rows?: number;
  language?: string;
}

export interface NodeDefinition {
  type: string;
  name: string;
  category: string;
  color: string;
  icon: string;
  description?: string;
  inputs: number;
  outputs: number;
  maxInputs?: number;
  maxOutputs?: number;
  outputLabels?: string[];
  fields: FieldDefinition[];
  source?: 'builtin' | 'javascript';
  plugin?: string;
  badge?: string;
  keywords?: string[];
}

export interface FlowNodeModel {
  id: string;
  type: string;
  name: string;
  x: number;
  y: number;
  config: Record<string, unknown>;
  disabled?: boolean;
  inputCount?: number;
  outputCount?: number;
}

export interface FlowEdgeModel {
  id: string;
  source: string;
  target: string;
  sourcePort: number;
  targetPort: number;
}

export interface FlowModel {
  id: string;
  name: string;
  nodes: FlowNodeModel[];
  edges: FlowEdgeModel[];
}

export interface Workspace {
  id: string;
  name: string;
  activeFlowId: string;
  flows: FlowModel[];
  updatedAt: number;
  version: number;
}

export interface NodeStatus {
  fill: string;
  shape?: string;
  text: string;
}

export interface EndpointInfo {
  method: string;
  path: string;
  url: string;
  flowId: string;
  flowName: string;
  nodeId: string;
  nodeName: string;
}

export interface DeployResult {
  deploymentId: number;
  deployedAt: number;
  flows: number;
  nodes: number;
  endpoints: number;
  warnings: string[];
  endpointList: EndpointInfo[];
}

export interface RuntimeSnapshot {
  deployed: boolean;
  deploymentId: number;
  flows: number;
  nodes: number;
  endpoints: number;
  deployedAt: number;
  uptimeMs: number;
  messagesProcessed: number;
  errors: number;
  deployments: number;
  connectedClients: number;
  endpointList: EndpointInfo[];
  warnings: string[];
}

export interface PluginInfo {
  file: string;
  kind?: 'javascript' | 'java';
  type?: string;
  name?: string;
  status: 'loaded' | 'error';
  error?: string;
  className?: string;
}

export interface NodeCatalog {
  nodes: NodeDefinition[];
  count: number;
  plugins: PluginInfo[];
  warnings: string[];
}

export interface CronPreview {
  valid: boolean;
  expression: string;
  normalized?: string | null;
  timezone: string;
  next: string[];
  error?: string | null;
}

export interface RuntimeEvent {
  type: string;
  timestamp: number;
  id?: string;
  flowId?: string;
  nodeId?: string;
  nodeName?: string;
  level?: string;
  message?: string;
  data?: {
    property?: string;
    value?: unknown;
    msg?: Record<string, unknown>;
    format?: string;
  };
  status?: NodeStatus | null;
  state?: 'active' | 'success' | 'error';
  elapsedMs?: number;
  events?: RuntimeEvent[];
  statusText?: string;
  details?: Record<string, unknown>;
}

export type DebugEvent = RuntimeEvent;

export type WsState = 'connecting' | 'online' | 'offline';

export type RightTab = 'inspector' | 'debug' | 'runtime';
