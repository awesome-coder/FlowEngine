package dev.flowengine.api;

import dev.flowengine.js.JavaScriptEngine;
import dev.flowengine.js.ScriptExecutionException;
import dev.flowengine.model.NodeDefinition;
import dev.flowengine.plugins.JsPluginLoader;
import dev.flowengine.service.NodeRegistry;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api")
public class CatalogController {

    private final NodeRegistry registry;
    private final JsPluginLoader pluginLoader;
    private final JavaScriptEngine scriptEngine;

    public CatalogController(NodeRegistry registry, JsPluginLoader pluginLoader, JavaScriptEngine scriptEngine) {
        this.registry = registry;
        this.pluginLoader = pluginLoader;
        this.scriptEngine = scriptEngine;
    }

    @GetMapping("/node-types")
    public Map<String, Object> nodeTypes() {
        List<NodeDefinition> definitions = registry.definitions();
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("nodes", definitions);
        response.put("count", definitions.size());
        response.put("plugins", registry.plugins());
        response.put("warnings", registry.warnings());
        return response;
    }

    @GetMapping("/plugins")
    public Map<String, Object> plugins() {
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("directory", pluginLoader.directory().toString());
        response.put("plugins", registry.plugins());
        response.put("warnings", registry.warnings());
        return response;
    }

    @PostMapping("/plugins/reload")
    public Map<String, Object> reloadPlugins() {
        List<String> warnings = registry.reloadPlugins();
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("plugins", registry.plugins());
        response.put("warnings", warnings);
        response.put("count", registry.definitions().size());
        return response;
    }

    @PostMapping("/script/validate")
    public Map<String, Object> validateScript(@RequestBody ScriptValidationRequest request) {
        Map<String, Object> response = new LinkedHashMap<>();
        if (request == null || request.code() == null || request.code().isBlank()) {
            response.put("valid", false);
            response.put("error", "Script is empty");
            return response;
        }
        try {
            scriptEngine.validate(request.code());
            response.put("valid", true);
            response.put("message", "Syntax OK");
            return response;
        } catch (ScriptExecutionException e) {
            response.put("valid", false);
            response.put("error", e.getMessage());
            response.put("line", e.line());
            return response;
        } catch (Exception e) {
            response.put("valid", false);
            response.put("error", e.getMessage());
            return response;
        }
    }

    public record ScriptValidationRequest(String code) {
    }
}
