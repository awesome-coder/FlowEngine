package dev.flowengine.util;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.flowengine.model.FlowNode;

import java.util.LinkedHashMap;
import java.util.Map;

public final class NodeConfig {

    private NodeConfig() {
    }

    public static String string(FlowNode node, String key, String fallback) {
        Object value = node.getConfig().get(key);
        return value == null ? fallback : String.valueOf(value);
    }

    public static String string(FlowNode node, String key) {
        return string(node, key, "");
    }

    public static int integer(FlowNode node, String key, int fallback) {
        Object value = node.getConfig().get(key);
        if (value instanceof Number number) return number.intValue();
        if (value instanceof String text) {
            try {
                return Integer.parseInt(text.trim());
            } catch (NumberFormatException ignored) {
                return fallback;
            }
        }
        return fallback;
    }

    public static long longValue(FlowNode node, String key, long fallback) {
        Object value = node.getConfig().get(key);
        if (value instanceof Number number) return number.longValue();
        if (value instanceof String text) {
            try {
                return Long.parseLong(text.trim());
            } catch (NumberFormatException ignored) {
                return fallback;
            }
        }
        return fallback;
    }

    public static boolean bool(FlowNode node, String key, boolean fallback) {
        Object value = node.getConfig().get(key);
        if (value instanceof Boolean b) return b;
        if (value instanceof String text) {
            if ("true".equalsIgnoreCase(text)) return true;
            if ("false".equalsIgnoreCase(text)) return false;
        }
        return fallback;
    }

    @SuppressWarnings("unchecked")
    public static Map<String, Object> map(FlowNode node, String key, ObjectMapper mapper) {
        Object value = node.getConfig().get(key);
        if (value instanceof Map<?, ?> map) {
            Map<String, Object> result = new LinkedHashMap<>();
            map.forEach((k, v) -> result.put(String.valueOf(k), v));
            return result;
        }
        if (value instanceof String text && !text.isBlank()) {
            try {
                return mapper.readValue(text, new TypeReference<LinkedHashMap<String, Object>>() {
                });
            } catch (Exception ignored) {
                return new LinkedHashMap<>();
            }
        }
        return new LinkedHashMap<>();
    }

    public static void putIfNotBlank(Map<String, Object> msg, String key, String value) {
        if (value != null && !value.isBlank()) msg.put(key, value);
    }
}
