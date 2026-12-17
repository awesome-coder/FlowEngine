package dev.flowengine.nodes;

import dev.flowengine.model.FieldDefinition;
import dev.flowengine.model.FlowNode;
import dev.flowengine.model.NodeDefinition;
import dev.flowengine.runtime.NodeExecutionContext;
import dev.flowengine.runtime.NodeModule;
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
 * Combines values from multiple input ports with per-input coefficients and
 * {@code + - × ÷} operators, using standard arithmetic precedence.
 */
@Component
public class CalculateNode implements NodeModule {

    private static final String READY_WAIT_KEY = "_calculateInputBuffer";
    private static final NodeDefinition DEFINITION = NodeDefinition.builder("calculate", "Calculate")
            .category("Logic")
            .color("#2563EB")
            .icon("calculator")
            .badge("MATH")
            .description("Combine numeric inputs with standard arithmetic operator precedence.")
            .inputs(2)
            .outputs(1)
            .maxInputs(8)
            .maxOutputs(1)
            .keywords("logic", "math", "calculate", "add", "subtract", "multiply", "divide", "operator")
            .fields(
                    FieldDefinition.builder("property", "Input property", "text")
                            .defaultValue("payload")
                            .placeholder("payload or data.value")
                            .help("Dot path read from each input message. Values must be numeric.")
                            .build(),
                    FieldDefinition.builder("inputs", "Inputs", "json")
                            .defaultValue(List.of())
                            .help("Set each input coefficient and operator. Multiplication and division take precedence over addition and subtraction.")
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
        int decimals = Math.max(-1, Math.min(10, NodeConfig.integer(node, "decimals", 2)));
        List<Map<String, Object>> specs = inputSpecs(node, inputs.size());

        List<Double> values = new ArrayList<>(inputs.size());
        List<Double> coefficients = new ArrayList<>(inputs.size());
        for (int i = 0; i < inputs.size(); i++) {
            double value = toNumber(PropertyPath.get(inputs.get(i), property), i, property);
            double coefficient = number(specs.get(i), "coefficient", 1, i);
            values.add(value);
            coefficients.add(coefficient);
        }

        double additiveTotal = 0;
        double term = values.getFirst() * coefficients.getFirst();
        List<String> operators = new ArrayList<>();
        for (int i = 1; i < values.size(); i++) {
            String operator = normalizeOperator(string(specs.get(i), "operator", "+"));
            operators.add(operator);
            double value = values.get(i) * coefficients.get(i);
            switch (operator) {
                case "+" -> {
                    additiveTotal += term;
                    term = value;
                }
                case "-" -> {
                    additiveTotal += term;
                    term = -value;
                }
                case "*" -> term *= value;
                case "/" -> {
                    if (value == 0.0) throw new IllegalArgumentException("Division by zero");
                    term /= value;
                }
                default -> throw new IllegalArgumentException("Unknown operator: " + operator);
            }
        }
        double result = additiveTotal + term;

        if (!Double.isFinite(result)) {
            throw new IllegalArgumentException("Calculation result is not a finite number");
        }
        Object number = formatNumber(result, decimals);
        Map<String, Object> output = new LinkedHashMap<>();
        Map<String, Object> firstMessage = inputs.stream()
                .filter(java.util.Objects::nonNull)
                .findFirst()
                .orElse(null);
        if (firstMessage != null) output.putAll(firstMessage);
        output.put("payload", number);
        output.put("result", number);
        output.put("inputs", inputs);
        output.put("values", values);
        output.put("coefficients", coefficients);
        output.put("operators", operators);
        ctx.status("green", "= " + number);
        ctx.send(output);
    }

    private void timeout(NodeExecutionContext ctx, int inputCount, long generation) {
        if (ctx.isCancelled()) return;
        InputBuffer buffer = (InputBuffer) ctx.nodeContext().get(READY_WAIT_KEY);
        if (buffer == null) return;
        int received = 0;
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
        while (specs.size() < inputCount) {
            specs.add(Map.of());
        }
        return specs.subList(0, inputCount);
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

    private String normalizeOperator(String operator) {
        return switch (operator == null ? "+" : operator.trim()) {
            case "-", "−" -> "-";
            case "*", "×" -> "*";
            case "/", "÷" -> "/";
            default -> "+";
        };
    }

    private String string(Map<String, Object> spec, String key, String fallback) {
        Object value = spec.get(key);
        return value == null ? fallback : String.valueOf(value);
    }

    private double number(Map<String, Object> spec, String key, double fallback, int index) {
        Object value = spec.get(key);
        if (value == null) return fallback;
        if (value instanceof Number number) return number.doubleValue();
        if (value instanceof String text) {
            try {
                return Double.parseDouble(text.trim());
            } catch (NumberFormatException ignored) {
                // Report malformed coefficients with the input index below.
            }
        }
        throw new IllegalArgumentException("Input " + (index + 1) + " coefficient is not numeric: " + value);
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
