package dev.flowengine.runtime;

public record EndpointInfo(
        String method,
        String path,
        String url,
        String flowId,
        String flowName,
        String nodeId,
        String nodeName
) {
}
