package dev.flowengine.runtime;

import dev.flowengine.model.FlowNode;
import dev.flowengine.model.NodeDefinition;
import dev.flowengine.model.NodeStatus;

import java.util.Map;

final class RuntimeContext implements NodeExecutionContext {

    private final FlowRuntime runtime;
    private final Deployment deployment;
    private final FlowPlan plan;
    private final FlowNode node;
    private final NodeDefinition definition;
    private final FlowMessage message;
    private final int inputCount;
    private final int outputCount;

    RuntimeContext(FlowRuntime runtime, Deployment deployment, FlowPlan plan, FlowNode node,
                   NodeDefinition definition, FlowMessage message, int inputCount, int outputCount) {
        this.runtime = runtime;
        this.deployment = deployment;
        this.plan = plan;
        this.node = node;
        this.definition = definition;
        this.message = message;
        this.inputCount = inputCount;
        this.outputCount = outputCount;
    }

    FlowMessage message() {
        return message;
    }

    @Override public String flowId() { return plan.flow.getId(); }
    @Override public String nodeId() { return node.getId(); }
    @Override public String nodeName() { return node.getName() == null ? definition.name() : node.getName(); }
    @Override public int deploymentGeneration() { return (int) deployment.id; }
    @Override public int inputPort() { return message.inputPort(); }
    @Override public int inputCount() { return inputCount; }
    @Override public int outputCount() { return outputCount; }
    @Override public Map<String, Object> config() { return node.getConfig(); }

    @Override
    public void send(Map<String, Object> msg) {
        send(msg, 0);
    }

    @Override
    public void send(Map<String, Object> msg, int output) {
        if (msg == null) return;
        if (outputCount == 0) return;
        if (output < 0 || output >= outputCount) {
            throw new IllegalArgumentException("Node " + node.getId() + " has no output " + output
                    + " (configured outputs: " + outputCount + ")");
        }
        runtime.emitFrom(deployment, plan, node, message, msg, output);
    }

    @Override
    public void status(NodeStatus status) {
        runtime.events().nodeStatus(flowId(), nodeId(), status);
    }

    @Override
    public void log(String level, String message) {
        runtime.events().log(level, message, flowId(), nodeId());
    }

    @Override
    public void emitDebug(String level, Object data, String format) {
        runtime.events().debug(flowId(), nodeId(), nodeName(), level, data);
    }

    @Override
    public void error(String message) {
        runtime.events().error(flowId(), nodeId(), nodeName(), message);
        status(NodeStatus.of("red", "error"));
    }

    @Override
    public boolean respond(int statusCode, Map<String, String> headers, Object body) {
        HttpExchange exchange = message.http();
        if (exchange == null) return false;
        byte[] bytes;
        if (body instanceof byte[] raw) bytes = raw;
        else if (body == null) bytes = new byte[0];
        else bytes = runtime.serializeBody(body);
        return exchange.complete(statusCode, headers, bytes);
    }

    @Override public Map<String, Object> nodeContext() { return plan.nodeContexts.computeIfAbsent(nodeId(), ignored -> new java.util.concurrent.ConcurrentHashMap<>()); }
    @Override public Map<String, Object> flowContext() { return plan.flowContext; }
    @Override public Map<String, Object> globalContext() { return runtime.globalContext(); }

    @Override
    public boolean isCancelled() {
        return !deployment.isActive() || !runtime.isCurrent(deployment);
    }

    @Override
    public void schedule(long delayMs, Runnable action) {
        runtime.schedule(deployment, delayMs, action);
    }

    @Override
    public Map<String, Object> copyMessage(Map<String, Object> msg) {
        return runtime.copyMessage(msg);
    }
}
