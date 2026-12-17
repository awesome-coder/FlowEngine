package dev.flowengine.nodes;

import dev.flowengine.model.FieldDefinition;
import dev.flowengine.model.FlowNode;
import dev.flowengine.model.NodeDefinition;
import dev.flowengine.runtime.NodeExecutionContext;
import dev.flowengine.runtime.NodeModule;
import dev.flowengine.util.NodeConfig;
import dev.flowengine.util.PropertyPath;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Component
public class LogicNode implements NodeModule {

    private static final String READY_WAIT_KEY = "_logicInputBuffer";
    private static final NodeDefinition DEFINITION = NodeDefinition.builder("logic", "Logic")
            .category("Logic")
            .color("#7C3AED")
            .icon("git-branch")
            .badge("BOOL")
            .description("Combine boolean values from multiple inputs with AND, OR, and XOR operators.")
            .inputs(2)
            .outputs(1)
            .maxInputs(8)
            .maxOutputs(1)
            .keywords("logic", "boolean", "and", "or", "xor", "condition")
            .fields(
                    FieldDefinition.builder("property", "Input property", "text")
                            .defaultValue("payload")
                            .placeholder("payload or data.enabled")
                            .help("Read this property from each input message. Values must be true or false.")
                            .build(),
                    FieldDefinition.builder("inputs", "Inputs", "json")
                            .defaultValue(List.of())
                            .help("Select AND, OR, or XOR between inputs. AND is evaluated before XOR, and XOR before OR.")
                            .build(),
                    FieldDefinition.builder("combineTimeout", "Wait timeout (ms)", "number")
                            .defaultValue(5000)
                            .min(100d)
                            .max(60000d)
                            .help("Wait for every configured input port. If an input is missing, the node reports an error after this time.")
                            .build()
            )
            .build();

    @Override
    public String type() { return "logic"; }

    @Override
    public NodeDefinition definition() { return DEFINITION; }

    @Override
    public void execute(NodeExecutionContext ctx, FlowNode node, Map<String, Object> msg) {
        int inputCount = ctx.inputCount();
        if (inputCount <= 0) {
            throw new IllegalArgumentException("Logic node needs at least one input");
        }
        if (inputCount == 1) {
            compute(ctx, node, List.of(ctx.copyMessage(msg)));
            return;
        }

        InputBuffer buffer = buffer(ctx, inputCount);
        List<Map<String, Object>> inputs = null;
        boolean scheduleTimeout = false;
        long scheduledGeneration = 0;

        synchronized (buffer) {
            int port = Math.max(0, Math.min(ctx.inputPort(), inputCount - 1));
            buffer.slots[port] = ctx.copyMessage(msg);
            int received = received(buffer);
            if (received == inputCount) {
                inputs = snapshot(buffer);
                buffer.reset();
            } else {
                ctx.status("blue", "waiting " + received + "/" + inputCount);
                if (!buffer.timerScheduled) {
                    buffer.timerScheduled = true;
                    scheduledGeneration = buffer.generation;
                    scheduleTimeout = true;
                }
            }
        }

        if (scheduleTimeout) {
            long timeout = Math.max(100, NodeConfig.longValue(node, "combineTimeout", 5000));
            long generation = scheduledGeneration;
            ctx.schedule(timeout, () -> timeout(ctx, inputCount, generation));
        }
        if (inputs != null) {
            compute(ctx, node, inputs);
        }
    }

    private void compute(NodeExecutionContext ctx, FlowNode node, List<Map<String, Object>> inputs) {
        String property = NodeConfig.string(node, "property", "payload");
        List<Boolean> values = new ArrayList<>(inputs.size());
        for (int i = 0; i < inputs.size(); i++) {
            values.add(toBoolean(PropertyPath.get(inputs.get(i), property), i, property));
        }

        List<Map<String, Object>> specs = inputSpecs(node, inputs.size());
        boolean result = evaluate(values, specs);
        Map<String, Object> output = new LinkedHashMap<>();
        Map<String, Object> firstMessage = inputs.stream()
                .filter(java.util.Objects::nonNull)
                .findFirst()
                .orElse(null);
        if (firstMessage != null) output.putAll(firstMessage);
        output.put("payload", result);
        output.put("result", result);
        output.put("inputs", inputs);
        output.put("values", values);
        ctx.status(result ? "green" : "grey", "= " + result);
        ctx.send(output);
    }

    private boolean evaluate(List<Boolean> values, List<Map<String, Object>> specs) {
        boolean orTotal = false;
        boolean xorTerm = false;
        boolean andTerm = values.getFirst();
        for (int i = 1; i < values.size(); i++) {
            boolean value = values.get(i);
            String operator = String.valueOf(specs.get(i).getOrDefault("operator", "AND")).toUpperCase(Locale.ROOT);
            switch (operator) {
                case "AND" -> andTerm = andTerm && value;
                case "XOR" -> {
                    xorTerm = xorTerm ^ andTerm;
                    andTerm = value;
                }
                case "OR" -> {
                    xorTerm = xorTerm ^ andTerm;
                    orTotal = orTotal || xorTerm;
                    xorTerm = value;
                    andTerm = value;
                }
                default -> throw new IllegalArgumentException(
                        "Input " + (i + 1) + " has an unknown operator: " + operator);
            }
        }
        return orTotal || xorTerm ^ andTerm;
    }

    private List<Map<String, Object>> inputSpecs(FlowNode node, int inputCount) {
        List<Map<String, Object>> specs = new ArrayList<>();
        Object raw = node.getConfig().get("inputs");
        if (raw instanceof List<?> list) {
            for (Object item : list) {
                if (item instanceof Map<?, ?> map) {
                    Map<String, Object> spec = new LinkedHashMap<>();
                    map.forEach((key, value) -> spec.put(String.valueOf(key), value));
                    specs.add(spec);
                }
            }
        }
        while (specs.size() < inputCount) specs.add(Map.of());
        return specs.subList(0, inputCount);
    }

    private boolean toBoolean(Object value, int index, String property) {
        if (value instanceof Boolean bool) return bool;
        if (value instanceof String text) {
            if ("true".equalsIgnoreCase(text.trim())) return true;
            if ("false".equalsIgnoreCase(text.trim())) return false;
        }
        throw new IllegalArgumentException(
                "Input " + (index + 1) + " (" + property + ") is not a boolean: " + value);
    }

    private void timeout(NodeExecutionContext ctx, int inputCount, long generation) {
        if (ctx.isCancelled()) return;
        InputBuffer buffer = (InputBuffer) ctx.nodeContext().get(READY_WAIT_KEY);
        if (buffer == null) return;
        int received;
        synchronized (buffer) {
            if (buffer.generation != generation) return;
            received = received(buffer);
            if (received == 0) return;
            buffer.reset();
        }
        ctx.error("Timed out waiting for all inputs (" + received + "/" + inputCount + ")");
    }

    private InputBuffer buffer(NodeExecutionContext ctx, int inputCount) {
        return (InputBuffer) ctx.nodeContext().compute(READY_WAIT_KEY, (key, existing) ->
                existing instanceof InputBuffer buffer && buffer.slots.length == inputCount
                        ? buffer
                        : new InputBuffer(inputCount));
    }

    private int received(InputBuffer buffer) {
        int count = 0;
        for (Map<String, Object> slot : buffer.slots) if (slot != null) count++;
        return count;
    }

    private List<Map<String, Object>> snapshot(InputBuffer buffer) {
        return new ArrayList<>(Arrays.asList(buffer.slots));
    }

    private static final class InputBuffer {
        private final Map<String, Object>[] slots;
        private boolean timerScheduled;
        private long generation;

        @SuppressWarnings("unchecked")
        private InputBuffer(int inputCount) {
            this.slots = new Map[inputCount];
        }

        private void reset() {
            Arrays.fill(slots, null);
            timerScheduled = false;
            generation++;
        }
    }
}
