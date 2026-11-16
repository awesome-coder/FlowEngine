package dev.flowengine.mqtt;

import dev.flowengine.model.FlowNode;

/**
 * A deployed MQTT In subscription. The runtime owns the actual Paho client.
 */
public record MqttInSpec(
        String flowId,
        String flowName,
        String nodeId,
        String nodeName,
        MqttSettings settings
) {

    public static MqttInSpec from(String flowId, String flowName, FlowNode node) {
        return new MqttInSpec(
                flowId,
                flowName,
                node.getId(),
                node.getName() == null || node.getName().isBlank() ? "MQTT In" : node.getName(),
                MqttSettings.forIn(node)
        );
    }
}
