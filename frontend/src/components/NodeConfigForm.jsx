import { useEffect, useRef, useState } from 'react';
import { Alert, Button, Empty, Input, InputNumber, Select, Spin, Switch, Tag } from 'antd';
import { CheckCircleOutlined, CheckOutlined, CodeOutlined, ExpandOutlined, FormatPainterOutlined, LoadingOutlined, WarningOutlined } from '@ant-design/icons';
import { api } from '../api';
import { cn } from '../utils';
import { CronScheduleEditor } from './CronScheduleEditor';
import { CalculateInputsEditor } from './CalculateInputsEditor';
import { LogicInputsEditor } from './LogicInputsEditor';

function fieldVisible(node, field) {
    const config = node.config ?? {};
    if (node.type === 'inject') {
        if (field.name === 'payload') {
            const type = String(config.payloadType ?? 'string');
            return !['timestamp', 'none'].includes(type);
        }
        if (field.name === 'repeat')
            return String(config.scheduleType ?? 'interval') !== 'cron';
        if (field.name === 'cron')
            return String(config.scheduleType ?? 'interval') === 'cron';
    }
    if (node.type === 'change') {
        if (field.name === 'search')
            return config.action === 'change';
        if (field.name === 'value')
            return config.action !== 'delete';
        if (field.name === 'valueType')
            return config.action !== 'delete';
        if (field.name === 'ignoreCase')
            return config.action === 'change';
    }
    if (node.type === 'switch' && field.name === 'value') {
        return !['exists', 'isNull', 'isTrue', 'isFalse'].includes(String(config.operator ?? 'eq'));
    }
    if (node.type === 'switch' && field.name === 'valueType') {
        return !['exists', 'isNull', 'isTrue', 'isFalse'].includes(String(config.operator ?? 'eq'));
    }
    if (node.type === 'function' && field.name === 'combineTimeout') {
        return String(config.inputMode ?? 'auto') !== 'each';
    }
    return true;
}

export function NodeConfigForm({ node, definition, onChange, layout = 'inspector', onExpandCode }) {
    const fields = definition.fields.filter((field) => fieldVisible(node, field));
    if (fields.length === 0) {
        return (<div className="empty-config">
        <Empty image={Empty.PRESENTED_IMAGE_SIMPLE} description="This node has no configurable properties."/>
      </div>);
    }
    return (<div className={cn('node-form', `node-form-${layout}`)}>
      {fields.map((field) => (field.name === 'inputs' && node.type === 'calculate' ? (<CalculateInputsEditor key={`${node.id}:inputs`} node={node} definition={definition} onChange={onChange}/>) : field.name === 'inputs' && ['logic', 'booleanLogic'].includes(node.type) ? (<LogicInputsEditor key={`${node.id}:inputs`} node={node} definition={definition} onChange={onChange}/>) : (<FieldControl key={`${node.id}:${field.name}`} field={field} value={node.config?.[field.name] ?? field.defaultValue} onChange={(value) => onChange(field.name, value)} layout={layout} onExpandCode={onExpandCode}/>)))}
    </div>);
}

function FieldControl({ field, value, onChange, layout, onExpandCode }) {
    const id = `field-${field.name}`;
    const help = field.help ? <p className="field-help">{field.help}</p> : null;
    if (field.type === 'boolean') {
        const checked = value === true || value === 'true' || value === 1;
        return (<div className="field field-switch">
        <div className="field-switch-copy">
          <label htmlFor={id}>{field.label}</label>
          {help}
        </div>
        <Switch id={id} checked={checked} onChange={(next) => onChange(next)}/>
      </div>);
    }
    return (<div className="field">
      <label htmlFor={id}>
        {field.label}
        {field.required ? <span className="field-required">required</span> : null}
        {field.type === 'code' ? <span className="field-type">{field.language ?? 'code'}</span> : null}
      </label>
      {field.type === 'select' ? (<Select id={id} className="field-select" value={String(value ?? '')} options={(field.options ?? []).map((option) => ({ value: option.value, label: option.label }))} onChange={(next) => onChange(next)}/>) : field.type === 'number' ? (<InputNumber id={id} className="field-number" value={value === null || value === undefined || value === '' ? null : Number(value)} min={field.min} max={field.max} placeholder={field.placeholder} onChange={(next) => onChange(next === null ? '' : next)}/>) : field.type === 'json' ? (<JsonField field={field} value={value} onChange={onChange}/>) : field.type === 'code' ? (<CodeField field={field} value={String(value ?? '')} onChange={onChange} large={layout === 'modal'} onExpand={layout === 'inspector' ? onExpandCode : undefined}/>) : field.type === 'textarea' ? (<Input.TextArea id={id} rows={field.rows ?? 4} value={String(value ?? '')} placeholder={field.placeholder} spellCheck={false} onChange={(event) => onChange(event.target.value)}/>) : field.name === 'cron' ? (<CronScheduleEditor value={String(value ?? '')} onChange={onChange}/>) : (<Input id={id} type={field.type === 'password' ? 'password' : 'text'} value={String(value ?? '')} placeholder={field.placeholder} spellCheck={false} onChange={(event) => onChange(event.target.value)}/>)}
      {help}
    </div>);
}

function JsonField({ field, value, onChange }) {
    const format = (input) => {
        if (input === null || input === undefined)
            return '{}';
        if (typeof input === 'string')
            return input;
        try {
            return JSON.stringify(input, null, 2);
        }
        catch {
            return '{}';
        }
    };
    const [draft, setDraft] = useState(() => format(value));
    const [error, setError] = useState(null);
    useEffect(() => {
        const current = format(value);
        try {
            const parsed = JSON.parse(draft);
            if (JSON.stringify(parsed) === JSON.stringify(value))
                return;
        }
        catch {
            // Keep the user's in-progress text until it becomes valid.
            return;
        }
        setDraft(current);
        setError(null);
    }, [value]);
    const update = (next) => {
        setDraft(next);
        try {
            const parsed = JSON.parse(next);
            setError(null);
            onChange(parsed);
        }
        catch (parseError) {
            setError(parseError instanceof Error ? parseError.message : 'Invalid JSON');
        }
    };
    const pretty = () => {
        try {
            const parsed = JSON.parse(draft);
            const next = JSON.stringify(parsed, null, 2);
            setDraft(next);
            setError(null);
            onChange(parsed);
        }
        catch (parseError) {
            setError(parseError instanceof Error ? parseError.message : 'Invalid JSON');
        }
    };
    return (<div className={cn('json-field', error && 'json-field-invalid')}>
      <div className="json-toolbar">
        <span>
          <CodeOutlined/> JSON
        </span>
        <Button size="small" type="text" icon={<FormatPainterOutlined/>} onClick={pretty}>Format</Button>
      </div>
      <Input.TextArea rows={Math.max(4, draft.split('\n').length)} value={draft} spellCheck={false} placeholder={field.placeholder ?? '{}'} onChange={(event) => update(event.target.value)}/>
      {error ? (<Alert type="error" showIcon title={error}/>) : null}
    </div>);
}

function CodeField({ field, value, onChange, large, onExpand }) {
    const gutterRef = useRef(null);
    const textareaRef = useRef(null);
    const [validation, setValidation] = useState({ state: 'idle' });
    const lines = Math.max(value.split('\n').length, field.rows ?? (large ? 18 : 12));
    const isJavascript = (field.language ?? '').toLowerCase().includes('javascript');
    useEffect(() => {
        setValidation({ state: 'idle' });
    }, [value]);
    const validate = async () => {
        setValidation({ state: 'checking' });
        try {
            const result = await api.validateScript(value);
            setValidation({
                state: result.valid ? 'valid' : 'invalid',
                message: result.valid ? 'Syntax OK' : result.error,
            });
        }
        catch (error) {
            setValidation({ state: 'invalid', message: error instanceof Error ? error.message : 'Validation failed' });
        }
    };
    return (<div className={cn('code-field', large && 'code-field-large')}>
      <div className="code-toolbar">
        <span>
          <CodeOutlined/> {field.language ?? 'code'}
        </span>
        <div className="code-toolbar-actions">
          {isJavascript ? (<>
              {validation.state !== 'idle' ? (<Tag color={validation.state === 'valid' ? 'green' : validation.state === 'invalid' ? 'red' : 'default'} variant="filled" className="validation">
                {validation.state === 'checking' ? <Spin size="small" indicator={<LoadingOutlined spin/>}/> : null}
                {validation.state === 'valid' ? <CheckCircleOutlined/> : null}
                {validation.state === 'invalid' ? <WarningOutlined/> : null}
                {validation.state === 'checking' ? 'Checking…' : validation.message}
              </Tag>) : null}
              <Button size="small" type="text" icon={<CheckOutlined/>} onClick={validate}>Check syntax</Button>
            </>) : null}
          {onExpand ? (<Button size="small" type="text" icon={<ExpandOutlined/>} onClick={onExpand}>Expand</Button>) : null}
        </div>
      </div>
      <div className="code-editor">
        <div className="code-gutter" ref={gutterRef} aria-hidden="true">
          {Array.from({ length: lines }, (_, index) => (<span key={index}>{index + 1}</span>))}
        </div>
        <Input.TextArea ref={textareaRef} id={`field-${field.name}`} value={value} rows={lines} spellCheck={false} wrap="off" onChange={(event) => onChange(event.target.value)} onScroll={(event) => {
            if (gutterRef.current)
                gutterRef.current.scrollTop = event.currentTarget.scrollTop;
        }} onKeyDown={(event) => {
            if (event.key === 'Tab') {
                event.preventDefault();
                const target = event.currentTarget;
                const start = target.selectionStart;
                const end = target.selectionEnd;
                const next = `${value.slice(0, start)}  ${value.slice(end)}`;
                onChange(next);
                requestAnimationFrame(() => {
                    target.selectionStart = target.selectionEnd = start + 2;
                });
            }
        }}/>
      </div>
    </div>);
}
