package dev.flowengine.nodes;

import com.fasterxml.jackson.databind.ObjectMapper;
import dev.flowengine.model.FieldDefinition;
import dev.flowengine.model.FieldDefinition.FieldOption;
import dev.flowengine.model.FlowNode;
import dev.flowengine.model.NodeDefinition;
import dev.flowengine.runtime.NodeExecutionContext;
import dev.flowengine.runtime.NodeModule;
import dev.flowengine.util.NodeConfig;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.Map;

@Component
public class StaticValueNode implements NodeModule {

    private static final NodeDefinition DEFINITION = NodeDefinition.builder("staticValue", "Static Value")
            .category("Common")
            .color("#8B5CF6")
            .icon("type")
            .badge("STATIC")
            .description("Replace the incoming message payload with a configured static value.")
            .inputs(1)
            .outputs(1)
            .keywords("static", "value", "test", "debug", "input", "sample")
            .fields(
                    FieldDefinition.select("payloadType", "Value type", "string",
                            FieldOption.of("string", "String"),
                            FieldOption.of("number", "Number"),
                            FieldOption.of("boolean", "Boolean"),
                            FieldOption.of("json", "JSON")),
                    FieldDefinition.textarea("payload", "Static content", "test value", 4),
                    FieldDefinition.builder("topic", "Topic", "text")
                            .defaultValue("")
                            .placeholder("Optional msg.topic")
                            .build()
            )
            .build();

    private final ObjectMapper mapper;

    public StaticValueNode(ObjectMapper mapper) {
        this.mapper = mapper;
    }

    @Override
    public String type() { return "staticValue"; }

    @Override
    public NodeDefinition definition() { return DEFINITION; }

    @Override
    public void execute(NodeExecutionContext ctx, FlowNode node, Map<String, Object> incoming) throws Exception {
        Map<String, Object> msg = new LinkedHashMap<>();
        if (incoming != null) msg.putAll(incoming);

        String type = NodeConfig.string(node, "payloadType", "string");
        String raw = NodeConfig.string(node, "payload", "");
        Object payload = switch (type) {
            case "number" -> parseNumber(raw);
            case "boolean" -> parseBoolean(raw);
            case "json" -> mapper.readValue(raw, Object.class);
            default -> raw;
        };
        msg.put("payload", payload);
        NodeConfig.putIfNotBlank(msg, "topic", NodeConfig.string(node, "topic", ""));
        ctx.status("blue", "static value");
        ctx.send(msg);
    }

    private Number parseNumber(String value) {
        String trimmed = value.trim();
        try {
            if (trimmed.contains(".") || trimmed.contains("e") || trimmed.contains("E"))
                return Double.parseDouble(trimmed);
            return Long.parseLong(trimmed);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Static value is not a valid number: " + value, e);
        }
    }

    private Boolean parseBoolean(String value) {
        return switch (value.trim().toLowerCase()) {
            case "true" -> true;
            case "false" -> false;
            default -> throw new IllegalArgumentException("Static value must be true or false: " + value);
        };
    }
}
