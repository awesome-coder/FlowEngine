package dev.flowengine.nodes;

import com.fasterxml.jackson.databind.ObjectMapper;
import dev.flowengine.model.FieldDefinition;
import dev.flowengine.model.FieldDefinition.FieldOption;
import dev.flowengine.model.FlowNode;
import dev.flowengine.model.NodeDefinition;
import dev.flowengine.runtime.NodeExecutionContext;
import dev.flowengine.runtime.NodeModule;
import dev.flowengine.util.NodeConfig;
import dev.flowengine.util.PropertyPath;
import dev.flowengine.util.Templates;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;

@Component
public class HttpRequestNode implements NodeModule {

    private static final NodeDefinition DEFINITION = NodeDefinition.builder("httpRequest", "HTTP Request")
            .category("Network")
            .color("#3B82F6")
            .icon("send")
            .badge("HTTP")
            .description("Call an external HTTP API and place the response in the message.")
            .inputs(1)
            .outputs(1)
            .keywords("http", "fetch", "rest", "api", "request", "curl")
            .fields(
                    FieldDefinition.select("method", "Method", "GET",
                            FieldOption.of("GET", "GET"),
                            FieldOption.of("POST", "POST"),
                            FieldOption.of("PUT", "PUT"),
                            FieldOption.of("PATCH", "PATCH"),
                            FieldOption.of("DELETE", "DELETE"),
                            FieldOption.of("HEAD", "HEAD")),
                    FieldDefinition.builder("url", "URL", "text")
                            .defaultValue("https://api.github.com/repos/node-red/node-red")
                            .placeholder("https://api.example.com/users/{{payload.id}}")
                            .help("Supports {{msg.path}} templating.")
                            .required(true)
                            .build(),
                    FieldDefinition.builder("headers", "Headers", "json")
                            .defaultValue(Map.of("accept", "application/json"))
                            .build(),
                    FieldDefinition.builder("bodyProperty", "Body property", "text")
                            .defaultValue("payload")
                            .help("Used for POST/PUT/PATCH. Objects are sent as JSON.")
                            .build(),
                    FieldDefinition.number("timeout", "Timeout (ms)", 15000, 100d, 120000d),
                    FieldDefinition.select("returnType", "Return", "auto",
                            FieldOption.of("auto", "Auto detect"),
                            FieldOption.of("json", "JSON"),
                            FieldOption.of("text", "Text"))
            )
            .build();

    private final ObjectMapper mapper;
    private final HttpClient client = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();

    public HttpRequestNode(ObjectMapper mapper) {
        this.mapper = mapper;
    }

    @Override
    public String type() { return "httpRequest"; }

    @Override
    public NodeDefinition definition() { return DEFINITION; }

    @Override
    public void execute(NodeExecutionContext ctx, FlowNode node, Map<String, Object> msg) throws Exception {
        String method = NodeConfig.string(node, "method", "GET").toUpperCase();
        String url = Templates.render(NodeConfig.string(node, "url", ""), msg);
        URI uri = URI.create(url);
        if (!"http".equalsIgnoreCase(uri.getScheme()) && !"https".equalsIgnoreCase(uri.getScheme())) {
            throw new IllegalArgumentException("Only http:// and https:// URLs are supported");
        }

        HttpRequest.Builder request = HttpRequest.newBuilder(uri)
                .timeout(Duration.ofMillis(NodeConfig.longValue(node, "timeout", 15000)))
                .header("user-agent", "FlowEngine/1.0");
        NodeConfig.map(node, "headers", mapper).forEach((key, value) ->
                request.header(key, Templates.render(String.valueOf(value), msg)));

        Object body = PropertyPath.get(msg, NodeConfig.string(node, "bodyProperty", "payload"));
        HttpRequest.BodyPublisher publisher = HttpRequest.BodyPublishers.noBody();
        if (!"GET".equals(method) && !"HEAD".equals(method) && body != null) {
            String contentType = "application/json";
            String serialized = body instanceof Map<?, ?> || body instanceof Iterable<?>
                    ? mapper.writeValueAsString(body) : String.valueOf(body);
            publisher = HttpRequest.BodyPublishers.ofString(serialized, StandardCharsets.UTF_8);
            request.header("content-type", contentType);
        }
        request.method(method, publisher);

        long started = System.nanoTime();
        HttpResponse<String> response = client.send(request.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        long elapsed = (System.nanoTime() - started) / 1_000_000;

        Map<String, Object> out = ctx.copyMessage(msg);
        out.put("statusCode", response.statusCode());
        Map<String, Object> headers = new LinkedHashMap<>();
        response.headers().map().forEach((key, values) -> headers.put(key, values.size() == 1 ? values.getFirst() : values));
        out.put("headers", headers);
        out.put("responseTime", elapsed);

        String contentType = response.headers().firstValue("content-type").orElse("");
        String returnType = NodeConfig.string(node, "returnType", "auto");
        boolean json = "json".equals(returnType)
                || ("auto".equals(returnType) && contentType.toLowerCase().contains("json"));
        Object payload;
        if (response.body() == null || response.body().isEmpty()) {
            payload = "";
        } else if (json) {
            try {
                payload = mapper.readValue(response.body(), Object.class);
            } catch (Exception e) {
                payload = response.body();
            }
        } else {
            payload = response.body();
        }
        out.put("payload", payload);
        ctx.status(response.statusCode() < 400 ? "green" : "red", method + " " + response.statusCode() + " · " + elapsed + "ms");
        ctx.send(out);
    }
}
