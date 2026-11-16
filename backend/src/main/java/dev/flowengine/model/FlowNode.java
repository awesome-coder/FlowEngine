package dev.flowengine.model;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

@JsonInclude(JsonInclude.Include.NON_NULL)
public class FlowNode {

    private String id = UUID.randomUUID().toString();
    private String type;
    private String name;
    private Map<String, Object> config = new LinkedHashMap<>();
    private double x;
    private double y;
    private boolean disabled;
    private Integer inputCount;
    private Integer outputCount;

    public FlowNode() {
    }

    public FlowNode(String id, String type, String name, double x, double y, Map<String, Object> config) {
        this.id = id;
        this.type = type;
        this.name = name;
        this.x = x;
        this.y = y;
        this.config = config == null ? new LinkedHashMap<>() : new LinkedHashMap<>(config);
    }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getType() { return type; }
    public void setType(String type) { this.type = type; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public Map<String, Object> getConfig() { return config; }
    public void setConfig(Map<String, Object> config) {
        this.config = config == null ? new LinkedHashMap<>() : config;
    }
    public double getX() { return x; }
    public void setX(double x) { this.x = x; }
    public double getY() { return y; }
    public void setY(double y) { this.y = y; }
    public boolean isDisabled() { return disabled; }
    public void setDisabled(boolean disabled) { this.disabled = disabled; }
    public Integer getInputCount() { return inputCount; }
    public void setInputCount(Integer inputCount) {
        this.inputCount = inputCount == null ? null : Math.max(0, inputCount);
    }
    public Integer getOutputCount() { return outputCount; }
    public void setOutputCount(Integer outputCount) {
        this.outputCount = outputCount == null ? null : Math.max(0, outputCount);
    }

    public int effectiveInputs(NodeDefinition definition) {
        return inputCount == null ? definition.inputs() : Math.max(0, inputCount);
    }

    public int effectiveOutputs(NodeDefinition definition) {
        return outputCount == null ? definition.outputs() : Math.max(0, outputCount);
    }

    public void normalize() {
        if (id == null || id.isBlank()) id = UUID.randomUUID().toString();
        if (config == null) config = new LinkedHashMap<>();
    }
}
