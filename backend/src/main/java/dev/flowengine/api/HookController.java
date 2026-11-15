package dev.flowengine.api;

import dev.flowengine.runtime.FlowRuntime;
import dev.flowengine.runtime.HookResponse;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Public webhook endpoint for HTTP In nodes. One wildcard mapping handles every
 * method so flows can decide which verbs they accept.
 */
@RestController
public class HookController {

    private final FlowRuntime runtime;

    public HookController(FlowRuntime runtime) {
        this.runtime = runtime;
    }

    @RequestMapping({"/hook", "/hook/**"})
    public ResponseEntity<byte[]> handle(HttpServletRequest request) {
        String path = request.getRequestURI();
        String context = request.getContextPath();
        if (context != null && !context.isEmpty() && path.startsWith(context)) {
            path = path.substring(context.length());
        }
        if (path == null || path.isEmpty() || "/hook".equals(path)) {
            path = "/";
        } else if (path.startsWith("/hook")) {
            path = path.substring(5);
        }

        Map<String, String> headers = new LinkedHashMap<>();
        for (String name : Collections.list(request.getHeaderNames())) {
            headers.put(name.toLowerCase(), request.getHeader(name));
        }
        Map<String, List<String>> query = parseQuery(request.getQueryString());
        if (query.isEmpty() && ("GET".equalsIgnoreCase(request.getMethod()) || "HEAD".equalsIgnoreCase(request.getMethod()))) {
            request.getParameterMap().forEach((key, values) -> query.put(key, List.of(values)));
        }
        byte[] body;
        try {
            body = request.getInputStream().readAllBytes();
        } catch (Exception e) {
            body = new byte[0];
        }

        try {
            HookResponse response = runtime.handleHttp(
                            request.getMethod(),
                            path,
                            request.getRemoteAddr(),
                            headers,
                            query,
                            body,
                            request.getContentType())
                    .get(runtime.httpTimeoutMs() + 1_000L, TimeUnit.MILLISECONDS);
            return toResponseEntity(response, request.getMethod());
        } catch (TimeoutException e) {
            return json(HttpStatus.GATEWAY_TIMEOUT, Map.of(
                    "error", "flow_timeout",
                    "message", "The flow did not produce an HTTP Response within "
                            + runtime.httpTimeoutMs() + " ms",
                    "hint", "Make sure the HTTP In path reaches an HTTP Response node."));
        } catch (ExecutionException e) {
            Throwable cause = e.getCause() == null ? e : e.getCause();
            return json(HttpStatus.INTERNAL_SERVER_ERROR, Map.of(
                    "error", "flow_failed",
                    "message", cause.getMessage() == null ? cause.getClass().getSimpleName() : cause.getMessage()));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return json(HttpStatus.INTERNAL_SERVER_ERROR, Map.of("error", "interrupted"));
        }
    }

    private ResponseEntity<byte[]> toResponseEntity(HookResponse response, String method) {
        HttpHeaders headers = new HttpHeaders();
        if (response.headers() != null) {
            response.headers().forEach((name, value) -> {
                String lower = name.toLowerCase();
                if (lower.equals("content-length") || lower.equals("transfer-encoding")
                        || lower.equals("connection") || lower.equals("keep-alive")) return;
                headers.add(name, value);
            });
        }
        headers.add("x-flowengine-version", "1.0.0");
        byte[] body = "HEAD".equalsIgnoreCase(method) ? null : response.body();
        return ResponseEntity.status(response.status()).headers(headers).body(body);
    }

    private ResponseEntity<byte[]> json(HttpStatus status, Map<String, Object> body) {
        try {
            byte[] bytes = new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsBytes(body);
            HttpHeaders headers = new HttpHeaders();
            headers.add("content-type", "application/json; charset=utf-8");
            headers.add("x-flowengine-version", "1.0.0");
            return new ResponseEntity<>(bytes, headers, status);
        } catch (Exception e) {
            return ResponseEntity.status(status).build();
        }
    }

    private Map<String, List<String>> parseQuery(String query) {
        Map<String, List<String>> result = new LinkedHashMap<>();
        if (query == null || query.isBlank()) return result;
        for (String pair : query.split("&")) {
            if (pair.isBlank()) continue;
            int offset = pair.indexOf('=');
            String key = decode(offset >= 0 ? pair.substring(0, offset) : pair);
            String value = decode(offset >= 0 ? pair.substring(offset + 1) : "");
            result.computeIfAbsent(key, ignored -> new ArrayList<>()).add(value);
        }
        return result;
    }

    private String decode(String value) {
        try {
            return URLDecoder.decode(value, StandardCharsets.UTF_8);
        } catch (Exception e) {
            return value;
        }
    }
}
