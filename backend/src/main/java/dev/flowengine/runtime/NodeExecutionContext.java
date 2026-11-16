package dev.flowengine.runtime;

import dev.flowengine.model.NodeStatus;

import java.util.Map;

/**
 * Per-message execution context handed to a node module. All methods are safe to
 * call from worker threads.
 */
public interface NodeExecutionContext {

    String flowId();

    String nodeId();

    String nodeName();

    int deploymentGeneration();

    /** Input port index that delivered the current message (0 when not routed). */
    int inputPort();

    /** Effective input port count after node-level overrides. */
    int inputCount();

    /** Effective output port count after node-level overrides. */
    int outputCount();

    Map<String, Object> config();

    /** Send a message on output port 0. */
    void send(Map<String, Object> msg);

    /** Send a message on a specific output port. */
    void send(Map<String, Object> msg, int output);

    /** Update the visual status of the node in the editor. */
    void status(NodeStatus status);

    default void status(String fill, String text) {
        status(new NodeStatus(fill, "dot", text));
    }

    /** Emit a structured log entry to the runtime log and WebSocket clients. */
    void log(String level, String message);

    /** Emit a debug message shown in the Debug panel. */
    void emitDebug(String level, Object data, String format);

    /** Report an error. Does not automatically stop the current flow. */
    void error(String message);

    default void error(String message, Throwable cause) {
        if (cause != null) {
            error(message + ": " + cause.getMessage());
        } else {
            error(message);
        }
    }

    /**
     * Complete a pending HTTP-in exchange. Returns false when this message did
     * not originate from an HTTP request or the response was already sent.
     */
    boolean respond(int statusCode, Map<String, String> headers, Object body);

    /** Persistent context scoped to this node. */
    Map<String, Object> nodeContext();

    /** Persistent context shared by all nodes of this flow. */
    Map<String, Object> flowContext();

    /** Persistent context shared by every deployed flow. */
    Map<String, Object> globalContext();

    boolean isCancelled();

    /** Schedule a delayed action. The runtime cancels pending work on redeploy. */
    void schedule(long delayMs, Runnable action);

    /** Deep copy helper that strips internal runtime state. */
    Map<String, Object> copyMessage(Map<String, Object> msg);
}
