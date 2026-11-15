package dev.flowengine.util;

import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class PropertyAndTemplateTest {

    @Test
    void readsAndWritesNestedPaths() {
        Map<String, Object> user = new LinkedHashMap<>();
        user.put("name", "Ada");
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("user", user);
        Map<String, Object> msg = new LinkedHashMap<>();
        msg.put("payload", payload);
        PropertyPath.set(msg, "payload.user.name", "Grace");
        assertEquals("Grace", PropertyPath.get(msg, "payload.user.name"));
        assertEquals("Grace", PropertyPath.get(msg, "msg.payload.user.name"));
        PropertyPath.set(msg, "items[1].id", 42);
        assertEquals(42, PropertyPath.get(msg, "items[1].id"));
        PropertyPath.delete(msg, "payload.user.name");
        assertNull(PropertyPath.get(msg, "payload.user.name"));
    }

    @Test
    void rendersMustacheTokens() {
        Map<String, Object> msg = new LinkedHashMap<>();
        msg.put("payload", "Studio");
        msg.put("req", Map.of("method", "GET", "path", "/hello"));
        msg.put("items", List.of(Map.of("name", "one")));
        assertEquals("Hello Studio GET /hello", Templates.render("Hello {{payload}} {{req.method}} {{req.path}}", msg));
        assertEquals("one", Templates.render("{{items[0].name}}", msg));
        assertEquals("missing=", Templates.render("missing={{nope}}", msg));
    }
}
