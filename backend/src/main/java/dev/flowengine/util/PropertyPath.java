package dev.flowengine.util;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Small dot/bracket path helper used by change, switch, template and HTTP
 * nodes. Supports paths such as {@code payload.user.name} and
 * {@code payload.items[0].id}.
 */
public final class PropertyPath {

    private PropertyPath() {
    }

    public static Object get(Map<String, Object> msg, String path) {
        if (msg == null || path == null || path.isBlank()) return null;
        String normalized = normalize(path);
        if (normalized.isEmpty()) return msg;
        Object current = msg;
        for (String token : tokens(normalized)) {
            current = read(current, token);
            if (current == null) return null;
        }
        return current;
    }

    @SuppressWarnings("unchecked")
    public static void set(Map<String, Object> msg, String path, Object value) {
        if (msg == null || path == null || path.isBlank()) return;
        String normalized = normalize(path);
        if (normalized.isEmpty()) return;
        List<String> tokens = tokens(normalized);
        Object current = msg;
        for (int i = 0; i < tokens.size() - 1; i++) {
            String token = tokens.get(i);
            String next = tokens.get(i + 1);
            Object child = read(current, token);
            if (!(child instanceof Map) && !(child instanceof List)) {
                child = Character.isDigit(next.charAt(0)) ? new ArrayList<>() : new LinkedHashMap<String, Object>();
                write(current, token, child);
            }
            current = child;
        }
        write(current, tokens.getLast(), value);
    }

    @SuppressWarnings("unchecked")
    public static void delete(Map<String, Object> msg, String path) {
        if (msg == null || path == null || path.isBlank()) return;
        String normalized = normalize(path);
        List<String> tokens = tokens(normalized);
        if (tokens.isEmpty()) return;
        Object current = msg;
        for (int i = 0; i < tokens.size() - 1; i++) {
            current = read(current, tokens.get(i));
            if (current == null) return;
        }
        remove(current, tokens.getLast());
    }

    private static String normalize(String path) {
        String normalized = path.trim();
        if (normalized.startsWith("msg.")) normalized = normalized.substring(4);
        if (normalized.startsWith("msg[")) normalized = normalized.substring(4);
        return normalized;
    }

    private static List<String> tokens(String path) {
        List<String> tokens = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        for (int i = 0; i < path.length(); i++) {
            char c = path.charAt(i);
            if (c == '.') {
                if (!current.isEmpty()) {
                    tokens.add(current.toString());
                    current.setLength(0);
                }
            } else if (c == '[') {
                if (!current.isEmpty()) {
                    tokens.add(current.toString());
                    current.setLength(0);
                }
            } else if (c == ']') {
                if (!current.isEmpty()) {
                    tokens.add(current.toString());
                    current.setLength(0);
                }
            } else if (c != '"' && c != '\'') {
                current.append(c);
            }
        }
        if (!current.isEmpty()) tokens.add(current.toString());
        return tokens;
    }

    private static Object read(Object current, String token) {
        if (current instanceof Map<?, ?> map) return map.get(token);
        if (current instanceof List<?> list) {
            try {
                int index = Integer.parseInt(token);
                return index >= 0 && index < list.size() ? list.get(index) : null;
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        return null;
    }

    @SuppressWarnings("unchecked")
    private static void write(Object current, String token, Object value) {
        if (current instanceof Map<?, ?> map) {
            ((Map<String, Object>) map).put(token, value);
            return;
        }
        if (current instanceof List<?> list) {
            try {
                int index = Integer.parseInt(token);
                List<Object> mutable = (List<Object>) list;
                while (mutable.size() <= index) mutable.add(null);
                mutable.set(index, value);
            } catch (NumberFormatException ignored) {
                // Non numeric key on a list is not addressable.
            }
        }
    }

    @SuppressWarnings("unchecked")
    private static void remove(Object current, String token) {
        if (current instanceof Map<?, ?> map) {
            ((Map<String, Object>) map).remove(token);
        } else if (current instanceof List<?> list) {
            try {
                int index = Integer.parseInt(token);
                if (index >= 0 && index < list.size()) ((List<Object>) list).remove(index);
            } catch (NumberFormatException ignored) {
                // Ignore.
            }
        }
    }
}
