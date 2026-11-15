import { AlertTriangle } from 'lucide-react';
import { Modal } from './Modal';

export interface ConfirmState {
  title: string;
  message: string;
  confirmLabel: string;
  tone?: 'danger' | 'primary';
  onConfirm: () => void;
}

export function ConfirmDialog({ state, onClose }: { state: ConfirmState; onClose: () => void }) {
  return (
    <Modal
      title={state.title}
      subtitle="This action affects the current workspace."
      icon="alert-triangle"
      accent={state.tone === 'danger' ? '#EF4444' : '#6366F1'}
      size="sm"
      onClose={onClose}
      footer={
        <>
          <span className="modal-footer-spacer" />
          <button type="button" className="button" onClick={onClose}>
            Cancel
          </button>
          <button
            type="button"
            className={state.tone === 'danger' ? 'button button-danger' : 'button button-primary'}
            onClick={() => {
              state.onConfirm();
              onClose();
            }}
          >
            {state.confirmLabel}
          </button>
        </>
      }
    >
      <div className="confirm-body">
        <span className="confirm-icon">
          <AlertTriangle size={20} />
        </span>
        <p>{state.message}</p>
      </div>
    </Modal>
  );
}
