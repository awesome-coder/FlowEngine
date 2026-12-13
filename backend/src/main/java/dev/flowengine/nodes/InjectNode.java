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
public class InjectNode implements NodeModule {

    private static final NodeDefinition DEFINITION = NodeDefinition.builder("inject", "Inject")
            .category("Input")
            .color("#F59E0B")
            .icon("zap")
            .badge("IN")
            .description("Start a flow manually, on deploy, on an interval, or on a cron schedule.")
            .inputs(0)
            .outputs(1)
            .keywords("start", "trigger", "timer", "schedule", "cron")
            .fields(
                    FieldDefinition.select("payloadType", "Payload", "string",
                            FieldOption.of("string", "String"),
                            FieldOption.of("number", "Number"),
                            FieldOption.of("boolean", "Boolean"),
                            FieldOption.of("json", "JSON"),
                            FieldOption.of("timestamp", "Timestamp"),
                            FieldOption.of("none", "No payload")),
                    FieldDefinition.builder("payload", "Value", "text")
                            .defaultValue("Hello from FlowEngine")
                            .placeholder("String, number or JSON")
                            .build(),
                    FieldDefinition.builder("topic", "Topic", "text")
                            .defaultValue("")
                            .placeholder("Optional msg.topic")
                            .build(),
                    FieldDefinition.select("scheduleType", "Schedule", "interval",
                            FieldOption.of("interval", "Repeat every N seconds"),
                            FieldOption.of("cron", "Cron / calendar schedule")),
                    FieldDefinition.builder("repeat", "Repeat every (seconds)", "number")
                            .defaultValue(0)
                            .min(0d)
                            .max(86400d)
                            .help("0 disables the interval. Used when Schedule is set to interval.")
                            .build(),
                    FieldDefinition.builder("cron", "Cron schedule", "text")
                            .defaultValue("0 9 * * *")
                            .placeholder("0 9 * * 1-5")
                            .help("Use the friendly builder. Advanced syntax uses 5 fields: minute hour day month weekday.")
                            .build(),
                    FieldDefinition.bool("once", "Send once on deploy", false)
            )
            .build();

    private final ObjectMapper mapper;

    public InjectNode(ObjectMapper mapper) {
        this.mapper = mapper;
    }

    @Override
    public String type() { return "inject"; }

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
            case "boolean" -> "true".equalsIgnoreCase(raw.trim());
            case "json" -> raw.isBlank() ? null : mapper.readValue(raw, Object.class);
            case "timestamp" -> System.currentTimeMillis();
            case "none" -> null;
            default -> raw;
        };
        if (!"none".equals(type)) msg.put("payload", payload);
        NodeConfig.putIfNotBlank(msg, "topic", NodeConfig.string(node, "topic", ""));
        ctx.status("blue", "injected");
        ctx.send(msg);
    }

    private Object parseNumber(String value) {
        try {
            if (value.contains(".")) return Double.parseDouble(value.trim());
            return Long.parseLong(value.trim());
        } catch (NumberFormatException e) {
            return 0L;
        }
    }
}
