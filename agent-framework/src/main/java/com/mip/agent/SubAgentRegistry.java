package com.mip.agent;

import io.micrometer.core.instrument.MeterRegistry;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationContext;
import org.springframework.stereotype.Component;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/**
 * Central registry of all Sub-Agents.
 *
 * Responsibilities:
 *   1. Auto-discover all @RegisteredSubAgent beans at startup
 *   2. Provide routing: "which agents can handle this intent?"
 *   3. Manage agent lifecycle: enable/disable at runtime
 *   4. Publish agent catalogue via GET /api/v2/agents
 *
 * Pattern: Registry + Service Locator (Spring-managed).
 *
 * Thread-safety: ConcurrentHashMap + immutable records only.
 */
@Component
public class SubAgentRegistry {

    private static final Logger log = LoggerFactory.getLogger(SubAgentRegistry.class);

    private final ApplicationContext ctx;
    private final MeterRegistry meterRegistry;

    /** id → SubAgent */
    private final Map<String, SubAgent> agents = new ConcurrentHashMap<>();
    /** id → enabled flag (supports runtime toggle) */
    private final Map<String, Boolean> enabled = new ConcurrentHashMap<>();
    /** id → registration metadata */
    private final Map<String, AgentInfo> metadata = new ConcurrentHashMap<>();

    public SubAgentRegistry(ApplicationContext ctx, MeterRegistry meterRegistry) {
        this.ctx           = ctx;
        this.meterRegistry = meterRegistry;
    }

    // ── Auto-discovery ────────────────────────────────────────────────────────

    @PostConstruct
    void discover() {
        // Find all beans annotated with @RegisteredSubAgent
        Map<String, Object> beans = ctx.getBeansWithAnnotation(RegisteredSubAgent.class);

        beans.forEach((beanName, bean) -> {
            if (!(bean instanceof SubAgent agent)) {
                log.warn("Bean '{}' has @RegisteredSubAgent but does not implement SubAgent — skipped", beanName);
                return;
            }

            RegisteredSubAgent anno = bean.getClass().getAnnotation(RegisteredSubAgent.class);
            String id = anno.id();

            agents.put(id, agent);
            enabled.put(id, anno.enabled());
            metadata.put(id, new AgentInfo(
                    id, anno.name(), anno.version(), anno.priority(),
                    anno.description(), List.of(anno.tags()),
                    agent.capability().getClass().getSimpleName(),
                    agent.capability().keywords(),
                    agent.timeout(),
                    anno.enabled()
            ));

            // Micrometer gauge for enabled status
            meterRegistry.gauge("agent.enabled", List.of(
                    io.micrometer.core.instrument.Tag.of("agent", id)),
                    enabled, m -> m.getOrDefault(id, false) ? 1.0 : 0.0);

            log.info("[Registry] Registered sub-agent: id={} name='{}' version={} priority={}",
                    id, anno.name(), anno.version(), anno.priority());
        });

        log.info("[Registry] {} sub-agents registered: {}",
                agents.size(), agents.keySet().stream().sorted().collect(Collectors.joining(", ")));
    }

    // ── Routing ───────────────────────────────────────────────────────────────

    /**
     * Returns all enabled agents that can handle the given intent,
     * sorted by priority (lower number = higher priority).
     */
    public List<SubAgent> routeByIntent(String intent) {
        return agents.entrySet().stream()
                .filter(e -> isEnabled(e.getKey()))
                .filter(e -> e.getValue().canHandle(intent))
                .sorted(Comparator.comparingInt(e -> metadata.get(e.getKey()).priority()))
                .map(Map.Entry::getValue)
                .toList();
    }

    /**
     * Returns agents matching explicit IDs (for forced routing).
     * Skips disabled agents with a warning.
     */
    public List<SubAgent> routeByIds(List<String> ids) {
        return ids.stream()
                .filter(id -> {
                    if (!agents.containsKey(id)) {
                        log.warn("[Registry] Unknown agent id '{}' in filter — skipped", id);
                        return false;
                    }
                    if (!isEnabled(id)) {
                        log.warn("[Registry] Agent '{}' is disabled — skipped", id);
                        return false;
                    }
                    return true;
                })
                .map(agents::get)
                .sorted(Comparator.comparingInt(a -> metadata.get(a.agentId()).priority()))
                .toList();
    }

    /**
     * Returns blocking agents (must complete before parallel agents start).
     * The Risk agent is the canonical example — position sizing must be computed first.
     */
    public List<SubAgent> blockingAgents(List<SubAgent> selected) {
        return selected.stream()
                .filter(a -> a.capability().isBlocking())
                .sorted(Comparator.comparingInt(a -> metadata.get(a.agentId()).priority()))
                .toList();
    }

    /**
     * Returns non-blocking agents (safe to run in parallel).
     */
    public List<SubAgent> parallelAgents(List<SubAgent> selected) {
        return selected.stream()
                .filter(a -> !a.capability().isBlocking())
                .sorted(Comparator.comparingInt(a -> metadata.get(a.agentId()).priority()))
                .toList();
    }

    // ── Lifecycle management ──────────────────────────────────────────────────

    public void enable(String agentId) {
        if (agents.containsKey(agentId)) {
            enabled.put(agentId, true);
            log.info("[Registry] Agent '{}' enabled", agentId);
        }
    }

    public void disable(String agentId) {
        if (agents.containsKey(agentId)) {
            enabled.put(agentId, false);
            log.warn("[Registry] Agent '{}' disabled", agentId);
        }
    }

    public boolean isEnabled(String agentId) {
        return enabled.getOrDefault(agentId, false);
    }

    // ── Catalogue ─────────────────────────────────────────────────────────────

    public List<AgentInfo> catalogue() {
        return metadata.values().stream()
                .sorted(Comparator.comparingInt(AgentInfo::priority))
                .map(info -> info.withEnabled(isEnabled(info.id())))
                .toList();
    }

    public Optional<SubAgent> find(String agentId) {
        return Optional.ofNullable(agents.get(agentId));
    }

    public int size() { return agents.size(); }

    // ── AgentInfo record (exposed via REST) ───────────────────────────────────

    public record AgentInfo(
            String id,
            String name,
            String version,
            int priority,
            String description,
            List<String> tags,
            String capabilityType,
            Set<String> keywords,
            java.time.Duration timeout,
            boolean enabled
    ) {
        AgentInfo withEnabled(boolean e) {
            return new AgentInfo(id, name, version, priority, description, tags,
                    capabilityType, keywords, timeout, e);
        }
    }
}
