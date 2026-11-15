package dev.flowengine.nodes;

import dev.flowengine.model.FieldDefinition;
import dev.flowengine.model.FlowNode;
import dev.flowengine.model.NodeDefinition;
import dev.flowengine.runtime.NodeExecutionContext;
import dev.flowengine.runtime.NodeModule;
import org.springframework.stereotype.Component;

import java.util.Map;

@Component
public class CommentNode implements NodeModule {

    private static final NodeDefinition DEFINITION = NodeDefinition.builder("comment", "Comment")
            .category("Common")
            .color("#94A3B8")
            .icon("sticky-note")
            .description("A note for documenting your flow. It is not executed.")
            .inputs(0)
            .outputs(0)
            .keywords("note", "documentation", "comment")
            .fields(
                    FieldDefinition.builder("text", "Note", "textarea")
                            .defaultValue("Describe what this part of the flow does…")
                            .rows(5)
                            .build()
            )
            .build();

    @Override
    public String type() { return "comment"; }

    @Override
    public NodeDefinition definition() { return DEFINITION; }

    @Override
    public void execute(NodeExecutionContext ctx, FlowNode node, Map<String, Object> msg) {
        // Editor-only node.
    }
}
