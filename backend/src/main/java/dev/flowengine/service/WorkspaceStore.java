package dev.flowengine.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.flowengine.model.FlowEdge;
import dev.flowengine.model.FlowNode;
import dev.flowengine.model.Workspace;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * SQLite-backed workspace persistence. Each flow is stored as a row and its
 * nodes/edges are normalized into relational tables, with node configuration
 * kept as JSON. Writes happen in a single transaction.
 *
 * <p>A legacy data/workspace.json file is imported once when the database is
 * empty, so existing FlowEngine installations keep their flows.</p>
 */
@Service
public class WorkspaceStore {

    private static final Logger log = LoggerFactory.getLogger(WorkspaceStore.class);
    private static final TypeReference<LinkedHashMap<String, Object>> CONFIG_TYPE = new TypeReference<>() {
    };

    private static final List<String> SCHEMA = List.of(
            """
            CREATE TABLE IF NOT EXISTS workspaces (
                id TEXT PRIMARY KEY,
                name TEXT NOT NULL,
                active_flow_id TEXT,
                version INTEGER NOT NULL DEFAULT 1,
                updated_at INTEGER NOT NULL
            )
            """,
            """
            CREATE TABLE IF NOT EXISTS flows (
                id TEXT PRIMARY KEY,
                workspace_id TEXT NOT NULL REFERENCES workspaces(id) ON DELETE CASCADE,
                name TEXT NOT NULL,
                sort_order INTEGER NOT NULL DEFAULT 0,
                updated_at INTEGER NOT NULL
            )
            """,
            """
            CREATE TABLE IF NOT EXISTS nodes (
                id TEXT NOT NULL,
                flow_id TEXT NOT NULL REFERENCES flows(id) ON DELETE CASCADE,
                type TEXT NOT NULL,
                name TEXT,
                x REAL NOT NULL DEFAULT 0,
                y REAL NOT NULL DEFAULT 0,
                disabled INTEGER NOT NULL DEFAULT 0,
                input_count INTEGER,
                output_count INTEGER,
                config_json TEXT NOT NULL DEFAULT '{}',
                sort_order INTEGER NOT NULL DEFAULT 0,
                PRIMARY KEY (id, flow_id)
            )
            """,
            """
            CREATE TABLE IF NOT EXISTS edges (
                id TEXT NOT NULL,
                flow_id TEXT NOT NULL REFERENCES flows(id) ON DELETE CASCADE,
                source TEXT NOT NULL,
                target TEXT NOT NULL,
                source_port INTEGER NOT NULL DEFAULT 0,
                target_port INTEGER NOT NULL DEFAULT 0,
                sort_order INTEGER NOT NULL DEFAULT 0,
                PRIMARY KEY (id, flow_id)
            )
            """,
            "CREATE INDEX IF NOT EXISTS idx_flows_workspace ON flows(workspace_id, sort_order)",
            "CREATE INDEX IF NOT EXISTS idx_nodes_flow ON nodes(flow_id, sort_order)",
            "CREATE INDEX IF NOT EXISTS idx_edges_flow ON edges(flow_id, sort_order)"
    );

    private final ObjectMapper mapper;
    private final Path dataDir;
    private final Path databaseFile;
    private final Path pluginsDir;

    @Autowired
    public WorkspaceStore(ObjectMapper mapper,
                          @Value("${flowengine.data-dir:./data}") String dataDir,
                          @Value("${flowengine.database.path:}") String databasePath) {
        this.mapper = mapper;
        this.dataDir = Path.of(dataDir).toAbsolutePath().normalize();
        Path configured = databasePath == null || databasePath.isBlank()
                ? this.dataDir.resolve("flowengine.db")
                : Path.of(databasePath);
        this.databaseFile = (configured.isAbsolute() ? configured : this.dataDir.resolve(configured))
                .toAbsolutePath().normalize();
        this.pluginsDir = this.dataDir.resolve("plugins");
    }

    public WorkspaceStore(ObjectMapper mapper, String dataDir) {
        this(mapper, dataDir, "");
    }

    @PostConstruct
    public synchronized void initialize() throws IOException {
        Files.createDirectories(dataDir);
        Files.createDirectories(pluginsDir);
        if (databaseFile.getParent() != null) Files.createDirectories(databaseFile.getParent());
        try (Connection connection = connect()) {
            try (Statement statement = connection.createStatement()) {
                statement.execute("PRAGMA journal_mode=WAL");
                for (String ddl : SCHEMA) statement.execute(ddl);
            }
            ensureColumn(connection, "nodes", "input_count", "INTEGER");
            ensureColumn(connection, "nodes", "output_count", "INTEGER");
            if (workspaceCount(connection) == 0) {
                Seed seed = readSeed();
                save(seed.workspace());
                if (seed.legacy() != null) archiveLegacy(seed.legacy());
                log.info("Seeded SQLite workspace '{}' from {}", seed.workspace().getName(), seed.source());
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Could not initialize SQLite database " + databaseFile, e);
        }
        log.info("Workspace database ready at {}", databaseFile);
    }

    public synchronized Workspace load() {
        try (Connection connection = connect()) {
            Workspace workspace = readWorkspace(connection);
            if (workspace == null) {
                Seed seed = readSeed();
                save(seed.workspace());
                if (seed.legacy() != null) archiveLegacy(seed.legacy());
                return seed.workspace();
            }
            workspace.normalize();
            return workspace;
        } catch (SQLException e) {
            throw new IllegalStateException("Could not load workspace from SQLite", e);
        }
    }

    public synchronized void save(Workspace workspace) {
        workspace.normalize();
        try (Connection connection = connect()) {
            connection.setAutoCommit(false);
            try {
                upsertWorkspace(connection, workspace);
                deleteOtherWorkspaces(connection, workspace.getId());
                deleteFlows(connection, workspace.getId());
                insertFlows(connection, workspace);
                connection.commit();
            } catch (Exception e) {
                connection.rollback();
                if (e instanceof SQLException sql) throw sql;
                throw new SQLException("Could not serialize workspace", e);
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Could not save workspace to SQLite", e);
        }
    }

    private Connection connect() throws SQLException {
        Connection connection = DriverManager.getConnection("jdbc:sqlite:" + databaseFile);
        try (Statement statement = connection.createStatement()) {
            statement.execute("PRAGMA foreign_keys=ON");
            statement.execute("PRAGMA busy_timeout=5000");
        }
        return connection;
    }

    private Workspace readWorkspace(Connection connection) throws SQLException {
        String sql = "SELECT id, name, active_flow_id, version, updated_at FROM workspaces "
                + "ORDER BY updated_at DESC LIMIT 1";
        try (PreparedStatement statement = connection.prepareStatement(sql);
             ResultSet result = statement.executeQuery()) {
            if (!result.next()) return null;
            Workspace workspace = new Workspace();
            workspace.setId(result.getString("id"));
            workspace.setName(result.getString("name"));
            workspace.setActiveFlowId(result.getString("active_flow_id"));
            workspace.setVersion(result.getInt("version"));
            workspace.setUpdatedAt(result.getLong("updated_at"));
            workspace.setFlows(readFlows(connection, workspace.getId()));
            return workspace;
        }
    }

    private List<Workspace.Flow> readFlows(Connection connection, String workspaceId) throws SQLException {
        String sql = "SELECT id, name FROM flows WHERE workspace_id=? ORDER BY sort_order, id";
        List<Workspace.Flow> flows = new ArrayList<>();
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, workspaceId);
            try (ResultSet result = statement.executeQuery()) {
                while (result.next()) {
                    Workspace.Flow flow = new Workspace.Flow();
                    flow.setId(result.getString("id"));
                    flow.setName(result.getString("name"));
                    flow.setNodes(readNodes(connection, flow.getId()));
                    flow.setEdges(readEdges(connection, flow.getId()));
                    flows.add(flow);
                }
            }
        }
        return flows;
    }

    private List<FlowNode> readNodes(Connection connection, String flowId) throws SQLException {
        String sql = "SELECT id, type, name, x, y, disabled, config_json, input_count, output_count FROM nodes "
                + "WHERE flow_id=? ORDER BY sort_order, id";
        List<FlowNode> nodes = new ArrayList<>();
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, flowId);
            try (ResultSet result = statement.executeQuery()) {
                while (result.next()) {
                    FlowNode node = new FlowNode();
                    node.setId(result.getString("id"));
                    node.setType(result.getString("type"));
                    node.setName(result.getString("name"));
                    node.setX(result.getDouble("x"));
                    node.setY(result.getDouble("y"));
                    node.setDisabled(result.getInt("disabled") != 0);
                    int inputCount = result.getInt("input_count");
                    if (!result.wasNull()) node.setInputCount(inputCount);
                    int outputCount = result.getInt("output_count");
                    if (!result.wasNull()) node.setOutputCount(outputCount);
                    String json = result.getString("config_json");
                    if (json != null && !json.isBlank()) {
                        node.setConfig(mapper.readValue(json, CONFIG_TYPE));
                    }
                    nodes.add(node);
                }
            } catch (IOException e) {
                throw new SQLException("Invalid node config JSON for flow " + flowId, e);
            }
        }
        return nodes;
    }

    private List<FlowEdge> readEdges(Connection connection, String flowId) throws SQLException {
        String sql = "SELECT id, source, target, source_port, target_port FROM edges "
                + "WHERE flow_id=? ORDER BY sort_order, id";
        List<FlowEdge> edges = new ArrayList<>();
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, flowId);
            try (ResultSet result = statement.executeQuery()) {
                while (result.next()) {
                    FlowEdge edge = new FlowEdge();
                    edge.setId(result.getString("id"));
                    edge.setSource(result.getString("source"));
                    edge.setTarget(result.getString("target"));
                    edge.setSourcePort(result.getInt("source_port"));
                    edge.setTargetPort(result.getInt("target_port"));
                    edges.add(edge);
                }
            }
        }
        return edges;
    }

    private void upsertWorkspace(Connection connection, Workspace workspace) throws SQLException {
        String sql = """
                INSERT INTO workspaces (id, name, active_flow_id, version, updated_at)
                VALUES (?, ?, ?, ?, ?)
                ON CONFLICT(id) DO UPDATE SET
                    name=excluded.name,
                    active_flow_id=excluded.active_flow_id,
                    version=excluded.version,
                    updated_at=excluded.updated_at
                """;
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, workspace.getId());
            statement.setString(2, workspace.getName());
            statement.setString(3, workspace.getActiveFlowId());
            statement.setInt(4, workspace.getVersion());
            statement.setLong(5, workspace.getUpdatedAt());
            statement.executeUpdate();
        }
    }

    private void deleteFlows(Connection connection, String workspaceId) throws SQLException {
        try (PreparedStatement nodes = connection.prepareStatement(
                "DELETE FROM nodes WHERE flow_id IN (SELECT id FROM flows WHERE workspace_id=?)");
             PreparedStatement edges = connection.prepareStatement(
                     "DELETE FROM edges WHERE flow_id IN (SELECT id FROM flows WHERE workspace_id=?)");
             PreparedStatement flows = connection.prepareStatement("DELETE FROM flows WHERE workspace_id=?")) {
            nodes.setString(1, workspaceId);
            nodes.executeUpdate();
            edges.setString(1, workspaceId);
            edges.executeUpdate();
            flows.setString(1, workspaceId);
            flows.executeUpdate();
        }
    }

    private void deleteOtherWorkspaces(Connection connection, String keepId) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("DELETE FROM workspaces WHERE id <> ?")) {
            statement.setString(1, keepId);
            statement.executeUpdate();
        }
    }

    private void insertFlows(Connection connection, Workspace workspace) throws Exception {
        String flowSql = "INSERT INTO flows (id, workspace_id, name, sort_order, updated_at) VALUES (?, ?, ?, ?, ?)";
        String nodeSql = """
                INSERT INTO nodes (id, flow_id, type, name, x, y, disabled, input_count, output_count,
                                   config_json, sort_order)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """;
        String edgeSql = """
                INSERT INTO edges (id, flow_id, source, target, source_port, target_port, sort_order)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """;
        try (PreparedStatement flowStatement = connection.prepareStatement(flowSql);
             PreparedStatement nodeStatement = connection.prepareStatement(nodeSql);
             PreparedStatement edgeStatement = connection.prepareStatement(edgeSql)) {
            int flowOrder = 0;
            for (Workspace.Flow flow : workspace.getFlows()) {
                flowStatement.setString(1, flow.getId());
                flowStatement.setString(2, workspace.getId());
                flowStatement.setString(3, flow.getName());
                flowStatement.setInt(4, flowOrder++);
                flowStatement.setLong(5, workspace.getUpdatedAt());
                flowStatement.addBatch();

                int nodeOrder = 0;
                for (FlowNode node : flow.getNodes()) {
                    nodeStatement.setString(1, node.getId());
                    nodeStatement.setString(2, flow.getId());
                    nodeStatement.setString(3, node.getType());
                    nodeStatement.setString(4, node.getName());
                    nodeStatement.setDouble(5, node.getX());
                    nodeStatement.setDouble(6, node.getY());
                    nodeStatement.setInt(7, node.isDisabled() ? 1 : 0);
                    if (node.getInputCount() == null) nodeStatement.setNull(8, Types.INTEGER);
                    else nodeStatement.setInt(8, node.getInputCount());
                    if (node.getOutputCount() == null) nodeStatement.setNull(9, Types.INTEGER);
                    else nodeStatement.setInt(9, node.getOutputCount());
                    nodeStatement.setString(10, mapper.writeValueAsString(node.getConfig()));
                    nodeStatement.setInt(11, nodeOrder++);
                    nodeStatement.addBatch();
                }

                int edgeOrder = 0;
                for (FlowEdge edge : flow.getEdges()) {
                    edgeStatement.setString(1, edge.getId());
                    edgeStatement.setString(2, flow.getId());
                    edgeStatement.setString(3, edge.getSource());
                    edgeStatement.setString(4, edge.getTarget());
                    edgeStatement.setInt(5, edge.getSourcePort());
                    edgeStatement.setInt(6, edge.getTargetPort());
                    edgeStatement.setInt(7, edgeOrder++);
                    edgeStatement.addBatch();
                }
            }
            flowStatement.executeBatch();
            nodeStatement.executeBatch();
            edgeStatement.executeBatch();
        }
    }

    private void ensureColumn(Connection connection, String table, String column, String type) throws SQLException {
        boolean exists = false;
        try (Statement statement = connection.createStatement();
             ResultSet result = statement.executeQuery("PRAGMA table_info(" + table + ")")) {
            while (result.next()) {
                if (column.equalsIgnoreCase(result.getString("name"))) {
                    exists = true;
                    break;
                }
            }
        }
        if (!exists) {
            try (Statement statement = connection.createStatement()) {
                statement.execute("ALTER TABLE " + table + " ADD COLUMN " + column + " " + type);
                log.info("Migrated SQLite schema: added {}.{}", table, column);
            }
        }
    }

    private int workspaceCount(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement();
             ResultSet result = statement.executeQuery("SELECT COUNT(*) FROM workspaces")) {
            return result.next() ? result.getInt(1) : 0;
        }
    }

    private Seed readSeed() {
        Path legacy = dataDir.resolve("workspace.json");
        if (Files.exists(legacy)) {
            try (InputStream input = Files.newInputStream(legacy)) {
                Workspace workspace = mapper.readValue(input, Workspace.class);
                workspace.normalize();
                return new Seed(workspace, "legacy data/workspace.json", legacy);
            } catch (Exception e) {
                log.error("Could not import legacy workspace {}, using the bundled demo", legacy, e);
            }
        }
        try {
            ClassPathResource resource = new ClassPathResource("default-workspace.json");
            try (InputStream input = resource.getInputStream()) {
                Workspace workspace = mapper.readValue(input, Workspace.class);
                workspace.normalize();
                return new Seed(workspace, "bundled demo workspace", null);
            }
        } catch (IOException e) {
            throw new IllegalStateException("Could not read bundled default workspace", e);
        }
    }

    private void archiveLegacy(Path legacy) {
        Path archived = dataDir.resolve("workspace.json.migrated");
        try {
            Files.move(legacy, archived, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            log.info("Archived imported legacy workspace to {}", archived);
        } catch (IOException e) {
            log.warn("Imported legacy workspace but could not archive {}", legacy, e);
        }
    }

    private record Seed(Workspace workspace, String source, Path legacy) {
    }

    public Path dataDir() {
        return dataDir;
    }

    public Path databaseFile() {
        return databaseFile;
    }

    public Path pluginsDir() {
        return pluginsDir;
    }
}
