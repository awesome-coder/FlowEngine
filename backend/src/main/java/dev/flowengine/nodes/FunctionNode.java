package dev.flowengine.nodes;

import dev.flowengine.js.JavaScriptEngine;
import dev.flowengine.js.ScriptHost;
import dev.flowengine.model.FieldDefinition;
import dev.flowengine.model.FieldDefinition.FieldOption;
import dev.flowengine.model.FlowNode;
import dev.flowengine.model.NodeDefinition;
import dev.flowengine.runtime.NodeExecutionContext;
import dev.flowengine.runtime.NodeModule;
import dev.flowengine.util.NodeConfig;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Component
public class FunctionNode implements NodeModule {

    public static final String DEFAULT_CODE = """
            // msg is a plain JavaScript object.
            // Return a message, or use node.send(msg) for fan-out.
            const name = typeof msg.payload === "string" ? msg.payload : "world";
            msg.topic = "greeting";
            msg.payload = {
              message: `Hello, ${name}!`,
              processedAt: new Date().toISOString(),
              engine: "FlowEngine"
            };
            node.status({ fill: "green", shape: "dot", text: "enriched" });
            return msg;""";

    private static final String INPUT_BUFFER_KEY = "__functionInputBuffer";
    private static final NodeDefinition DEFINITION = NodeDefinition.builder("function", "Function")
            .category("Function")
            .color("#8B5CF6")
            .icon("code2")
            .badge("JS")
            .description("Transform messages with JavaScript running inside the Java runtime.")
            .inputs(1)
            .outputs(1)
            .outputLabels("out")
            .keywords("javascript", "script", "code", "transform", "join", "combine")
            .fields(
                    FieldDefinition.builder("code", "JavaScript", "code")
                            .defaultValue(DEFAULT_CODE)
                            .language("javascript")
                            .help("Globals: msg, node, context, flow, global, env, console. Return a message or call node.send().")
                            .build(),
                    FieldDefinition.select("inputMode", "Input mode", "auto",
                            FieldOption.of("auto", "Auto — combine when multiple inputs"),
                            FieldOption.of("each", "Each message separately"),
                            FieldOption.of("combine", "Combine by input port")),
                    FieldDefinition.builder("combineTimeout", "Combine timeout (ms)", "number")
                            .defaultValue(5000)
                            .min(100d)
                            .max(60000d)
                            .help("When combining inputs, flush partial arrays after this time. Missing slots are null.")
                            .build()
            )
            .build();

    private final JavaScriptEngine engine;

    public FunctionNode(JavaScriptEngine engine) {
        this.engine = engine;
    }

    @Override
    public String type() { return "function"; }

    @Override
    public NodeDefinition definition() { return DEFINITION; }

    @Override
    public void execute(NodeExecutionContext ctx, FlowNode node, Map<String, Object> msg) {
        int inputCount = ctx.inputCount();
        String mode = NodeConfig.string(node, "inputMode", "auto");
        boolean combine = inputCount > 1
                && ("combine".equals(mode) || "auto".equals(mode));
        if (!combine) {
            run(ctx, node, msg);
            return;
        }

        InputBuffer buffer = buffer(ctx, inputCount);
        Map<String, Object> combined = null;
        boolean scheduleTimeout = false;
        long scheduledGeneration = 0;
        int waiting = 0;

        synchronized (buffer) {
            int port = Math.max(0, Math.min(ctx.inputPort(), inputCount - 1));
            if (buffer.slots[port] == null) buffer.filled++;
            buffer.slots[port] = ctx.copyMessage(msg);
            waiting = buffer.filled;
            if (buffer.filled == inputCount) {
                List<Map<String, Object>> inputs = snapshot(buffer);
                buffer.reset();
                combined = combineMessage(inputs, false);
            } else {
                ctx.status("blue", "waiting " + waiting + "/" + inputCount);
                if (!buffer.timerScheduled) {
                    buffer.timerScheduled = true;
                    scheduledGeneration = buffer.generation;
                    scheduleTimeout = true;
                }
            }
        }

        if (scheduleTimeout) {
            scheduleTimeout(ctx, node, inputCount, scheduledGeneration);
        }
        if (combined != null) {
            ctx.status("blue", "combined " + inputCount + "/" + inputCount);
            run(ctx, node, combined);
        }
    }

    private void run(NodeExecutionContext ctx, FlowNode node, Map<String, Object> msg) {
        String code = NodeConfig.string(node, "code", DEFAULT_CODE);
        ScriptHost host = new dev.flowengine.js.NodeScriptHost(ctx, node, "function", ctx.outputCount());
        Object returned = engine.executeFunction(code, msg, host);
        engine.dispatchReturn(returned, host);
    }

    private InputBuffer buffer(NodeExecutionContext ctx, int inputCount) {
        return (InputBuffer) ctx.nodeContext().compute(INPUT_BUFFER_KEY, (key, existing) ->
                existing instanceof InputBuffer buffer && buffer.slots.length == inputCount
                        ? buffer
                        : new InputBuffer(inputCount));
    }

    private List<Map<String, Object>> snapshot(InputBuffer buffer) {
        return new ArrayList<>(Arrays.asList(buffer.slots));
    }

    private void scheduleTimeout(NodeExecutionContext ctx, FlowNode node, int inputCount, long generation) {
        long timeout = Math.max(100, NodeConfig.longValue(node, "combineTimeout", 5000));
        ctx.schedule(timeout, () -> flushTimeout(ctx, node, inputCount, generation));
    }

    private void flushTimeout(NodeExecutionContext ctx, FlowNode node, int inputCount, long generation) {
        if (ctx.isCancelled()) return;
        InputBuffer buffer = (InputBuffer) ctx.nodeContext().get(INPUT_BUFFER_KEY);
        if (buffer == null) return;
        Map<String, Object> combined = null;
        int filled = 0;
        synchronized (buffer) {
            if (buffer.generation != generation || buffer.filled == 0) return;
            filled = buffer.filled;
            List<Map<String, Object>> inputs = snapshot(buffer);
            buffer.reset();
            combined = combineMessage(inputs, true);
        }
        if (combined == null) return;
        ctx.status("yellow", "timeout " + filled + "/" + inputCount);
        run(ctx, node, combined);
    }

    private Map<String, Object> combineMessage(List<Map<String, Object>> inputs, boolean incomplete) {
        List<Object> payloads = new ArrayList<>(inputs.size());
        List<Object> topics = new ArrayList<>(inputs.size());
        for (Map<String, Object> input : inputs) {
            payloads.add(input == null ? null : input.get("payload"));
            topics.add(input == null ? null : input.get("topic"));
        }
        Map<String, Object> combined = new LinkedHashMap<>();
        combined.put("payload", payloads);
        combined.put("inputs", inputs);
        combined.put("topics", topics);
        combined.put("inputCount", inputs.size());
        if (incomplete) combined.put("incomplete", true);
        Object firstTopic = topics.stream().filter(java.util.Objects::nonNull).findFirst().orElse(null);
        if (firstTopic != null) combined.put("topic", firstTopic);
        return combined;
    }

    private static final class InputBuffer {
        private final Map<String, Object>[] slots;
        private int filled;
        private boolean timerScheduled;
        private long generation;

        @SuppressWarnings("unchecked")
        private InputBuffer(int inputCount) {
            this.slots = new Map[inputCount];
        }

        private void reset() {
            Arrays.fill(slots, null);
            filled = 0;
            timerScheduled = false;
            generation++;
        }
    }
}
