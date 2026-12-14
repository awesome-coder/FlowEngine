package dev.flowengine.nodes;

import dev.flowengine.model.FieldDefinition;
import dev.flowengine.model.FieldDefinition.FieldOption;
import dev.flowengine.model.FlowNode;
import dev.flowengine.model.NodeDefinition;
import dev.flowengine.runtime.NodeExecutionContext;
import dev.flowengine.runtime.NodeModule;
import dev.flowengine.util.MathExpression;
import dev.flowengine.util.NodeConfig;
import dev.flowengine.util.PropertyPath;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Combines values from multiple input ports with a fixed arithmetic operation
 * or a user-provided expression such as {@code (a + b) * c}.
 */
@Component
public class CalculateNode implements NodeModule {

    private static final String READY_WAIT_KEY = "_calculateInputBuffer";
    private static final NodeDefinition DEFINITION = NodeDefinition.builder("calculate", "Calculate")
            .category("Logic")
            .color("#2563EB")
            .icon("calculator")
            .badge("MATH")
            .description("Calculate a result from multiple numeric inputs using + − × ÷ or a custom expression.")
            .inputs(2)
            .outputs(1)
            .maxInputs(8)
            .maxOutputs(1)
            .keywords("logic", "math", "calculate", "add", "subtract", "multiply", "divide", "formula", "expression")
            .fields(
                    FieldDefinition.select("operation", "Operation", "expression",
                            FieldOption.of("expression", "Custom expression"),
                            FieldOption.of("add", "Add all inputs"),
                            FieldOption.of("subtract", "Subtract (first − others)"),
                            FieldOption.of("multiply", "Multiply all inputs"),
                            FieldOption.of("divide", "Divide (first ÷ others)")),
                    FieldDefinition.builder("expression", "Expression", "text")
                            .defaultValue("a + b")
                            .placeholder("(a + b) * c")
                            .help("Variables a, b, c... or input1, input2... match input ports in order. Supports + - * / % and parentheses.")
                            .build(),
                    FieldDefinition.builder("property", "Input property", "text")
                            .defaultValue("payload")
                            .placeholder("payload")
                            .help("Dot path to the value in each incoming message. Values must be numeric.")
                            .build(),
                    FieldDefinition.builder("resultProperty", "Result property", "text")
                            .defaultValue("payload")
                            .placeholder("payload")
                            .help("Dot path where the calculated result is written.")
                            .build(),
                    FieldDefinition.builder("decimals", "Decimal places", "number")
                            .defaultValue(2)
                            .min(-1d)
                            .max(10d)
                            .help("-1 keeps full precision; 0–10 rounds the result.")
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
    public String type() { return "calculate"; }

    @Override
    public NodeDefinition definition() { return DEFINITION; }

    @Override
    public void execute(NodeExecutionContext ctx, FlowNode node, Map<String, Object> msg) {
        int inputCount = ctx.inputCount();
        if (inputCount <= 0) {
            throw new IllegalArgumentException("Calculate node needs at least one input");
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
            if (buffer.slots[port] == null) buffer.filled++;
            buffer.slots[port] = ctx.copyMessage(msg);
            if (buffer.filled == inputCount) {
                inputs = snapshot(buffer);
                buffer.reset();
            } else {
                ctx.status("blue", "waiting " + buffer.filled + "/" + inputCount);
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
            ctx.schedule(timeout, () -> timeout(ctx, node, inputCount, generation));
        }
        if (inputs != null) {
            compute(ctx, node, inputs);
        }
    }

    private void compute(NodeExecutionContext ctx, FlowNode node, List<Map<String, Object>> inputs) {
        String operation = NodeConfig.string(node, "operation", "expression");
        String expression = NodeConfig.string(node, "expression", "a + b");
        String property = NodeConfig.string(node, "property", "payload");
        String resultProperty = NodeConfig.string(node, "resultProperty", "payload");
        int decimals = Math.max(-1, Math.min(10, NodeConfig.integer(node, "decimals", 2)));

        List<Double> values = new ArrayList<>(inputs.size());
        for (int i = 0; i < inputs.size(); i++) {
            Object raw = PropertyPath.get(inputs.get(i), property);
            values.add(toNumber(raw, i, property));
        }

        double result = switch (operation) {
            case "add" -> add(values);
            case "subtract" -> subtract(values);
            case "multiply" -> multiply(values);
            case "divide" -> divide(values);
            case "expression" -> MathExpression.evaluate(expression, values);
            default -> throw new IllegalArgumentException("Unknown Calculate operation: " + operation);
        };
        if (!Double.isFinite(result)) {
            throw new IllegalArgumentException("Calculation result is not a finite number");
        }
        Object number = formatNumber(result, decimals);
        Map<String, Object> output = new LinkedHashMap<>(inputs.getFirst());
        PropertyPath.set(output, resultProperty, number);
        output.put("inputs", inputs);
        output.put("values", values);
        output.put("operation", operation);
        if ("expression".equals(operation)) output.put("expression", expression);
        ctx.status("green", "= " + number);
        ctx.send(output);
    }

    private void timeout(NodeExecutionContext ctx, FlowNode node, int inputCount, long generation) {
        if (ctx.isCancelled()) return;
        InputBuffer buffer = (InputBuffer) ctx.nodeContext().get(READY_WAIT_KEY);
        if (buffer == null) return;
        int filled = 0;
        synchronized (buffer) {
            if (buffer.generation != generation || buffer.filled == 0) return;
            filled = buffer.filled;
            buffer.reset();
        }
        ctx.error("Timed out waiting for all inputs (" + filled + "/" + inputCount + ")");
    }

    private InputBuffer buffer(NodeExecutionContext ctx, int inputCount) {
        return (InputBuffer) ctx.nodeContext().compute(READY_WAIT_KEY, (key, existing) ->
                existing instanceof InputBuffer buffer && buffer.slots.length == inputCount
                        ? buffer
                        : new InputBuffer(inputCount));
    }

    private List<Map<String, Object>> snapshot(InputBuffer buffer) {
        return new ArrayList<>(Arrays.asList(buffer.slots));
    }

    private double toNumber(Object value, int index, String property) {
        if (value instanceof Number number) return number.doubleValue();
        if (value instanceof String text && !text.isBlank()) {
            try {
                return Double.parseDouble(text.trim());
            } catch (NumberFormatException ignored) {
                // Report the value below with a consistent, readable message.
            }
        }
        throw new IllegalArgumentException(
                "Input " + (index + 1) + " (" + property + ") is not numeric: " + value);
    }

    private double add(List<Double> values) {
        double result = 0;
        for (double value : values) result += value;
        return result;
    }

    private double subtract(List<Double> values) {
        double result = values.getFirst();
        for (int i = 1; i < values.size(); i++) result -= values.get(i);
        return result;
    }

    private double multiply(List<Double> values) {
        double result = 1;
        for (double value : values) result *= value;
        return result;
    }

    private double divide(List<Double> values) {
        double result = values.getFirst();
        for (int i = 1; i < values.size(); i++) {
            double divisor = values.get(i);
            if (divisor == 0.0) throw new IllegalArgumentException("Division by zero");
            result /= divisor;
        }
        return result;
    }

    private Object formatNumber(double value, int decimals) {
        double rounded = value;
        if (decimals >= 0) {
            rounded = BigDecimal.valueOf(value)
                    .setScale(decimals, RoundingMode.HALF_UP)
                    .doubleValue();
        }
        if (rounded == Math.rint(rounded) && Math.abs(rounded) <= 9_007_199_254_740_991d) {
            return (long) rounded;
        }
        return rounded;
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
