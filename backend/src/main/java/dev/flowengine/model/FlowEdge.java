package dev.flowengine.model;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.UUID;

@JsonInclude(JsonInclude.Include.NON_NULL)
public class FlowEdge {

    private String id = UUID.randomUUID().toString();
    private String source;
    private String target;
    private int sourcePort;
    private int targetPort;

    public FlowEdge() {
    }

    public FlowEdge(String id, String source, String target, int sourcePort, int targetPort) {
        this.id = id;
        this.source = source;
        this.target = target;
        this.sourcePort = sourcePort;
        this.targetPort = targetPort;
    }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getSource() { return source; }
    public void setSource(String source) { this.source = source; }
    public String getTarget() { return target; }
    public void setTarget(String target) { this.target = target; }
    public int getSourcePort() { return sourcePort; }
    public void setSourcePort(int sourcePort) { this.sourcePort = sourcePort; }
    public int getTargetPort() { return targetPort; }
    public void setTargetPort(int targetPort) { this.targetPort = targetPort; }

    public void normalize() {
        if (id == null || id.isBlank()) id = UUID.randomUUID().toString();
        if (sourcePort < 0) sourcePort = 0;
        if (targetPort < 0) targetPort = 0;
    }
}
