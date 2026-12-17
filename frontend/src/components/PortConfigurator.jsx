import { ArrowDownOutlined, ArrowUpOutlined, MinusOutlined, PlusOutlined } from '@ant-design/icons';
import { Button, InputNumber } from 'antd';
import { cn, effectiveInputs, effectiveOutputs, maxInputs, maxOutputs } from '../utils';

export function PortConfigurator({ node, definition, onChange, compact = false }) {
    const inputs = effectiveInputs(node, definition);
    const outputs = effectiveOutputs(node, definition);
    const inputMax = maxInputs(definition);
    const outputMax = maxOutputs(definition);
    const fixedInputs = node.type === 'compare' ? 2 : undefined;
    if (inputMax === 0 && outputMax === 0)
        return null;
    const change = (kind, nextValue) => {
        const max = kind === 'input' ? inputMax : outputMax;
        const next = Math.max(0, Math.min(Number.isFinite(nextValue) ? nextValue : 0, max));
        if (kind === 'input')
            onChange(next, outputs);
        else
            onChange(inputs, next);
    };
    return (<div className={cn('port-config', compact && 'port-config-compact')}>
      <div className="port-config-head">
        <div>
          <strong>Ports</strong>
          <span>Configure how many sockets this node exposes.</span>
        </div>
        <span className="port-config-hint">0–{Math.max(inputMax, outputMax)}</span>
      </div>
      <div className="port-config-rows">
        <PortRow label="Inputs" icon={<ArrowDownOutlined/>} value={inputs} max={inputMax} fixedValue={fixedInputs} onChange={(value) => change('input', value)}/>
        <PortRow label="Outputs" icon={<ArrowUpOutlined/>} value={outputs} max={outputMax} onChange={(value) => change('output', value)}/>
      </div>
      {(node.inputCount !== undefined || node.outputCount !== undefined) ? (<p className="port-config-note">Decreasing a count removes wires outside the new port range.</p>) : null}
    </div>);
}
function PortRow({ label, icon, value, max, fixedValue, onChange }) {
    const fixed = max === 0 || fixedValue !== undefined;
    return (<div className={cn('port-row', fixed && 'port-row-fixed')}>
      <span className="port-row-icon">{icon}</span>
      <div className="port-row-copy">
        <strong>{label}</strong>
        <span>{fixed ? `Fixed at ${fixedValue ?? 0}` : `0 – ${max}`}</span>
      </div>
      {fixed ? (<span className="port-fixed">{fixedValue ?? '—'}</span>) : (<div className="port-stepper">
          <Button size="small" type="text" icon={<MinusOutlined/>} onClick={() => onChange(value - 1)} disabled={value <= 0} aria-label={`Decrease ${label.toLowerCase()}`}/>
          <InputNumber size="small" min={0} max={max} controls={false} value={value} aria-label={`${label} count`} onChange={(next) => onChange(Number(next ?? 0))}/>
          <Button size="small" type="text" icon={<PlusOutlined/>} onClick={() => onChange(value + 1)} disabled={value >= max} aria-label={`Increase ${label.toLowerCase()}`}/>
        </div>)}
    </div>);
}
