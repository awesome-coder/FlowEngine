package dev.flowengine.nodes;

import dev.flowengine.model.FieldDefinition;
import dev.flowengine.model.FlowNode;
import dev.flowengine.model.NodeDefinition;
import dev.flowengine.runtime.NodeExecutionContext;
import dev.flowengine.runtime.NodeModule;
import dev.flowengine.util.NodeConfig;
import org.springframework.stereotype.Component;

import java.util.Map;

@Component
public class TemplateNode implements NodeModule {

    private static final NodeDefinition DEFINITION = NodeDefinition.builder("template", "Template")
            .category("Function")
            .color("#06B6D4")
            .icon("file-code2")
            .description("Render a text template with values from the message.")
            .inputs(1)
            .outputs(1)
            .keywords("mustache", "text", "html", "render")
            .fields(
                    FieldDefinition.builder("property", "Set property", "text")
                            .defaultValue("payload")
                            .required(true)
                            .build(),
                    FieldDefinition.builder("template", "Template", "code")
                            .defaultValue("Hello {{payload}} — from {{req.method}} {{req.path}}")
                            .language("text")
                            .rows(8)
                            .build(),
                    FieldDefinition.bool("parseJson", "Parse result as JSON", false)
            )
            .build();

    private final com.fasterxml.jackson.databind.ObjectMapper mapper;

    public TemplateNode(com.fasterxml.jackson.databind.ObjectMapper mapper) {
        this.mapper = mapper;
    }

    @Override
    public String type() { return "template"; }

    @Override
    public NodeDefinition definition() { return DEFINITION; }

    @Override
    public void execute(NodeExecutionContext ctx, FlowNode node, Map<String, Object> msg) throws Exception {
        String template = NodeConfig.string(node, "template", "");
        String rendered = dev.flowengine.util.Templates.render(template, msg);
        Object value = rendered;
        if (NodeConfig.bool(node, "parseJson", false)) {
            value = mapper.readValue(rendered, Object.class);
        }
        String property = NodeConfig.string(node, "property", "payload");
        dev.flowengine.util.PropertyPath.set(msg, property, value);
        ctx.status("green", "rendered");
        ctx.send(msg);
    }
}
