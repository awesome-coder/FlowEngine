package dev.flowengine.runtime;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.flowengine.events.RuntimeEventPublisher;
import dev.flowengine.js.ScriptExecutionException;
import dev.flowengine.model.FlowEdge;
import dev.flowengine.model.FlowNode;
import dev.flowengine.model.NodeDefinition;
import dev.flowengine.model.NodeStatus;
import dev.flowengine.model.Workspace;
import dev.flowengine.mqtt.MqttInSpec;
import dev.flowengine.mqtt.MqttService;
import dev.flowengine.mqtt.MqttSettings;
import dev.flowengine.service.NodeRegistry;
import dev.flowengine.service.WorkspaceStore;
import dev.flowengine.util.CronUtil;
import dev.flowengine.util.NodeConfig;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.support.CronExpression;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

/**
 * The heart of FlowEngine. A deployment is an immutable snapshot of the
 * workspace; messages are dispatched asynchronously between node modules, and
 * redeploying atomically retires the previous snapshot.
 */
@Service
public class FlowRuntime {

    private static final Logger log = LoggerFactory.getLogger(FlowRuntime.class);
    private static final int MAX_HOPS = 256;
    private static final TypeReference<LinkedHashMap<String, Object>> MAP_TYPE = new TypeReference<>() {
    };

    private final NodeRegistry registry;
    private final WorkspaceStore store;
    private final RuntimeEventPublisher events;
    private final MqttService mqttService;
    private final ObjectMapper mapper;
    private final long httpTimeoutMs;
    private final boolean autoDeploy;

    private final Object lock = new Object();
    private final AtomicLong deploymentSequence = new AtomicLong(1000);
    private final AtomicLong messagesProcessed = new AtomicLong();
    private final AtomicLong errors = new AtomicLong();
    private final AtomicLong deployments = new AtomicLong();
    private final Map<String, Object> globalContext = new ConcurrentHashMap<>();
    private final ExecutorService workers = Executors.newThreadPerTaskExecutor(
            Thread.ofVirtual().name("flow-worker-", 1).factory());
    private final ScheduledExecutorService scheduler = Executors.newScheduledThreadPool(2, runnable -> {
        Thread thread = new Thread(runnable, "flowengine-scheduler");
        thread.setDaemon(true);
        return thread;
    });
    private final long startedAt = System.currentTimeMillis();

    private volatile Deployment deployment;
    private volatile boolean shuttingDown;

    public FlowRuntime(NodeRegistry registry,
                       WorkspaceStore store,
                       RuntimeEventPublisher events,
                       MqttService mqttService,
                       ObjectMapper mapper,
                       @Value("${flowengine.http.request-timeout-ms:15000}") long httpTimeoutMs,
                       @Value("${flowengine.runtime.auto-deploy:true}") boolean autoDeploy) {
        this.registry = registry;
        this.store = store;
        this.events = events;
        this.mqttService = mqttService;
        this.mapper = mapper;
        this.httpTimeoutMs = httpTimeoutMs;
        this.autoDeploy = autoDeploy;
    }

    @PostConstruct
    public void initialize() {
        if (!autoDeploy) {
            log.info("Runtime auto-deploy is disabled");
            return;
        }
        try {
            Workspace workspace = store.load();
            DeployResult result = deploy(workspace);
            store.save(workspace);
            log.info("Auto-deployed workspace '{}': {} nodes, {} HTTP endpoint(s)",
                    workspace.getName(), result.nodes(), result.endpoints());
        } catch (Exception e) {
            log.warn("Workspace was not auto-deployed: {}", e.getMessage());
        }
    }

    public DeployResult deploy(Workspace workspace) {
        synchronized (lock) {
            workspace.normalize();
            Prepared prepared = prepare(workspace);
            Deployment previous = deployment;
            Deployment next = prepared.deployment();
            if (previous != null) {
                previous.active.set(false);
                cancelTimers(previous);
                mqttService.deactivate(previous.id);
            }
            deployment = next;
            deployments.incrementAndGet();
            startInjectTimers(next);
            mqttService.activate(next.id, prepared.mqttSpecs(), this::deliverMqtt);
            if (previous != null) {
                events.runtime("deploying", "Redeployed " + next.flows.size() + " flow(s)",
                        Map.of("deploymentId", next.id, "nodes", next.nodeCount));
            }
            DeployResult result = new DeployResult(next.id, next.deployedAt, next.flows.size(), next.nodeCount,
                    next.routes.size(), next.warnings, prepared.endpoints());
            events.runtime("deployed", "Runtime is live with " + next.nodeCount + " node(s)",
                    Map.of("deploymentId", next.id, "flows", next.flows.size(), "endpoints", next.routes.size(),
                            "warnings", next.warnings));
            return result;
        }
    }

    public void stop() {
        Deployment current;
        synchronized (lock) {
            current = deployment;
            if (current == null) return;
            current.active.set(false);
            cancelTimers(current);
            deployment = null;
        }
        mqttService.deactivate(current.id);
        events.runtime("stopped", "Runtime stopped", Map.of("deploymentId", current.id));
        log.info("Runtime stopped (deployment {})", current.id);
    }

    public boolean trigger(String flowId, String nodeId) {
        Deployment current = deployment;
        if (current == null || !current.isActive()) return false;
        FlowPlan plan = current.flows.get(flowId);
        if (plan == null) return false;
        FlowNode node = plan.nodes.get(nodeId);
        if (node == null || node.isDisabled() || !"inject".equals(node.getType())) return false;
        FlowMessage message = new FlowMessage(new LinkedHashMap<>(), null, traceId(), 0, 0);
        dispatch(current, plan, node, message);
        return true;
    }

    private void deliverMqtt(long deploymentId, String flowId, String nodeId, Map<String, Object> data) {
        Deployment current = deployment;
        if (current == null || current.id != deploymentId || !current.isActive()) return;
        FlowPlan plan = current.flows.get(flowId);
        if (plan == null) return;
        FlowNode node = plan.nodes.get(nodeId);
        if (node == null || node.isDisabled()) return;
        FlowMessage message = new FlowMessage(data, null, traceId(), 0, 0);
        dispatch(current, plan, node, message);
    }

    /**
     * Entry point used by the /hook controller. The returned future completes
     * when an HTTP Response node replies, or exceptionally on timeout/error.
     */
    public CompletableFuture<HookResponse> handleHttp(String method, String path, String remoteAddress,
                                                      Map<String, String> headers,
                                                      Map<String, List<String>> query,
                                                      byte[] body, String contentType) {
        Deployment current = deployment;
        if (current == null || !current.isActive()) {
            return CompletableFuture.completedFuture(jsonResponse(503, Map.of(
                    "error", "runtime_not_deployed",
                    "message", "Deploy a flow before calling an HTTP endpoint.")));
        }
        String normalizedPath = normalizeRequestPath(path);
        HookRoute.Match match = null;
        Set<String> allowed = new LinkedHashSet<>();
        for (HookRoute route : current.routes) {
            HookRoute.Match candidate = route.match(method, normalizedPath);
            if (candidate != null) {
                match = candidate;
                break;
            }
            if (route.pattern().matcher(normalizedPath).matches()) allowed.add(route.method());
        }
        if (match == null) {
            if (!allowed.isEmpty()) {
                Map<String, String> responseHeaders = jsonHeaders();
                responseHeaders.put("allow", String.join(", ", allowed));
                return CompletableFuture.completedFuture(jsonResponse(405, Map.of(
                        "error", "method_not_allowed",
                        "message", "Allowed methods: " + String.join(", ", allowed)), responseHeaders));
            }
            return CompletableFuture.completedFuture(jsonResponse(404, Map.of(
                    "error", "route_not_found",
                    "message", "No HTTP In node is deployed at " + normalizedPath,
                    "hint", "HTTP In paths are mounted under /hook")));
        }

        FlowPlan plan = current.flows.get(match.route().flowId());
        if (plan == null) {
            return CompletableFuture.completedFuture(jsonResponse(404, Map.of(
                    "error", "flow_not_found", "message", "The matched flow no longer exists")));
        }
        FlowNode node = plan.nodes.get(match.route().nodeId());
        if (node == null || node.isDisabled()) {
            return CompletableFuture.completedFuture(jsonResponse(503, Map.of(
                    "error", "endpoint_disabled", "message", "The HTTP In node is disabled")));
        }

        HttpExchange exchange = new HttpExchange(method, normalizedPath);
        Map<String, Object> msg = buildHttpMessage(method, normalizedPath, remoteAddress, headers, query,
                match.params(), body, contentType);
        FlowMessage message = new FlowMessage(msg, exchange, traceId(), 0, 0);
        try {
            dispatch(current, plan, node, message);
        } catch (Exception e) {
            exchange.complete(500, jsonHeaders(), toJson(Map.of(
                    "error", "dispatch_failed", "message", e.getMessage())));
        }
        return exchange.response().orTimeout(httpTimeoutMs, TimeUnit.MILLISECONDS);
    }

    public RuntimeSnapshot snapshot() {
        Deployment current = deployment;
        boolean deployed = current != null && current.isActive();
        List<EndpointInfo> endpoints = deployed ? endpointList(current) : List.of();
        return new RuntimeSnapshot(deployed,
                deployed ? current.id : 0,
                deployed ? current.flows.size() : 0,
                deployed ? current.nodeCount : 0,
                endpoints.size(),
                deployed ? current.deployedAt : 0,
                System.currentTimeMillis() - startedAt,
                messagesProcessed.get(),
                errors.get(),
                (int) deployments.get(),
                events.connectedClients(),
                endpoints,
                deployed ? current.warnings : List.of());
    }

    public List<EndpointInfo> endpoints() {
        Deployment current = deployment;
        return current == null ? List.of() : endpointList(current);
    }

    public long httpTimeoutMs() {
        return httpTimeoutMs;
    }

    public RuntimeEventPublisher events() {
        return events;
    }

    Map<String, Object> globalContext() {
        return globalContext;
    }

    boolean isCurrent(Deployment candidate) {
        return deployment == candidate && candidate.isActive() && !shuttingDown;
    }

    void emitFrom(Deployment current, FlowPlan plan, FlowNode source, FlowMessage message,
                  Map<String, Object> data, int output) {
        if (!isCurrent(current)) return;
        List<FlowEdge> edges = plan.edgesFrom(source.getId(), output);
        if (edges.isEmpty()) return;
        if (message.hops() >= MAX_HOPS) {
            errors.incrementAndGet();
            events.error(plan.flow.getId(), source.getId(), source.getName(),
                    "Message dropped after " + MAX_HOPS + " hops. Check for a cycle in the flow.");
            return;
        }
        for (FlowEdge edge : edges) {
            FlowNode target = plan.nodes.get(edge.getTarget());
            if (target == null) continue;
            Map<String, Object> copy = copyMessage(data);
            FlowMessage next = new FlowMessage(copy, message.http(), message.traceId(),
                    message.hops() + 1, edge.getTargetPort());
            dispatch(current, plan, target, next);
        }
    }

    void schedule(Deployment current, long delayMs, Runnable action) {
        if (!isCurrent(current)) return;
        try {
            ScheduledFuture<?> future = scheduler.schedule(() -> {
                if (!isCurrent(current)) return;
                try {
                    action.run();
                } catch (Exception e) {
                    errors.incrementAndGet();
                    events.error(null, null, "scheduler", "Scheduled action failed: " + describe(e));
                }
            }, Math.max(0, delayMs), TimeUnit.MILLISECONDS);
            current.timers.add(future);
        } catch (RuntimeException e) {
            if (!shuttingDown) log.debug("Could not schedule delayed action", e);
        }
    }

    byte[] serializeBody(Object body) {
        try {
            return mapper.writeValueAsBytes(body);
        } catch (Exception e) {
            return String.valueOf(body).getBytes(StandardCharsets.UTF_8);
        }
    }

    Map<String, Object> copyMessage(Map<String, Object> msg) {
        if (msg == null) return new LinkedHashMap<>();
        try {
            return mapper.convertValue(msg, MAP_TYPE);
        } catch (Exception e) {
            return new LinkedHashMap<>(msg);
        }
    }

    private void dispatch(Deployment current, FlowPlan plan, FlowNode node, FlowMessage message) {
        if (!isCurrent(current)) return;
        workers.submit(() -> executeNode(current, plan, node, message));
    }

    private void executeNode(Deployment current, FlowPlan plan, FlowNode node, FlowMessage message) {
        if (!isCurrent(current) || node.isDisabled()) return;
        NodeModule module = registry.find(node.getType());
        if (module == null) {
            fail(current, plan, node, message, "Unknown node type: " + node.getType());
            return;
        }
        NodeDefinition definition = module.definition();
        int inputCount = effectiveInputs(node, definition);
        int outputCount = effectiveOutputs(node, definition);
        RuntimeContext ctx = new RuntimeContext(this, current, plan, node, definition, message, inputCount, outputCount);
        long started = System.nanoTime();
        events.nodeActivity(plan.flow.getId(), node.getId(), "active", -1);
        try {
            module.execute(ctx, node, message.data());
            messagesProcessed.incrementAndGet();
            long elapsed = (System.nanoTime() - started) / 1_000_000;
            events.nodeActivity(plan.flow.getId(), node.getId(), "success", elapsed);
        } catch (Exception e) {
            errors.incrementAndGet();
            long elapsed = (System.nanoTime() - started) / 1_000_000;
            events.nodeActivity(plan.flow.getId(), node.getId(), "error", elapsed);
            String detail = describe(e);
            events.error(plan.flow.getId(), node.getId(), node.getName(), detail);
            ctx.status(NodeStatus.of("red", "error"));
            if (message.http() != null && !message.http().response().isDone()) {
                message.http().complete(500, jsonHeaders(), toJson(Map.of(
                        "error", "node_error",
                        "message", detail,
                        "node", node.getName() == null ? node.getId() : node.getName())));
            }
            log.warn("Node {} ({}) failed: {}", node.getName(), node.getType(), detail, e);
        }
    }

    private void fail(Deployment current, FlowPlan plan, FlowNode node, FlowMessage message, String detail) {
        errors.incrementAndGet();
        events.error(plan.flow.getId(), node.getId(), node.getName(), detail);
        events.nodeActivity(plan.flow.getId(), node.getId(), "error", 0);
        if (message.http() != null && !message.http().response().isDone()) {
            message.http().complete(500, jsonHeaders(), toJson(Map.of("error", "node_error", "message", detail)));
        }
    }

    private void startInjectTimers(Deployment current) {
        for (FlowPlan plan : current.flows.values()) {
            for (FlowNode node : plan.nodes.values()) {
                if (!"inject".equals(node.getType()) || node.isDisabled()) continue;
                boolean once = NodeConfig.bool(node, "once", false);
                String scheduleType = NodeConfig.string(node, "scheduleType", "interval");
                if ("cron".equals(scheduleType)) {
                    try {
                        CronExpression expression = CronUtil.parse(NodeConfig.string(node, "cron", ""));
                        if (once) {
                            current.timers.add(scheduler.schedule(
                                    () -> fireScheduled(current, plan, node), 250, TimeUnit.MILLISECONDS));
                        }
                        scheduleCron(current, plan, node, expression);
                    } catch (IllegalArgumentException e) {
                        errors.incrementAndGet();
                        events.error(plan.flow.getId(), node.getId(), node.getName(), e.getMessage());
                    }
                    continue;
                }
                long repeatSeconds = Math.max(0, NodeConfig.longValue(node, "repeat", 0));
                if (repeatSeconds > 0) {
                    long period = repeatSeconds * 1000;
                    long initial = once ? 250 : period;
                    ScheduledFuture<?> timer = scheduler.scheduleAtFixedRate(
                            () -> fireScheduled(current, plan, node), initial, period, TimeUnit.MILLISECONDS);
                    current.timers.add(timer);
                } else if (once) {
                    current.timers.add(scheduler.schedule(
                            () -> fireScheduled(current, plan, node), 250, TimeUnit.MILLISECONDS));
                }
            }
        }
    }

    private void scheduleCron(Deployment current, FlowPlan plan, FlowNode node, CronExpression expression) {
        if (!isCurrent(current)) return;
        ZonedDateTime now = ZonedDateTime.now();
        ZonedDateTime next = expression.next(now);
        if (next == null) return;
        long delay = Math.max(1, Duration.between(now, next).toMillis());
        current.timers.removeIf(ScheduledFuture::isDone);
        ScheduledFuture<?> timer = scheduler.schedule(() -> {
            if (!isCurrent(current)) return;
            fireScheduled(current, plan, node);
            scheduleCron(current, plan, node, expression);
        }, delay, TimeUnit.MILLISECONDS);
        current.timers.add(timer);
    }

    private void fireScheduled(Deployment current, FlowPlan plan, FlowNode node) {
        if (!isCurrent(current)) return;
        try {
            FlowMessage message = new FlowMessage(new LinkedHashMap<>(), null, traceId(), 0, 0);
            dispatch(current, plan, node, message);
        } catch (Exception e) {
            if (!shuttingDown) log.debug("Scheduled inject failed", e);
        }
    }

    private int effectiveInputs(FlowNode node, NodeDefinition definition) {
        int count = node.getInputCount() == null ? definition.inputs() : node.getInputCount();
        return Math.max(0, Math.min(count, definition.maxInputs()));
    }

    private int effectiveOutputs(FlowNode node, NodeDefinition definition) {
        int count = node.getOutputCount() == null ? definition.outputs() : node.getOutputCount();
        return Math.max(0, Math.min(count, definition.maxOutputs()));
    }

    private int validatedInputs(FlowNode node, NodeDefinition definition, String flowName,
                                String nodeName, List<String> errors) {
        int count = node.getInputCount() == null ? definition.inputs() : node.getInputCount();
        if (count < 0 || count > definition.maxInputs()) {
            errors.add(flowName + " / " + nodeName + ": inputs must be between 0 and "
                    + definition.maxInputs() + " (got " + count + ")");
        }
        return Math.max(0, Math.min(count, definition.maxInputs()));
    }

    private int validatedOutputs(FlowNode node, NodeDefinition definition, String flowName,
                                 String nodeName, List<String> errors) {
        int count = node.getOutputCount() == null ? definition.outputs() : node.getOutputCount();
        if (count < 0 || count > definition.maxOutputs()) {
            errors.add(flowName + " / " + nodeName + ": outputs must be between 0 and "
                    + definition.maxOutputs() + " (got " + count + ")");
        }
        return Math.max(0, Math.min(count, definition.maxOutputs()));
    }

    private Prepared prepare(Workspace workspace) {
        List<String> errors = new ArrayList<>();
        List<String> warnings = new ArrayList<>(registry.warnings());
        Map<String, FlowPlan> plans = new LinkedHashMap<>();
        List<HookRoute> routes = new ArrayList<>();
        List<EndpointInfo> endpoints = new ArrayList<>();
        List<MqttInSpec> mqttSpecs = new ArrayList<>();
        Map<String, String> routeKeys = new LinkedHashMap<>();
        int nodeCount = 0;

        if (workspace.getFlows().isEmpty()) {
            errors.add("Workspace must contain at least one flow");
        }

        for (Workspace.Flow flow : workspace.getFlows()) {
            if (plans.containsKey(flow.getId())) {
                errors.add("Duplicate flow id '" + flow.getId() + "'");
                continue;
            }
            FlowPlan plan = new FlowPlan(flow);
            Set<String> nodeIds = new LinkedHashSet<>();
            for (FlowNode node : flow.getNodes()) {
                if (node.getId() == null || node.getId().isBlank()) {
                    errors.add(flow.getName() + ": a node is missing its id");
                    continue;
                }
                if (!nodeIds.add(node.getId())) {
                    errors.add(flow.getName() + ": duplicate node id '" + node.getId() + "'");
                    continue;
                }
                if (node.getType() == null || registry.find(node.getType()) == null) {
                    errors.add(flow.getName() + " / " + node.getId() + ": unknown node type '" + node.getType() + "'");
                    continue;
                }
                registry.applyDefaults(node);
                NodeModule module = registry.find(node.getType());
                NodeDefinition definition = module.definition();
                validatedInputs(node, definition, flow.getName(), node.getName(), errors);
                validatedOutputs(node, definition, flow.getName(), node.getName(), errors);
                nodeCount++;
                if (!node.isDisabled() && "mqttIn".equals(node.getType())) {
                    try {
                        mqttSpecs.add(MqttInSpec.from(flow.getId(), flow.getName(), node));
                    } catch (IllegalArgumentException e) {
                        errors.add(flow.getName() + " / " + node.getName() + ": " + e.getMessage());
                    }
                }
                if (!node.isDisabled() && "inject".equals(node.getType())
                        && "cron".equals(NodeConfig.string(node, "scheduleType", "interval"))) {
                    try {
                        CronUtil.parse(NodeConfig.string(node, "cron", ""));
                    } catch (IllegalArgumentException e) {
                        errors.add(flow.getName() + " / " + node.getName() + ": " + e.getMessage());
                    }
                }
                if (!node.isDisabled() && "mqttOut".equals(node.getType())) {
                    try {
                        MqttSettings.forOut(node);
                    } catch (IllegalArgumentException e) {
                        errors.add(flow.getName() + " / " + node.getName() + ": " + e.getMessage());
                    }
                }
                if ("httpIn".equals(node.getType()) && !node.isDisabled()) {
                    String method = NodeConfig.string(node, "method", "GET").toUpperCase();
                    String path = HookRoute.normalize(NodeConfig.string(node, "path", "/"));
                    String key = method + " " + path;
                    if (routeKeys.containsKey(key)) {
                        errors.add(flow.getName() + ": duplicate HTTP route " + key);
                    } else {
                        routeKeys.put(key, node.getId());
                        HookRoute route = HookRoute.create(method, path, flow.getId(), node.getId());
                        routes.add(route);
                        endpoints.add(new EndpointInfo(method, route.path(),
                                "/hook" + ("/".equals(route.path()) ? "/" : route.path()),
                                flow.getId(), flow.getName(), node.getId(), node.getName()));
                    }
                }
            }
            for (FlowEdge edge : flow.getEdges()) {
                FlowNode source = plan.nodes.get(edge.getSource());
                FlowNode target = plan.nodes.get(edge.getTarget());
                if (source == null || target == null) {
                    errors.add(flow.getName() + ": edge " + edge.getId() + " references a missing node");
                    continue;
                }
                NodeModule sourceModule = registry.find(source.getType());
                NodeModule targetModule = registry.find(target.getType());
                if (sourceModule == null || targetModule == null) {
                    continue;
                }
                NodeDefinition sourceDef = sourceModule.definition();
                NodeDefinition targetDef = targetModule.definition();
                int sourceOutputs = effectiveOutputs(source, sourceDef);
                int targetInputs = effectiveInputs(target, targetDef);
                if (edge.getSourcePort() < 0 || edge.getSourcePort() >= sourceOutputs) {
                    errors.add(flow.getName() + ": " + source.getName() + " has no output " + edge.getSourcePort()
                            + " (configured: " + sourceOutputs + ")");
                }
                if (edge.getTargetPort() < 0 || edge.getTargetPort() >= targetInputs) {
                    errors.add(flow.getName() + ": " + target.getName() + " has no input " + edge.getTargetPort()
                            + " (configured: " + targetInputs + ")");
                }
            }
            plans.put(flow.getId(), plan);
        }

        if (!errors.isEmpty()) {
            throw new DeploymentException("The workspace could not be deployed", errors);
        }
        long id = deploymentSequence.incrementAndGet();
        Deployment deployment = new Deployment(id, plans, List.copyOf(routes), nodeCount, List.copyOf(warnings));
        return new Prepared(deployment, List.copyOf(endpoints), List.copyOf(mqttSpecs));
    }

    private List<EndpointInfo> endpointList(Deployment current) {
        List<EndpointInfo> result = new ArrayList<>();
        for (HookRoute route : current.routes) {
            FlowPlan plan = current.flows.get(route.flowId());
            if (plan == null) continue;
            FlowNode node = plan.nodes.get(route.nodeId());
            result.add(new EndpointInfo(route.method(), route.path(),
                    "/hook" + ("/".equals(route.path()) ? "/" : route.path()),
                    route.flowId(), plan.flow.getName(), route.nodeId(),
                    node == null ? route.nodeId() : node.getName()));
        }
        return result;
    }

    private Map<String, Object> buildHttpMessage(String method, String path, String remoteAddress,
                                                 Map<String, String> headers,
                                                 Map<String, List<String>> query,
                                                 Map<String, String> params,
                                                 byte[] body, String contentType) {
        Object payload = null;
        if (body != null && body.length > 0) {
            String text = new String(body, StandardCharsets.UTF_8);
            String lower = contentType == null ? "" : contentType.toLowerCase();
            if (lower.contains("application/json")) {
                try {
                    payload = mapper.readValue(text, Object.class);
                } catch (Exception e) {
                    payload = text;
                }
            } else if (lower.contains("application/x-www-form-urlencoded")) {
                payload = parseForm(text);
            } else {
                payload = text;
            }
        }
        Map<String, Object> queryFlat = new LinkedHashMap<>();
        query.forEach((key, values) -> queryFlat.put(key, values.size() == 1 ? values.getFirst() : values));
        Map<String, Object> decodedParams = new LinkedHashMap<>();
        params.forEach((key, value) -> decodedParams.put(key, decode(value)));

        Map<String, Object> req = new LinkedHashMap<>();
        req.put("method", method);
        req.put("path", path);
        req.put("remoteAddress", remoteAddress);
        req.put("headers", headers);
        req.put("query", queryFlat);
        req.put("params", decodedParams);

        Map<String, Object> msg = new LinkedHashMap<>();
        msg.put("payload", payload);
        msg.put("req", req);
        msg.put("query", queryFlat);
        msg.put("params", decodedParams);
        return msg;
    }

    private Map<String, Object> parseForm(String body) {
        Map<String, Object> result = new LinkedHashMap<>();
        for (String pair : body.split("&")) {
            if (pair.isBlank()) continue;
            int eq = pair.indexOf('=');
            String key = decode(eq >= 0 ? pair.substring(0, eq) : pair);
            String value = decode(eq >= 0 ? pair.substring(eq + 1) : "");
            result.put(key, value);
        }
        return result;
    }

    private String decode(String value) {
        try {
            return URLDecoder.decode(value, StandardCharsets.UTF_8);
        } catch (Exception e) {
            return value;
        }
    }

    private String normalizeRequestPath(String path) {
        if (path == null || path.isBlank()) return "/";
        String normalized = path;
        int query = normalized.indexOf('?');
        if (query >= 0) normalized = normalized.substring(0, query);
        if (!normalized.startsWith("/")) normalized = "/" + normalized;
        while (normalized.length() > 1 && normalized.endsWith("/")) {
            normalized = normalized.substring(0, normalized.length() - 1);
        }
        return normalized;
    }

    private void cancelTimers(Deployment deployment) {
        deployment.timers.forEach(timer -> timer.cancel(false));
        deployment.timers.clear();
    }

    private String describe(Throwable error) {
        if (error instanceof ScriptExecutionException script) {
            String location = script.scriptName() + (script.line() > 0 ? ":" + script.line() : "");
            return script.getMessage() + " (" + location + ")";
        }
        String message = error.getMessage();
        return message == null || message.isBlank() ? error.getClass().getSimpleName() : message;
    }

    private String traceId() {
        return UUID.randomUUID().toString().substring(0, 8);
    }

    private Map<String, String> jsonHeaders() {
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("content-type", "application/json; charset=utf-8");
        return headers;
    }

    private byte[] toJson(Object value) {
        try {
            return mapper.writeValueAsBytes(value);
        } catch (Exception e) {
            return "{\"error\":\"serialization_failed\"}".getBytes(StandardCharsets.UTF_8);
        }
    }

    private HookResponse jsonResponse(int status, Map<String, Object> body) {
        return jsonResponse(status, body, jsonHeaders());
    }

    private HookResponse jsonResponse(int status, Map<String, Object> body, Map<String, String> headers) {
        return new HookResponse(status, headers, toJson(body));
    }

    @PreDestroy
    public void shutdown() {
        shuttingDown = true;
        stop();
        workers.shutdownNow();
        scheduler.shutdownNow();
    }

    private record Prepared(Deployment deployment, List<EndpointInfo> endpoints, List<MqttInSpec> mqttSpecs) {
    }
}
