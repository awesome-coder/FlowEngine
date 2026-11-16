package dev.flowengine.mqtt;

import java.util.Map;

@FunctionalInterface
public interface MqttMessageSink {

    void accept(long deploymentId, String flowId, String nodeId, Map<String, Object> msg);
}
