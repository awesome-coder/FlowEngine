package dev.flowengine.mqtt;

import com.fasterxml.jackson.databind.ObjectMapper;
import dev.flowengine.events.RuntimeEventPublisher;
import dev.flowengine.model.NodeStatus;
import dev.flowengine.util.Templates;
import jakarta.annotation.PreDestroy;
import org.eclipse.paho.client.mqttv3.IMqttDeliveryToken;
import org.eclipse.paho.client.mqttv3.MqttCallbackExtended;
import org.eclipse.paho.client.mqttv3.MqttClient;
import org.eclipse.paho.client.mqttv3.MqttConnectOptions;
import org.eclipse.paho.client.mqttv3.MqttException;
import org.eclipse.paho.client.mqttv3.MqttMessage;
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Owns MQTT connections for the active deployment. MQTT In clients are created
 * asynchronously so an unreachable broker cannot block deployment; MQTT Out
 * clients are created on first publish. Redeploying closes all clients from the
 * previous deployment.
 */
@Service
public class MqttService {

    private static final Logger log = LoggerFactory.getLogger(MqttService.class);

    private final RuntimeEventPublisher events;
    private final ObjectMapper mapper;
    private final int connectTimeoutMs;
    private final int keepAliveSeconds;
    private final ExecutorService executor = Executors.newThreadPerTaskExecutor(
            Thread.ofVirtual().name("flowengine-mqtt-", 1).factory());
    private final ConcurrentHashMap<Long, DeploymentMqtt> deployments = new ConcurrentHashMap<>();

    public MqttService(RuntimeEventPublisher events,
                       ObjectMapper mapper,
                       @Value("${flowengine.mqtt.connect-timeout-ms:5000}") int connectTimeoutMs,
                       @Value("${flowengine.mqtt.keep-alive-seconds:60}") int keepAliveSeconds) {
        this.events = events;
        this.mapper = mapper;
        this.connectTimeoutMs = Math.max(1000, connectTimeoutMs);
        this.keepAliveSeconds = Math.max(10, keepAliveSeconds);
    }

    /**
     * Creates an empty MQTT state for the deployment and starts subscriptions.
     * The state exists even when there are no MQTT In nodes so MQTT Out nodes
     * can lazily connect on their first publish.
     */
    public void activate(long deploymentId, List<MqttInSpec> subscriptions, MqttMessageSink sink) {
        deactivate(deploymentId);
        DeploymentMqtt state = new DeploymentMqtt(deploymentId);
        deployments.put(deploymentId, state);
        for (MqttInSpec spec : subscriptions) {
            executor.submit(() -> connectSubscription(state, spec, sink));
        }
    }

    public void deactivate(long deploymentId) {
        DeploymentMqtt state = deployments.remove(deploymentId);
        if (state == null) return;
        state.active.set(false);
        for (MqttClient client : state.clients) {
            closeClient(client);
        }
        state.clients.clear();
        state.publishers.clear();
    }

    /**
     * Publish a message through the deployment's MQTT Out client. Topic
     * templating supports values from msg, and a blank configured topic falls
     * back to msg.topic.
     */
    public String publish(long deploymentId, String flowId, String nodeId,
                          MqttSettings settings, Map<String, Object> msg) throws Exception {
        DeploymentMqtt state = deployments.get(deploymentId);
        if (state == null || !state.active.get()) {
            throw new IllegalStateException("MQTT deployment is no longer active");
        }
        String configured = settings.topic() == null ? "" : settings.topic();
        String topic = configured.isBlank()
                ? stringValue(msg.get("topic"))
                : Templates.render(configured, msg).trim();
        if (topic == null || topic.isBlank()) {
            throw new IllegalArgumentException("MQTT Out requires a topic, or msg.topic must be set");
        }

        Object payload = msg.get("payload");
        byte[] bytes;
        if (payload instanceof byte[] raw) {
            bytes = raw;
        } else if (payload == null) {
            bytes = new byte[0];
        } else if (payload instanceof Map<?, ?> || payload instanceof Iterable<?>) {
            bytes = mapper.writeValueAsBytes(payload);
        } else {
            bytes = String.valueOf(payload).getBytes(StandardCharsets.UTF_8);
        }

        MqttClient client = publisher(state, flowId, nodeId, settings);
        MqttMessage message = new MqttMessage(bytes);
        message.setQos(settings.qos());
        message.setRetained(settings.retain());
        client.publish(topic, message);
        return topic;
    }

    private void connectSubscription(DeploymentMqtt state, MqttInSpec spec, MqttMessageSink sink) {
        if (!state.active.get()) return;
        MqttSettings settings = spec.settings();
        final MqttClient client;
        try {
            client = new MqttClient(settings.brokerUrl(),
                    clientId(settings, "fe-s-", state.id, spec.flowId(), spec.nodeId()),
                    new MemoryPersistence());
        } catch (MqttException e) {
            failSubscription(state, spec, "Could not create MQTT client: " + e.getMessage());
            return;
        }
        state.clients.add(client);
        if (!state.active.get()) {
            closeClient(client);
            return;
        }

        client.setTimeToWait(2_000);
        client.setCallback(new MqttCallbackExtended() {
            @Override
            public void connectComplete(boolean reconnect, String serverURI) {
                if (!state.active.get()) return;
                if (reconnect) {
                    status(spec, "yellow", "reconnecting");
                    executor.submit(() -> subscribe(state, spec, client));
                }
            }

            @Override
            public void connectionLost(Throwable cause) {
                if (!state.active.get()) return;
                status(spec, "yellow", "reconnecting");
                events.log("warn", "MQTT connection lost: " + safeMessage(cause), spec.flowId(), spec.nodeId());
            }

            @Override
            public void messageArrived(String topic, MqttMessage message) {
                if (!state.active.get()) return;
                try {
                    Map<String, Object> msg = incomingMessage(spec, topic, message, client.getClientId());
                    sink.accept(state.id, spec.flowId(), spec.nodeId(), msg);
                } catch (Exception e) {
                    events.error(spec.flowId(), spec.nodeId(), spec.nodeName(),
                            "Could not process MQTT message from " + topic + ": " + safeMessage(e));
                }
            }

            @Override
            public void deliveryComplete(IMqttDeliveryToken token) {
                // MQTT In does not publish.
            }
        });

        try {
            client.connect(connectOptions(settings));
            if (!state.active.get()) {
                closeClient(client);
                return;
            }
            subscribe(state, spec, client);
        } catch (MqttException e) {
            if (!state.active.get()) {
                closeClient(client);
                return;
            }
            failSubscription(state, spec, "Could not connect to " + settings.brokerUrl() + ": " + safeMessage(e));
            closeClient(client);
        }
    }

    private void subscribe(DeploymentMqtt state, MqttInSpec spec, MqttClient client) {
        if (!state.active.get()) return;
        try {
            client.subscribe(spec.settings().topic(), spec.settings().qos());
            status(spec, "green", "subscribed");
            events.log("info", "MQTT subscribed to " + spec.settings().topic()
                    + " on " + spec.settings().brokerUrl(), spec.flowId(), spec.nodeId());
        } catch (MqttException e) {
            failSubscription(state, spec, "Could not subscribe to " + spec.settings().topic()
                    + ": " + safeMessage(e));
            closeClient(client);
            state.clients.remove(client);
        }
    }

    private MqttClient publisher(DeploymentMqtt state, String flowId, String nodeId,
                                 MqttSettings settings) throws MqttException {
        String key = flowId + ":" + nodeId;
        synchronized (state.publishers) {
            MqttClient existing = state.publishers.get(key);
            if (existing != null && existing.isConnected()) return existing;
            if (existing != null) {
                closeClient(existing);
                state.clients.remove(existing);
                state.publishers.remove(key);
            }
            MqttClient client = new MqttClient(settings.brokerUrl(),
                    clientId(settings, "fe-p-", state.id, flowId, nodeId), new MemoryPersistence());
            state.clients.add(client);
            client.setTimeToWait(2_000);
            try {
                client.connect(connectOptions(settings));
                if (!state.active.get()) {
                    closeClient(client);
                    throw new IllegalStateException("MQTT deployment is no longer active");
                }
                state.publishers.put(key, client);
                return client;
            } catch (MqttException e) {
                closeClient(client);
                state.clients.remove(client);
                throw e;
            } catch (RuntimeException e) {
                closeClient(client);
                state.clients.remove(client);
                throw e;
            }
        }
    }

    private MqttConnectOptions connectOptions(MqttSettings settings) {
        MqttConnectOptions options = new MqttConnectOptions();
        options.setCleanSession(settings.cleanSession());
        options.setAutomaticReconnect(true);
        options.setConnectionTimeout(Math.max(1, connectTimeoutMs / 1000));
        options.setKeepAliveInterval(keepAliveSeconds);
        options.setMaxInflight(100);
        if (settings.username() != null) options.setUserName(settings.username());
        if (settings.password() != null) options.setPassword(settings.password().toCharArray());
        return options;
    }

    private Map<String, Object> incomingMessage(MqttInSpec spec, String topic, MqttMessage message,
                                                String clientId) {
        String text = new String(message.getPayload(), StandardCharsets.UTF_8);
        Object payload = text;
        if (spec.settings().parseJson() && !text.isBlank()) {
            try {
                payload = mapper.readValue(text, Object.class);
            } catch (Exception ignored) {
                // Non-JSON MQTT payloads are delivered as strings.
            }
        }
        Map<String, Object> msg = new java.util.LinkedHashMap<>();
        msg.put("payload", payload);
        msg.put("topic", topic);
        msg.put("qos", message.getQos());
        msg.put("retain", message.isRetained());
        Map<String, Object> mqtt = new java.util.LinkedHashMap<>();
        mqtt.put("broker", spec.settings().brokerUrl());
        mqtt.put("clientId", clientId);
        mqtt.put("topic", topic);
        msg.put("mqtt", mqtt);
        return msg;
    }

    private String clientId(MqttSettings settings, String prefix, long deploymentId, String flowId, String nodeId) {
        if (settings.clientId() != null && !settings.clientId().isBlank()) {
            return settings.clientId();
        }
        int hash = Objects.hash(flowId, nodeId);
        return prefix + deploymentId + "-" + Integer.toUnsignedString(hash, 36);
    }

    private void failSubscription(DeploymentMqtt state, MqttInSpec spec, String message) {
        if (!state.active.get()) return;
        status(spec, "red", "error");
        events.error(spec.flowId(), spec.nodeId(), spec.nodeName(), message);
        log.warn("MQTT subscription {} failed: {}", spec.nodeId(), message);
    }

    private void status(MqttInSpec spec, String fill, String text) {
        events.nodeStatus(spec.flowId(), spec.nodeId(), new NodeStatus(fill, "dot", text));
    }

    private void closeClient(MqttClient client) {
        try {
            if (client.isConnected()) client.disconnectForcibly(0, 1000);
        } catch (Exception e) {
            log.debug("MQTT disconnect failed: {}", e.getMessage());
        }
        try {
            client.close();
        } catch (Exception e) {
            log.debug("MQTT close failed: {}", e.getMessage());
        }
    }

    private String safeMessage(Throwable error) {
        if (error == null) return "unknown error";
        return error.getMessage() == null || error.getMessage().isBlank()
                ? error.getClass().getSimpleName() : error.getMessage();
    }

    private String stringValue(Object value) {
        return value == null ? "" : String.valueOf(value);
    }

    @PreDestroy
    public void shutdown() {
        for (Long deploymentId : List.copyOf(deployments.keySet())) {
            deactivate(deploymentId);
        }
        executor.shutdownNow();
    }

    private static final class DeploymentMqtt {
        final long id;
        final AtomicBoolean active = new AtomicBoolean(true);
        final List<MqttClient> clients = new CopyOnWriteArrayList<>();
        final Map<String, MqttClient> publishers = new ConcurrentHashMap<>();

        DeploymentMqtt(long id) {
            this.id = id;
        }
    }
}
