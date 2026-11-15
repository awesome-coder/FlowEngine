package dev.flowengine.runtime;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Internal request/response exchange for HTTP-in flows. The exchange travels
 * alongside the message without being exposed in the user payload.
 */
public final class HttpExchange {

    private final String method;
    private final String path;
    private final CompletableFuture<HookResponse> response = new CompletableFuture<>();
    private final AtomicBoolean responded = new AtomicBoolean();

    public HttpExchange(String method, String path) {
        this.method = method;
        this.path = path;
    }

    public String method() { return method; }
    public String path() { return path; }

    public boolean complete(int status, java.util.Map<String, String> headers, byte[] body) {
        if (responded.compareAndSet(false, true)) {
            response.complete(new HookResponse(status, headers, body));
            return true;
        }
        return false;
    }

    public void completeExceptionally(Throwable error) {
        response.completeExceptionally(error);
    }

    public CompletableFuture<HookResponse> response() {
        return response;
    }
}
