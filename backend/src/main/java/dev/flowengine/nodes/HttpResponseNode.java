package dev.flowengine.nodes;

import com.fasterxml.jackson.databind.ObjectMapper;
import dev.flowengine.model.FieldDefinition;
import dev.flowengine.model.FlowNode;
import dev.flowengine.model.NodeDefinition;
import dev.flowengine.runtime.NodeExecutionContext;
import dev.flowengine.runtime.NodeModule;
import dev.flowengine.util.NodeConfig;
import dev.flowengine.util.PropertyPath;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

@Component
public class HttpResponseNode implements NodeModule {

    private static final NodeDefinition DEFINITION = NodeDefinition.builder("httpResponse", "HTTP Response")
            .category("Output")
            .color("#0EA5E9")
            .icon("reply")
            .badge("API")
            .description("Complete an HTTP-in request with a status, headers and body.")
            .inputs(1)
            .outputs(0)
            .keywords("http", "response", "status", "reply")
            .fields(
                    FieldDefinition.number("statusCode", "Status code", 200, 100d, 599d),
                    FieldDefinition.builder("property", "Body property", "text")
                            .defaultValue("payload")
                            .help("The property sent as the response body.")
                            .build(),
                    FieldDefinition.builder("headers", "Headers", "json")
                            .defaultValue(Map.of())
                            .help("JSON object. A content-type is inferred from the body when omitted.")
                            .build()
            )
            .build();

    private final ObjectMapper mapper;

    public HttpResponseNode(ObjectMapper mapper) {
        this.mapper = mapper;
    }

    @Override
    public String type() { return "httpResponse"; }

    @Override
    public NodeDefinition definition() { return DEFINITION; }

    @Override
    public void execute(NodeExecutionContext ctx, FlowNode node, Map<String, Object> msg) throws Exception {
        int status = NodeConfig.integer(node, "statusCode", 200);
        Object body = PropertyPath.get(msg, NodeConfig.string(node, "property", "payload"));
        Map<String, String> headers = new LinkedHashMap<>();
        NodeConfig.map(node, "headers", mapper).forEach((key, value) ->
                headers.put(key, String.valueOf(value)));
        if (msg.get("headers") instanceof Map<?, ?> messageHeaders) {
            messageHeaders.forEach((key, value) -> headers.put(String.valueOf(key), String.valueOf(value)));
        }

        byte[] payload;
        if (body instanceof byte[] bytes) {
            payload = bytes;
        } else if (body instanceof Map<?, ?> || body instanceof Iterable<?>) {
            payload = mapper.writeValueAsBytes(body);
            headers.putIfAbsent("content-type", "application/json; charset=utf-8");
        } else {
            payload = body == null ? new byte[0] : String.valueOf(body).getBytes(StandardCharsets.UTF_8);
            headers.putIfAbsent("content-type", "text/plain; charset=utf-8");
        }
        boolean delivered = ctx.respond(status, headers, payload);
        ctx.status(delivered ? "green" : "grey", delivered ? "sent " + status : "no request");
        if (!delivered) ctx.log("warn", "HTTP Response node ran without an active HTTP request");
    }
}
