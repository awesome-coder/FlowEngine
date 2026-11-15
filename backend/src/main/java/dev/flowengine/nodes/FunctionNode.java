package dev.flowengine.nodes;

import dev.flowengine.js.JavaScriptEngine;
import dev.flowengine.js.ScriptHost;
import dev.flowengine.model.FieldDefinition;
import dev.flowengine.model.FlowNode;
import dev.flowengine.model.NodeDefinition;
import dev.flowengine.runtime.NodeExecutionContext;
import dev.flowengine.runtime.NodeModule;
import dev.flowengine.util.NodeConfig;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Component
public class FunctionNode implements NodeModule {

    public static final String DEFAULT_CODE = """
            // msg is a plain JavaScript object.
            // Return a message, or use node.send(msg) for fan-out.
            const name = typeof msg.payload === "string" ? msg.payload : "world";
            msg.topic = "greeting";
            msg.payload = {
              message: `Hello, ${name}!`,
              processedAt: new Date().toISOString(),
              engine: "FlowEngine"
            };
            node.status({ fill: "green", shape: "dot", text: "enriched" });
            return msg;""";

    private static final NodeDefinition DEFINITION = NodeDefinition.builder("function", "Function")
            .category("Function")
            .color("#8B5CF6")
            .icon("code2")
            .badge("JS")
            .description("Transform messages with JavaScript running inside the Java runtime.")
            .inputs(1)
            .outputs(1)
            .outputLabels("out")
            .keywords("javascript", "script", "code", "transform")
            .fields(
                    FieldDefinition.builder("code", "JavaScript", "code")
                            .defaultValue(DEFAULT_CODE)
                            .language("javascript")
                            .help("Globals: msg, node, context, flow, global, env, console. Return a message or call node.send().")
                            .build()
            )
            .build();

    private final JavaScriptEngine engine;

    public FunctionNode(JavaScriptEngine engine) {
        this.engine = engine;
    }

    @Override
    public String type() { return "function"; }

    @Override
    public NodeDefinition definition() { return DEFINITION; }

    @Override
    public void execute(NodeExecutionContext ctx, FlowNode node, Map<String, Object> msg) {
        String code = NodeConfig.string(node, "code", DEFAULT_CODE);
        ScriptHost host = new dev.flowengine.js.NodeScriptHost(ctx, node, "function", 1);
        Object returned = engine.executeFunction(code, msg, host);
        engine.dispatchReturn(returned, host);
    }
}
