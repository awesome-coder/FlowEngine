package dev.flowengine.nodes;

import com.fasterxml.jackson.databind.ObjectMapper;
import dev.flowengine.model.FieldDefinition;
import dev.flowengine.model.FieldDefinition.FieldOption;
import dev.flowengine.model.FlowNode;
import dev.flowengine.model.NodeDefinition;
import dev.flowengine.runtime.NodeExecutionContext;
import dev.flowengine.runtime.NodeModule;
import dev.flowengine.util.NodeConfig;
import dev.flowengine.util.PropertyPath;
import org.springframework.stereotype.Component;

import java.util.Map;

@Component
public class JsonNode implements NodeModule {

    private static final NodeDefinition DEFINITION = NodeDefinition.builder("json", "JSON")
            .category("Function")
            .color("#64748B")
            .icon("braces")
            .description("Parse or stringify JSON stored in a message property.")
            .inputs(1)
            .outputs(1)
            .keywords("parse", "stringify", "serialize", "json")
            .fields(
                    FieldDefinition.select("action", "Action", "parse",
                            FieldOption.of("parse", "Parse string to object"),
                            FieldOption.of("stringify", "Stringify object to JSON")),
                    FieldDefinition.builder("property", "Property", "text")
                            .defaultValue("payload")
                            .required(true)
                            .build(),
                    FieldDefinition.bool("pretty", "Pretty print", false)
            )
            .build();

    private final ObjectMapper mapper;

    public JsonNode(ObjectMapper mapper) {
        this.mapper = mapper;
    }

    @Override
    public String type() { return "json"; }

    @Override
    public NodeDefinition definition() { return DEFINITION; }

    @Override
    public void execute(NodeExecutionContext ctx, FlowNode node, Map<String, Object> msg) throws Exception {
        String property = NodeConfig.string(node, "property", "payload");
        Object value = PropertyPath.get(msg, property);
        if ("stringify".equals(NodeConfig.string(node, "action", "parse"))) {
            Object result = NodeConfig.bool(node, "pretty", false)
                    ? mapper.writerWithDefaultPrettyPrinter().writeValueAsString(value)
                    : mapper.writeValueAsString(value);
            PropertyPath.set(msg, property, result);
        } else {
            if (value instanceof String text) {
                PropertyPath.set(msg, property, mapper.readValue(text, Object.class));
            }
        }
        ctx.status("green", "json");
        ctx.send(msg);
    }
}
