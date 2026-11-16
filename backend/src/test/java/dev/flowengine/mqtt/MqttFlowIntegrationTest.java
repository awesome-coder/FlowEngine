package dev.flowengine.mqtt;

import dev.flowengine.model.FlowEdge;
import dev.flowengine.model.FlowNode;
import dev.flowengine.model.Workspace;
import dev.flowengine.runtime.FlowRuntime;
import io.moquette.broker.Server;
import io.moquette.broker.config.FluentConfig;
import io.moquette.broker.config.IConfig;
import org.eclipse.paho.client.mqttv3.MqttCallback;
import org.eclipse.paho.client.mqttv3.MqttClient;
import org.eclipse.paho.client.mqttv3.MqttMessage;
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

@SpringBootTest(properties = {
        "flowengine.runtime.auto-deploy=false",
        "flowengine.mqtt.connect-timeout-ms=3000"
})
class MqttFlowIntegrationTest {

    private static final int MQTT_PORT = freePort();
    private static final int WS_PORT = freePort();
    private static final Path DATA_DIR = tempDir();
    private static Server broker;

    @Autowired
    private FlowRuntime runtime;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("flowengine.data-dir", DATA_DIR::toString);
    }

    @BeforeAll
    static void startBroker() throws Exception {
        IConfig config = new FluentConfig()
                .host("127.0.0.1")
                .port(MQTT_PORT)
                .websocketPort(WS_PORT)
                .dataPath(DATA_DIR.resolve("broker"))
                .disablePersistence()
                .allowAnonymous()
                .disableTelemetry()
                .build();
        broker = new Server();
        broker.startServer(config);
    }

    @AfterAll
    static void stopBroker() {
        if (broker != null) broker.stopServer();
    }

    @BeforeEach
    void clearDebug() {
        runtime.events().clearDebugHistory();
    }

    @Test
    void mqttInStartsDeployedFlow() throws Exception {
        Map<String, Object> inConfig = new LinkedHashMap<>();
        inConfig.put("broker", brokerUrl());
        inConfig.put("topic", "flowengine/e2e/#");
        inConfig.put("qos", 0);
        inConfig.put("parseJson", true);
        Map<String, Object> debugConfig = new LinkedHashMap<>();
        debugConfig.put("property", "payload");

        Workspace.Flow flow = new Workspace.Flow();
        flow.setId("flow-mqtt-in");
        flow.setName("MQTT In Flow");
        flow.setNodes(List.of(
                new FlowNode("in", "mqttIn", "MQTT In", 0, 0, inConfig),
                new FlowNode("debug", "debug", "Debug", 300, 0, debugConfig)
        ));
        flow.setEdges(List.of(new FlowEdge("e1", "in", "debug", 0, 0)));
        runtime.deploy(workspace(flow));

        MqttClient publisher = client("e2e-publisher");
        publisher.connect();
        try {
            long deadline = System.currentTimeMillis() + 8000;
            while (System.currentTimeMillis() < deadline) {
                MqttMessage message = new MqttMessage("{\"value\":42,\"source\":\"e2e\"}"
                        .getBytes(StandardCharsets.UTF_8));
                message.setQos(0);
                publisher.publish("flowengine/e2e/input", message);
                if (runtime.events().recentDebug(30).stream()
                        .anyMatch(event -> "debug".equals(event.get("nodeId")))) {
                    break;
                }
                Thread.sleep(250);
            }
        } finally {
            publisher.disconnect();
            publisher.close();
        }

        List<Map<String, Object>> events = runtime.events().recentDebug(30);
        String json = events.toString();
        assertTrue(events.stream().anyMatch(event -> "debug".equals(event.get("nodeId"))),
                "MQTT In did not start the flow: " + json);
        assertTrue(json.contains("42"), json);
    }

    @Test
    void mqttOutPublishesFromFlow() throws Exception {
        Map<String, Object> injectConfig = new LinkedHashMap<>();
        injectConfig.put("payloadType", "string");
        injectConfig.put("payload", "published from flow");
        Map<String, Object> outConfig = new LinkedHashMap<>();
        outConfig.put("broker", brokerUrl());
        outConfig.put("topic", "flowengine/e2e/output");
        outConfig.put("qos", 0);
        outConfig.put("retain", false);

        Workspace.Flow flow = new Workspace.Flow();
        flow.setId("flow-mqtt-out");
        flow.setName("MQTT Out Flow");
        flow.setNodes(List.of(
                new FlowNode("inject", "inject", "Inject", 0, 0, injectConfig),
                new FlowNode("out", "mqttOut", "MQTT Out", 300, 0, outConfig)
        ));
        flow.setEdges(List.of(new FlowEdge("e1", "inject", "out", 0, 0)));
        runtime.deploy(workspace(flow));

        CountDownLatch received = new CountDownLatch(1);
        AtomicReference<String> payload = new AtomicReference<>();
        MqttClient subscriber = client("e2e-subscriber");
        subscriber.setCallback(new MqttCallback() {
            @Override
            public void connectionLost(Throwable cause) {
            }

            @Override
            public void messageArrived(String topic, MqttMessage message) {
                payload.set(new String(message.getPayload(), StandardCharsets.UTF_8));
                received.countDown();
            }

            @Override
            public void deliveryComplete(org.eclipse.paho.client.mqttv3.IMqttDeliveryToken token) {
            }
        });
        subscriber.connect();
        try {
            subscriber.subscribe("flowengine/e2e/output", 1);
            assertTrue(runtime.trigger("flow-mqtt-out", "inject"));
            assertTrue(received.await(10, TimeUnit.SECONDS), "MQTT Out did not publish a message");
            assertEquals("published from flow", payload.get());
        } finally {
            subscriber.disconnect();
            subscriber.close();
        }
    }

    private Workspace workspace(Workspace.Flow flow) {
        Workspace workspace = new Workspace();
        workspace.setId("test-" + UUID.randomUUID());
        workspace.setName("MQTT Test");
        workspace.setActiveFlowId(flow.getId());
        workspace.setFlows(List.of(flow));
        return workspace;
    }

    private MqttClient client(String prefix) throws Exception {
        MqttClient client = new MqttClient(brokerUrl(), prefix + "-" + UUID.randomUUID(),
                new MemoryPersistence());
        client.setTimeToWait(2000);
        return client;
    }

    private String brokerUrl() {
        return "tcp://127.0.0.1:" + MQTT_PORT;
    }

    private static int freePort() {
        try (ServerSocket socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static Path tempDir() {
        try {
            return Files.createTempDirectory("flowengine-mqtt-flow-");
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
