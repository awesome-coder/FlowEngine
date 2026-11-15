package dev.flowengine.model;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;
import java.util.Objects;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record FieldDefinition(
        String name,
        String label,
        String type,
        Object defaultValue,
        List<FieldOption> options,
        String placeholder,
        String help,
        boolean required,
        Double min,
        Double max,
        Integer rows,
        String language
) {
    public FieldDefinition {
        Objects.requireNonNull(name, "name");
        label = label == null ? name : label;
        type = type == null ? "text" : type;
        options = options == null ? List.of() : List.copyOf(options);
        required = required || "code".equals(type);
    }

    public static Builder builder(String name, String label, String type) {
        return new Builder(name, label, type);
    }

    public static FieldDefinition text(String name, String label, String defaultValue, String placeholder, String help) {
        return builder(name, label, "text").defaultValue(defaultValue).placeholder(placeholder).build();
    }

    public static FieldDefinition text(String name, String label, String defaultValue) {
        return text(name, label, defaultValue, null, null);
    }

    public static FieldDefinition textarea(String name, String label, String defaultValue, int rows) {
        return builder(name, label, "textarea").defaultValue(defaultValue).rows(rows).build();
    }

    public static FieldDefinition code(String name, String label, String defaultValue, String language) {
        return builder(name, label, "code").defaultValue(defaultValue).language(language).build();
    }

    public static FieldDefinition number(String name, String label, Number defaultValue, Double min, Double max) {
        return builder(name, label, "number").defaultValue(defaultValue).min(min).max(max).build();
    }

    public static FieldDefinition bool(String name, String label, boolean defaultValue) {
        return builder(name, label, "boolean").defaultValue(defaultValue).build();
    }

    public static FieldDefinition select(String name, String label, String defaultValue, FieldOption... options) {
        return builder(name, label, "select").defaultValue(defaultValue).options(List.of(options)).build();
    }

    public static FieldDefinition json(String name, String label, Object defaultValue) {
        return builder(name, label, "json").defaultValue(defaultValue).build();
    }

    public static FieldDefinition secret(String name, String label, String placeholder) {
        return builder(name, label, "password").placeholder(placeholder).build();
    }

    public record FieldOption(String value, String label) {
        public static FieldOption of(String value) {
            return new FieldOption(value, value);
        }

        public static FieldOption of(String value, String label) {
            return new FieldOption(value, label);
        }
    }

    public static final class Builder {
        private final String name;
        private final String label;
        private final String type;
        private Object defaultValue;
        private List<FieldOption> options = List.of();
        private String placeholder;
        private String help;
        private boolean required;
        private Double min;
        private Double max;
        private Integer rows;
        private String language;

        private Builder(String name, String label, String type) {
            this.name = name;
            this.label = label;
            this.type = type;
        }

        public Builder defaultValue(Object defaultValue) { this.defaultValue = defaultValue; return this; }
        public Builder options(List<FieldOption> options) { this.options = options; return this; }
        public Builder placeholder(String placeholder) { this.placeholder = placeholder; return this; }
        public Builder help(String help) { this.help = help; return this; }
        public Builder required(boolean required) { this.required = required; return this; }
        public Builder min(Double min) { this.min = min; return this; }
        public Builder max(Double max) { this.max = max; return this; }
        public Builder rows(Integer rows) { this.rows = rows; return this; }
        public Builder language(String language) { this.language = language; return this; }

        public FieldDefinition build() {
            return new FieldDefinition(name, label, type, defaultValue, options, placeholder, help, required,
                    min, max, rows, language);
        }
    }
}
