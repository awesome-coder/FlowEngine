package dev.flowengine.nodes;

import dev.flowengine.model.FieldDefinition;
import dev.flowengine.model.FieldDefinition.FieldOption;
import dev.flowengine.model.FlowNode;
import dev.flowengine.model.NodeDefinition;
import dev.flowengine.mqtt.MqttService;
import dev.flowengine.mqtt.MqttSettings;
import dev.flowengine.runtime.NodeExecutionContext;
import dev.flowengine.runtime.NodeModule;
import org.springframework.stereotype.Component;

import java.util.Map;

@Component
public class MqttOutNode implements NodeModule {

    private static final NodeDefinition DEFINITION = NodeDefinition.builder("mqttOut", "MQTT Out")
            .category("Network")
            .color("#0D9488")
            .icon("cloud-upload")
            .badge("MQTT")
            .description("Publish msg.payload to an MQTT topic.")
            .inputs(1)
            .outputs(0)
            .keywords("mqtt", "publish", "broker", "iot", "message", "topic")
            .fields(
                    FieldDefinition.builder("broker", "Broker URL", "text")
                            .defaultValue("tcp://localhost:1883")
                            .placeholder("tcp://broker:1883")
                            .required(true)
                            .help("Supported schemes: tcp://, ssl://, ws:// and wss://.")
                            .build(),
                    FieldDefinition.builder("topic", "Topic", "text")
                            .defaultValue("flowengine/out")
                            .placeholder("Leave blank to use msg.topic")
                            .help("Supports {{msg.path}} templating.")
                            .build(),
                    FieldDefinition.select("qos", "QoS", "0",
                            FieldOption.of("0", "0 — at most once"),
                            FieldOption.of("1", "1 — at least once"),
                            FieldOption.of("2", "2 — exactly once")),
                    FieldDefinition.bool("retain", "Retain message", false),
                    FieldDefinition.builder("clientId", "Client ID", "text")
                            .defaultValue("")
                            .placeholder("Leave blank to auto-generate")
                            .help("Must be unique per broker when set explicitly.")
                            .build(),
                    FieldDefinition.text("username", "Username", ""),
                    FieldDefinition.builder("password", "Password", "password")
                            .defaultValue("")
                            .build()
            )
            .build();

    private final MqttService mqttService;

    public MqttOutNode(MqttService mqttService) {
        this.mqttService = mqttService;
    }

    @Override
    public String type() { return "mqttOut"; }

    @Override
    public NodeDefinition definition() { return DEFINITION; }

    @Override
    public void execute(NodeExecutionContext ctx, FlowNode node, Map<String, Object> msg) throws Exception {
        MqttSettings settings = MqttSettings.forOut(node);
        String topic = mqttService.publish(
                ctx.deploymentGeneration(),
                ctx.flowId(),
                ctx.nodeId(),
                settings,
                msg
        );
        ctx.status("green", "published");
        ctx.log("info", "Published to MQTT " + topic + " on " + settings.brokerUrl());
    }
}
