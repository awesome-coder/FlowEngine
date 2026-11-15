package dev.flowengine.model;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.Objects;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record NodeStatus(String fill, String shape, String text) {

    public NodeStatus {
        fill = fill == null ? "grey" : fill;
        shape = shape == null ? "dot" : shape;
        Objects.requireNonNull(text, "text");
    }

    public static NodeStatus of(String fill, String text) {
        return new NodeStatus(fill, "dot", text);
    }
}
