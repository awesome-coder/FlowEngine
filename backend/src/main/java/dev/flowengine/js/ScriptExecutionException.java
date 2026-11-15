package dev.flowengine.js;

public class ScriptExecutionException extends RuntimeException {

    private final String scriptName;
    private final int line;

    public ScriptExecutionException(String message, String scriptName, int line, Throwable cause) {
        super(message, cause);
        this.scriptName = scriptName;
        this.line = line;
    }

    public String scriptName() { return scriptName; }
    public int line() { return line; }
}
