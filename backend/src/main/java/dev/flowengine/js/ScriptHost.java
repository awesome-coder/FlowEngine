package dev.flowengine.js;

import java.util.Map;

/**
 * Bridge between a JavaScript script and the running flow. Implementations
 * translate operations back into runtime events and message dispatch.
 */
public interface ScriptHost {

    String flowId();

    String nodeId();

    String nodeName();

    String nodeType();

    int outputCount();

    Map<String, Object> config();

    void send(Map<String, Object> msg, int output);

    void status(Map<String, Object> status);

    void log(String level, String message);

    Object contextGet(String scope, String key);

    void contextSet(String scope, String key, Object value);

    java.util.List<String> contextKeys(String scope);
}
