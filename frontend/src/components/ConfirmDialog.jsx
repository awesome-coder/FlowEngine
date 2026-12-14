import { AlertTriangle } from 'lucide-react';
import { Button } from 'antd';
import { Modal } from './Modal';

export function ConfirmDialog({ state, onClose }) {
    return (<Modal title={state.title} subtitle="This action affects the current workspace." icon="alert-triangle" accent={state.tone === 'danger' ? '#EF4444' : '#6366F1'} size="sm" onClose={onClose} footer={<>
          <span className="modal-footer-spacer"/>
          <Button onClick={onClose}>Cancel</Button>
          <Button type="primary" danger={state.tone === 'danger'} onClick={() => {
                state.onConfirm();
                onClose();
            }}>
            {state.confirmLabel}
          </Button>
        </>}>
      <div className="confirm-body">
        <span className="confirm-icon">
          <AlertTriangle size={20}/>
        </span>
        <p>{state.message}</p>
      </div>
    </Modal>);
}
