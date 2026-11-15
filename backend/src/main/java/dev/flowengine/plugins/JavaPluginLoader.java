package dev.flowengine.plugins;

import dev.flowengine.model.NodeDefinition;
import dev.flowengine.runtime.NodeModule;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.ServiceConfigurationError;
import java.util.ServiceLoader;

/**
 * Optional drop-in Java node support. Place a JAR that implements
 * {@link NodeModule} and registers it through the standard
 * {@code META-INF/services/dev.flowengine.runtime.NodeModule} file, then restart
 * the app. Each JAR is loaded through a dedicated URL class loader.
 */
@Component
public class JavaPluginLoader {

    private static final Logger log = LoggerFactory.getLogger(JavaPluginLoader.class);

    private final Path pluginsDir;
    private final List<URLClassLoader> loaders = new ArrayList<>();

    public JavaPluginLoader(@Value("${flowengine.data-dir:./data}") String dataDir) {
        this.pluginsDir = Path.of(dataDir, "plugins").toAbsolutePath().normalize();
    }

    public Catalog loadAll() {
        List<NodeModule> modules = new ArrayList<>();
        List<Map<String, Object>> plugins = new ArrayList<>();
        List<String> warnings = new ArrayList<>();
        try {
            Files.createDirectories(pluginsDir);
            List<Path> jars;
            try (var stream = Files.list(pluginsDir)) {
                jars = stream.filter(path -> path.getFileName().toString().endsWith(".jar"))
                        .sorted(Comparator.comparing(path -> path.getFileName().toString()))
                        .toList();
            }
            for (Path jar : jars) {
                String fileName = jar.getFileName().toString();
                try {
                    URLClassLoader loader = new URLClassLoader(new URL[]{jar.toUri().toURL()},
                            NodeModule.class.getClassLoader());
                    loaders.add(loader);
                    ServiceLoader<NodeModule> services = ServiceLoader.load(NodeModule.class, loader);
                    int count = 0;
                    var iterator = services.iterator();
                    while (true) {
                        try {
                            if (!iterator.hasNext()) break;
                            NodeModule module = iterator.next();
                            NodeDefinition definition = module.definition();
                            modules.add(module);
                            plugins.add(info(fileName, definition, module.getClass().getName(), "loaded", null));
                            count++;
                            log.info("Loaded Java node plugin {} ({}) from {}", definition.name(), module.type(), fileName);
                        } catch (ServiceConfigurationError error) {
                            plugins.add(info(fileName, null, null, "error", error.getMessage()));
                            warnings.add(fileName + ": " + error.getMessage());
                            log.warn("Failed to load a Java node from {}: {}", fileName, error.getMessage());
                        } catch (Exception error) {
                            plugins.add(info(fileName, null, null, "error", error.getMessage()));
                            warnings.add(fileName + ": " + error.getMessage());
                            log.warn("Failed to inspect a Java node from {}: {}", fileName, error.getMessage());
                        }
                    }
                    if (count == 0 && plugins.stream().noneMatch(item -> fileName.equals(item.get("file")))) {
                        plugins.add(info(fileName, null, null, "error",
                                "No META-INF/services/dev.flowengine.runtime.NodeModule providers found"));
                        warnings.add(fileName + ": no NodeModule service providers found");
                    }
                } catch (IOException error) {
                    warnings.add(fileName + ": " + error.getMessage());
                    log.warn("Could not load Java plugin {}", fileName, error);
                }
            }
        } catch (IOException error) {
            warnings.add("Could not scan Java plugin directory: " + error.getMessage());
            log.warn("Could not scan Java plugin directory {}", pluginsDir, error);
        }
        return new Catalog(List.copyOf(modules), List.copyOf(plugins), List.copyOf(warnings));
    }

    private Map<String, Object> info(String file, NodeDefinition definition, String className,
                                     String status, String error) {
        Map<String, Object> info = new LinkedHashMap<>();
        info.put("file", file);
        info.put("kind", "java");
        if (definition != null) {
            info.put("type", definition.type());
            info.put("name", definition.name());
        }
        if (className != null) info.put("className", className);
        info.put("status", status);
        if (error != null) info.put("error", error);
        return info;
    }

    public Path directory() {
        return pluginsDir;
    }

    /**
     * Releases JAR file handles. Class definitions remain loaded until the JVM
     * exits, so this is safe for shutdown and for tests.
     */
    public synchronized void close() {
        for (URLClassLoader loader : loaders) {
            try {
                loader.close();
            } catch (IOException ignored) {
                // Best effort.
            }
        }
        loaders.clear();
    }

    public record Catalog(List<NodeModule> modules, List<Map<String, Object>> plugins, List<String> warnings) {
    }
}
