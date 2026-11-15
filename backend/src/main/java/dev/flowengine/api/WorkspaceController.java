package dev.flowengine.api;

import dev.flowengine.model.Workspace;
import dev.flowengine.runtime.DeployResult;
import dev.flowengine.runtime.FlowRuntime;
import dev.flowengine.runtime.RuntimeSnapshot;
import dev.flowengine.service.WorkspaceStore;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api")
public class WorkspaceController {

    private final WorkspaceStore store;
    private final FlowRuntime runtime;
    private final Object writeLock = new Object();

    public WorkspaceController(WorkspaceStore store, FlowRuntime runtime) {
        this.store = store;
        this.runtime = runtime;
    }

    @GetMapping("/workspace")
    public Workspace workspace() {
        return store.load();
    }

    @PutMapping("/workspace")
    public Workspace save(@Valid @RequestBody Workspace workspace) {
        synchronized (writeLock) {
            store.save(workspace);
            return workspace;
        }
    }

    @PostMapping("/workspace/deploy")
    public DeployResponse deploy(@Valid @RequestBody Workspace workspace) {
        synchronized (writeLock) {
            DeployResult result = runtime.deploy(workspace);
            store.save(workspace);
            return new DeployResponse(workspace, result);
        }
    }

    @PostMapping("/flows/{flowId}/nodes/{nodeId}/trigger")
    public ResponseEntity<?> trigger(@PathVariable String flowId, @PathVariable String nodeId) {
        boolean triggered = runtime.trigger(flowId, nodeId);
        if (!triggered) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of(
                    "error", "trigger_failed",
                    "message", "The flow is not deployed, the node does not exist, or it is disabled"));
        }
        return ResponseEntity.accepted().body(Map.of(
                "triggered", true,
                "flowId", flowId,
                "nodeId", nodeId));
    }

    @GetMapping("/runtime/status")
    public RuntimeSnapshot status() {
        return runtime.snapshot();
    }

    @PostMapping("/runtime/stop")
    public RuntimeSnapshot stop() {
        runtime.stop();
        return runtime.snapshot();
    }

    @GetMapping("/runtime/debug")
    public Map<String, Object> debug(@RequestParam(defaultValue = "100") int limit) {
        int safeLimit = Math.max(1, Math.min(200, limit));
        List<Map<String, Object>> events = runtime.events().recentDebug(safeLimit);
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("events", events);
        response.put("count", events.size());
        return response;
    }

    @DeleteMapping("/runtime/debug")
    public Map<String, Object> clearDebug() {
        runtime.events().clearDebugHistory();
        return Map.of("cleared", true);
    }

    @GetMapping("/health")
    public Map<String, Object> health() {
        RuntimeSnapshot snapshot = runtime.snapshot();
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("status", "ok");
        response.put("service", "flowengine");
        response.put("version", "1.0.0");
        response.put("deployed", snapshot.deployed());
        response.put("uptimeMs", snapshot.uptimeMs());
        return response;
    }

    public record DeployResponse(Workspace workspace, DeployResult result) {
    }
}
