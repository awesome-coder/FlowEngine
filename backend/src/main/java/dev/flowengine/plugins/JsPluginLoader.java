package dev.flowengine.plugins;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.flowengine.js.JavaScriptEngine;
import dev.flowengine.js.ScriptExecutionException;
import dev.flowengine.model.FieldDefinition;
import dev.flowengine.model.NodeDefinition;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Discovers JavaScript plugin nodes. Drop a .js file into data/plugins and call
 * POST /api/plugins/reload (or restart) to make it available in the palette.
 */
@Component
public class JsPluginLoader {

    private static final Logger log = LoggerFactory.getLogger(JsPluginLoader.class);
    private static final Pattern TYPE_PATTERN = Pattern.compile("[a-z][a-z0-9-]{1,48}");

    private final JavaScriptEngine engine;
    private final ObjectMapper mapper;
    private final Path pluginsDir;

    public JsPluginLoader(JavaScriptEngine engine, ObjectMapper mapper,
                          @Value("${flowengine.data-dir:./data}") String dataDir) {
        this.engine = engine;
        this.mapper = mapper;
        this.pluginsDir = Path.of(dataDir, "plugins").toAbsolutePath().normalize();
    }

    public Catalog loadAll() {
        List<JsPluginModule> modules = new ArrayList<>();
        List<PluginInfo> info = new ArrayList<>();
        List<String> warnings = new ArrayList<>();
        try {
            Files.createDirectories(pluginsDir);
            installSamples();
            List<Path> files;
            try (var stream = Files.list(pluginsDir)) {
                files = stream.filter(path -> path.getFileName().toString().endsWith(".js"))
                        .sorted(Comparator.comparing(path -> path.getFileName().toString()))
                        .toList();
            }
            for (Path file : files) {
                String fileName = file.getFileName().toString();
                try {
                    String source = Files.readString(file, StandardCharsets.UTF_8);
                    Map<String, Object> metadata = engine.readPlugin(source, fileName);
                    NodeDefinition definition = toDefinition(metadata, fileName);
                    modules.add(new JsPluginModule(definition.type(), definition, source, engine));
                    info.add(new PluginInfo(fileName, definition.type(), definition.name(), "loaded", null));
                    log.info("Loaded JavaScript node plugin {} ({})", fileName, definition.type());
                } catch (Exception e) {
                    String message = e instanceof ScriptExecutionException script
                            ? script.getMessage() + (script.line() > 0 ? " (line " + script.line() + ")" : "")
                            : e.getMessage();
                    info.add(new PluginInfo(fileName, null, null, "error", message));
                    warnings.add(fileName + ": " + message);
                    log.warn("Failed to load JavaScript plugin {}: {}", fileName, message);
                }
            }
        } catch (IOException e) {
            warnings.add("Could not scan plugin directory: " + e.getMessage());
            log.warn("Could not scan plugin directory {}", pluginsDir, e);
        }
        return new Catalog(List.copyOf(modules), List.copyOf(info), List.copyOf(warnings));
    }

    public Path directory() {
        return pluginsDir;
    }

    private void installSamples() throws IOException {
        try (var stream = Files.list(pluginsDir)) {
            if (stream.anyMatch(path -> path.getFileName().toString().endsWith(".js"))) return;
        }
        PathMatchingResourcePatternResolver resolver = new PathMatchingResourcePatternResolver();
        Resource[] resources = resolver.getResources("classpath*:sample-plugins/*.js");
        for (Resource resource : resources) {
            String name = resource.getFilename();
            if (name == null) continue;
            try (InputStream input = resource.getInputStream()) {
                Files.copy(input, pluginsDir.resolve(name), StandardCopyOption.REPLACE_EXISTING);
            }
        }
    }

    private NodeDefinition toDefinition(Map<String, Object> meta, String fileName) {
        String type = string(meta.get("type"), null);
        if (type == null || !TYPE_PATTERN.matcher(type).matches()) {
            throw new IllegalArgumentException("Plugin must declare a type matching [a-z][a-z0-9-]");
        }
        String name = string(meta.get("name"), title(type));
        String category = string(meta.get("category"), "Custom");
        String color = string(meta.get("color"), "#DB2777");
        String icon = string(meta.get("icon"), "puzzle");
        String description = string(meta.get("description"), "JavaScript node plugin from " + fileName);
        int inputs = integer(meta.get("inputs"), 1);
        int outputs = integer(meta.get("outputs"), 1);
        int maxInputs = integer(meta.get("maxInputs"), -1);
        int maxOutputs = integer(meta.get("maxOutputs"), -1);
        List<String> outputLabels = stringList(meta.get("outputLabels"));
        List<FieldDefinition> fields = parseFields(meta.get("defaults"), meta.get("fields"));
        List<String> keywords = stringList(meta.get("keywords"));
        NodeDefinition.Builder builder = NodeDefinition.builder(type, name)
                .category(category)
                .color(color)
                .icon(icon)
                .description(description)
                .inputs(inputs)
                .outputs(outputs)
                .outputLabels(outputLabels.toArray(String[]::new))
                .fields(fields)
                .source("javascript")
                .plugin(fileName)
                .badge("JS")
                .keywords(keywords.toArray(String[]::new));
        if (maxInputs >= 0) builder.maxInputs(maxInputs);
        if (maxOutputs >= 0) builder.maxOutputs(maxOutputs);
        return builder.build();
    }

    private List<FieldDefinition> parseFields(Object defaults, Object fields) {
        Object schema = fields != null ? fields : defaults;
        if (schema == null) return List.of();
        List<FieldDefinition> result = new ArrayList<>();
        if (schema instanceof List<?> list) {
            for (Object item : list) {
                if (item instanceof String name) {
                    result.add(FieldDefinition.text(name, title(name), ""));
                } else if (item instanceof Map<?, ?> map) {
                    Map<String, Object> field = new LinkedHashMap<>();
                    map.forEach((key, value) -> field.put(String.valueOf(key), value));
                    String name = string(field.get("name"), null);
                    if (name == null) continue;
                    String fieldType = string(field.get("type"), inferType(field.get("defaultValue") != null
                            ? field.get("defaultValue") : field.get("default")));
                    Object defaultValue = field.containsKey("defaultValue") ? field.get("defaultValue") : field.get("default");
                    FieldDefinition.Builder builder = FieldDefinition.builder(name,
                                    string(field.get("label"), title(name)), fieldType)
                            .defaultValue(defaultValue)
                            .placeholder(string(field.get("placeholder"), null))
                            .help(string(field.get("help"), null))
                            .required(Boolean.TRUE.equals(field.get("required")))
                            .rows(field.get("rows") instanceof Number n ? n.intValue() : null)
                            .language(string(field.get("language"), null));
                    if (field.get("options") instanceof List<?> options) {
                        List<FieldDefinition.FieldOption> parsed = new ArrayList<>();
                        for (Object option : options) {
                            if (option instanceof Map<?, ?> optionMap) {
                                parsed.add(FieldDefinition.FieldOption.of(
                                        string(optionMap.get("value"), ""),
                                        string(optionMap.get("label"), string(optionMap.get("value"), ""))));
                            } else {
                                parsed.add(FieldDefinition.FieldOption.of(String.valueOf(option)));
                            }
                        }
                        builder.options(parsed);
                    }
                    if (field.get("min") instanceof Number n) builder.min(n.doubleValue());
                    if (field.get("max") instanceof Number n) builder.max(n.doubleValue());
                    result.add(builder.build());
                }
            }
        } else if (schema instanceof Map<?, ?> map) {
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                String name = String.valueOf(entry.getKey());
                Object value = entry.getValue();
                String type = inferType(value);
                result.add(FieldDefinition.builder(name, title(name), type)
                        .defaultValue(value)
                        .build());
            }
        }
        return result;
    }

    private String inferType(Object value) {
        if (value instanceof Boolean) return "boolean";
        if (value instanceof Number) return "number";
        if (value instanceof Map<?, ?> || value instanceof List<?>) return "json";
        return "text";
    }

    private int integer(Object value, int fallback) {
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

    private String string(Object value, String fallback) {
        return value == null ? fallback : String.valueOf(value);
    }

    private List<String> stringList(Object value) {
        if (value instanceof List<?> list) return list.stream().map(String::valueOf).toList();
        return List.of();
    }

    private String title(String value) {
        String spaced = value.replace('-', ' ').replace('_', ' ');
        if (spaced.isEmpty()) return value;
        return spaced.substring(0, 1).toUpperCase(Locale.ROOT) + spaced.substring(1);
    }

    public record PluginInfo(String file, String type, String name, String status, String error) {
    }

    public record Catalog(List<JsPluginModule> modules, List<PluginInfo> plugins, List<String> warnings) {
    }
}
