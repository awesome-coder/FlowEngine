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
import dev.flowengine.util.Templates;
import org.springframework.stereotype.Component;

import java.util.Map;

@Component
public class ChangeNode implements NodeModule {

    private static final NodeDefinition DEFINITION = NodeDefinition.builder("change", "Change")
            .category("Function")
            .color("#8B5CF6")
            .icon("sliders-horizontal")
            .description("Set, change or delete properties on a message.")
            .inputs(1)
            .outputs(1)
            .keywords("set", "delete", "replace", "property")
            .fields(
                    FieldDefinition.select("action", "Action", "set",
                            FieldOption.of("set", "Set property"),
                            FieldOption.of("change", "Search and replace"),
                            FieldOption.of("delete", "Delete property")),
                    FieldDefinition.builder("property", "Property", "text")
                            .defaultValue("payload")
                            .placeholder("payload, data.status, items[0].name")
                            .required(true)
                            .build(),
                    FieldDefinition.builder("value", "To value", "text")
                            .defaultValue("")
                            .help("Supports {{msg.path}} interpolation. JSON values can be used with the JSON type.")
                            .build(),
                    FieldDefinition.select("valueType", "Value type", "string",
                            FieldOption.of("string", "String"),
                            FieldOption.of("number", "Number"),
                            FieldOption.of("boolean", "Boolean"),
                            FieldOption.of("json", "JSON")),
                    FieldDefinition.builder("search", "Search for", "text")
                            .defaultValue("")
                            .help("Only used by search and replace.")
                            .build(),
                    FieldDefinition.bool("ignoreCase", "Ignore case", false)
            )
            .build();

    private final ObjectMapper mapper;

    public ChangeNode(ObjectMapper mapper) {
        this.mapper = mapper;
    }

    @Override
    public String type() { return "change"; }

    @Override
    public NodeDefinition definition() { return DEFINITION; }

    @Override
    public void execute(NodeExecutionContext ctx, FlowNode node, Map<String, Object> msg) throws Exception {
        Map<String, Object> out = ctx.copyMessage(msg);
        String action = NodeConfig.string(node, "action", "set");
        String property = NodeConfig.string(node, "property", "payload");
        switch (action) {
            case "delete" -> PropertyPath.delete(out, property);
            case "change" -> {
                Object current = PropertyPath.get(out, property);
                if (current != null) {
                    String search = NodeConfig.string(node, "search", "");
                    String replacement = String.valueOf(resolveValue(node, out, mapper));
                    String value = String.valueOf(current);
                    if (NodeConfig.bool(node, "ignoreCase", false)) {
                        value = value.replaceAll("(?i)" + java.util.regex.Pattern.quote(search),
                                java.util.regex.Matcher.quoteReplacement(replacement));
                    } else {
                        value = value.replace(search, replacement);
                    }
                    PropertyPath.set(out, property, value);
                }
            }
            default -> PropertyPath.set(out, property, resolveValue(node, out, mapper));
        }
        ctx.status("green", action);
        ctx.send(out);
    }

    private Object resolveValue(FlowNode node, Map<String, Object> msg, ObjectMapper mapper) throws Exception {
        String type = NodeConfig.string(node, "valueType", "string");
        String raw = Templates.render(NodeConfig.string(node, "value", ""), msg);
        return switch (type) {
            case "number" -> raw.contains(".") ? Double.parseDouble(raw.trim()) : Long.parseLong(raw.trim());
            case "boolean" -> "true".equalsIgnoreCase(raw.trim());
            case "json" -> raw.isBlank() ? null : mapper.readValue(raw, Object.class);
            default -> raw;
        };
    }
}
