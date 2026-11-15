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
import java.util.Objects;
import java.util.regex.Pattern;

@Component
public class SwitchNode implements NodeModule {

    private static final NodeDefinition DEFINITION = NodeDefinition.builder("switch", "Switch")
            .category("Function")
            .color("#F97316")
            .icon("git-branch")
            .description("Route a message to the true or false output based on a property.")
            .inputs(1)
            .outputs(2)
            .outputLabels("true", "false")
            .keywords("condition", "if", "route", "branch")
            .fields(
                    FieldDefinition.builder("property", "Property", "text")
                            .defaultValue("payload")
                            .placeholder("payload.status")
                            .required(true)
                            .build(),
                    FieldDefinition.select("operator", "Operator", "eq",
                            FieldOption.of("eq", "equals"),
                            FieldOption.of("neq", "not equals"),
                            FieldOption.of("gt", "greater than"),
                            FieldOption.of("gte", "greater or equal"),
                            FieldOption.of("lt", "less than"),
                            FieldOption.of("lte", "less or equal"),
                            FieldOption.of("contains", "contains"),
                            FieldOption.of("matches", "matches regex"),
                            FieldOption.of("startsWith", "starts with"),
                            FieldOption.of("endsWith", "ends with"),
                            FieldOption.of("exists", "exists"),
                            FieldOption.of("isNull", "is null"),
                            FieldOption.of("isTrue", "is true"),
                            FieldOption.of("isFalse", "is false")),
                    FieldDefinition.builder("value", "Compare to", "text")
                            .defaultValue("")
                            .help("Use JSON type for objects and arrays.")
                            .build(),
                    FieldDefinition.select("valueType", "Value type", "string",
                            FieldOption.of("string", "String"),
                            FieldOption.of("number", "Number"),
                            FieldOption.of("boolean", "Boolean"),
                            FieldOption.of("json", "JSON"))
            )
            .build();

    private final ObjectMapper mapper;

    public SwitchNode(ObjectMapper mapper) {
        this.mapper = mapper;
    }

    @Override
    public String type() { return "switch"; }

    @Override
    public NodeDefinition definition() { return DEFINITION; }

    @Override
    public void execute(NodeExecutionContext ctx, FlowNode node, Map<String, Object> msg) throws Exception {
        Object actual = PropertyPath.get(msg, NodeConfig.string(node, "property", "payload"));
        String operator = NodeConfig.string(node, "operator", "eq");
        Object expected = expectedValue(node, msg);
        boolean result = evaluate(actual, expected, operator);
        ctx.status(result ? "green" : "grey", result ? "matched" : "no match");
        ctx.send(msg, result ? 0 : 1);
    }

    private Object expectedValue(FlowNode node, Map<String, Object> msg) throws Exception {
        String type = NodeConfig.string(node, "valueType", "string");
        String raw = Templates.render(NodeConfig.string(node, "value", ""), msg);
        return switch (type) {
            case "number" -> raw.isBlank() ? null : (raw.contains(".") ? Double.parseDouble(raw) : Long.parseLong(raw));
            case "boolean" -> "true".equalsIgnoreCase(raw.trim());
            case "json" -> raw.isBlank() ? null : mapper.readValue(raw, Object.class);
            default -> raw;
        };
    }

    private boolean evaluate(Object actual, Object expected, String operator) {
        switch (operator) {
            case "exists" -> { return actual != null; }
            case "isNull" -> { return actual == null; }
            case "isTrue" -> { return Boolean.TRUE.equals(actual) || "true".equalsIgnoreCase(String.valueOf(actual)); }
            case "isFalse" -> { return Boolean.FALSE.equals(actual) || "false".equalsIgnoreCase(String.valueOf(actual)); }
            default -> { }
        }
        if (actual == null) return false;
        return switch (operator) {
            case "eq" -> equalsValue(actual, expected);
            case "neq" -> !equalsValue(actual, expected);
            case "gt" -> compare(actual, expected) > 0;
            case "gte" -> compare(actual, expected) >= 0;
            case "lt" -> compare(actual, expected) < 0;
            case "lte" -> compare(actual, expected) <= 0;
            case "contains" -> String.valueOf(actual).contains(String.valueOf(expected));
            case "matches" -> Pattern.compile(String.valueOf(expected)).matcher(String.valueOf(actual)).find();
            case "startsWith" -> String.valueOf(actual).startsWith(String.valueOf(expected));
            case "endsWith" -> String.valueOf(actual).endsWith(String.valueOf(expected));
            default -> false;
        };
    }

    private boolean equalsValue(Object actual, Object expected) {
        if (actual instanceof Number a && expected instanceof Number b) {
            return Double.compare(a.doubleValue(), b.doubleValue()) == 0;
        }
        if (actual instanceof Map<?, ?> || actual instanceof Iterable<?>) {
            try {
                return mapper.valueToTree(actual).equals(mapper.valueToTree(expected));
            } catch (Exception ignored) {
                return Objects.equals(actual, expected);
            }
        }
        return Objects.equals(String.valueOf(actual), String.valueOf(expected));
    }

    private int compare(Object actual, Object expected) {
        if (actual instanceof Number a && expected instanceof Number b) {
            return Double.compare(a.doubleValue(), b.doubleValue());
        }
        try {
            return Double.compare(Double.parseDouble(String.valueOf(actual)), Double.parseDouble(String.valueOf(expected)));
        } catch (NumberFormatException ignored) {
            return String.valueOf(actual).compareTo(String.valueOf(expected));
        }
    }
}
