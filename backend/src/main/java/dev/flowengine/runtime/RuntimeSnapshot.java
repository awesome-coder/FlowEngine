package dev.flowengine.runtime;

import java.util.List;

public record RuntimeSnapshot(
        boolean deployed,
        long deploymentId,
        int flows,
        int nodes,
        int endpoints,
        long deployedAt,
        long uptimeMs,
        long messagesProcessed,
        long errors,
        int deployments,
        int connectedClients,
        List<EndpointInfo> endpointList,
        List<String> warnings
) {
}
