import { useEffect, useRef, useState } from 'react';
import { Braces, CheckCircle2, Code2, Loader2, Maximize2, TriangleAlert, Wand2 } from 'lucide-react';
import type { FieldDefinition, FlowNodeModel, NodeDefinition } from '../types';
import { api } from '../api';
import { cn } from '../utils';
import { CronScheduleEditor } from './CronScheduleEditor';

interface Props {
  node: FlowNodeModel;
  definition: NodeDefinition;
  onChange: (name: string, value: unknown) => void;
  layout?: 'inspector' | 'modal';
  onExpandCode?: () => void;
}

function fieldVisible(node: FlowNodeModel, field: FieldDefinition): boolean {
  const config = node.config ?? {};
  if (node.type === 'inject') {
    if (field.name === 'payload') {
      const type = String(config.payloadType ?? 'string');
      return !['timestamp', 'none'].includes(type);
    }
    if (field.name === 'repeat') return String(config.scheduleType ?? 'interval') !== 'cron';
    if (field.name === 'cron') return String(config.scheduleType ?? 'interval') === 'cron';
  }
  if (node.type === 'change') {
    if (field.name === 'search') return config.action === 'change';
    if (field.name === 'value') return config.action !== 'delete';
    if (field.name === 'valueType') return config.action !== 'delete';
    if (field.name === 'ignoreCase') return config.action === 'change';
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

export function NodeConfigForm({ node, definition, onChange, layout = 'inspector', onExpandCode }: Props) {
  const fields = definition.fields.filter((field) => fieldVisible(node, field));
  if (fields.length === 0) {
    return (
      <div className="empty-config">
        <Braces size={18} />
        <span>This node has no configurable properties.</span>
      </div>
    );
  }
  return (
    <div className={cn('node-form', `node-form-${layout}`)}>
      {fields.map((field) => (
        <FieldControl
          key={`${node.id}:${field.name}`}
          field={field}
          value={node.config?.[field.name] ?? field.defaultValue}
          onChange={(value) => onChange(field.name, value)}
          layout={layout}
          onExpandCode={onExpandCode}
        />
      ))}
    </div>
  );
}

function FieldControl({
  field,
  value,
  onChange,
  layout,
  onExpandCode,
}: {
  field: FieldDefinition;
  value: unknown;
  onChange: (value: unknown) => void;
  layout: 'inspector' | 'modal';
  onExpandCode?: () => void;
}) {
  const id = `field-${field.name}`;
  const help = field.help ? <p className="field-help">{field.help}</p> : null;

  if (field.type === 'boolean') {
    const checked = value === true || value === 'true' || value === 1;
    return (
      <div className="field field-switch">
        <div className="field-switch-copy">
          <label htmlFor={id}>{field.label}</label>
          {help}
        </div>
        <button
          id={id}
          type="button"
          role="switch"
          aria-checked={checked}
          className={cn('switch', checked && 'switch-on')}
          onClick={() => onChange(!checked)}
        >
          <span className="switch-thumb" />
        </button>
      </div>
    );
  }

  return (
    <div className="field">
      <label htmlFor={id}>
        {field.label}
        {field.required ? <span className="field-required">required</span> : null}
        {field.type === 'code' ? <span className="field-type">{field.language ?? 'code'}</span> : null}
      </label>
      {field.type === 'select' ? (
        <div className="select-wrap">
          <select id={id} value={String(value ?? '')} onChange={(event) => onChange(event.target.value)}>
            {(field.options ?? []).map((option) => (
              <option key={option.value} value={option.value}>
                {option.label}
              </option>
            ))}
          </select>
        </div>
      ) : field.type === 'number' ? (
        <input
          id={id}
          type="number"
          value={value === null || value === undefined ? '' : String(value)}
          min={field.min}
          max={field.max}
          placeholder={field.placeholder}
          onChange={(event) => onChange(event.target.value === '' ? '' : Number(event.target.value))}
        />
      ) : field.type === 'json' ? (
        <JsonField field={field} value={value} onChange={onChange} />
      ) : field.type === 'code' ? (
        <CodeField
          field={field}
          value={String(value ?? '')}
          onChange={onChange}
          large={layout === 'modal'}
          onExpand={layout === 'inspector' ? onExpandCode : undefined}
        />
      ) : field.type === 'textarea' ? (
        <textarea
          id={id}
          rows={field.rows ?? 4}
          value={String(value ?? '')}
          placeholder={field.placeholder}
          spellCheck={false}
          onChange={(event) => onChange(event.target.value)}
        />
      ) : field.name === 'cron' ? (
        <CronScheduleEditor value={String(value ?? '')} onChange={onChange} />
      ) : (
        <input
          id={id}
          type={field.type === 'password' ? 'password' : 'text'}
          value={String(value ?? '')}
          placeholder={field.placeholder}
          spellCheck={false}
          onChange={(event) => onChange(event.target.value)}
        />
      )}
      {help}
    </div>
  );
}

function JsonField({
  field,
  value,
  onChange,
}: {
  field: FieldDefinition;
  value: unknown;
  onChange: (value: unknown) => void;
}) {
  const format = (input: unknown) => {
    if (input === null || input === undefined) return '{}';
    if (typeof input === 'string') return input;
    try {
      return JSON.stringify(input, null, 2);
    } catch {
      return '{}';
    }
  };
  const [draft, setDraft] = useState(() => format(value));
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    const current = format(value);
    try {
      const parsed = JSON.parse(draft);
      if (JSON.stringify(parsed) === JSON.stringify(value)) return;
    } catch {
      // Keep the user's in-progress text until it becomes valid.
      return;
    }
    setDraft(current);
    setError(null);
  }, [value]);

  const update = (next: string) => {
    setDraft(next);
    try {
      const parsed = JSON.parse(next);
      setError(null);
      onChange(parsed);
    } catch (parseError) {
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
    } catch (parseError) {
      setError(parseError instanceof Error ? parseError.message : 'Invalid JSON');
    }
  };

  return (
    <div className={cn('json-field', error && 'json-field-invalid')}>
      <div className="json-toolbar">
        <span>
          <Braces size={13} /> JSON
        </span>
        <button type="button" onClick={pretty}>
          Format
        </button>
      </div>
      <textarea
        rows={Math.max(4, draft.split('\n').length)}
        value={draft}
        spellCheck={false}
        placeholder={field.placeholder ?? '{}'}
        onChange={(event) => update(event.target.value)}
      />
      {error ? (
        <span className="json-error">
          <TriangleAlert size={12} /> {error}
        </span>
      ) : null}
    </div>
  );
}

function CodeField({
  field,
  value,
  onChange,
  large,
  onExpand,
}: {
  field: FieldDefinition;
  value: string;
  onChange: (value: unknown) => void;
  large: boolean;
  onExpand?: () => void;
}) {
  const gutterRef = useRef<HTMLDivElement>(null);
  const textareaRef = useRef<HTMLTextAreaElement>(null);
  const [validation, setValidation] = useState<{ state: 'idle' | 'checking' | 'valid' | 'invalid'; message?: string }>({
    state: 'idle',
  });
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
    } catch (error) {
      setValidation({ state: 'invalid', message: error instanceof Error ? error.message : 'Validation failed' });
    }
  };

  return (
    <div className={cn('code-field', large && 'code-field-large')}>
      <div className="code-toolbar">
        <span>
          <Code2 size={13} /> {field.language ?? 'code'}
        </span>
        <div className="code-toolbar-actions">
          {isJavascript ? (
            <>
              {validation.state !== 'idle' ? (
                <span className={cn('validation', `validation-${validation.state}`)}>
                  {validation.state === 'checking' ? <Loader2 size={12} className="spin" /> : null}
                  {validation.state === 'valid' ? <CheckCircle2 size={12} /> : null}
                  {validation.state === 'invalid' ? <TriangleAlert size={12} /> : null}
                  {validation.state === 'checking' ? 'Checking…' : validation.message}
                </span>
              ) : null}
              <button type="button" onClick={validate}>
                <Wand2 size={12} /> Check syntax
              </button>
            </>
          ) : null}
          {onExpand ? (
            <button type="button" onClick={onExpand}>
              <Maximize2 size={12} /> Expand
            </button>
          ) : null}
        </div>
      </div>
      <div className="code-editor">
        <div className="code-gutter" ref={gutterRef} aria-hidden="true">
          {Array.from({ length: lines }, (_, index) => (
            <span key={index}>{index + 1}</span>
          ))}
        </div>
        <textarea
          ref={textareaRef}
          id={`field-${field.name}`}
          value={value}
          rows={lines}
          spellCheck={false}
          wrap="off"
          onChange={(event) => onChange(event.target.value)}
          onScroll={(event) => {
            if (gutterRef.current) gutterRef.current.scrollTop = event.currentTarget.scrollTop;
          }}
          onKeyDown={(event) => {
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
          }}
        />
      </div>
    </div>
  );
}
