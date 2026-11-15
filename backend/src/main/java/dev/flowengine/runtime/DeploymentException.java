package dev.flowengine.runtime;

import java.util.List;

public class DeploymentException extends RuntimeException {

    private final List<String> errors;

    public DeploymentException(String message, List<String> errors) {
        super(message);
        this.errors = List.copyOf(errors);
    }

    public List<String> errors() {
        return errors;
    }
}
