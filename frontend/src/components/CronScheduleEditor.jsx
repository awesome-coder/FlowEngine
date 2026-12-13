import { useEffect, useState } from 'react';
import { api } from '../api';
import { CRON_PRESETS, WEEKDAYS, buildCron, cronSummary, formatTime, parseCron, parseTime, } from '../utils/cron';
const FREQUENCIES = [
    { value: 'minutes', label: '每隔几分钟' },
    { value: 'hours', label: '每隔几小时' },
    { value: 'daily', label: '每天固定时间' },
    { value: 'weekly', label: '每周固定时间' },
    { value: 'monthly', label: '每月固定日期' },
    { value: 'advanced', label: '高级：直接填写 Cron' },
];
export function CronScheduleEditor({ value, onChange }) {
    const state = parseCron(value);
    const expression = state.frequency === 'advanced' ? state.expression : buildCron(state);
    const [preview, setPreview] = useState(null);
    const [loading, setLoading] = useState(false);
    useEffect(() => {
        let active = true;
        setLoading(true);
        const timer = window.setTimeout(async () => {
            try {
                const result = await api.previewCron(expression);
                if (active)
                    setPreview(result);
            }
            catch (error) {
                if (active) {
                    setPreview({
                        valid: false,
                        expression,
                        timezone: '',
                        next: [],
                        error: error instanceof Error ? error.message : '无法检查 Cron 表达式',
                    });
                }
            }
            finally {
                if (active)
                    setLoading(false);
            }
        }, 320);
        return () => {
            active = false;
            window.clearTimeout(timer);
        };
    }, [expression]);
    const update = (patch) => {
        const next = { ...state, ...patch };
        if (next.frequency === 'advanced') {
            onChange(next.expression || expression);
            return;
        }
        onChange(buildCron(next));
    };
    const changeFrequency = (frequency) => {
        if (frequency === 'advanced') {
            onChange(expression);
            return;
        }
        update({ frequency });
    };
    const changeTime = (nextTime) => {
        const parsed = parseTime(nextTime);
        if (parsed)
            update(parsed);
    };
    const toggleWeekday = (day) => {
        const next = state.weekdays.includes(day)
            ? state.weekdays.filter((item) => item !== day)
            : [...state.weekdays, day];
        if (next.length === 0)
            return;
        update({ weekdays: next });
    };
    const nextTimes = preview?.valid ? preview.next : [];
    return (<div className="cron-editor">
      <div className="cron-presets" aria-label="常用计划">
        <span className="cron-presets-label">常用</span>
        {CRON_PRESETS.map((preset) => (<button key={preset.id} type="button" className={expression === preset.expression ? 'cron-chip active' : 'cron-chip'} onClick={() => onChange(preset.expression)}>
            {preset.label}
          </button>))}
      </div>

      <div className="cron-frequency">
        <label htmlFor="cron-frequency">运行频率</label>
        <div className="select-wrap">
          <select id="cron-frequency" value={state.frequency} onChange={(event) => changeFrequency(event.target.value)}>
            {FREQUENCIES.map((item) => (<option key={item.value} value={item.value}>
                {item.label}
              </option>))}
          </select>
        </div>
      </div>

      {state.frequency === 'minutes' ? (<div className="cron-inline">
          <span>每</span>
          <input aria-label="间隔分钟数" type="number" min={1} max={59} value={state.interval} onChange={(event) => update({ interval: Number(event.target.value) || 1 })}/>
          <span>分钟</span>
        </div>) : null}

      {state.frequency === 'hours' ? (<div className="cron-inline">
          <span>每</span>
          <input aria-label="间隔小时数" type="number" min={1} max={23} value={state.interval} onChange={(event) => update({ interval: Number(event.target.value) || 1 })}/>
          <span>小时，在第</span>
          <input aria-label="小时内的分钟" type="number" min={0} max={59} value={state.minute} onChange={(event) => update({ minute: Number(event.target.value) || 0 })}/>
          <span>分</span>
        </div>) : null}

      {['daily', 'weekly', 'monthly'].includes(state.frequency) ? (<div className="cron-inline">
          <span>时间</span>
          <input aria-label="运行时间" type="time" value={formatTime(state.hour, state.minute)} onChange={(event) => changeTime(event.target.value)}/>
        </div>) : null}

      {state.frequency === 'weekly' ? (<div className="cron-weekdays" role="group" aria-label="每周运行日">
          {WEEKDAYS.map((day) => (<button key={day.value} type="button" className={state.weekdays.includes(day.value) ? 'cron-weekday active' : 'cron-weekday'} onClick={() => toggleWeekday(day.value)}>
              {day.label.replace('周', '')}
            </button>))}
        </div>) : null}

      {state.frequency === 'monthly' ? (<div className="cron-inline">
          <span>每月</span>
          <input aria-label="每月日期" type="number" min={1} max={31} value={state.monthDay} onChange={(event) => update({ monthDay: Number(event.target.value) || 1 })}/>
          <span>日</span>
        </div>) : null}

      {state.frequency === 'advanced' ? (<div className="cron-advanced">
          <label htmlFor="cron-raw">Cron 表达式</label>
          <input id="cron-raw" className="cron-raw" value={value} spellCheck={false} placeholder="0 9 * * 1-5" onChange={(event) => onChange(event.target.value)}/>
          <p className="cron-raw-help">
            5 段依次是：分钟 小时 日 月 星期。例如 <code>0 9 * * 1-5</code> 表示工作日 09:00。
          </p>
        </div>) : null}

      <div className="cron-expression">
        <code>{expression}</code>
        <span>{cronSummary(state)}</span>
      </div>

      <div className="cron-next">
        {loading ? (<span className="cron-muted">正在计算下一次运行时间…</span>) : preview && !preview.valid ? (<span className="cron-error">{preview.error || 'Cron 表达式无效'}</span>) : nextTimes.length > 0 ? (<>
            <span className="cron-next-label">接下来</span>
            {nextTimes.map((time) => (<span key={time} className="cron-next-time">
                {formatNextTime(time)}
              </span>))}
            <span className="cron-timezone">{preview?.timezone}</span>
          </>) : (<span className="cron-muted">暂时无法计算下一次运行时间</span>)}
      </div>
    </div>);
}
function formatNextTime(value) {
    const date = new Date(value);
    if (Number.isNaN(date.getTime()))
        return value;
    return date.toLocaleString('zh-CN', {
        month: '2-digit',
        day: '2-digit',
        weekday: 'short',
        hour: '2-digit',
        minute: '2-digit',
        hour12: false,
    });
}
