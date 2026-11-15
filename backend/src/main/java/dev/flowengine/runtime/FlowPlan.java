package dev.flowengine.runtime;

import dev.flowengine.model.FlowEdge;
import dev.flowengine.model.FlowNode;
import dev.flowengine.model.Workspace;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

final class FlowPlan {

    final Workspace.Flow flow;
    final Map<String, FlowNode> nodes = new LinkedHashMap<>();
    final Map<String, List<FlowEdge>> outgoing = new HashMap<>();
    final Map<String, Map<String, Object>> nodeContexts = new ConcurrentHashMap<>();
    final Map<String, Object> flowContext = new ConcurrentHashMap<>();

    FlowPlan(Workspace.Flow flow) {
        this.flow = flow;
        for (FlowNode node : flow.getNodes()) {
            nodes.put(node.getId(), node);
            nodeContexts.put(node.getId(), new ConcurrentHashMap<>());
        }
        for (FlowEdge edge : flow.getEdges()) {
            outgoing.computeIfAbsent(key(edge.getSource(), edge.getSourcePort()), ignored -> new ArrayList<>())
                    .add(edge);
        }
    }

    List<FlowEdge> edgesFrom(String nodeId, int output) {
        return outgoing.getOrDefault(key(nodeId, output), List.of());
    }

    private static String key(String nodeId, int output) {
        return nodeId + "#" + output;
    }
}
