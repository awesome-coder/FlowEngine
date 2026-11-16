import type { ReactNode } from 'react';
import { ArrowDownLeft, ArrowUpRight, Minus, Plus } from 'lucide-react';
import type { FlowNodeModel, NodeDefinition } from '../types';
import { cn, effectiveInputs, effectiveOutputs, maxInputs, maxOutputs } from '../utils';

interface Props {
  node: FlowNodeModel;
  definition: NodeDefinition;
  onChange: (inputCount: number, outputCount: number) => void;
  compact?: boolean;
}

export function PortConfigurator({ node, definition, onChange, compact = false }: Props) {
  const inputs = effectiveInputs(node, definition);
  const outputs = effectiveOutputs(node, definition);
  const inputMax = maxInputs(definition);
  const outputMax = maxOutputs(definition);
  if (inputMax === 0 && outputMax === 0) return null;

  const change = (kind: 'input' | 'output', nextValue: number) => {
    const max = kind === 'input' ? inputMax : outputMax;
    const next = Math.max(0, Math.min(Number.isFinite(nextValue) ? nextValue : 0, max));
    if (kind === 'input') onChange(next, outputs);
    else onChange(inputs, next);
  };

  return (
    <div className={cn('port-config', compact && 'port-config-compact')}>
      <div className="port-config-head">
        <div>
          <strong>Ports</strong>
          <span>Configure how many sockets this node exposes.</span>
        </div>
        <span className="port-config-hint">0–{Math.max(inputMax, outputMax)}</span>
      </div>
      <div className="port-config-rows">
        <PortRow
          label="Inputs"
          icon={<ArrowDownLeft size={14} />}
          value={inputs}
          max={inputMax}
          onChange={(value) => change('input', value)}
        />
        <PortRow
          label="Outputs"
          icon={<ArrowUpRight size={14} />}
          value={outputs}
          max={outputMax}
          onChange={(value) => change('output', value)}
        />
      </div>
      {(node.inputCount !== undefined || node.outputCount !== undefined) ? (
        <p className="port-config-note">Decreasing a count removes wires outside the new port range.</p>
      ) : null}
    </div>
  );
}

function PortRow({
  label,
  icon,
  value,
  max,
  onChange,
}: {
  label: string;
  icon: ReactNode;
  value: number;
  max: number;
  onChange: (value: number) => void;
}) {
  const fixed = max === 0;
  return (
    <div className={cn('port-row', fixed && 'port-row-fixed')}>
      <span className="port-row-icon">{icon}</span>
      <div className="port-row-copy">
        <strong>{label}</strong>
        <span>{fixed ? 'Fixed at 0' : `0 – ${max}`}</span>
      </div>
      {fixed ? (
        <span className="port-fixed">—</span>
      ) : (
        <div className="port-stepper">
          <button
            type="button"
            onClick={() => onChange(value - 1)}
            disabled={value <= 0}
            aria-label={`Decrease ${label.toLowerCase()}`}
          >
            <Minus size={12} />
          </button>
          <input
            type="number"
            min={0}
            max={max}
            value={value}
            aria-label={`${label} count`}
            onChange={(event) => onChange(Number(event.target.value))}
          />
          <button
            type="button"
            onClick={() => onChange(value + 1)}
            disabled={value >= max}
            aria-label={`Increase ${label.toLowerCase()}`}
          >
            <Plus size={12} />
          </button>
        </div>
      )}
    </div>
  );
}
