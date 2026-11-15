package dev.flowengine.runtime;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.atomic.AtomicBoolean;

final class Deployment {

    final long id;
    final Map<String, FlowPlan> flows;
    final List<HookRoute> routes;
    final long deployedAt;
    final int nodeCount;
    final AtomicBoolean active = new AtomicBoolean(true);
    final Set<ScheduledFuture<?>> timers = ConcurrentHashMap.newKeySet();
    final List<String> warnings;

    Deployment(long id, Map<String, FlowPlan> flows, List<HookRoute> routes, int nodeCount,
               List<String> warnings) {
        this.id = id;
        this.flows = flows;
        this.routes = routes;
        this.nodeCount = nodeCount;
        this.warnings = warnings;
        this.deployedAt = System.currentTimeMillis();
    }

    boolean isActive() {
        return active.get();
    }
}
