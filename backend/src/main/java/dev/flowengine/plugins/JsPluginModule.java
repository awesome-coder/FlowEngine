package dev.flowengine.plugins;

import dev.flowengine.js.JavaScriptEngine;
import dev.flowengine.js.NodeScriptHost;
import dev.flowengine.model.FlowNode;
import dev.flowengine.model.NodeDefinition;
import dev.flowengine.runtime.NodeExecutionContext;
import dev.flowengine.runtime.NodeModule;

import java.util.Map;

/**
 * A node implemented entirely in JavaScript and loaded from data/plugins.
 */
public final class JsPluginModule implements NodeModule {

    private final String type;
    private final NodeDefinition definition;
    private final String source;
    private final JavaScriptEngine engine;

    public JsPluginModule(String type, NodeDefinition definition, String source, JavaScriptEngine engine) {
        this.type = type;
        this.definition = definition;
        this.source = source;
        this.engine = engine;
    }

    @Override
    public String type() { return type; }

    @Override
    public NodeDefinition definition() { return definition; }

    @Override
    public void execute(NodeExecutionContext ctx, FlowNode node, Map<String, Object> msg) {
        NodeScriptHost host = new NodeScriptHost(ctx, node, type, definition.outputs());
        Object returned = engine.executePlugin(source, type, msg, node.getConfig(), host);
        engine.dispatchReturn(returned, host);
    }
}
