package dev.flowengine.nodes;

import dev.flowengine.model.FieldDefinition;
import dev.flowengine.model.FieldDefinition.FieldOption;
import dev.flowengine.model.FlowNode;
import dev.flowengine.model.NodeDefinition;
import dev.flowengine.runtime.NodeExecutionContext;
import dev.flowengine.runtime.NodeModule;
import dev.flowengine.util.NodeConfig;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.Map;

@Component
public class HttpInNode implements NodeModule {

    private static final NodeDefinition DEFINITION = NodeDefinition.builder("httpIn", "HTTP In")
            .category("Network")
            .color("#0EA5E9")
            .icon("globe2")
            .badge("API")
            .description("Expose an HTTP endpoint that starts this flow. Mounted under /hook.")
            .inputs(0)
            .outputs(1)
            .keywords("http", "api", "endpoint", "webhook", "request", "rest")
            .fields(
                    FieldDefinition.select("method", "Method", "GET",
                            FieldOption.of("GET", "GET"),
                            FieldOption.of("POST", "POST"),
                            FieldOption.of("PUT", "PUT"),
                            FieldOption.of("PATCH", "PATCH"),
                            FieldOption.of("DELETE", "DELETE"),
                            FieldOption.of("ANY", "Any method")),
                    FieldDefinition.builder("path", "Path", "text")
                            .defaultValue("/hello")
                            .placeholder("/hello or /users/:id")
                            .help("Public URL: /hook + path. Supports :params such as /users/:id.")
                            .required(true)
                            .build()
            )
            .build();

    @Override
    public String type() { return "httpIn"; }

    @Override
    public NodeDefinition definition() { return DEFINITION; }

    @Override
    public void execute(NodeExecutionContext ctx, FlowNode node, Map<String, Object> msg) {
        String method = NodeConfig.string(node, "method", "GET");
        String path = NodeConfig.string(node, "path", "/hello");
        Map<String, Object> out = ctx.copyMessage(msg);
        if (!(out.get("req") instanceof Map)) {
            Map<String, Object> req = new LinkedHashMap<>();
            req.put("method", method);
            req.put("path", path);
            req.put("headers", new LinkedHashMap<>());
            req.put("query", new LinkedHashMap<>());
            req.put("params", new LinkedHashMap<>());
            out.put("req", req);
        }
        ctx.status("green", method + " " + path);
        ctx.send(out);
    }
}
