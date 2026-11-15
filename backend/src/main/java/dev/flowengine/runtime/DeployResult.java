package dev.flowengine.runtime;

import java.util.List;

public record DeployResult(
        long deploymentId,
        long deployedAt,
        int flows,
        int nodes,
        int endpoints,
        List<String> warnings,
        List<EndpointInfo> endpointList
) {
}
