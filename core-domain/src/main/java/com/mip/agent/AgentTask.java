package com.mip.agent;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/**
 * Immutable task unit sent from the Master Agent to a SubAgent.
 *
 * The Master creates one AgentTask per sub-agent invocation.
 * Tasks flow in one direction: Master → SubAgent.
 * Results flow back as {@link AgentResult}.
 *
 * Java 21: Record with compact constructor for validation.
 */
public record AgentTask(
        String taskId,               // Unique ID for tracing
        String sessionId,            // Groups tasks from a single user request
        String intent,               // Natural-language intent parsed by master
        String primarySymbol,        // Primary symbol being analyzed (e.g., NIFTY, GOLD)
        String session,              // Market session: NSE_OPEN, MCX_EVENING, US_OPEN etc.
        String regime,               // Market regime: TRENDING, SIDEWAYS, HIGH_VOLATILITY
        double vix,                  // India VIX at time of request
        int confluenceScore,         // Pre-computed confluence score (0–100)
        double capitalINR,           // Capital available for this trade
        Map<String, Object> params,  // Agent-specific additional parameters
        Instant createdAt,           // When master created this task
        String requestedBy           // "master" or sub-agent ID (for chained calls)
) {
    // Compact constructor for validation
    public AgentTask {
        if (taskId == null || taskId.isBlank()) taskId = UUID.randomUUID().toString();
        if (sessionId == null) sessionId = taskId;
        if (intent == null || intent.isBlank()) throw new IllegalArgumentException("intent is required");
        if (primarySymbol == null) primarySymbol = "NIFTY";
        if (session == null) session = "UNKNOWN";
        if (regime == null) regime = "TRENDING";
        if (vix < 0) vix = 15.0;
        if (confluenceScore < 0 || confluenceScore > 100) confluenceScore = 70;
        if (capitalINR <= 0) capitalINR = 100_000.0;
        if (params == null) params = Map.of();
        if (createdAt == null) createdAt = Instant.now();
        if (requestedBy == null) requestedBy = "master";
    }

    // ── Factory methods ───────────────────────────────────────────────────────

    /** Create a task with minimal required parameters. */
    public static AgentTask of(String sessionId, String intent, String symbol) {
        return new AgentTask(
                UUID.randomUUID().toString(), sessionId, intent, symbol,
                "UNKNOWN", "TRENDING", 15.0, 70, 100_000.0,
                Map.of(), Instant.now(), "master"
        );
    }

    /** Create from a master request with full context. */
    public static AgentTask from(MasterAgentRequest req, String intent) {
        return new AgentTask(
                UUID.randomUUID().toString(),
                req.sessionId(),
                intent,
                req.primarySymbol(),
                req.session(),
                req.regime(),
                req.vix(),
                req.confluenceScore(),
                req.capitalINR(),
                req.params(),
                Instant.now(),
                "master"
        );
    }

    /** Create a chained task where a sub-agent delegates to another. */
    public AgentTask chainTo(String newIntent, String fromAgentId) {
        return new AgentTask(
                UUID.randomUUID().toString(), sessionId, newIntent, primarySymbol,
                session, regime, vix, confluenceScore, capitalINR,
                params, Instant.now(), fromAgentId
        );
    }
}
