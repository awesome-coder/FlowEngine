package dev.flowengine.js;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JavaScriptEngineTest {

    private final JavaScriptEngine engine = new JavaScriptEngine(new ObjectMapper(), 2_000_000, 200_000);

    @Test
    void transformsMessageWithModernJavaScript() {
        TestHost host = new TestHost();
        Map<String, Object> msg = new LinkedHashMap<>();
        msg.put("payload", "world");

        Object returned = engine.executeFunction("""
                const name = msg.payload.toUpperCase();
                msg.topic = `hello/${name}`;
                msg.payload = { greeting: `Hi ${name}`, size: [1, 2, 3].length };
                return msg;
                """, msg, host);
        engine.dispatchReturn(returned, host);

        assertEquals(1, host.sent.size());
        assertEquals("hello/WORLD", host.sent.getFirst().get("topic"));
        @SuppressWarnings("unchecked")
        Map<String, Object> payload = (Map<String, Object>) host.sent.getFirst().get("payload");
        assertEquals("Hi WORLD", payload.get("greeting"));
        assertEquals(3L, payload.get("size"));
    }

    @Test
    void nodeSendSupportsFanOutAndStatus() {
        TestHost host = new TestHost();
        engine.executeFunction("""
                node.send({ payload: "a" });
                node.send({ payload: "b" });
                node.status({ fill: "green", text: "sent" });
                return null;
                """, new LinkedHashMap<>(), host);

        assertEquals(2, host.sent.size());
        assertEquals("a", host.sent.get(0).get("payload"));
        assertEquals("b", host.sent.get(1).get("payload"));
        assertEquals("sent", host.lastStatus.get("text"));
    }

    @Test
    void exposesEffectiveOutputCountToScripts() {
        TestHost host = new TestHost();
        Object returned = engine.executeFunction("""
                msg.payload = node.outputCount;
                node.send({ payload: "port-counter" }, 3);
                return msg;
                """, new LinkedHashMap<>(), host);
        engine.dispatchReturn(returned, host);

        assertEquals(2, host.sent.size());
        assertEquals("port-counter", host.sent.getFirst().get("payload"));
        assertEquals(3, host.sent.getFirst().get("_output"));
        assertEquals(4L, host.sent.get(1).get("payload"));
        assertEquals(0, host.sent.get(1).get("_output"));
    }

    @Test
    void contextFlowAndGlobalStoresPersist() {
        TestHost host = new TestHost();
        engine.executeFunction("""
                const next = (context.get("count") || 0) + 1;
                context.set("count", next);
                flow.set("last", msg.payload);
                global.set("shared", true);
                msg.payload = next;
                return msg;
                """, Map.of("payload", "x"), host);
        engine.dispatchReturn(
                engine.executeFunction("""
                        const next = (context.get("count") || 0) + 1;
                        context.set("count", next);
                        msg.payload = next;
                        return msg;
                        """, new LinkedHashMap<>(), host),
                host);

        assertEquals(2L, host.sent.getLast().get("payload"));
        assertEquals(2L, host.contextStore.get("count"));
        assertEquals("x", host.flowStore.get("last"));
        assertEquals(Boolean.TRUE, host.globalStore.get("shared"));
    }

    @Test
    void contextStoresNestedObjectsAsNativeJavaScript() {
        TestHost host = new TestHost();
        Object returned = engine.executeFunction("""
                context.set("user", { name: "Ada", tags: ["engineer"] });
                const user = context.get("user");
                msg.payload = user.name + ":" + user.tags[0] + ":" + context.keys().length;
                return msg;
                """, new LinkedHashMap<>(), host);
        engine.dispatchReturn(returned, host);
        assertEquals("Ada:engineer:1", host.sent.getFirst().get("payload"));
    }

    @Test
    void pluginMetadataAndExecutionWork() {
        String source = """
                module.exports = {
                  type: "test-plugin",
                  name: "Test Plugin",
                  inputs: 1,
                  outputs: 1,
                  outputLabels: ["out"],
                  keywords: ["test", "metadata"],
                  defaults: [{ name: "prefix", type: "text", defaultValue: ">>" }],
                  execute: function(msg, config) {
                    msg.payload = config.prefix + msg.payload;
                    return msg;
                  }
                };
                """;
        Map<String, Object> metadata = engine.readPlugin(source, "test.js");
        assertEquals("test-plugin", metadata.get("type"));
        assertEquals("Test Plugin", metadata.get("name"));
        assertInstanceOf(java.util.List.class, metadata.get("defaults"),
                () -> "defaults=" + metadata.get("defaults") + " class="
                        + (metadata.get("defaults") == null ? "null" : metadata.get("defaults").getClass().getName()));
        assertInstanceOf(java.util.List.class, metadata.get("outputLabels"));
        assertTrue(metadata.get("defaults") instanceof java.util.List<?> list && list.size() == 1);

        TestHost host = new TestHost();
        Object returned = engine.executePlugin(source, "test-plugin", Map.of("payload", "ok"), Map.of("prefix", ">>"), host);
        engine.dispatchReturn(returned, host);
        assertEquals(">>ok", host.sent.getFirst().get("payload"));
    }

    @Test
    void infiniteLoopIsStoppedByInstructionBudget() {
        JavaScriptEngine limited = new JavaScriptEngine(new ObjectMapper(), 80_000, 20_000);
        assertTimeoutPreemptively(Duration.ofSeconds(5), () ->
                assertThrows(ScriptExecutionException.class,
                        () -> limited.executeFunction("while (true) {}", new LinkedHashMap<>(), new TestHost())));
    }

    @Test
    void javaClassesAreNotReachable() {
        assertThrows(ScriptExecutionException.class, () ->
                engine.executeFunction("Packages.java.lang.System.exit(0); return msg;",
                        new LinkedHashMap<>(), new TestHost()));
    }

    @Test
    void invalidSyntaxReportsLine() {
        ScriptExecutionException error = assertThrows(ScriptExecutionException.class,
                () -> engine.validate("const x = ;"));
        assertNotNull(error.getMessage());
        assertTrue(error.line() > 0);
    }

    private static final class TestHost implements ScriptHost {
        final List<Map<String, Object>> sent = new ArrayList<>();
        final Map<String, Object> contextStore = new LinkedHashMap<>();
        final Map<String, Object> flowStore = new LinkedHashMap<>();
        final Map<String, Object> globalStore = new LinkedHashMap<>();
        final Map<String, Object> lastStatus = new LinkedHashMap<>();

        @Override public String flowId() { return "flow"; }
        @Override public String nodeId() { return "node"; }
        @Override public String nodeName() { return "Test"; }
        @Override public String nodeType() { return "function"; }
        @Override public int outputCount() { return 4; }
        @Override public Map<String, Object> config() { return Map.of(); }

        @Override
        public void send(Map<String, Object> msg, int output) {
            Map<String, Object> copy = new LinkedHashMap<>(msg);
            copy.put("_output", output);
            sent.add(copy);
        }

        @Override public void status(Map<String, Object> status) { lastStatus.putAll(status); }
        @Override public void log(String level, String message) { }

        @Override
        public Object contextGet(String scope, String key) {
            if ("node".equals(scope)) return contextStore.get(key);
            if ("flow".equals(scope)) return flowStore.get(key);
            return globalStore.get(key);
        }

        @Override
        public void contextSet(String scope, String key, Object value) {
            if ("node".equals(scope)) contextStore.put(key, value);
            else if ("flow".equals(scope)) flowStore.put(key, value);
            else globalStore.put(key, value);
        }

        @Override
        public List<String> contextKeys(String scope) {
            if ("node".equals(scope)) return List.copyOf(contextStore.keySet());
            if ("flow".equals(scope)) return List.copyOf(flowStore.keySet());
            return List.copyOf(globalStore.keySet());
        }
    }
}
