package dev.flowengine.model;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;
import java.util.Objects;

/**
 * Describes a node that is available in the editor palette and can be deployed
 * by the runtime. Definitions are deliberately serializable so the React
 * editor can render entirely data-driven configuration forms.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record NodeDefinition(
        String type,
        String name,
        String category,
        String color,
        String icon,
        String description,
        int inputs,
        int outputs,
        int maxInputs,
        int maxOutputs,
        List<String> outputLabels,
        List<FieldDefinition> fields,
        String source,
        String plugin,
        String badge,
        List<String> keywords
) {
    public static final int DEFAULT_MAX_PORTS = 8;

    public NodeDefinition {
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(name, "name");
        inputs = Math.max(0, inputs);
        outputs = Math.max(0, outputs);
        maxInputs = Math.max(inputs, maxInputs);
        maxOutputs = Math.max(outputs, maxOutputs);
        fields = fields == null ? List.of() : List.copyOf(fields);
        outputLabels = outputLabels == null ? List.of() : List.copyOf(outputLabels);
        keywords = keywords == null ? List.of() : List.copyOf(keywords);
        category = category == null ? "General" : category;
        color = color == null ? "#64748b" : color;
        icon = icon == null ? "box" : icon;
        source = source == null ? "builtin" : source;
    }

    public static Builder builder(String type, String name) {
        return new Builder(type, name);
    }

    public static final class Builder {
        private final String type;
        private final String name;
        private String category = "General";
        private String color = "#64748b";
        private String icon = "box";
        private String description = "";
        private int inputs = 1;
        private int outputs = 1;
        private int maxInputs = -1;
        private int maxOutputs = -1;
        private List<String> outputLabels = List.of();
        private List<FieldDefinition> fields = List.of();
        private String source = "builtin";
        private String plugin;
        private String badge;
        private List<String> keywords = List.of();

        private Builder(String type, String name) {
            this.type = type;
            this.name = name;
        }

        public Builder category(String category) { this.category = category; return this; }
        public Builder color(String color) { this.color = color; return this; }
        public Builder icon(String icon) { this.icon = icon; return this; }
        public Builder description(String description) { this.description = description; return this; }
        public Builder inputs(int inputs) { this.inputs = inputs; return this; }
        public Builder outputs(int outputs) { this.outputs = outputs; return this; }
        public Builder maxInputs(int maxInputs) { this.maxInputs = maxInputs; return this; }
        public Builder maxOutputs(int maxOutputs) { this.maxOutputs = maxOutputs; return this; }
        public Builder outputLabels(String... labels) { this.outputLabels = List.of(labels); return this; }
        public Builder fields(FieldDefinition... fields) { this.fields = List.of(fields); return this; }
        public Builder fields(List<FieldDefinition> fields) { this.fields = fields; return this; }
        public Builder source(String source) { this.source = source; return this; }
        public Builder plugin(String plugin) { this.plugin = plugin; return this; }
        public Builder badge(String badge) { this.badge = badge; return this; }
        public Builder keywords(String... keywords) { this.keywords = List.of(keywords); return this; }

        public NodeDefinition build() {
            int effectiveMaxInputs = maxInputs >= 0 ? maxInputs
                    : (inputs > 0 ? DEFAULT_MAX_PORTS : 0);
            int effectiveMaxOutputs = maxOutputs >= 0 ? maxOutputs
                    : (outputs > 0 ? DEFAULT_MAX_PORTS : 0);
            return new NodeDefinition(type, name, category, color, icon, description, inputs, outputs,
                    effectiveMaxInputs, effectiveMaxOutputs, outputLabels, fields, source, plugin, badge, keywords);
        }
    }
}
