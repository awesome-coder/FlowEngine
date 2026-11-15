package dev.flowengine.runtime;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A deployed HTTP endpoint. Supports static paths and :param segments.
 */
record HookRoute(
        String method,
        String path,
        Pattern pattern,
        List<String> parameterNames,
        String flowId,
        String nodeId
) {

    static HookRoute create(String method, String configuredPath, String flowId, String nodeId) {
        String path = normalize(configuredPath);
        List<String> names = new ArrayList<>();
        StringBuilder regex = new StringBuilder("^");
        for (String segment : path.split("/")) {
            if (segment.isEmpty()) continue;
            if (segment.startsWith(":") && segment.length() > 1) {
                String name = segment.substring(1);
                names.add(name);
                regex.append("/(").append("[^/]+").append(")");
            } else if (segment.startsWith("*")) {
                names.add(segment.substring(1));
                regex.append("/(.*)");
            } else {
                regex.append("/").append(Pattern.quote(segment));
            }
        }
        if (path.equals("/") || path.isEmpty()) regex.append("/");
        regex.append("$");
        return new HookRoute(method == null ? "ANY" : method.toUpperCase(),
                path, Pattern.compile(regex.toString()), List.copyOf(names), flowId, nodeId);
    }

    static String normalize(String configuredPath) {
        String path = configuredPath == null || configuredPath.isBlank() ? "/" : configuredPath.trim();
        int query = path.indexOf('?');
        if (query >= 0) path = path.substring(0, query);
        if (!path.startsWith("/")) path = "/" + path;
        if (path.startsWith("/hook/")) path = path.substring(5);
        else if (path.equals("/hook")) path = "/";
        while (path.length() > 1 && path.endsWith("/")) path = path.substring(0, path.length() - 1);
        return path;
    }

    Match match(String requestMethod, String requestPath) {
        if (!"ANY".equals(method) && !method.equalsIgnoreCase(requestMethod)) return null;
        Matcher matcher = pattern.matcher(requestPath);
        if (!matcher.matches()) return null;
        Map<String, String> params = new java.util.LinkedHashMap<>();
        for (int i = 0; i < parameterNames.size(); i++) {
            params.put(parameterNames.get(i), matcher.group(i + 1));
        }
        return new Match(this, params);
    }

    record Match(HookRoute route, Map<String, String> params) {
    }
}
