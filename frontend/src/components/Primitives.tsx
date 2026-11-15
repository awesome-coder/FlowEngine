import type { ReactNode } from 'react';
import { cn } from '../utils';

export function Spinner({ size = 16, className }: { size?: number; className?: string }) {
  return <span className={cn('spinner', className)} style={{ width: size, height: size }} aria-hidden="true" />;
}

export function StatusDot({ color = '#22c55e', pulse = false }: { color?: string; pulse?: boolean }) {
  return <span className={cn('status-dot', pulse && 'status-dot-pulse')} style={{ background: color }} />;
}

export function Badge({
  children,
  tone = 'neutral',
  className,
}: {
  children: ReactNode;
  tone?: 'neutral' | 'green' | 'red' | 'amber' | 'blue' | 'violet';
  className?: string;
}) {
  return <span className={cn('badge', `badge-${tone}`, className)}>{children}</span>;
}
