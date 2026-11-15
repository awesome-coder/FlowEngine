package dev.flowengine.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import dev.flowengine.model.Workspace;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.time.format.DateTimeFormatter;

/**
 * File-backed workspace persistence. A single pretty-printed JSON document
 * keeps the demo portable and makes flows easy to diff and back up.
 */
@Service
public class WorkspaceStore {

    private static final Logger log = LoggerFactory.getLogger(WorkspaceStore.class);
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")
            .withZone(java.time.ZoneId.systemDefault());

    private final ObjectMapper mapper;
    private final Path dataDir;
    private final Path workspaceFile;
    private final Path pluginsDir;

    public WorkspaceStore(ObjectMapper mapper,
                          @Value("${flowengine.data-dir:./data}") String dataDir) {
        this.mapper = mapper;
        this.dataDir = Path.of(dataDir).toAbsolutePath().normalize();
        this.workspaceFile = this.dataDir.resolve("workspace.json");
        this.pluginsDir = this.dataDir.resolve("plugins");
    }

    @PostConstruct
    public void initialize() throws IOException {
        Files.createDirectories(dataDir);
        Files.createDirectories(pluginsDir);
        if (!Files.exists(workspaceFile)) {
            Workspace defaults = readClasspathDefault();
            save(defaults);
            log.info("Created default workspace at {}", workspaceFile);
        }
    }

    public synchronized Workspace load() {
        try {
            Workspace workspace = mapper.readValue(workspaceFile.toFile(), Workspace.class);
            workspace.normalize();
            return workspace;
        } catch (Exception e) {
            log.error("Could not read workspace {}, creating a fresh one", workspaceFile, e);
            backupCorrupt();
            try {
                Workspace defaults = readClasspathDefault();
                save(defaults);
                return defaults;
            } catch (IOException io) {
                throw new IllegalStateException("Could not initialize workspace", io);
            }
        }
    }

    public synchronized void save(Workspace workspace) {
        workspace.normalize();
        try {
            Files.createDirectories(dataDir);
            Path temp = dataDir.resolve("workspace.json.tmp");
            mapper.writerWithDefaultPrettyPrinter().writeValue(temp.toFile(), workspace);
            try {
                Files.move(temp, workspaceFile, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(temp, workspaceFile, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            throw new IllegalStateException("Could not save workspace", e);
        }
    }

    private Workspace readClasspathDefault() throws IOException {
        ClassPathResource resource = new ClassPathResource("default-workspace.json");
        try (InputStream input = resource.getInputStream()) {
            Workspace workspace = mapper.readValue(input, Workspace.class);
            workspace.normalize();
            return workspace;
        }
    }

    private void backupCorrupt() {
        try {
            if (Files.exists(workspaceFile)) {
                Path backup = dataDir.resolve("workspace.corrupt-" + STAMP.format(Instant.now()) + ".json");
                Files.copy(workspaceFile, backup, StandardCopyOption.REPLACE_EXISTING);
                log.warn("Backed up unreadable workspace to {}", backup);
            }
        } catch (IOException e) {
            log.warn("Could not back up unreadable workspace", e);
        }
    }

    public Path dataDir() { return dataDir; }
    public Path workspaceFile() { return workspaceFile; }
    public Path pluginsDir() { return pluginsDir; }
}
