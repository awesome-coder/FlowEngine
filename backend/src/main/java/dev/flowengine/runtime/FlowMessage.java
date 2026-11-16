package dev.flowengine.runtime;

import java.util.Map;

/**
 * Internal message envelope. {@link #data()} is what user scripts see as
 * {@code msg}; the HTTP exchange is attached out-of-band.
 */
public record FlowMessage(Map<String, Object> data, HttpExchange http, String traceId, int hops, int inputPort) {
}
