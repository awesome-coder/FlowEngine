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
public class DelayNode implements NodeModule {

    private static final NodeDefinition DEFINITION = NodeDefinition.builder("delay", "Delay")
            .category("Function")
            .color("#0D9488")
            .icon("clock3")
            .description("Pause a message without blocking the runtime thread.")
            .inputs(1)
            .outputs(1)
            .keywords("wait", "sleep", "timer", "pause")
            .fields(
                    FieldDefinition.builder("delay", "Delay (ms)", "number")
                            .defaultValue(1000)
                            .min(0d)
                            .max(600000d)
                            .help("Scheduled asynchronously; other messages continue to flow.")
                            .build()
            )
            .build();

    @Override
    public String type() { return "delay"; }

    @Override
    public NodeDefinition definition() { return DEFINITION; }

    @Override
    public void execute(NodeExecutionContext ctx, FlowNode node, Map<String, Object> msg) {
        long delay = Math.max(0, NodeConfig.longValue(node, "delay", 1000));
        if (delay == 0) {
            ctx.send(msg);
            return;
        }
        Map<String, Object> snapshot = ctx.copyMessage(msg);
        ctx.status("yellow", "waiting " + format(delay));
        ctx.schedule(delay, () -> {
            if (ctx.isCancelled()) return;
            ctx.status("green", "released");
            ctx.send(snapshot);
        });
    }

    private String format(long delay) {
        if (delay < 1000) return delay + "ms";
        return String.format(java.util.Locale.ROOT, "%.1fs", delay / 1000.0);
    }
}
