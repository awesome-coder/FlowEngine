package dev.flowengine.runtime;

import dev.flowengine.model.FlowNode;

import java.util.Map;

/**
 * Public extension point for both built-in nodes and third-party Java node
 * modules. A Spring bean implementing this interface is automatically discovered
 * and exposed in the editor palette.
 */
public interface NodeModule {

    /** Unique, stable node type, e.g. {@code inject}. */
    String type();

    /** Palette metadata and the schema used to render the configuration UI. */
    dev.flowengine.model.NodeDefinition definition();

    /**
     * Execute one message. Implementations may call {@link NodeExecutionContext#send}
     * zero or more times. A message can be passed through by calling
     * {@code ctx.send(msg)}.
     */
    void execute(NodeExecutionContext ctx, FlowNode node, Map<String, Object> msg) throws Exception;
}
