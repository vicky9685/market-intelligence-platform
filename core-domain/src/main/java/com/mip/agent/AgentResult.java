package com.mip.agent;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * Immutable result returned by a SubAgent to the Master Agent.
 *
 * Contains:
 *   - Structured analysis text (for LLM synthesis)
 *   - Typed data payloads (for UI rendering)
 *   - Execution metadata (for observability)
 *   - Trade signals if the agent identified any
 *
 * Java 21: Records + sealed Status enum.
 */
public record AgentResult(
        String taskId,                  // Matches AgentTask.taskId
        String agentId,                 // Which sub-agent produced this
        String agentName,               // Human-readable name
        Status status,                  // SUCCESS, PARTIAL, FAILED, SKIPPED
        String analysis,                // Free-text analysis for LLM to synthesize
        List<TradeSignal> signals,      // Zero or more trade signals
        Map<String, Object> data,       // Structured data for UI (charts, tables)
        double confidencePct,           // 0–100 agent confidence in this result
        String grade,                   // A+/A/B/C/D — signal quality grade
        Duration executionTime,         // How long this agent took
        Instant completedAt,            // When it finished
        String error                    // null on SUCCESS; error message otherwise
) {

    public AgentResult {
        if (signals == null) signals = List.of();
        if (data == null) data = Map.of();
        if (completedAt == null) completedAt = Instant.now();
    }

    // ── Status Enum ───────────────────────────────────────────────────────────
    public enum Status { SUCCESS, PARTIAL, FAILED, SKIPPED, TIMEOUT }

    // ── TradeSignal Record ────────────────────────────────────────────────────
    public record TradeSignal(
            String symbol,
            String direction,           // BUY / SELL / NEUTRAL
            double entry,
            double stopLoss,
            double target1,
            double target2,
            double target3,
            double confluenceScore,
            double roiTargetT1Pct,
            double roiTargetT2Pct,
            String rationale,
            String strategyTag         // ORB / SUPERTREND / DXY_GOLD / CRUDE_EIA etc.
    ) {}

    // ── Factory methods ───────────────────────────────────────────────────────

    public static AgentResult success(String taskId, String agentId, String agentName,
                                      String analysis, List<TradeSignal> signals,
                                      Map<String, Object> data, double confidence,
                                      String grade, Duration elapsed) {
        return new AgentResult(taskId, agentId, agentName, Status.SUCCESS,
                analysis, signals, data, confidence, grade, elapsed, Instant.now(), null);
    }

    public static AgentResult failed(String taskId, String agentId, String agentName,
                                     String error, Duration elapsed) {
        return new AgentResult(taskId, agentId, agentName, Status.FAILED,
                "Agent failed: " + error, List.of(), Map.of(), 0, "D",
                elapsed, Instant.now(), error);
    }

    public static AgentResult skipped(String taskId, String agentId, String agentName,
                                      String reason) {
        return new AgentResult(taskId, agentId, agentName, Status.SKIPPED,
                "Skipped: " + reason, List.of(), Map.of(), 0, "N/A",
                Duration.ZERO, Instant.now(), reason);
    }

    public static AgentResult timeout(String taskId, String agentId, String agentName,
                                      Duration elapsed) {
        return new AgentResult(taskId, agentId, agentName, Status.TIMEOUT,
                "Agent timed out after " + elapsed.toSeconds() + "s",
                List.of(), Map.of(), 0, "D", elapsed, Instant.now(), "TIMEOUT");
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    public boolean isSuccess()  { return status == Status.SUCCESS || status == Status.PARTIAL; }
    public boolean hasFailed()  { return status == Status.FAILED || status == Status.TIMEOUT; }
    public boolean hasSignals() { return signals != null && !signals.isEmpty(); }
}
