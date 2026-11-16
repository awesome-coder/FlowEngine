package dev.flowengine.nodes;

import dev.flowengine.model.FieldDefinition;
import dev.flowengine.model.FieldDefinition.FieldOption;
import dev.flowengine.model.FlowNode;
import dev.flowengine.model.NodeDefinition;
import dev.flowengine.runtime.NodeExecutionContext;
import dev.flowengine.runtime.NodeModule;
import dev.flowengine.util.NodeConfig;
import org.springframework.stereotype.Component;

import java.util.Map;

@Component
public class MqttInNode implements NodeModule {

    private static final NodeDefinition DEFINITION = NodeDefinition.builder("mqttIn", "MQTT In")
            .category("Network")
            .color("#14B8A6")
            .icon("radio-tower")
            .badge("MQTT")
            .description("Subscribe to an MQTT topic. Incoming messages start this flow.")
            .inputs(0)
            .outputs(1)
            .keywords("mqtt", "subscribe", "broker", "iot", "message", "topic")
            .fields(
                    FieldDefinition.builder("broker", "Broker URL", "text")
                            .defaultValue("tcp://localhost:1883")
                            .placeholder("tcp://broker:1883")
                            .required(true)
                            .help("Supported schemes: tcp://, ssl://, ws:// and wss://.")
                            .build(),
                    FieldDefinition.builder("topic", "Topic filter", "text")
                            .defaultValue("flowengine/#")
                            .placeholder("sensors/+/temperature")
                            .required(true)
                            .help("MQTT wildcards + and # are supported.")
                            .build(),
                    FieldDefinition.select("qos", "QoS", "0",
                            FieldOption.of("0", "0 — at most once"),
                            FieldOption.of("1", "1 — at least once"),
                            FieldOption.of("2", "2 — exactly once")),
                    FieldDefinition.builder("clientId", "Client ID", "text")
                            .defaultValue("")
                            .placeholder("Leave blank to auto-generate")
                            .help("Must be unique per broker when set explicitly.")
                            .build(),
                    FieldDefinition.text("username", "Username", ""),
                    FieldDefinition.builder("password", "Password", "password")
                            .defaultValue("")
                            .build(),
                    FieldDefinition.bool("cleanSession", "Clean session", true),
                    FieldDefinition.bool("parseJson", "Parse JSON payloads", true)
            )
            .build();

    @Override
    public String type() { return "mqttIn"; }

    @Override
    public NodeDefinition definition() { return DEFINITION; }

    @Override
    public void execute(NodeExecutionContext ctx, FlowNode node, Map<String, Object> msg) {
        Map<String, Object> out = ctx.copyMessage(msg);
        if (out.get("topic") == null) {
            String topic = NodeConfig.string(node, "topic", "");
            if (!topic.isBlank()) out.put("topic", topic);
        }
        ctx.status("green", "message");
        ctx.send(out);
    }
}
