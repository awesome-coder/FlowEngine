package dev.flowengine.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import dev.flowengine.model.FlowNode;
import dev.flowengine.model.Workspace;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.core.io.ClassPathResource;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WorkspaceStoreTest {

    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void persistsWorkspaceAndReloadsItFromSqlite(@TempDir Path temp) throws Exception {
        WorkspaceStore store = new WorkspaceStore(mapper, temp.toString());
        store.initialize();
        assertTrue(Files.exists(store.databaseFile()));

        Workspace workspace = store.load();
        assertEquals(3, workspace.getFlows().size());
        workspace.setName("SQLite Workspace");
        Workspace.Flow flow = workspace.getFlows().getFirst();
        FlowNode first = flow.getNodes().getFirst();
        first.setName("Stored node");
        Map<String, Object> config = new LinkedHashMap<>();
        config.put("payloadType", "string");
        config.put("payload", "persisted");
        first.setConfig(config);
        FlowNode configurablePorts = flow.getNodes().get(1);
        configurablePorts.setInputCount(2);
        configurablePorts.setOutputCount(3);
        flow.getNodes().add(new FlowNode("extra-debug", "debug", "Extra Debug", 900, 200,
                Map.of("property", "payload")));

        store.save(workspace);

        WorkspaceStore reopened = new WorkspaceStore(mapper, temp.toString());
        reopened.initialize();
        Workspace loaded = reopened.load();
        assertEquals("SQLite Workspace", loaded.getName());
        FlowNode reloadedFirst = loaded.getFlows().getFirst().getNodes().getFirst();
        assertEquals("Stored node", reloadedFirst.getName());
        assertEquals("persisted", reloadedFirst.getConfig().get("payload"));
        assertEquals(2, loaded.getFlows().getFirst().getNodes().get(1).getInputCount());
        assertEquals(3, loaded.getFlows().getFirst().getNodes().get(1).getOutputCount());
        assertTrue(loaded.getFlows().getFirst().getNodes().stream()
                .anyMatch(node -> "extra-debug".equals(node.getId())));

        try (Connection connection = DriverManager.getConnection("jdbc:sqlite:" + store.databaseFile());
             Statement statement = connection.createStatement();
             ResultSet result = statement.executeQuery("SELECT COUNT(*) FROM nodes")) {
            assertTrue(result.next());
            assertEquals(13, result.getInt(1));
        }
    }

    @Test
    void migratesLegacyJsonFileOnce(@TempDir Path temp) throws Exception {
        Path legacy = temp.resolve("workspace.json");
        try (InputStream input = new ClassPathResource("default-workspace.json").getInputStream()) {
            Files.copy(input, legacy);
        }

        WorkspaceStore store = new WorkspaceStore(mapper, temp.toString());
        store.initialize();

        assertTrue(Files.exists(store.databaseFile()));
        assertFalse(Files.exists(legacy));
        assertTrue(Files.exists(temp.resolve("workspace.json.migrated")));
        assertEquals("Automation Studio", store.load().getName());
    }

    @Test
    void supportsCustomDatabasePath(@TempDir Path temp) throws Exception {
        WorkspaceStore store = new WorkspaceStore(mapper, temp.toString(), "db/custom.db");
        store.initialize();
        assertTrue(Files.exists(temp.resolve("db/custom.db")));
        assertEquals(3, store.load().getFlows().size());
    }
}
