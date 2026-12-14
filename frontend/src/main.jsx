import { StrictMode } from 'react';
import { createRoot } from 'react-dom/client';
import { ReactFlowProvider } from '@xyflow/react';
import { App as AntdApp, ConfigProvider } from 'antd';
import 'antd/dist/reset.css';
import App from './App';
import './styles.css';
import './antd-overrides.css';

const theme = {
  token: {
    colorPrimary: '#4f46e5',
    colorInfo: '#4f46e5',
    colorSuccess: '#16a34a',
    colorError: '#dc2626',
    colorWarning: '#d97706',
    borderRadius: 8,
    fontFamily: '"Segoe UI Variable", "Aptos", "Segoe UI", system-ui, -apple-system, sans-serif',
  },
  components: {
    Layout: {
      headerBg: '#0b1120',
      headerHeight: 64,
      headerPadding: '0 18px',
      bodyBg: '#f5f7fb',
      footerBg: '#ffffff',
      footerPadding: '0 13px',
    },
    Tabs: {
      horizontalItemPadding: '10px 12px',
    },
    Button: {
      controlHeight: 32,
    },
  },
};

createRoot(document.getElementById('root')).render(
  <StrictMode>
    <ConfigProvider theme={theme}>
      <AntdApp>
        <ReactFlowProvider>
          <App />
        </ReactFlowProvider>
      </AntdApp>
    </ConfigProvider>
  </StrictMode>,
);
