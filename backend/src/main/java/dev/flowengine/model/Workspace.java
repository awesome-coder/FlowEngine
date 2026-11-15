package dev.flowengine.model;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * A complete editor workspace. A workspace contains one or more flow tabs and
 * is persisted as a single JSON document.
 */
public class Workspace {

    private String id = UUID.randomUUID().toString();
    private String name = "My Workspace";
    private String activeFlowId;
    @Valid
    @NotEmpty
    private List<Flow> flows = new ArrayList<>();
    private long updatedAt = System.currentTimeMillis();
    private int version = 1;

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getActiveFlowId() { return activeFlowId; }
    public void setActiveFlowId(String activeFlowId) { this.activeFlowId = activeFlowId; }
    public List<Flow> getFlows() { return flows; }
    public void setFlows(List<Flow> flows) { this.flows = flows == null ? new ArrayList<>() : flows; }
    public long getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(long updatedAt) { this.updatedAt = updatedAt; }
    public int getVersion() { return version; }
    public void setVersion(int version) { this.version = version; }

    public Flow findFlow(String flowId) {
        if (flows == null) return null;
        return flows.stream().filter(f -> f.getId().equals(flowId)).findFirst().orElse(null);
    }

    public void normalize() {
        if (id == null || id.isBlank()) id = UUID.randomUUID().toString();
        if (name == null || name.isBlank()) name = "My Workspace";
        if (flows == null) flows = new ArrayList<>();
        for (Flow flow : flows) flow.normalize();
        if (activeFlowId == null || findFlow(activeFlowId) == null) {
            activeFlowId = flows.isEmpty() ? null : flows.getFirst().getId();
        }
        updatedAt = System.currentTimeMillis();
    }

    public static class Flow {
        @NotBlank
        private String id = UUID.randomUUID().toString();
        @NotBlank
        private String name = "Flow";
        private List<FlowNode> nodes = new ArrayList<>();
        private List<FlowEdge> edges = new ArrayList<>();

        public String getId() { return id; }
        public void setId(String id) { this.id = id; }
        public String getName() { return name; }
        public void setName(String name) { this.name = name; }
        public List<FlowNode> getNodes() { return nodes; }
        public void setNodes(List<FlowNode> nodes) { this.nodes = nodes == null ? new ArrayList<>() : nodes; }
        public List<FlowEdge> getEdges() { return edges; }
        public void setEdges(List<FlowEdge> edges) { this.edges = edges == null ? new ArrayList<>() : edges; }

        public void normalize() {
            if (id == null || id.isBlank()) id = UUID.randomUUID().toString();
            if (name == null || name.isBlank()) name = "Flow";
            if (nodes == null) nodes = new ArrayList<>();
            if (edges == null) edges = new ArrayList<>();
            for (FlowNode node : nodes) node.normalize();
            for (FlowEdge edge : edges) edge.normalize();
        }
    }
}
