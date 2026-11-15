package dev.flowengine.events;

import com.fasterxml.jackson.databind.ObjectMapper;
import dev.flowengine.model.NodeStatus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.ConcurrentWebSocketSessionDecorator;
import org.springframework.web.socket.handler.TextWebSocketHandler;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedDeque;

/**
 * Fan-out of runtime events to all connected editors. Debug history is replayed
 * when a client connects so refreshing the page does not lose context.
 */
@Component
public class RuntimeEventPublisher extends TextWebSocketHandler {

    private static final Logger log = LoggerFactory.getLogger(RuntimeEventPublisher.class);
    private static final int MAX_HISTORY = 200;

    private final ObjectMapper mapper;
    private final Map<String, WebSocketSession> sessions = new ConcurrentHashMap<>();
    private final ConcurrentLinkedDeque<Map<String, Object>> debugHistory = new ConcurrentLinkedDeque<>();

    public RuntimeEventPublisher(ObjectMapper mapper) {
        this.mapper = mapper;
    }

    public void debug(String flowId, String nodeId, String nodeName, String level, Object data) {
        Map<String, Object> event = event("debug");
        event.put("id", UUID.randomUUID().toString());
        event.put("flowId", flowId);
        event.put("nodeId", nodeId);
        event.put("nodeName", nodeName);
        event.put("level", level == null ? "info" : level);
        event.put("data", data);
        remember(event);
        broadcast(event);
    }

    public void nodeStatus(String flowId, String nodeId, NodeStatus status) {
        Map<String, Object> event = event("node-status");
        event.put("flowId", flowId);
        event.put("nodeId", nodeId);
        event.put("status", status);
        broadcast(event);
    }

    public void nodeActivity(String flowId, String nodeId, String state, long elapsedMs) {
        Map<String, Object> event = event("node-activity");
        event.put("flowId", flowId);
        event.put("nodeId", nodeId);
        event.put("state", state);
        if (elapsedMs >= 0) event.put("elapsedMs", elapsedMs);
        broadcast(event);
    }

    public void log(String level, String message, String flowId, String nodeId) {
        Map<String, Object> event = event("log");
        event.put("level", level);
        event.put("message", message);
        event.put("flowId", flowId);
        event.put("nodeId", nodeId);
        debugHistory.addLast(event);
        trimHistory();
        broadcast(event);
    }

    public void error(String flowId, String nodeId, String nodeName, String message) {
        Map<String, Object> event = event("error");
        event.put("flowId", flowId);
        event.put("nodeId", nodeId);
        event.put("nodeName", nodeName);
        event.put("message", message);
        debugHistory.addLast(event);
        trimHistory();
        broadcast(event);
    }

    public void runtime(String status, String message, Map<String, Object> details) {
        Map<String, Object> event = event("runtime");
        event.put("status", status);
        event.put("message", message);
        if (details != null) event.put("details", details);
        broadcast(event);
    }

    public List<Map<String, Object>> recentDebug(int limit) {
        List<Map<String, Object>> result = new ArrayList<>();
        int count = 0;
        for (var iterator = debugHistory.descendingIterator(); iterator.hasNext() && count < limit; count++) {
            result.add(0, iterator.next());
        }
        return result;
    }

    public void clearDebugHistory() {
        debugHistory.clear();
    }

    public int connectedClients() {
        return sessions.size();
    }

    private void remember(Map<String, Object> event) {
        debugHistory.addLast(event);
        trimHistory();
    }

    private void trimHistory() {
        while (debugHistory.size() > MAX_HISTORY) debugHistory.pollFirst();
    }

    private Map<String, Object> event(String type) {
        Map<String, Object> event = new LinkedHashMap<>();
        event.put("type", type);
        event.put("timestamp", System.currentTimeMillis());
        return event;
    }

    private void broadcast(Map<String, Object> event) {
        if (sessions.isEmpty()) return;
        String payload;
        try {
            payload = mapper.writeValueAsString(event);
        } catch (Exception e) {
            log.warn("Could not serialize runtime event", e);
            return;
        }
        sessions.values().forEach(session -> send(session, payload));
    }

    private void send(WebSocketSession session, String payload) {
        if (!session.isOpen()) {
            sessions.remove(session.getId());
            return;
        }
        try {
            session.sendMessage(new TextMessage(payload));
        } catch (IOException | IllegalStateException e) {
            log.debug("Dropping WebSocket client {}: {}", session.getId(), e.getMessage());
            sessions.remove(session.getId());
            try {
                session.close(CloseStatus.SERVER_ERROR);
            } catch (IOException ignored) {
                // Client already gone.
            }
        }
    }

    @Override
    public void afterConnectionEstablished(WebSocketSession session) {
        WebSocketSession safe = new ConcurrentWebSocketSessionDecorator(session, 5_000, 1_048_576);
        sessions.put(session.getId(), safe);
        Map<String, Object> hello = event("hello");
        hello.put("clientId", session.getId());
        hello.put("clients", sessions.size());
        send(safe, toJson(hello));
        List<Map<String, Object>> history = recentDebug(MAX_HISTORY);
        if (!history.isEmpty()) {
            Map<String, Object> replay = event("history");
            replay.put("events", history);
            send(safe, toJson(replay));
        }
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        sessions.remove(session.getId());
    }

    @Override
    public void handleTransportError(WebSocketSession session, Throwable exception) {
        sessions.remove(session.getId());
        log.debug("WebSocket transport error: {}", exception.getMessage());
    }

    private String toJson(Object value) {
        try {
            return mapper.writeValueAsString(value);
        } catch (Exception e) {
            return "{\"type\":\"error\",\"message\":\"serialization failed\"}";
        }
    }
}
