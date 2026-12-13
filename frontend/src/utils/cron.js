export const WEEKDAYS = [
    { value: 1, label: '周一' },
    { value: 2, label: '周二' },
    { value: 3, label: '周三' },
    { value: 4, label: '周四' },
    { value: 5, label: '周五' },
    { value: 6, label: '周六' },
    { value: 0, label: '周日' },
];
export const CRON_PRESETS = [
    { id: 'minute', label: '每分钟', expression: '*/1 * * * *' },
    { id: 'hour', label: '每小时', expression: '0 */1 * * *' },
    { id: 'daily', label: '每天 09:00', expression: '0 9 * * *' },
    { id: 'weekdays', label: '工作日 09:00', expression: '0 9 * * 1,2,3,4,5' },
    { id: 'monday', label: '每周一 09:00', expression: '0 9 * * 1' },
    { id: 'monthly', label: '每月 1 日 09:00', expression: '0 9 1 * *' },
];
const DEFAULT_STATE = {
    frequency: 'daily',
    interval: 5,
    minute: 0,
    hour: 9,
    weekdays: [1],
    monthDay: 1,
    expression: '0 9 * * *',
};
const clamp = (value, min, max) => Math.max(min, Math.min(max, Math.round(Number.isFinite(value) ? value : min)));
const numberField = (value, min, max) => {
    if (!/^\d+$/.test(value))
        return null;
    const parsed = Number(value);
    return parsed >= min && parsed <= max ? parsed : null;
};
export function parseCron(raw) {
    const expression = String(raw ?? '').trim().replace(/\s+/g, ' ');
    if (!expression)
        return { ...DEFAULT_STATE };
    const fields = expression.split(' ');
    if (fields.length !== 5) {
        return { ...DEFAULT_STATE, frequency: 'advanced', expression };
    }
    const [minuteText, hourText, dayText, monthText, weekdayText] = fields;
    if (monthText !== '*') {
        return { ...DEFAULT_STATE, frequency: 'advanced', expression };
    }
    const minuteStar = /^\*\/(\d+)$/.exec(minuteText);
    if (minuteStar && hourText === '*' && dayText === '*' && weekdayText === '*') {
        const interval = clamp(Number(minuteStar[1]), 1, 59);
        if (Number(minuteStar[1]) >= 1 && Number(minuteStar[1]) <= 59) {
            return { ...DEFAULT_STATE, frequency: 'minutes', interval, expression };
        }
    }
    if (minuteText === '*' && hourText === '*' && dayText === '*' && weekdayText === '*') {
        return { ...DEFAULT_STATE, frequency: 'minutes', interval: 1, expression };
    }
    const minute = numberField(minuteText, 0, 59);
    if (minute !== null && dayText === '*') {
        if (hourText === '*' && weekdayText === '*') {
            return { ...DEFAULT_STATE, frequency: 'hours', interval: 1, minute, expression };
        }
        const hourEvery = /^\*\/(\d+)$/.exec(hourText);
        if (hourEvery && weekdayText === '*') {
            const interval = Number(hourEvery[1]);
            if (interval >= 1 && interval <= 23) {
                return { ...DEFAULT_STATE, frequency: 'hours', interval, minute, expression };
            }
        }
        const hour = numberField(hourText, 0, 23);
        if (hour !== null) {
            if (weekdayText === '*') {
                return { ...DEFAULT_STATE, frequency: 'daily', minute, hour, expression };
            }
            const weekdays = parseWeekdays(weekdayText);
            if (weekdays.length > 0) {
                return { ...DEFAULT_STATE, frequency: 'weekly', minute, hour, weekdays, expression };
            }
        }
    }
    if (minute !== null && dayText !== '*' && weekdayText === '*') {
        const hour = numberField(hourText, 0, 23);
        const monthDay = numberField(dayText, 1, 31);
        if (hour !== null && monthDay !== null) {
            return { ...DEFAULT_STATE, frequency: 'monthly', minute, hour, monthDay, expression };
        }
    }
    return { ...DEFAULT_STATE, frequency: 'advanced', expression };
}
function parseWeekdays(raw) {
    const values = raw.split(',').map((item) => Number(item));
    if (values.some((value) => !Number.isInteger(value) || value < 0 || value > 7))
        return [];
    return [...new Set(values.map((value) => (value === 7 ? 0 : value)))];
}
export function buildCron(state) {
    const minute = clamp(state.minute, 0, 59);
    const hour = clamp(state.hour, 0, 23);
    switch (state.frequency) {
        case 'minutes':
            return `*/${clamp(state.interval, 1, 59)} * * * *`;
        case 'hours':
            return `${minute} */${clamp(state.interval, 1, 23)} * * *`;
        case 'daily':
            return `${minute} ${hour} * * *`;
        case 'weekly': {
            const days = state.weekdays.length > 0 ? state.weekdays : [1];
            return `${minute} ${hour} * * ${[...new Set(days)].sort((a, b) => a - b).join(',')}`;
        }
        case 'monthly':
            return `${minute} ${hour} ${clamp(state.monthDay, 1, 31)} * *`;
        default:
            return state.expression.trim();
    }
}
export function cronStateExpression(state) {
    return buildCron(state);
}
export function cronSummary(state) {
    const time = formatTime(state.hour, state.minute);
    switch (state.frequency) {
        case 'minutes':
            return state.interval === 1 ? '每分钟运行一次' : `每 ${state.interval} 分钟运行一次`;
        case 'hours':
            return state.interval === 1 ? `每小时的第 ${state.minute} 分钟运行` : `每 ${state.interval} 小时运行一次`;
        case 'daily':
            return `每天 ${time} 运行`;
        case 'weekly': {
            const days = (state.weekdays.length > 0 ? state.weekdays : [1])
                .map(weekdayLabel)
                .join('、');
            return `每周 ${days} ${time} 运行`;
        }
        case 'monthly':
            return `每月 ${state.monthDay} 日 ${time} 运行`;
        default:
            return '自定义 Cron 表达式';
    }
}
export function formatTime(hour, minute) {
    return `${String(clamp(hour, 0, 23)).padStart(2, '0')}:${String(clamp(minute, 0, 59)).padStart(2, '0')}`;
}
export function parseTime(value) {
    const match = /^(\d{1,2}):(\d{2})$/.exec(value);
    if (!match)
        return null;
    const hour = Number(match[1]);
    const minute = Number(match[2]);
    if (hour < 0 || hour > 23 || minute < 0 || minute > 59)
        return null;
    return { hour, minute };
}
export function weekdayLabel(value) {
    return WEEKDAYS.find((day) => day.value === value)?.label ?? '周日';
}
export function applyPreset(expression) {
    return parseCron(expression);
}
