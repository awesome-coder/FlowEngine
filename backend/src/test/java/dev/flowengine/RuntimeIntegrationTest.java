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
        fail("Timed out waiting for debug event from " + nodeId);
    }
}
