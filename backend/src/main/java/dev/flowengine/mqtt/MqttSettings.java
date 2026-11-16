package dev.flowengine.mqtt;

import dev.flowengine.model.FlowNode;
import dev.flowengine.util.NodeConfig;

import java.net.URI;
import java.util.Locale;

/**
 * MQTT connection settings parsed from a node configuration. The same broker
 * fields are used by MQTT In and MQTT Out, so a flow can subscribe and publish
 * without a separate broker configuration node.
 */
public record MqttSettings(
        String brokerUrl,
        String clientId,
        String topic,
        String username,
        String password,
        int qos,
        boolean retain,
        boolean cleanSession,
        boolean parseJson
) {

    public static MqttSettings forIn(FlowNode node) {
        return parse(node, true);
    }

    public static MqttSettings forOut(FlowNode node) {
        return parse(node, false);
    }

    private static MqttSettings parse(FlowNode node, boolean subscriber) {
        String broker = NodeConfig.string(node, "broker", "tcp://localhost:1883").trim();
        validateBroker(broker);
        String clientId = NodeConfig.string(node, "clientId", "").trim();
        String topic = NodeConfig.string(node, "topic", subscriber ? "flowengine/#" : "flowengine/out").trim();
        if (subscriber && topic.isBlank()) {
            throw new IllegalArgumentException("MQTT In requires a topic filter");
        }
        int qos = NodeConfig.integer(node, "qos", 0);
        if (qos < 0 || qos > 2) {
            throw new IllegalArgumentException("MQTT QoS must be 0, 1 or 2");
        }
        return new MqttSettings(
                broker,
                clientId.isBlank() ? null : clientId,
                topic,
                blankToNull(NodeConfig.string(node, "username", "")),
                blankToNull(NodeConfig.string(node, "password", "")),
                qos,
                NodeConfig.bool(node, "retain", false),
                NodeConfig.bool(node, "cleanSession", true),
                NodeConfig.bool(node, "parseJson", true)
        );
    }

    public static void validateBroker(String broker) {
        if (broker == null || broker.isBlank()) {
            throw new IllegalArgumentException("MQTT broker URL is required");
        }
        try {
            URI uri = URI.create(broker);
            String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
            if (!scheme.equals("tcp") && !scheme.equals("ssl")
                    && !scheme.equals("ws") && !scheme.equals("wss")) {
                throw new IllegalArgumentException(
                        "MQTT broker must use tcp://, ssl://, ws:// or wss:// (got " + broker + ")");
            }
            if (uri.getHost() == null || uri.getHost().isBlank()) {
                throw new IllegalArgumentException("MQTT broker URL has no host: " + broker);
            }
        } catch (IllegalArgumentException e) {
            if (e.getMessage() != null && e.getMessage().startsWith("MQTT broker")) throw e;
            throw new IllegalArgumentException("Invalid MQTT broker URL: " + broker, e);
        }
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }
}
