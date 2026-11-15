import { AlertCircle, CheckCircle2, Info, X } from 'lucide-react';
import { cn } from '../utils';

export interface ToastItem {
  id: string;
  kind: 'success' | 'error' | 'info';
  title: string;
  message?: string;
}

interface Props {
  toasts: ToastItem[];
  onDismiss: (id: string) => void;
}

const ICONS = {
  success: CheckCircle2,
  error: AlertCircle,
  info: Info,
};

export function ToastStack({ toasts, onDismiss }: Props) {
  return (
    <div className="toast-stack" aria-live="polite">
      {toasts.map((toast) => {
        const Icon = ICONS[toast.kind];
        return (
          <div key={toast.id} className={cn('toast', `toast-${toast.kind}`)}>
            <span className="toast-icon">
              <Icon size={18} />
            </span>
            <div className="toast-copy">
              <strong>{toast.title}</strong>
              {toast.message ? <span>{toast.message}</span> : null}
            </div>
            <button type="button" className="toast-close" onClick={() => onDismiss(toast.id)} aria-label="Dismiss">
              <X size={14} />
            </button>
          </div>
        );
      })}
    </div>
  );
}
