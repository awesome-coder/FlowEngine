package dev.flowengine.js;

import dev.flowengine.model.FlowNode;
import dev.flowengine.model.NodeStatus;
import dev.flowengine.runtime.NodeExecutionContext;

import java.util.List;
import java.util.Map;

/**
 * Standard JavaScript API implementation shared by function nodes and
 * JavaScript plugin nodes.
 */
public final class NodeScriptHost implements ScriptHost {

    private final NodeExecutionContext ctx;
    private final FlowNode node;
    private final String nodeType;
    private final int outputCount;

    public NodeScriptHost(NodeExecutionContext ctx, FlowNode node, String nodeType, int outputCount) {
        this.ctx = ctx;
        this.node = node;
        this.nodeType = nodeType;
        this.outputCount = outputCount;
    }

    @Override public String flowId() { return ctx.flowId(); }
    @Override public String nodeId() { return ctx.nodeId(); }
    @Override public String nodeName() { return node.getName() == null ? nodeType : node.getName(); }
    @Override public String nodeType() { return nodeType; }
    @Override public int outputCount() { return outputCount; }
    @Override public Map<String, Object> config() { return node.getConfig(); }

    @Override
    public void send(Map<String, Object> msg, int output) {
        if (outputCount == 0) return;
        if (output < 0 || output >= outputCount) {
            throw new IllegalArgumentException("Output " + output + " does not exist on this node");
        }
        ctx.send(msg, output);
    }

    @Override
    public void status(Map<String, Object> status) {
        if (status == null || status.isEmpty()) {
            ctx.status(null);
            return;
        }
        String fill = value(status, "fill", "grey");
        String shape = value(status, "shape", "dot");
        String text = value(status, "text", "");
        ctx.status(new NodeStatus(fill, shape, text));
    }

    @Override public void log(String level, String message) { ctx.log(level, message); }

    @Override
    public Object contextGet(String scope, String key) {
        if ("node".equals(scope)) return ctx.nodeContext().get(key);
        if ("flow".equals(scope)) return ctx.flowContext().get(key);
        return ctx.globalContext().get(key);
    }

    @Override
    public void contextSet(String scope, String key, Object value) {
        if ("node".equals(scope)) ctx.nodeContext().put(key, value);
        else if ("flow".equals(scope)) ctx.flowContext().put(key, value);
        else ctx.globalContext().put(key, value);
    }

    @Override
    public List<String> contextKeys(String scope) {
        if ("node".equals(scope)) return List.copyOf(ctx.nodeContext().keySet());
        if ("flow".equals(scope)) return List.copyOf(ctx.flowContext().keySet());
        return List.copyOf(ctx.globalContext().keySet());
    }

    private String value(Map<String, Object> source, String key, String fallback) {
        Object value = source.get(key);
        return value == null ? fallback : String.valueOf(value);
    }
}
