import { Badge as AntBadge, Spin, Tag } from 'antd';
import { cn } from '../utils';

export function Spinner({ size = 16, className }) {
    return <Spin size="small" className={className} style={{ fontSize: Math.max(10, size) }}/>;
}

export function StatusDot({ color = '#22c55e', pulse = false }) {
    return <AntBadge status={pulse ? 'processing' : 'default'} color={color} />;
}

export function Badge({ children, tone = 'neutral', className }) {
    const color = tone === 'green' ? 'green' : tone === 'red' ? 'red' : tone === 'amber' ? 'orange' : 'default';
    return (<Tag className={cn('badge', className)} color={color} variant="filled">
      {children}
    </Tag>);
}
