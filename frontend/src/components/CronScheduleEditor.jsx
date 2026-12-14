import { useEffect, useState } from 'react';
import { Alert, Button, Checkbox, Input, InputNumber, Select, Space, Spin, Tag, TimePicker, Typography } from 'antd';
import { ClockCircleOutlined } from '@ant-design/icons';
import dayjs from 'dayjs';
import { api } from '../api';
import {
    CRON_PRESETS,
    WEEKDAYS,
    buildCron,
    cronSummary,
    formatTime,
    parseCron,
    parseTime,
} from '../utils/cron';

const { Text } = Typography;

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
        if (!nextTime)
            return;
        update({ hour: nextTime.hour(), minute: nextTime.minute() });
    };

    const nextTimes = preview?.valid ? preview.next : [];

    return (<div className="cron-editor">
      <Space wrap size={6} className="cron-presets" aria-label="常用计划">
        <Text type="secondary" className="cron-presets-label">常用</Text>
        {CRON_PRESETS.map((preset) => (<Button key={preset.id} size="small" type={expression === preset.expression ? 'primary' : 'default'} onClick={() => onChange(preset.expression)}>
            {preset.label}
          </Button>))}
      </Space>

      <div className="cron-frequency">
        <label htmlFor="cron-frequency">运行频率</label>
        <Select id="cron-frequency" value={state.frequency} options={FREQUENCIES} onChange={changeFrequency}/>
      </div>

      {state.frequency === 'minutes' ? (<div className="cron-inline">
          <span>每</span>
          <InputNumber aria-label="间隔分钟数" min={1} max={59} value={state.interval} onChange={(next) => update({ interval: Number(next) || 1 })}/>
          <span>分钟</span>
        </div>) : null}

      {state.frequency === 'hours' ? (<div className="cron-inline">
          <span>每</span>
          <InputNumber aria-label="间隔小时数" min={1} max={23} value={state.interval} onChange={(next) => update({ interval: Number(next) || 1 })}/>
          <span>小时，在第</span>
          <InputNumber aria-label="小时内的分钟" min={0} max={59} value={state.minute} onChange={(next) => update({ minute: Number(next) || 0 })}/>
          <span>分</span>
        </div>) : null}

      {['daily', 'weekly', 'monthly'].includes(state.frequency) ? (<div className="cron-inline">
          <span><ClockCircleOutlined/> 时间</span>
          <TimePicker aria-label="运行时间" format="HH:mm" minuteStep={1} value={dayjs().hour(state.hour).minute(state.minute).second(0)} onChange={changeTime} allowClear={false}/>
        </div>) : null}

      {state.frequency === 'weekly' ? (<div className="cron-weekdays" role="group" aria-label="每周运行日">
          <Checkbox.Group value={state.weekdays} options={WEEKDAYS.map((day) => ({ label: day.label.replace('周', ''), value: day.value }))} onChange={(next) => {
                if (next.length > 0)
                    update({ weekdays: next.map(Number) });
            }}/>
        </div>) : null}

      {state.frequency === 'monthly' ? (<div className="cron-inline">
          <span>每月</span>
          <InputNumber aria-label="每月日期" min={1} max={31} value={state.monthDay} onChange={(next) => update({ monthDay: Number(next) || 1 })}/>
          <span>日</span>
        </div>) : null}

      {state.frequency === 'advanced' ? (<div className="cron-advanced">
          <label htmlFor="cron-raw">Cron 表达式</label>
          <Input id="cron-raw" className="cron-raw" value={value} spellCheck={false} placeholder="0 9 * * 1-5" onChange={(event) => onChange(event.target.value)}/>
          <p className="cron-raw-help">
            5 段依次是：分钟 小时 日 月 星期。例如 <code>0 9 * * 1-5</code> 表示工作日 09:00。
          </p>
        </div>) : null}

      <Space wrap size={6} className="cron-expression">
        <Tag color="blue" variant="filled"><code>{expression}</code></Tag>
        <Text type="secondary">{cronSummary(state)}</Text>
      </Space>

      <div className="cron-next">
        {loading ? (<Text type="secondary"><Spin size="small"/> 正在计算下一次运行时间…</Text>) : preview && !preview.valid ? (<Alert type="error" showIcon title={preview.error || 'Cron 表达式无效'}/>) : nextTimes.length > 0 ? (<>
            <Text type="secondary" className="cron-next-label">接下来</Text>
            {nextTimes.map((time) => (<Tag key={time} variant="filled" className="cron-next-time">{formatNextTime(time)}</Tag>))}
            <Text type="secondary" className="cron-timezone">{preview?.timezone}</Text>
          </>) : (<Text type="secondary">暂时无法计算下一次运行时间</Text>)}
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
