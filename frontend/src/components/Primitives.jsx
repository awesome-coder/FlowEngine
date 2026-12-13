import { cn } from '../utils';
export function Spinner({ size = 16, className }) {
    return <span className={cn('spinner', className)} style={{ width: size, height: size }} aria-hidden="true"/>;
}
export function StatusDot({ color = '#22c55e', pulse = false }) {
    return <span className={cn('status-dot', pulse && 'status-dot-pulse')} style={{ background: color }}/>;
}
export function Badge({ children, tone = 'neutral', className, }) {
    return <span className={cn('badge', `badge-${tone}`, className)}>{children}</span>;
}
