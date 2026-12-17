package dev.flowengine.nodes;

import dev.flowengine.model.FieldDefinition;
import dev.flowengine.model.FieldDefinition.FieldOption;
import dev.flowengine.model.FlowNode;
import dev.flowengine.model.NodeDefinition;
import dev.flowengine.runtime.NodeExecutionContext;
import dev.flowengine.runtime.NodeModule;
import dev.flowengine.util.NodeConfig;
import dev.flowengine.util.PropertyPath;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

@Component
public class CompareNode implements NodeModule {

    private static final String READY_WAIT_KEY = "_compareInputBuffer";
    private static final NodeDefinition DEFINITION = NodeDefinition.builder("compare", "Compare")
            .category("Logic")
            .color("#0EA5E9")
            .icon("git-branch")
            .badge("BOOL")
            .description("Compare a property from two input messages and output true or false.")
            .inputs(2)
            .maxInputs(2)
            .outputs(1)
            .keywords("logic", "compare", "comparison", "greater", "less", "equal", "condition")
            .fields(
                    FieldDefinition.builder("property", "Property", "text")
                            .defaultValue("payload")
                            .placeholder("payload.count")
                            .required(true)
                            .help("Read this property from both input messages.")
                            .build(),
                    FieldDefinition.select("operator", "Operator", "gt",
                            FieldOption.of("gt", "Greater than (>)"),
                            FieldOption.of("gte", "Greater than or equal (≥)"),
                            FieldOption.of("lt", "Less than (<)"),
                            FieldOption.of("lte", "Less than or equal (≤)"),
                            FieldOption.of("eq", "Equal (=)"),
                            FieldOption.of("neq", "Not equal (≠)")),
                    FieldDefinition.builder("combineTimeout", "Wait timeout (ms)", "number")
                            .defaultValue(5000)
                            .min(100d)
                            .max(60000d)
                            .help("Wait for both input ports. If either input is missing, the node reports an error after this time.")
                            .build()
            )
            .build();

    @Override
    public String type() { return "compare"; }

    @Override
    public NodeDefinition definition() { return DEFINITION; }

    @Override
    public void execute(NodeExecutionContext ctx, FlowNode node, Map<String, Object> msg) {
        if (ctx.inputCount() != 2) {
            throw new IllegalArgumentException("Compare node requires exactly two input ports");
        }

        InputBuffer buffer = buffer(ctx);
        List<Map<String, Object>> inputs = null;
        boolean scheduleTimeout = false;
        long scheduledGeneration = 0;
        synchronized (buffer) {
            int port = Math.max(0, Math.min(ctx.inputPort(), 1));
            buffer.slots[port] = ctx.copyMessage(msg);
            int received = received(buffer);
            if (received == 2) {
                inputs = Arrays.asList(buffer.slots.clone());
                buffer.reset();
            } else {
                ctx.status("blue", "waiting " + received + "/2");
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
            ctx.schedule(timeout, () -> timeout(ctx, generation));
        }
        if (inputs != null) compute(ctx, node, inputs);
    }

    private void compute(NodeExecutionContext ctx, FlowNode node, List<Map<String, Object>> inputs) {
        String property = NodeConfig.string(node, "property", "payload");
        Object left = PropertyPath.get(inputs.get(0), property);
        Object right = PropertyPath.get(inputs.get(1), property);
        String operator = NodeConfig.string(node, "operator", "gt");
        boolean result = evaluate(left, right, operator);

        Map<String, Object> output = ctx.copyMessage(inputs.get(0));
        output.put("payload", result);
        output.put("result", result);
        output.put("values", Arrays.asList(left, right));
        ctx.status(result ? "green" : "grey",
                left + " " + operatorSymbol(operator) + " " + right + " = " + result);
        ctx.send(output);
    }

    private String operatorSymbol(String operator) {
        return switch (operator) {
            case "gt" -> ">";
            case "gte" -> ">=";
            case "lt" -> "<";
            case "lte" -> "<=";
            case "eq" -> "==";
            case "neq" -> "!=";
            default -> operator;
        };
    }

    private boolean evaluate(Object left, Object right, String operator) {
        if ("eq".equals(operator)) return equalsValue(left, right);
        if ("neq".equals(operator)) return !equalsValue(left, right);
        if (left == null || right == null) return false;
        int comparison = compare(left, right);
        return switch (operator) {
            case "gt" -> comparison > 0;
            case "gte" -> comparison >= 0;
            case "lt" -> comparison < 0;
            case "lte" -> comparison <= 0;
            default -> throw new IllegalArgumentException("Unknown comparison operator: " + operator);
        };
    }

    private boolean equalsValue(Object left, Object right) {
        if (left instanceof Number leftNumber && right instanceof Number rightNumber) {
            return Double.compare(leftNumber.doubleValue(), rightNumber.doubleValue()) == 0;
        }
        return Objects.equals(left, right);
    }

    private int compare(Object left, Object right) {
        if (left instanceof Number leftNumber && right instanceof Number rightNumber) {
            return Double.compare(leftNumber.doubleValue(), rightNumber.doubleValue());
        }
        if (left instanceof String leftString && right instanceof String rightString) {
            return leftString.compareTo(rightString);
        }
        throw new IllegalArgumentException("Ordering comparisons require two numbers or two strings");
    }

    private InputBuffer buffer(NodeExecutionContext ctx) {
        return (InputBuffer) ctx.nodeContext().compute(READY_WAIT_KEY,
                (key, existing) -> existing instanceof InputBuffer buffer ? buffer : new InputBuffer());
    }

    private int received(InputBuffer buffer) {
        int count = 0;
        for (Map<String, Object> slot : buffer.slots) if (slot != null) count++;
        return count;
    }

    private void timeout(NodeExecutionContext ctx, long generation) {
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
        ctx.error("Timed out waiting for both inputs (" + received + "/2)");
    }

    private static final class InputBuffer {
        private final Map<String, Object>[] slots = new Map[2];
        private boolean timerScheduled;
        private long generation;

        private void reset() {
            Arrays.fill(slots, null);
            timerScheduled = false;
            generation++;
        }
    }
}
