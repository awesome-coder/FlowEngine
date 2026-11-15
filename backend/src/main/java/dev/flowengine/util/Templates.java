package dev.flowengine.util;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class Templates {

    private static final Pattern TOKEN = Pattern.compile("\\{\\{\\{?\\s*([\\w.\\-\\[\\]]+)\\s*}?}}");
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private Templates() {
    }

    public static String render(String template, Map<String, Object> msg) {
        if (template == null) return "";
        Matcher matcher = TOKEN.matcher(template);
        StringBuilder result = new StringBuilder();
        while (matcher.find()) {
            String path = matcher.group(1);
            Object value = "payload".equals(path) ? msg.get("payload") : PropertyPath.get(msg, path);
            String replacement;
            if (value == null) {
                replacement = "";
            } else if (value instanceof Map<?, ?> || value instanceof Iterable<?>) {
                try {
                    replacement = MAPPER.writeValueAsString(value);
                } catch (JsonProcessingException e) {
                    replacement = String.valueOf(value);
                }
            } else {
                replacement = String.valueOf(value);
            }
            matcher.appendReplacement(result, Matcher.quoteReplacement(replacement));
        }
        matcher.appendTail(result);
        return result.toString();
    }
}
