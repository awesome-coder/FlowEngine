package dev.flowengine.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import dev.flowengine.model.FieldDefinition;
import dev.flowengine.model.FlowNode;
import dev.flowengine.model.NodeDefinition;
import dev.flowengine.plugins.JavaPluginLoader;
import dev.flowengine.plugins.JsPluginLoader;
import dev.flowengine.plugins.JsPluginModule;
import dev.flowengine.runtime.NodeModule;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Central catalog of built-in, Java JAR and JavaScript node modules. Java
 * modules are discovered as Spring beans or from data/plugins/*.jar;
 * JavaScript plugins are loaded from disk.
 */
@Service
public class NodeRegistry {

    private static final Logger log = LoggerFactory.getLogger(NodeRegistry.class);
    private static final List<String> CATEGORY_ORDER = List.of(
            "Input", "Common", "Function", "Logic", "Network", "Output", "Custom");

    private final List<NodeModule> builtins;
    private final JsPluginLoader jsPluginLoader;
    private final JavaPluginLoader javaPluginLoader;
    private final ObjectMapper mapper;
    private final Map<String, NodeModule> modules = new ConcurrentHashMap<>();
    private volatile List<Map<String, Object>> pluginInfo = List.of();
    private volatile List<String> pluginWarnings = List.of();

    public NodeRegistry(List<NodeModule> builtins, JsPluginLoader jsPluginLoader,
                        JavaPluginLoader javaPluginLoader, ObjectMapper mapper) {
        this.builtins = builtins;
        this.jsPluginLoader = jsPluginLoader;
        this.javaPluginLoader = javaPluginLoader;
        this.mapper = mapper;
    }

    @PostConstruct
    public void init() {
        rebuild();
    }

    @PreDestroy
    public void shutdown() {
        javaPluginLoader.close();
    }

    public synchronized List<String> reloadPlugins() {
        rebuild();
        return pluginWarnings;
    }

    private void rebuild() {
        Map<String, NodeModule> next = new LinkedHashMap<>();
        for (NodeModule module : builtins) {
            next.put(module.type(), module);
        }
        List<String> warnings = new ArrayList<>();

        JavaPluginLoader.Catalog javaCatalog = javaPluginLoader.loadAll();
        warnings.addAll(javaCatalog.warnings());
        for (NodeModule plugin : javaCatalog.modules()) {
            if (next.containsKey(plugin.type())) {
                warnings.add("Java plugin " + plugin.type() + " conflicts with an existing node type and was skipped");
                continue;
            }
            next.put(plugin.type(), plugin);
        }

        JsPluginLoader.Catalog jsCatalog = jsPluginLoader.loadAll();
        warnings.addAll(jsCatalog.warnings());
        for (JsPluginModule plugin : jsCatalog.modules()) {
            if (next.containsKey(plugin.type())) {
                warnings.add("JavaScript plugin " + plugin.type()
                        + " conflicts with an existing node type and was skipped");
                continue;
            }
            next.put(plugin.type(), plugin);
        }

        List<Map<String, Object>> info = new ArrayList<>(javaCatalog.plugins());
        for (JsPluginLoader.PluginInfo plugin : jsCatalog.plugins()) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("file", plugin.file());
            item.put("kind", "javascript");
            if (plugin.type() != null) item.put("type", plugin.type());
            if (plugin.name() != null) item.put("name", plugin.name());
            item.put("status", plugin.status());
            if (plugin.error() != null) item.put("error", plugin.error());
            info.add(item);
        }

        modules.clear();
        modules.putAll(next);
        pluginInfo = List.copyOf(info);
        pluginWarnings = List.copyOf(warnings);
        log.info("Node registry ready with {} node types ({} built-in, {} Java JAR, {} JavaScript plugins)",
                modules.size(), builtins.size(), javaCatalog.modules().size(), jsCatalog.modules().size());
    }

    public NodeModule find(String type) {
        if (type == null) return null;
        NodeModule module = modules.get(type);
        return module == null && "booleanLogic".equals(type) ? modules.get("logic") : module;
    }

    public NodeModule require(String type) {
        NodeModule module = find(type);
        if (module == null) throw new IllegalArgumentException("Unknown node type: " + type);
        return module;
    }

    public List<NodeDefinition> definitions() {
        return modules.values().stream()
                .map(NodeModule::definition)
                .sorted(Comparator
                        .comparingInt((NodeDefinition def) -> categoryIndex(def.category()))
                        .thenComparing(NodeDefinition::name, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    private int categoryIndex(String category) {
        int index = CATEGORY_ORDER.indexOf(category);
        return index < 0 ? CATEGORY_ORDER.size() : index;
    }

    public List<Map<String, Object>> plugins() {
        return pluginInfo;
    }

    public List<String> warnings() {
        return pluginWarnings;
    }

    public void applyDefaults(FlowNode node) {
        NodeModule module = find(node.getType());
        if (module == null) return;
        NodeDefinition definition = module.definition();
        if (node.getName() == null || node.getName().isBlank()) node.setName(definition.name());
        for (FieldDefinition field : definition.fields()) {
            if (!node.getConfig().containsKey(field.name()) && field.defaultValue() != null) {
                node.getConfig().put(field.name(), deepCopy(field.defaultValue()));
            }
        }
    }

    public Map<String, Object> defaultsFor(String type) {
        NodeModule module = require(type);
        Map<String, Object> defaults = new LinkedHashMap<>();
        for (FieldDefinition field : module.definition().fields()) {
            if (field.defaultValue() != null) defaults.put(field.name(), deepCopy(field.defaultValue()));
            else defaults.put(field.name(), null);
        }
        return defaults;
    }

    private Object deepCopy(Object value) {
        if (value == null || value instanceof String || value instanceof Number || value instanceof Boolean) return value;
        try {
            return mapper.convertValue(value, Object.class);
        } catch (Exception e) {
            return value;
        }
    }
}
