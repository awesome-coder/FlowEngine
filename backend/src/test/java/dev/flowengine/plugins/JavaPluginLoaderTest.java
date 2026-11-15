package dev.flowengine.plugins;

import dev.flowengine.model.FlowNode;
import dev.flowengine.model.NodeDefinition;
import dev.flowengine.runtime.NodeExecutionContext;
import dev.flowengine.runtime.NodeModule;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertNotNull;

class JavaPluginLoaderTest {

    @Test
    void loadsNodeModuleFromServiceProviderJar(@TempDir Path dataDir) throws Exception {
        Path plugins = Files.createDirectories(dataDir.resolve("plugins"));
        Path jar = plugins.resolve("external-node.jar");
        try (JarOutputStream output = new JarOutputStream(Files.newOutputStream(jar))) {
            output.putNextEntry(new JarEntry("META-INF/services/" + NodeModule.class.getName()));
            output.write(ExternalNode.class.getName().getBytes(StandardCharsets.UTF_8));
            output.closeEntry();
        }

        JavaPluginLoader loader = new JavaPluginLoader(dataDir.toString());
        try {
            JavaPluginLoader.Catalog catalog = loader.loadAll();

            assertTrue(catalog.warnings().isEmpty(), String.join("\n", catalog.warnings()));
            assertEquals(1, catalog.modules().size());
            assertEquals("external-test", catalog.modules().getFirst().type());
            assertEquals("loaded", catalog.plugins().getFirst().get("status"));
            assertNotNull(catalog.modules().getFirst().definition());
        } finally {
            loader.close();
        }
    }

    public static class ExternalNode implements NodeModule {
        @Override
        public String type() {
            return "external-test";
        }

        @Override
        public NodeDefinition definition() {
            return NodeDefinition.builder("external-test", "External Test")
                    .category("Custom")
                    .inputs(1)
                    .outputs(1)
                    .build();
        }

        @Override
        public void execute(NodeExecutionContext ctx, FlowNode node, Map<String, Object> msg) {
            ctx.send(msg);
        }
    }
}
