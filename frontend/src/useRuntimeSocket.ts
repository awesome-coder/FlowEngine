import { useEffect, useRef } from 'react';
import { websocketUrl } from './api';
import type { RuntimeEvent, WsState } from './types';

interface Options {
  onEvent: (event: RuntimeEvent) => void;
  onState: (state: WsState) => void;
}

export function useRuntimeSocket({ onEvent, onState }: Options): void {
  const eventRef = useRef(onEvent);
  const stateRef = useRef(onState);
  eventRef.current = onEvent;
  stateRef.current = onState;

  useEffect(() => {
    let socket: WebSocket | null = null;
    let reconnectTimer: number | undefined;
    let heartbeat: number | undefined;
    let closed = false;
    let attempts = 0;

    const connect = () => {
      if (closed) return;
      stateRef.current('connecting');
      socket = new WebSocket(websocketUrl());

      socket.onopen = () => {
        attempts = 0;
        stateRef.current('online');
        heartbeat = window.setInterval(() => {
          if (socket?.readyState === WebSocket.OPEN) {
            socket.send(JSON.stringify({ type: 'ping' }));
          }
        }, 25_000);
      };

      socket.onmessage = (message) => {
        try {
          const parsed = JSON.parse(message.data as string) as RuntimeEvent;
          eventRef.current(parsed);
        } catch {
          // Ignore malformed frames from other clients.
        }
      };

      socket.onclose = () => {
        if (heartbeat) window.clearInterval(heartbeat);
        if (closed) return;
        stateRef.current('offline');
        attempts += 1;
        const delay = Math.min(8000, 800 * attempts);
        reconnectTimer = window.setTimeout(connect, delay);
      };

      socket.onerror = () => {
        socket?.close();
      };
    };

    connect();

    return () => {
      closed = true;
      if (reconnectTimer) window.clearTimeout(reconnectTimer);
      if (heartbeat) window.clearInterval(heartbeat);
      socket?.close();
    };
  }, []);
}
