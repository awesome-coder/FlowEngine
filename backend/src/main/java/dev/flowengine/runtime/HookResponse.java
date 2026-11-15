package dev.flowengine.runtime;

import java.util.Map;

public record HookResponse(int status, Map<String, String> headers, byte[] body) {
}
