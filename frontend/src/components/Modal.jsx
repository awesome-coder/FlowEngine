import { Modal as AntdModal } from 'antd';
import { iconFor } from '../icons';

const WIDTHS = {
    sm: 520,
    md: 700,
    lg: 900,
    xl: 1120,
};

export function Modal({ title, subtitle, icon, accent = '#6366F1', size = 'md', onClose, children, footer }) {
    const Icon = iconFor(icon);
    return (<AntdModal open title={<div className="modal-heading">
          {icon ? (<span className="modal-icon" style={{ background: accent }}>
              <Icon size={19} strokeWidth={2.1}/>
            </span>) : null}
          <div>
            <h2>{title}</h2>
            {subtitle ? <p>{subtitle}</p> : null}
          </div>
        </div>} width={WIDTHS[size] ?? WIDTHS.md} footer={footer ? <div className="modal-footer">{footer}</div> : null} onCancel={onClose} centered className="flow-modal" destroyOnHidden>
      <div className="modal-body">{children}</div>
    </AntdModal>);
}
