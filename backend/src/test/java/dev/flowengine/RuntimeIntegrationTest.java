package dev.flowengine;

import com.fasterxml.jackson.databind.ObjectMapper;
import dev.flowengine.model.FlowEdge;
import dev.flowengine.model.FlowNode;
import dev.flowengine.model.Workspace;
import dev.flowengine.runtime.DeployResult;
import dev.flowengine.runtime.DeploymentException;
import dev.flowengine.runtime.FlowRuntime;
import dev.flowengine.runtime.HookResponse;
import dev.flowengine.service.WorkspaceStore;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "flowengine.runtime.auto-deploy=false",
        "flowengine.http.request-timeout-ms=4000"
})
@AutoConfigureMockMvc
class RuntimeIntegrationTest {

    private static final Path DATA_DIR;

    static {
        try {
            DATA_DIR = Files.createTempDirectory("flowengine-test-");
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("flowengine.data-dir", () -> DATA_DIR.toString());
    }

    @Autowired
    private WorkspaceStore store;

    @Autowired
    private FlowRuntime runtime;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper mapper;

    @BeforeEach
    void deployDefaultWorkspace() {
        runtime.events().clearDebugHistory();
        runtime.deploy(store.load());
    }

    @Test
    void defaultWorkspaceContainsThreeFlowsAndPlugins() {
        Workspace workspace = store.load();
        assertEquals(3, workspace.getFlows().size());
        DeployResult result = runtime.deploy(workspace);
        assertEquals(3, result.flows());
        assertEquals(1, result.endpoints());
        assertNotNull(runtime.snapshot());
        assertTrue(runtime.snapshot().deployed());
    }

    @Test
    void httpInFlowReturnsRenderedResponse() throws Exception {
        List<String> values = List.of("Studio");
        HookResponse response = runtime.handleHttp(
                        "GET",
                        "/hello",
                        "127.0.0.1",
                        Map.of("accept", "text/plain"),
                        Map.of("name", values),
                        new byte[0],
                        "text/plain")
                .get(6, TimeUnit.SECONDS);
        assertEquals(200, response.status());
        String body = new String(response.body(), StandardCharsets.UTF_8);
        assertTrue(body.contains("Hello from FlowEngine!"));
        assertTrue(body.contains("Name: Studio"));
    }

    @Test
    void hookControllerServesHttpInFlow() throws Exception {
        mockMvc.perform(get("/hook/hello").param("name", "Ada"))
                .andExpect(status().isOk())
                .andExpect(result -> assertTrue(result.getResponse().getContentAsString().contains("Name: Ada")));
    }

    @Test
    void functionFlowStreamsDebugMessage() throws Exception {
        assertTrue(runtime.trigger("flow-getting-started", "inject-intro"));
        awaitDebug("debug-greeting");
        List<Map<String, Object>> events = runtime.events().recentDebug(20);
        assertTrue(events.stream().anyMatch(event -> "debug".equals(event.get("type"))
                && "debug-greeting".equals(event.get("nodeId"))));
    }

    @Test
    void javaScriptPluginRunsInsideFlow() throws Exception {
        assertTrue(runtime.trigger("flow-plugin-demo", "inject-plugin"));
        awaitDebug("debug-plugin");
        String json = mapper.writeValueAsString(runtime.events().recentDebug(20));
        assertTrue(json.contains("PLUGIN POWER"), json);
    }

    @Test
    void switchChangeDelayAndTemplateNodesWorkTogether() throws Exception {
        Map<String, Object> injectConfig = new LinkedHashMap<>();
        injectConfig.put("payloadType", "json");
        injectConfig.put("payload", "{\"status\":\"ok\",\"count\":2}");

        Map<String, Object> changeConfig = new LinkedHashMap<>();
        changeConfig.put("action", "set");
        changeConfig.put("property", "payload.checked");
        changeConfig.put("value", "yes");
        changeConfig.put("valueType", "string");

        Map<String, Object> switchConfig = new LinkedHashMap<>();
        switchConfig.put("property", "payload.status");
        switchConfig.put("operator", "eq");
        switchConfig.put("value", "ok");

        Map<String, Object> delayConfig = new LinkedHashMap<>();
        delayConfig.put("delay", 80);

        Map<String, Object> debugConfig = new LinkedHashMap<>();
        debugConfig.put("property", "payload");

        Workspace.Flow flow = new Workspace.Flow();
        flow.setId("flow-builtins");
        flow.setName("Builtins");
        flow.setNodes(List.of(
                new FlowNode("i", "inject", "Inject", 0, 0, injectConfig),
                new FlowNode("c", "change", "Change", 200, 0, changeConfig),
                new FlowNode("s", "switch", "Switch", 400, 0, switchConfig),
                new FlowNode("d", "delay", "Delay", 600, 0, delayConfig),
                new FlowNode("ok", "debug", "OK Debug", 800, 0, debugConfig),
                new FlowNode("no", "debug", "No Debug", 800, 200, debugConfig)
        ));
        flow.setEdges(List.of(
                new FlowEdge("e1", "i", "c", 0, 0),
                new FlowEdge("e2", "c", "s", 0, 0),
                new FlowEdge("e3", "s", "d", 0, 0),
                new FlowEdge("e4", "d", "ok", 0, 0),
                new FlowEdge("e5", "s", "no", 1, 0)
        ));

        Workspace workspace = workspaceWith(flow);
        runtime.deploy(workspace);
        assertTrue(runtime.trigger("flow-builtins", "i"));
        awaitDebug("ok", 4000);
        List<Map<String, Object>> events = runtime.events().recentDebug(30);
        assertTrue(events.stream().anyMatch(event -> "ok".equals(event.get("nodeId"))));
        assertFalse(events.stream().anyMatch(event -> "no".equals(event.get("nodeId"))));
        String json = mapper.writeValueAsString(events);
        assertTrue(json.contains("\"checked\""), json);
        assertTrue(json.contains("yes"), json);
    }

    @Test
    void dynamicHttpPathParamsAndTemplateRender() throws Exception {
        Map<String, Object> inConfig = new LinkedHashMap<>();
        inConfig.put("method", "GET");
        inConfig.put("path", "/users/:id");

        Map<String, Object> templateConfig = new LinkedHashMap<>();
        templateConfig.put("property", "payload");
        templateConfig.put("template", "user={{req.params.id}}");

        Map<String, Object> responseConfig = new LinkedHashMap<>();
        responseConfig.put("statusCode", 200);
        responseConfig.put("property", "payload");
        responseConfig.put("headers", Map.of("content-type", "text/plain; charset=utf-8"));

        Workspace.Flow flow = new Workspace.Flow();
        flow.setId("flow-dynamic");
        flow.setName("Dynamic HTTP");
        flow.setNodes(List.of(
                new FlowNode("in", "httpIn", "User request", 0, 0, inConfig),
                new FlowNode("t", "template", "Template", 200, 0, templateConfig),
                new FlowNode("out", "httpResponse", "Reply", 400, 0, responseConfig)
        ));
        flow.setEdges(List.of(
                new FlowEdge("e1", "in", "t", 0, 0),
                new FlowEdge("e2", "t", "out", 0, 0)
        ));

        runtime.deploy(workspaceWith(flow));
        HookResponse response = runtime.handleHttp("GET", "/users/42", "127.0.0.1",
                        Map.of(), Map.of(), new byte[0], "text/plain")
                .get(6, TimeUnit.SECONDS);
        assertEquals(200, response.status());
        assertEquals("user=42", new String(response.body(), StandardCharsets.UTF_8));
    }

    @Test
    void combineFunctionInputsIntoPortOrderedArray() throws Exception {
        Map<String, Object> functionConfig = new LinkedHashMap<>();
        functionConfig.put("combineTimeout", 1000);
        functionConfig.put("code", """
                msg.payload = [msg.inputs[0].payload, msg.inputs[1].payload, msg.inputs[2].payload];
                return msg;
                """);
        FlowNode function = new FlowNode("fn-combine", "function", "Combine", 300, 0, functionConfig);
        function.setInputCount(3);

        Map<String, Object> debugConfig = new LinkedHashMap<>();
        debugConfig.put("property", "payload");

        Workspace.Flow flow = new Workspace.Flow();
        flow.setId("flow-combine");
        flow.setName("Combine Inputs");
        flow.setNodes(List.of(
                injectNode("inject-one", "One", "one"),
                injectNode("inject-two", "Two", "two"),
                injectNode("inject-three", "Three", "three"),
                function,
                new FlowNode("combined-debug", "debug", "Combined Debug", 600, 0, debugConfig)
        ));
        flow.setEdges(List.of(
                new FlowEdge("e1", "inject-one", "fn-combine", 0, 0),
                new FlowEdge("e2", "inject-two", "fn-combine", 0, 1),
                new FlowEdge("e3", "inject-three", "fn-combine", 0, 2),
                new FlowEdge("e4", "fn-combine", "combined-debug", 0, 0)
        ));

        runtime.deploy(workspaceWith(flow));
        assertTrue(runtime.trigger("flow-combine", "inject-one"));
        assertTrue(runtime.trigger("flow-combine", "inject-two"));
        Thread.sleep(250);
        assertTrue(runtime.events().recentDebug(20).stream()
                .noneMatch(event -> "combined-debug".equals(event.get("nodeId"))));
        assertTrue(runtime.trigger("flow-combine", "inject-three"));
        awaitDebug("combined-debug", 8000);
        String json = mapper.writeValueAsString(runtime.events().recentDebug(20));
        int one = json.indexOf("\"one\"");
        int two = json.indexOf("\"two\"");
        int three = json.indexOf("\"three\"");
        assertTrue(one >= 0 && two > one && three > two, json);
    }

    @Test
    void combineFunctionInputsFlushesPartialArrayOnTimeout() throws Exception {
        Map<String, Object> functionConfig = new LinkedHashMap<>();
        functionConfig.put("combineTimeout", 400);
        functionConfig.put("code", """
                msg.payload = { incomplete: msg.incomplete === true, values: msg.payload };
                return msg;
                """);
        FlowNode function = new FlowNode("fn-timeout", "function", "Timeout combine", 300, 0, functionConfig);
        function.setInputCount(3);
        Map<String, Object> debugConfig = new LinkedHashMap<>();
        debugConfig.put("property", "payload");

        Workspace.Flow flow = new Workspace.Flow();
        flow.setId("flow-combine-timeout");
        flow.setName("Combine Timeout");
        flow.setNodes(List.of(
                injectNode("inject-only", "Only", "one"),
                function,
                new FlowNode("timeout-debug", "debug", "Timeout Debug", 600, 0, debugConfig)
        ));
        flow.setEdges(List.of(
                new FlowEdge("e1", "inject-only", "fn-timeout", 0, 0),
                new FlowEdge("e2", "fn-timeout", "timeout-debug", 0, 0)
        ));

        runtime.deploy(workspaceWith(flow));
        assertTrue(runtime.trigger("flow-combine-timeout", "inject-only"));
        awaitDebug("timeout-debug", 8000);
        String json = mapper.writeValueAsString(runtime.events().recentDebug(20));
        assertTrue(json.contains("\"incomplete\":true"), json);
        assertTrue(json.contains("\"one\""), json);
        assertTrue(json.contains("null"), json);
    }

    @Test
    void customOutputCountAllowsFunctionToSendOnExtraPort() throws Exception {
        Map<String, Object> injectConfig = new LinkedHashMap<>();
        injectConfig.put("payloadType", "string");
        injectConfig.put("payload", "start");

        Map<String, Object> functionConfig = new LinkedHashMap<>();
        functionConfig.put("code", """
                node.send({ payload: "second-output" }, 1);
                return null;
                """);

        Map<String, Object> debugConfig = new LinkedHashMap<>();
        debugConfig.put("property", "payload");

        FlowNode function = new FlowNode("fn-multi", "function", "Multi output", 300, 0, functionConfig);
        function.setOutputCount(3);
        FlowNode debug = new FlowNode("debug-extra", "debug", "Extra Debug", 600, 0, debugConfig);
        debug.setInputCount(2);

        Workspace.Flow flow = new Workspace.Flow();
        flow.setId("flow-multi-output");
        flow.setName("Multi Output");
        flow.setNodes(List.of(
                new FlowNode("inject", "inject", "Inject", 0, 0, injectConfig),
                function,
                debug
        ));
        flow.setEdges(List.of(
                new FlowEdge("e1", "inject", "fn-multi", 0, 0),
                new FlowEdge("e2", "fn-multi", "debug-extra", 1, 1)
        ));

        runtime.deploy(workspaceWith(flow));
        assertTrue(runtime.trigger("flow-multi-output", "inject"));
        awaitDebug("debug-extra");
        String json = mapper.writeValueAsString(runtime.events().recentDebug(20));
        assertTrue(json.contains("second-output"), json);
    }

    @Test
    void cronInjectFiresOnSchedule() throws Exception {
        Map<String, Object> injectConfig = new LinkedHashMap<>();
        injectConfig.put("payloadType", "string");
        injectConfig.put("payload", "cron-fired");
        injectConfig.put("scheduleType", "cron");
        injectConfig.put("cron", "*/1 * * * * *");
        Map<String, Object> debugConfig = new LinkedHashMap<>();
        debugConfig.put("property", "payload");

        Workspace.Flow flow = new Workspace.Flow();
        flow.setId("flow-cron");
        flow.setName("Cron");
        flow.setNodes(List.of(
                new FlowNode("cron-inject", "inject", "Cron Inject", 0, 0, injectConfig),
                new FlowNode("cron-debug", "debug", "Cron Debug", 300, 0, debugConfig)
        ));
        flow.setEdges(List.of(new FlowEdge("e1", "cron-inject", "cron-debug", 0, 0)));

        runtime.deploy(workspaceWith(flow));
        awaitDebug("cron-debug", 6000);
        String json = mapper.writeValueAsString(runtime.events().recentDebug(20));
        assertTrue(json.contains("cron-fired"), json);
    }

    @Test
    void invalidCronFailsDeployment() {
        Map<String, Object> injectConfig = new LinkedHashMap<>();
        injectConfig.put("payloadType", "string");
        injectConfig.put("payload", "x");
        injectConfig.put("scheduleType", "cron");
        injectConfig.put("cron", "not a cron");
        Workspace.Flow flow = new Workspace.Flow();
        flow.setId("flow-invalid-cron");
        flow.setName("Invalid Cron");
        flow.setNodes(List.of(
                new FlowNode("inject", "inject", "Inject", 0, 0, injectConfig)
        ));
        flow.setEdges(List.of());

        DeploymentException error = assertThrows(DeploymentException.class,
                () -> runtime.deploy(workspaceWith(flow)));
        assertTrue(error.errors().stream().anyMatch(message -> message.contains("Cron expression")),
                error.errors().toString());
    }

    @Test
    void calculateNodeUsesStandardOperatorPrecedence() throws Exception {
        Map<String, Object> calculateConfig = new LinkedHashMap<>();
        calculateConfig.put("property", "payload");
        calculateConfig.put("decimals", -1);
        calculateConfig.put("combineTimeout", 3000);
        calculateConfig.put("inputs", List.of(
                Map.of("operator", "+"),
                Map.of("operator", "-"),
                Map.of("operator", "*")
        ));
        FlowNode calculate = new FlowNode("calculate", "calculate", "Calculate", 300, 0, calculateConfig);
        calculate.setInputCount(3);

        Map<String, Object> debugConfig = new LinkedHashMap<>();
        debugConfig.put("property", "payload");
        Workspace.Flow flow = new Workspace.Flow();
        flow.setId("flow-calculate");
        flow.setName("Calculate");
        flow.setNodes(List.of(
                injectNode("inject-a", "A", "1"),
                injectNode("inject-b", "B", "2"),
                injectNode("inject-c", "C", "3"),
                calculate,
                new FlowNode("calculate-debug", "debug", "Calculate Debug", 600, 0, debugConfig)
        ));
        flow.setEdges(List.of(
                new FlowEdge("e1", "inject-a", "calculate", 0, 0),
                new FlowEdge("e2", "inject-b", "calculate", 0, 1),
                new FlowEdge("e3", "inject-c", "calculate", 0, 2),
                new FlowEdge("e4", "calculate", "calculate-debug", 0, 0)
        ));

        runtime.deploy(workspaceWith(flow));
        assertTrue(runtime.trigger("flow-calculate", "inject-a"));
        assertTrue(runtime.trigger("flow-calculate", "inject-b"));
        assertTrue(runtime.trigger("flow-calculate", "inject-c"));
        awaitDebug("calculate-debug", 8000);
        String json = mapper.writeValueAsString(runtime.events().recentDebug(20));
        assertTrue(json.contains("\"value\":-5"), json);
    }

    @Test
    void calculateNodeAddsAllInputs() throws Exception {
        Map<String, Object> calculateConfig = new LinkedHashMap<>();
        calculateConfig.put("property", "payload");
        calculateConfig.put("combineTimeout", 3000);
        calculateConfig.put("inputs", List.of(
                Map.of("coefficient", 1, "operator", "+"),
                Map.of("coefficient", 2, "operator", "+")
        ));
        FlowNode calculate = new FlowNode("calculate-add", "calculate", "Calculate Add", 300, 0, calculateConfig);
        Map<String, Object> debugConfig = new LinkedHashMap<>();
        debugConfig.put("property", "payload");
        Workspace.Flow flow = new Workspace.Flow();
        flow.setId("flow-calculate-add");
        flow.setName("Calculate Add");
        flow.setNodes(List.of(
                injectNode("inject-add-a", "Add A", "2.5"),
                injectNode("inject-add-b", "Add B", "3.5"),
                calculate,
                new FlowNode("calculate-add-debug", "debug", "Calculate Add Debug", 600, 0, debugConfig)
        ));
        flow.setEdges(List.of(
                new FlowEdge("e1", "inject-add-a", "calculate-add", 0, 0),
                new FlowEdge("e2", "inject-add-b", "calculate-add", 0, 1),
                new FlowEdge("e3", "calculate-add", "calculate-add-debug", 0, 0)
        ));

        runtime.deploy(workspaceWith(flow));
        assertTrue(runtime.trigger("flow-calculate-add", "inject-add-a"));
        assertTrue(runtime.trigger("flow-calculate-add", "inject-add-b"));
        awaitDebug("calculate-add-debug", 8000);
        String json = mapper.writeValueAsString(runtime.events().recentDebug(20));
        assertTrue(json.contains("\"value\":9.5"), json);
    }

    @Test
    void calculateNodeSupportsAllFixedOperators() throws Exception {
        Map<String, Object> expected = new LinkedHashMap<>();
        expected.put("+", 5.0);
        expected.put("-", 1.0);
        expected.put("*", 6.0);
        expected.put("/", 1.5);
        for (Map.Entry<String, Object> entry : expected.entrySet()) {
            String operator = entry.getKey();
            Map<String, Object> config = new LinkedHashMap<>();
            config.put("combineTimeout", 3000);
            config.put("inputs", List.of(
                    Map.of("operator", "+"),
                    Map.of("operator", operator)
            ));
            FlowNode calculate = new FlowNode("calc-" + operator, "calculate", "Calculate " + operator, 300, 0, config);
            Map<String, Object> debugConfig = new LinkedHashMap<>();
            debugConfig.put("property", "payload");
            Workspace.Flow flow = new Workspace.Flow();
            flow.setId("flow-calc-" + operator);
            flow.setName("Calculate " + operator);
            flow.setNodes(List.of(
                    injectNode("calc-a-" + operator, "A", "3"),
                    injectNode("calc-b-" + operator, "B", "2"),
                    calculate,
                    new FlowNode("calc-debug-" + operator, "debug", "Calculate Debug", 600, 0, debugConfig)
            ));
            flow.setEdges(List.of(
                    new FlowEdge("e1", "calc-a-" + operator, "calc-" + operator, 0, 0),
                    new FlowEdge("e2", "calc-b-" + operator, "calc-" + operator, 0, 1),
                    new FlowEdge("e3", "calc-" + operator, "calc-debug-" + operator, 0, 0)
            ));
            runtime.deploy(workspaceWith(flow));
            assertTrue(runtime.trigger("flow-calc-" + operator, "calc-a-" + operator));
            assertTrue(runtime.trigger("flow-calc-" + operator, "calc-b-" + operator));
            awaitDebug("calc-debug-" + operator, 8000);
            @SuppressWarnings("unchecked")
            Map<String, Object> event = runtime.events().recentDebug(50).stream()
                    .filter(item -> ("calc-debug-" + operator).equals(item.get("nodeId")))
                    .findFirst()
                    .orElseThrow();
            @SuppressWarnings("unchecked")
            Map<String, Object> data = (Map<String, Object>) event.get("data");
            assertEquals(((Number) entry.getValue()).doubleValue(), ((Number) data.get("value")).doubleValue(), 0.0001, operator);
        }
    }

    @Test
    void logicNodeHonorsAndOrPrecedence() throws Exception {
        Map<String, Object> logicConfig = new LinkedHashMap<>();
        logicConfig.put("inputs", List.of(
                Map.of("operator", "AND"),
                Map.of("operator", "OR"),
                Map.of("operator", "AND")
        ));
        logicConfig.put("combineTimeout", 3000);
        FlowNode logic = new FlowNode("boolean-logic", "logic", "Logic", 300, 0, logicConfig);
        logic.setInputCount(3);

        Workspace.Flow flow = new Workspace.Flow();
        flow.setId("flow-boolean-logic");
        flow.setName("Logic");
        flow.setNodes(List.of(
                injectBooleanNode("logic-a", "A", true),
                injectBooleanNode("logic-b", "B", false),
                injectBooleanNode("logic-c", "C", true),
                logic,
                new FlowNode("boolean-logic-debug", "debug", "Logic Debug", 600, 0,
                        Map.of("property", "payload"))
        ));
        flow.setEdges(List.of(
                new FlowEdge("logic-e1", "logic-a", "boolean-logic", 0, 0),
                new FlowEdge("logic-e2", "logic-b", "boolean-logic", 0, 1),
                new FlowEdge("logic-e3", "logic-c", "boolean-logic", 0, 2),
                new FlowEdge("logic-e4", "boolean-logic", "boolean-logic-debug", 0, 0)
        ));

        runtime.deploy(workspaceWith(flow));
        assertTrue(runtime.trigger("flow-boolean-logic", "logic-a"));
        assertTrue(runtime.trigger("flow-boolean-logic", "logic-b"));
        assertTrue(runtime.trigger("flow-boolean-logic", "logic-c"));
        awaitDebug("boolean-logic-debug");
        Map<String, Object> event = runtime.events().recentDebug(20).stream()
                .filter(item -> "boolean-logic-debug".equals(item.get("nodeId")))
                .findFirst()
                .orElseThrow();
        @SuppressWarnings("unchecked")
        Map<String, Object> data = (Map<String, Object>) event.get("data");
        assertEquals(true, data.get("value"));
    }

    @Test
    void logicNodeEvaluatesXorAcrossInputs() throws Exception {
        Map<String, Object> logicConfig = new LinkedHashMap<>();
        logicConfig.put("inputs", List.of(
                Map.of("operator", "AND"),
                Map.of("operator", "XOR"),
                Map.of("operator", "XOR")
        ));
        logicConfig.put("combineTimeout", 3000);
        FlowNode logic = new FlowNode("boolean-false", "logic", "Logic", 300, 0, logicConfig);
        logic.setInputCount(3);

        Workspace.Flow flow = new Workspace.Flow();
        flow.setId("flow-boolean-false");
        flow.setName("Logic XOR");
        flow.setNodes(List.of(
                injectBooleanNode("false-a", "A", false),
                injectBooleanNode("false-b", "B", true),
                injectBooleanNode("false-c", "C", true),
                logic,
                new FlowNode("boolean-false-debug", "debug", "Logic Debug", 600, 0,
                        Map.of("property", "payload"))
        ));
        flow.setEdges(List.of(
                new FlowEdge("false-e1", "false-a", "boolean-false", 0, 0),
                new FlowEdge("false-e2", "false-b", "boolean-false", 0, 1),
                new FlowEdge("false-e3", "false-c", "boolean-false", 0, 2),
                new FlowEdge("false-e4", "boolean-false", "boolean-false-debug", 0, 0)
        ));

        runtime.deploy(workspaceWith(flow));
        assertTrue(runtime.trigger("flow-boolean-false", "false-a"));
        assertTrue(runtime.trigger("flow-boolean-false", "false-b"));
        assertTrue(runtime.trigger("flow-boolean-false", "false-c"));
        awaitDebug("boolean-false-debug");
        Map<String, Object> event = runtime.events().recentDebug(20).stream()
                .filter(item -> "boolean-false-debug".equals(item.get("nodeId")))
                .findFirst()
                .orElseThrow();
        @SuppressWarnings("unchecked")
        Map<String, Object> data = (Map<String, Object>) event.get("data");
        assertEquals(false, data.get("value"));
    }

    @Test
    void compareNodeSupportsAllSixOperatorsAndOutputsBoolean() throws Exception {
        Map<String, Boolean> expected = Map.of(
                "gt", false,
                "gte", false,
                "lt", true,
                "lte", true,
                "eq", false,
                "neq", true
        );
        int index = 0;
        for (Map.Entry<String, Boolean> entry : expected.entrySet()) {
            String operator = entry.getKey();
            String leftInjectId = "compare-left-" + index;
            String rightInjectId = "compare-right-" + index;
            String compareId = "compare-node-" + index;
            String debugId = "compare-debug-" + index;
            Map<String, Object> compareConfig = new LinkedHashMap<>();
            compareConfig.put("property", "payload");
            compareConfig.put("operator", operator);
            compareConfig.put("combineTimeout", 3000);
            Map<String, Object> debugConfig = new LinkedHashMap<>();
            debugConfig.put("property", "payload");

            Workspace.Flow flow = new Workspace.Flow();
            flow.setId("flow-compare-" + index);
            flow.setName("Compare " + operator);
            flow.setNodes(List.of(
                    injectNumberNode(leftInjectId, "Compare Left", "6"),
                    injectNumberNode(rightInjectId, "Compare Right", "8"),
                    new FlowNode(compareId, "compare", "Compare", 300, 0, compareConfig),
                    new FlowNode(debugId, "debug", "Compare Debug", 600, 0, debugConfig)
            ));
            flow.setEdges(List.of(
                    new FlowEdge("compare-edge-left-" + index, leftInjectId, compareId, 0, 0),
                    new FlowEdge("compare-edge-right-" + index, rightInjectId, compareId, 0, 1),
                    new FlowEdge("compare-edge-out-" + index, compareId, debugId, 0, 0)
            ));

            runtime.deploy(workspaceWith(flow));
            assertTrue(runtime.trigger(flow.getId(), leftInjectId));
            assertTrue(runtime.trigger(flow.getId(), rightInjectId));
            awaitDebug(debugId);
            Map<String, Object> event = runtime.events().recentDebug(20).stream()
                    .filter(item -> debugId.equals(item.get("nodeId")))
                    .findFirst()
                    .orElseThrow();
            @SuppressWarnings("unchecked")
            Map<String, Object> data = (Map<String, Object>) event.get("data");
            assertEquals(entry.getValue(), data.get("value"), operator);
            index++;
        }
    }

    @Test
    void invalidPortOverrideFailsDeployment() {
        Map<String, Object> functionConfig = new LinkedHashMap<>();
        functionConfig.put("code", "return msg;");
        FlowNode function = new FlowNode("fn", "function", "Function", 300, 0, functionConfig);
        function.setOutputCount(99);
        Workspace.Flow flow = new Workspace.Flow();
        flow.setId("flow-invalid-ports");
        flow.setName("Invalid Ports");
        flow.setNodes(List.of(
                new FlowNode("inject", "inject", "Inject", 0, 0, Map.of("payloadType", "string", "payload", "x")),
                function
        ));
        flow.setEdges(List.of(new FlowEdge("e1", "inject", "fn", 0, 0)));

        DeploymentException error = assertThrows(DeploymentException.class,
                () -> runtime.deploy(workspaceWith(flow)));
        assertTrue(error.errors().stream().anyMatch(message -> message.contains("outputs must be between")));
    }

    @Test
    void unknownNodeTypeFailsDeployment() {
        Workspace workspace = store.load();
        workspace.getFlows().getFirst().getNodes().getFirst().setType("does-not-exist");
        DeploymentException error = assertThrows(DeploymentException.class, () -> runtime.deploy(workspace));
        assertFalse(error.errors().isEmpty());
        assertTrue(error.errors().getFirst().contains("unknown node type"));
    }

    @Test
    void restApiExposesHealthCatalogAndStatus() throws Exception {
        mockMvc.perform(get("/api/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ok"));
        mockMvc.perform(get("/api/node-types"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nodes").isArray());
        mockMvc.perform(get("/api/runtime/status"))
                .andExpect(status().isOk());
    }

    @Test
    void deployEndpointAcceptsWorkspace() throws Exception {
        Workspace workspace = store.load();
        mockMvc.perform(post("/api/workspace/deploy")
                        .contentType("application/json")
                        .content(mapper.writeValueAsBytes(workspace)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result.deployedAt").isNumber())
                .andExpect(jsonPath("$.result.flows").value(3));
    }

    private Workspace workspaceWith(Workspace.Flow flow) {
        Workspace workspace = new Workspace();
        workspace.setId("test-" + UUID.randomUUID());
        workspace.setName("Test Workspace");
        workspace.setActiveFlowId(flow.getId());
        workspace.setFlows(List.of(flow));
        return workspace;
    }

    private FlowNode injectNode(String id, String name, String payload) {
        Map<String, Object> config = new LinkedHashMap<>();
        config.put("payloadType", "string");
        config.put("payload", payload);
        return new FlowNode(id, "inject", name, 0, 0, config);
    }

    private FlowNode injectBooleanNode(String id, String name, boolean payload) {
        Map<String, Object> config = new LinkedHashMap<>();
        config.put("payloadType", "boolean");
        config.put("payload", payload);
        return new FlowNode(id, "inject", name, 0, 0, config);
    }

    private FlowNode injectNumberNode(String id, String name, String payload) {
        Map<String, Object> config = new LinkedHashMap<>();
        config.put("payloadType", "number");
        config.put("payload", payload);
        return new FlowNode(id, "inject", name, 0, 0, config);
    }

    private void awaitDebug(String nodeId) throws Exception {
        awaitDebug(nodeId, 4000);
    }

    private void awaitDebug(String nodeId, long timeoutMs) throws Exception {
        long deadline = System.currentTimeMillis() + timeoutMs;
        while (System.currentTimeMillis() < deadline) {
            boolean found = runtime.events().recentDebug(50).stream()
                    .anyMatch(event -> nodeId.equals(event.get("nodeId")));
            if (found) return;
            Thread.sleep(40);
        }
        fail("Timed out waiting for debug event from " + nodeId + "; recent="
                + mapper.writeValueAsString(runtime.events().recentDebug(30)));
    }
}
