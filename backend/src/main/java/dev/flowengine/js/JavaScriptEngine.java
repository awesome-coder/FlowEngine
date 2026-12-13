package dev.flowengine.js;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.mozilla.javascript.BaseFunction;
import org.mozilla.javascript.ClassShutter;
import org.mozilla.javascript.Context;
import org.mozilla.javascript.ContextFactory;
import org.mozilla.javascript.EvaluatorException;
import org.mozilla.javascript.Function;
import org.mozilla.javascript.NativeArray;
import org.mozilla.javascript.RhinoException;
import org.mozilla.javascript.Script;
import org.mozilla.javascript.Scriptable;
import org.mozilla.javascript.ScriptableObject;
import org.mozilla.javascript.Undefined;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Embedded JavaScript runtime. Rhino runs entirely inside the Spring Boot
 * process, so function nodes and JavaScript plugins require no Node.js sidecar.
 * Scripts see plain JavaScript objects and are isolated from Java classes.
 */
@Component
public class JavaScriptEngine {

    private static final String PRELUDE = """
            var __module = { exports: {} };
            var module = __module;
            var exports = __module.exports;
            """;

    private final ObjectMapper mapper;
    private final SandboxContextFactory contextFactory;
    private final ConcurrentHashMap<String, Script> scriptCache = new ConcurrentHashMap<>();
    private final int maxSourceLength;

    public JavaScriptEngine(ObjectMapper mapper,
                            @Value("${flowengine.script.instruction-limit:25000000}") long instructionLimit,
                            @Value("${flowengine.script.max-source-length:200000}") int maxSourceLength) {
        this.mapper = mapper;
        this.maxSourceLength = maxSourceLength;
        this.contextFactory = new SandboxContextFactory(instructionLimit);
    }

    /**
     * Execute a function-node body. The source is wrapped in a function so
     * {@code return msg} works naturally.
     */
    public Object executeFunction(String source, Map<String, Object> msg, ScriptHost host) {
        checkSource(source);
        String scriptName = "node:" + host.nodeId() + ".js";
        String wrapped = "(function(msg, node, context, flow, global, env, console) {\n"
                + source + "\n})";
        Script script = compile(wrapped, scriptName);
        return run(scriptName, scope -> {
            Scriptable api = buildApi(Context.getCurrentContext(), scope, host);
            Object fn = script.exec(Context.getCurrentContext(), scope);
            if (!(fn instanceof Function function)) {
                throw new EvaluatorException("Script did not compile to a function");
            }
            Object jsMsg = toJs(Context.getCurrentContext(), scope, msg);
            return function.call(Context.getCurrentContext(), scope, scope,
                    new Object[]{jsMsg,
                            api.get("node", api),
                            api.get("context", api),
                            api.get("flow", api),
                            api.get("global", api),
                            api.get("env", api),
                            api.get("console", api)});
        });
    }

    /**
     * Parse the exports object of a JavaScript plugin. The plugin can use
     * CommonJS style {@code module.exports = {...}}.
     */
    public Map<String, Object> readPlugin(String source, String pluginName) {
        checkSource(source);
        String scriptName = "plugin:" + pluginName + ".js";
        String wrapped = "(function() {\n" + PRELUDE + "\n" + source + "\n; return __module.exports;\n})";
        Script script = compile(wrapped, scriptName);
        Object exports = run(scriptName, scope -> {
            Object fn = script.exec(Context.getCurrentContext(), scope);
            if (!(fn instanceof Function function)) {
                throw new EvaluatorException("Plugin did not compile to a function");
            }
            return function.call(Context.getCurrentContext(), scope, scope, new Object[0]);
        });
        Object converted = fromJs(exports);
        if (!(converted instanceof Map<?, ?> map)) {
            throw new ScriptExecutionException("Plugin must export an object via module.exports", scriptName, 0, null);
        }
        @SuppressWarnings("unchecked")
        Map<String, Object> result = (Map<String, Object>) map;
        return result;
    }

    /**
     * Invoke {@code module.exports.execute(msg, config, node)} for a JavaScript
     * plugin. The plugin is evaluated in a fresh sandbox per message.
     */
    public Object executePlugin(String source, String pluginName, Map<String, Object> msg,
                                Map<String, Object> config, ScriptHost host) {
        checkSource(source);
        String scriptName = "plugin:" + pluginName + ".js";
        String wrapped = "(function(msg, config, node, context, flow, global, env, console) {\n"
                + PRELUDE + "\n" + source
                + "\n; if (!__module.exports || typeof __module.exports.execute !== 'function') {"
                + " throw new Error('Plugin must export an execute(msg, config, node) function'); }"
                + " return __module.exports.execute(msg, config, node);\n})";
        Script script = compile(wrapped, scriptName);
        return run(scriptName, scope -> {
            Scriptable api = buildApi(Context.getCurrentContext(), scope, host);
            Object fnObj = script.exec(Context.getCurrentContext(), scope);
            if (!(fnObj instanceof Function execute)) {
                throw new EvaluatorException("Plugin wrapper did not compile to a function");
            }
            Object jsMsg = toJs(Context.getCurrentContext(), scope, msg);
            Object jsConfig = toJs(Context.getCurrentContext(), scope, config);
            return execute.call(Context.getCurrentContext(), scope, scope,
                    new Object[]{jsMsg, jsConfig, api.get("node", api), api.get("context", api),
                            api.get("flow", api), api.get("global", api), api.get("env", api),
                            api.get("console", api)});
        });
    }

    /**
     * Node-RED style return dispatch. An object is emitted on output 0; an array
     * of objects is emitted as multiple messages on output 0; an array of arrays
     * maps each inner array to an output port.
     */
    public void dispatchReturn(Object value, ScriptHost host) {
        if (value == null || Undefined.isUndefined(value)) return;
        if (value instanceof Map<?, ?> raw) {
            host.send(asJavaMessage(raw), 0);
            return;
        }
        if (value instanceof List<?> list) {
            if (list.isEmpty()) return;
            boolean nested = list.stream().allMatch(List.class::isInstance);
            if (nested && host.outputCount() > 1) {
                for (int i = 0; i < list.size(); i++) {
                    Object output = list.get(i);
                    if (output instanceof List<?> messages) {
                        for (Object message : messages) {
                            if (message instanceof Map<?, ?> map) host.send(asJavaMessage(map), i);
                        }
                    } else if (output instanceof Map<?, ?> map) {
                        host.send(asJavaMessage(map), i);
                    }
                }
                return;
            }
            for (Object item : list) {
                if (item instanceof Map<?, ?> map) {
                    host.send(asJavaMessage(map), 0);
                } else if (item instanceof List<?> nestedMessages) {
                    for (Object message : nestedMessages) {
                        if (message instanceof Map<?, ?> map) host.send(asJavaMessage(map), 0);
                    }
                }
            }
        }
    }

    private Map<String, Object> asJavaMessage(Map<?, ?> raw) {
        Map<String, Object> result = new LinkedHashMap<>();
        raw.forEach((key, value) -> result.put(String.valueOf(key), value));
        return result;
    }

    public void validate(String source) {
        checkSource(source);
        String wrapped = "(function(msg, node, context, flow, global, env, console) {\n" + source + "\n})";
        compile(wrapped, "validation.js");
    }

    private Map<String, Object> asMessage(Map<?, ?> raw) {
        Map<String, Object> result = new LinkedHashMap<>();
        raw.forEach((key, value) -> result.put(String.valueOf(key), fromJs(value)));
        return result;
    }

    private void checkSource(String source) {
        if (source == null) throw new ScriptExecutionException("Script source is empty", "script.js", 0, null);
        if (source.length() > maxSourceLength) {
            throw new ScriptExecutionException("Script exceeds the maximum length of " + maxSourceLength + " characters",
                    "script.js", 0, null);
        }
    }

    @FunctionalInterface
    private interface ScriptAction {
        Object run(Scriptable scope);
    }

    private Object run(String scriptName, ScriptAction action) {
        contextFactory.resetBudget();
        Context cx = contextFactory.enterContext();
        try {
            Scriptable scope = cx.initSafeStandardObjects(null, false);
            Object result = action.run(scope);
            return fromJs(result);
        } catch (ScriptExecutionException e) {
            throw e;
        } catch (RhinoException e) {
            String message = e.details() == null || e.details().isBlank() ? e.getMessage() : e.details();
            throw new ScriptExecutionException(message, scriptName, e.lineNumber(), e);
        } catch (StackOverflowError e) {
            throw new ScriptExecutionException("Script exceeded the maximum call stack", scriptName, 0, e);
        } catch (RuntimeException e) {
            throw new ScriptExecutionException(e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage(),
                    scriptName, 0, e);
        } finally {
            Context.exit();
            contextFactory.resetBudget();
        }
    }

    private Script compile(String source, String name) {
        String key = hash(name + "\u0000" + source);
        return scriptCache.computeIfAbsent(key, ignored -> {
            Context cx = contextFactory.enterContext();
            try {
                return cx.compileString(source, name, 1, null);
            } catch (RhinoException e) {
                String message = e.details() == null || e.details().isBlank() ? e.getMessage() : e.details();
                throw new ScriptExecutionException(message, name, e.lineNumber(), e);
            } finally {
                Context.exit();
            }
        });
    }

    private String hash(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            return Integer.toHexString(value.hashCode());
        }
    }

    private Scriptable buildApi(Context cx, Scriptable scope, ScriptHost host) {
        Scriptable api = cx.newObject(scope);

        ScriptableObject node = (ScriptableObject) cx.newObject(scope);
        node.put("id", node, host.nodeId());
        node.put("name", node, host.nodeName());
        node.put("type", node, host.nodeType());
        node.put("outputCount", node, host.outputCount());
        node.put("send", node, fn("send", args -> {
            if (args.length == 0) throw new EvaluatorException("node.send(msg) requires a message");
            Object first = args[0];
            if (first instanceof NativeArray array) {
                if (host.outputCount() == 1) {
                    for (int i = 0; i < array.getLength(); i++) {
                        Object item = array.get(i, array);
                        if (item instanceof NativeArray nested) {
                            for (int j = 0; j < nested.getLength(); j++) {
                                Object nestedItem = nested.get(j, nested);
                                if (nestedItem instanceof Map<?, ?> map) host.send(asMessage(map), 0);
                            }
                        } else if (item instanceof Map<?, ?> map) {
                            host.send(asMessage(map), 0);
                        }
                    }
                    return Undefined.instance;
                }
                for (int i = 0; i < array.getLength(); i++) {
                    Object item = array.get(i, array);
                    if (item instanceof NativeArray nested) {
                        for (int j = 0; j < nested.getLength(); j++) {
                            Object nestedItem = nested.get(j, nested);
                            if (nestedItem instanceof Map<?, ?> map) host.send(asMessage(map), i);
                        }
                    } else if (item instanceof Map<?, ?> map) {
                        int output = args.length > 1 && args[1] instanceof Number n ? n.intValue() : i;
                        host.send(asMessage(map), output);
                    }
                }
                return Undefined.instance;
            }
            if (!(first instanceof Map<?, ?> map)) {
                throw new EvaluatorException("node.send(msg) expects an object");
            }
            int output = args.length > 1 && args[1] instanceof Number n ? n.intValue() : 0;
            if (output < 0 || output >= host.outputCount()) {
                throw new EvaluatorException("Output " + output + " does not exist on this node");
            }
            host.send(asMessage(map), output);
            return Undefined.instance;
        }));
        node.put("status", node, fn("status", args -> {
            if (args.length == 0 || args[0] == null || Undefined.isUndefined(args[0])) {
                host.status(new LinkedHashMap<>());
                return Undefined.instance;
            }
            if (args[0] instanceof Map<?, ?> map) {
                Map<String, Object> status = new LinkedHashMap<>();
                map.forEach((key, value) -> status.put(String.valueOf(key), value));
                host.status(status);
            } else {
                Map<String, Object> status = new LinkedHashMap<>();
                status.put("text", String.valueOf(args[0]));
                host.status(status);
            }
            return Undefined.instance;
        }));
        node.put("log", node, fn("log", args -> { host.log("info", joinArgs(args)); return Undefined.instance; }));
        node.put("warn", node, fn("warn", args -> { host.log("warn", joinArgs(args)); return Undefined.instance; }));
        node.put("error", node, fn("error", args -> { host.log("error", joinArgs(args)); return Undefined.instance; }));
        node.put("debug", node, fn("debug", args -> { host.log("debug", joinArgs(args)); return Undefined.instance; }));
        api.put("node", api, node);

        api.put("context", api, storeApi(cx, scope, host, "node"));
        api.put("flow", api, storeApi(cx, scope, host, "flow"));
        api.put("global", api, storeApi(cx, scope, host, "global"));

        ScriptableObject env = (ScriptableObject) cx.newObject(scope);
        env.put("get", env, fn("get", args -> {
            String key = str(args, 0, "env.get(name)");
            String value = System.getenv(key);
            return value == null ? null : value;
        }));
        api.put("env", api, env);

        ScriptableObject console = (ScriptableObject) cx.newObject(scope);
        console.put("log", console, fn("log", args -> { host.log("info", joinArgs(args)); return Undefined.instance; }));
        console.put("info", console, fn("info", args -> { host.log("info", joinArgs(args)); return Undefined.instance; }));
        console.put("warn", console, fn("warn", args -> { host.log("warn", joinArgs(args)); return Undefined.instance; }));
        console.put("error", console, fn("error", args -> { host.log("error", joinArgs(args)); return Undefined.instance; }));
        console.put("debug", console, fn("debug", args -> { host.log("debug", joinArgs(args)); return Undefined.instance; }));
        api.put("console", api, console);
        return api;
    }

    private Scriptable storeApi(Context cx, Scriptable scope, ScriptHost host, String store) {
        ScriptableObject storeApi = (ScriptableObject) cx.newObject(scope);
        storeApi.put("get", storeApi, fn("get", args -> {
            String key = str(args, 0, store + ".get(key)");
            return toJs(cx, scope, host.contextGet(store, key));
        }));
        storeApi.put("set", storeApi, fn("set", args -> {
            String key = str(args, 0, store + ".set(key, value)");
            Object value = args.length > 1 ? fromJs(args[1]) : null;
            host.contextSet(store, key, value);
            return Undefined.instance;
        }));
        storeApi.put("keys", storeApi, fn("keys", args -> toJs(cx, scope, host.contextKeys(store))));
        return storeApi;
    }

    private String joinArgs(Object[] args) {
        StringBuilder builder = new StringBuilder();
        for (int i = 0; i < args.length; i++) {
            if (i > 0) builder.append(' ');
            Object value = args[i];
            if (value instanceof Map<?, ?> || value instanceof List<?>) {
                try {
                    builder.append(mapper.writeValueAsString(value));
                } catch (JsonProcessingException e) {
                    builder.append(value);
                }
            } else if (value == null || Undefined.isUndefined(value)) {
                builder.append("undefined");
            } else {
                builder.append(Context.toString(value));
            }
        }
        return builder.toString();
    }

    private String str(Object[] args, int index, String signature) {
        if (args.length <= index || args[index] == null || Undefined.isUndefined(args[index])) {
            throw new EvaluatorException(signature + " requires a string key");
        }
        return Context.toString(args[index]);
    }

    @FunctionalInterface
    private interface JsCallback {
        Object call(Object[] args) throws Exception;
    }

    private BaseFunction fn(String name, JsCallback callback) {
        BaseFunction function = new BaseFunction() {
            @Override
            public Object call(Context cx, Scriptable scope, Scriptable thisObj, Object[] args) {
                try {
                    return callback.call(args);
                } catch (RuntimeException e) {
                    throw e;
                } catch (Exception e) {
                    throw Context.throwAsScriptRuntimeEx(e);
                }
            }

            @Override
            public int getArity() { return 1; }

            @Override
            public String getFunctionName() { return name; }
        };
        return function;
    }

    private Object toJs(Context cx, Scriptable scope, Object value) {
        if (value == null) return null;
        if (value instanceof String || value instanceof Boolean) return value;
        if (value instanceof Number number) return number.doubleValue();
        if (value instanceof Character character) return character.toString();
        if (value instanceof Map<?, ?> map) {
            Scriptable object = cx.newObject(scope);
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                ScriptableObject.putProperty(object, String.valueOf(entry.getKey()),
                        toJs(cx, scope, entry.getValue()));
            }
            return object;
        }
        if (value instanceof Iterable<?> iterable) {
            List<Object> list = new ArrayList<>();
            iterable.forEach(item -> list.add(item));
            return cx.newArray(scope, list.stream().map(item -> toJs(cx, scope, item)).toArray());
        }
        if (value instanceof Object[] array) {
            Object[] converted = new Object[array.length];
            for (int i = 0; i < array.length; i++) converted[i] = toJs(cx, scope, array[i]);
            return cx.newArray(scope, converted);
        }
        if (value instanceof byte[] bytes) return java.util.Base64.getEncoder().encodeToString(bytes);
        if (value instanceof Instant instant) return instant.toString();
        if (value instanceof Enum<?> e) return e.name();
        if (value.getClass().isArray()) {
            int length = java.lang.reflect.Array.getLength(value);
            Object[] converted = new Object[length];
            for (int i = 0; i < length; i++) converted[i] = toJs(cx, scope, java.lang.reflect.Array.get(value, i));
            return cx.newArray(scope, converted);
        }
        return String.valueOf(value);
    }

    private Object fromJs(Object value) {
        if (value == null || Undefined.isUndefined(value) || value == Scriptable.NOT_FOUND) return null;
        if (value instanceof String || value instanceof Boolean) return value;
        if (value instanceof Number number) {
            double d = number.doubleValue();
            if (Double.isFinite(d) && d == Math.rint(d) && Math.abs(d) <= 9_007_199_254_740_991d) {
                return (long) d;
            }
            return d;
        }
        if (value instanceof NativeArray array) {
            List<Object> list = new ArrayList<>();
            for (int i = 0; i < array.getLength(); i++) list.add(fromJs(array.get(i, array)));
            return list;
        }
        if (value instanceof Map<?, ?> map) {
            Map<String, Object> result = new LinkedHashMap<>();
            map.forEach((key, item) -> result.put(String.valueOf(key), fromJs(item)));
            return result;
        }
        if (value instanceof Iterable<?> iterable) {
            List<Object> list = new ArrayList<>();
            iterable.forEach(item -> list.add(fromJs(item)));
            return list;
        }
        if (value instanceof Object[] array) {
            List<Object> list = new ArrayList<>(array.length);
            for (Object item : array) list.add(fromJs(item));
            return list;
        }
        if (value instanceof CharSequence chars) return chars.toString();
        if (value instanceof Scriptable scriptable) {
            String className = scriptable.getClassName();
            if ("Date".equals(className)) return Context.toString(value);
            if ("RegExp".equals(className)) return Context.toString(value);
            if ("Function".equals(className)) return null;
            Map<String, Object> result = new LinkedHashMap<>();
            for (Object id : ScriptableObject.getPropertyIds(scriptable)) {
                String key = String.valueOf(id);
                Object item = ScriptableObject.getProperty(scriptable, key);
                if (item != Scriptable.NOT_FOUND) result.put(key, fromJs(item));
            }
            return result;
        }
        return String.valueOf(value);
    }

    /**
     * Per-thread instruction budget used to stop runaway user scripts.
     */
    private static final class SandboxContextFactory extends ContextFactory {
        private final long instructionLimit;
        private final ThreadLocal<AtomicLong> budget = ThreadLocal.withInitial(() -> new AtomicLong(0));

        private SandboxContextFactory(long instructionLimit) {
            this.instructionLimit = instructionLimit;
        }

        void resetBudget() {
            budget.set(new AtomicLong(instructionLimit));
        }

        @Override
        protected Context makeContext() {
            Context cx = super.makeContext();
            cx.setLanguageVersion(Context.VERSION_ES6);
            cx.setOptimizationLevel(-1);
            cx.setInstructionObserverThreshold(10_000);
            cx.setClassShutter(className -> false);
            return cx;
        }

        @Override
        protected void observeInstructionCount(Context cx, int instructionCount) {
            AtomicLong remaining = budget.get();
            if (remaining == null) return;
            if (remaining.addAndGet(-Math.max(1_000, instructionCount)) <= 0) {
                throw new EvaluatorException("Script execution limit exceeded (possible infinite loop)");
            }
        }
    }
}
