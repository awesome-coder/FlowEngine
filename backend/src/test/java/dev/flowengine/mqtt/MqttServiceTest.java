package dev.flowengine.mqtt;

import com.fasterxml.jackson.databind.ObjectMapper;
import dev.flowengine.events.RuntimeEventPublisher;
import dev.flowengine.model.FlowNode;
import io.moquette.broker.Server;
import io.moquette.broker.config.FluentConfig;
import io.moquette.broker.config.IConfig;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.net.ServerSocket;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MqttServiceTest {

    @Test
    void subscribesToBrokerAndDeliversJsonPayload(@TempDir Path temp) throws Exception {
        int port = freePort();
        int websocketPort = freePort();
        IConfig brokerConfig = new FluentConfig()
                .host("127.0.0.1")
                .port(port)
                .websocketPort(websocketPort)
                .dataPath(temp.resolve("broker"))
                .disablePersistence()
                .allowAnonymous()
                .disableTelemetry()
                .build();
        Server broker = new Server();
        broker.startServer(brokerConfig);

        MqttService service = null;
        try {
            RuntimeEventPublisher events = new RuntimeEventPublisher(new ObjectMapper());
            ObjectMapper mapper = new ObjectMapper();
            service = new MqttService(events, mapper, 3000, 30);

            Map<String, Object> inConfig = new LinkedHashMap<>();
            inConfig.put("broker", "tcp://127.0.0.1:" + port);
            inConfig.put("topic", "flowengine/test/#");
            inConfig.put("qos", 0);
            inConfig.put("parseJson", true);
            FlowNode inNode = new FlowNode("mqtt-in", "mqttIn", "MQTT In", 0, 0, inConfig);
            MqttInSpec spec = MqttInSpec.from("flow-mqtt", "MQTT Flow", inNode);

            CountDownLatch received = new CountDownLatch(1);
            AtomicReference<Map<String, Object>> message = new AtomicReference<>();
            service.activate(1L, List.of(spec), (deploymentId, flowId, nodeId, msg) -> {
                message.set(msg);
                received.countDown();
            });

            Map<String, Object> outConfig = new LinkedHashMap<>();
            outConfig.put("broker", "tcp://127.0.0.1:" + port);
            outConfig.put("topic", "flowengine/test/demo");
            outConfig.put("qos", 0);
            FlowNode outNode = new FlowNode("mqtt-out", "mqttOut", "MQTT Out", 0, 0, outConfig);
            MqttSettings out = MqttSettings.forOut(outNode);

            for (int attempt = 0; attempt < 20 && received.getCount() > 0; attempt++) {
                service.publish(1L, "flow-mqtt", "mqtt-out", out,
                        Map.of("payload", "{\"hello\":\"mqtt\"}"));
                received.await(300, TimeUnit.MILLISECONDS);
            }

            assertTrue(received.await(1, TimeUnit.SECONDS), "MQTT message was not delivered");
            Map<String, Object> msg = message.get();
            assertNotNull(msg);
            assertEquals("flowengine/test/demo", msg.get("topic"));
            assertEquals(0, msg.get("qos"));
            @SuppressWarnings("unchecked")
            Map<String, Object> payload = (Map<String, Object>) msg.get("payload");
            assertEquals("mqtt", payload.get("hello"));
            @SuppressWarnings("unchecked")
            Map<String, Object> mqtt = (Map<String, Object>) msg.get("mqtt");
            assertEquals("tcp://127.0.0.1:" + port, mqtt.get("broker"));
            assertNotNull(mqtt.get("clientId"));
        } finally {
            if (service != null) service.shutdown();
            broker.stopServer();
        }
    }

    @Test
    void validatesMqttConfiguration() {
        FlowNode invalidBroker = new FlowNode("n1", "mqttIn", "MQTT In", 0, 0,
                Map.of("broker", "http://localhost:1883", "topic", "test/#"));
        assertThrows(IllegalArgumentException.class, () -> MqttSettings.forIn(invalidBroker));

        FlowNode blankTopic = new FlowNode("n2", "mqttIn", "MQTT In", 0, 0,
                Map.of("broker", "tcp://localhost:1883", "topic", ""));
        assertThrows(IllegalArgumentException.class, () -> MqttSettings.forIn(blankTopic));

        FlowNode badQos = new FlowNode("n3", "mqttIn", "MQTT In", 0, 0,
                Map.of("broker", "tcp://localhost:1883", "topic", "test/#", "qos", 9));
        assertThrows(IllegalArgumentException.class, () -> MqttSettings.forIn(badQos));
    }

    private int freePort() throws Exception {
        try (ServerSocket socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        }
    }
}
