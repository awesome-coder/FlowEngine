package dev.flowengine.nodes;

import dev.flowengine.model.FieldDefinition;
import dev.flowengine.model.FieldDefinition.FieldOption;
import dev.flowengine.model.FlowNode;
import dev.flowengine.model.NodeDefinition;
import dev.flowengine.runtime.NodeExecutionContext;
import dev.flowengine.runtime.NodeModule;
import dev.flowengine.util.NodeConfig;
import dev.flowengine.util.PropertyPath;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.Map;

@Component
public class DebugNode implements NodeModule {

    private static final NodeDefinition DEFINITION = NodeDefinition.builder("debug", "Debug")
            .category("Output")
            .color("#22C55E")
            .icon("bug")
            .badge("OUT")
            .description("Inspect messages in the live debug panel and optionally pass them on.")
            .inputs(1)
            .outputs(1)
            .outputLabels("out")
            .keywords("log", "inspect", "output", "console")
            .fields(
                    FieldDefinition.builder("property", "Property", "text")
                            .defaultValue("payload")
                            .placeholder("payload, data.user, or empty for whole msg")
                            .build(),
                    FieldDefinition.select("format", "Display", "auto",
                            FieldOption.of("auto", "Auto"),
                            FieldOption.of("json", "JSON"),
                            FieldOption.of("string", "String")),
                    FieldDefinition.bool("passthrough", "Pass message through", true)
            )
            .build();

    @Override
    public String type() { return "debug"; }

    @Override
    public NodeDefinition definition() { return DEFINITION; }

    @Override
    public void execute(NodeExecutionContext ctx, FlowNode node, Map<String, Object> msg) {
        String property = NodeConfig.string(node, "property", "payload").trim();
        Object value = property.isEmpty() ? msg : PropertyPath.get(msg, property);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("property", property.isEmpty() ? "msg" : property);
        data.put("value", value);
        data.put("msg", msg);
        data.put("format", NodeConfig.string(node, "format", "auto"));
        ctx.emitDebug("info", data, NodeConfig.string(node, "format", "auto"));
        if (NodeConfig.bool(node, "passthrough", true)) ctx.send(msg);
    }
}
