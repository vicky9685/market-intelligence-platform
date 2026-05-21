package com.mip.agent;

import java.time.Duration;

/**
 * Contract every Sub-Agent must implement.
 *
 * The Master Agent works exclusively through this interface —
 * it never calls sub-agent methods directly. This gives us:
 *   - Pluggability: add/remove sub-agents without changing the master
 *   - Testability: mock any sub-agent independently
 *   - Observability: uniform result contract for tracing
 *   - Parallel safety: each execute() must be stateless and thread-safe
 *
 * Design: Strategy + Template Method hybrid.
 *   SubAgent defines the contract (strategy).
 *   AbstractSubAgent provides timing, error wrapping, and metrics (template).
 */
public interface SubAgent {

    /** Unique kebab-case ID, e.g. "nse-opening", "mcx-commodity", "risk-confidence" */
    String agentId();

    /** Human-readable display name for UI and logs. */
    String agentName();

    /** What this agent can do — used by master for routing decisions. */
    AgentCapability capability();

    /**
     * Execute the task and return a result.
     *
     * MUST be:
     *   - Thread-safe (called concurrently by StructuredTaskScope)
     *   - Stateless (no instance state mutation)
     *   - Bounded (respect task timeout; return TIMEOUT result if exceeded)
     *
     * MUST NOT:
     *   - Throw exceptions (catch all, return AgentResult.failed())
     *   - Block indefinitely
     *   - Modify the AgentTask
     */
    AgentResult execute(AgentTask task);

    /**
     * Can this agent meaningfully contribute to this intent?
     * Master uses this for dynamic routing before committing to execution.
     *
     * Default: keyword overlap between intent and capability keywords.
     */
    default boolean canHandle(String intent) {
        if (intent == null || intent.isBlank()) return false;
        String lower = intent.toLowerCase();
        return capability().keywords().stream().anyMatch(lower::contains);
    }

    /** Maximum time to allow this agent to run before declaring TIMEOUT. */
    default Duration timeout() { return Duration.ofSeconds(30); }

    /** Whether this agent should run even when overall confidence is below threshold. */
    default boolean isAlwaysRun() { return false; }

    /** Brief description of what the agent is doing — shown in SSE progress events. */
    default String progressMessage(AgentTask task) {
        return "Running " + agentName() + " for " + task.primarySymbol();
    }
}
