package com.mip.agent;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * Complete response from the Master Agent after all sub-agents have run.
 *
 * Includes:
 *   - Synthesized market view (master LLM output)
 *   - All sub-agent results (for UI transparency)
 *   - Aggregated trade signals ranked by confidence
 *   - Execution plan that was followed
 *   - Observability metadata
 */
public record MasterAgentResponse(
        String sessionId,
        String query,
        String marketView,              // Master's synthesized view: BULLISH/BEARISH/NEUTRAL
        String conviction,             // HIGH / MEDIUM / LOW
        int convictionPct,             // 0–100
        String synthesis,              // Full LLM-generated narrative analysis
        String actionable,             // Concrete trade recommendation
        String riskFlags,              // What could go wrong
        List<AgentResult> agentResults, // Individual sub-agent outputs
        List<AgentResult.TradeSignal> rankedSignals, // All signals ranked by confidence
        OrchestrationPlan plan,        // Which agents were selected and why
        Duration totalElapsed,
        Instant completedAt,
        Map<String, Object> metadata   // agent counts, session info etc.
) {
    public MasterAgentResponse {
        if (agentResults == null) agentResults = List.of();
        if (rankedSignals == null) rankedSignals = List.of();
        if (metadata == null) metadata = Map.of();
        if (completedAt == null) completedAt = Instant.now();
    }

    /**
     * Describes what the Master Agent decided to do and why.
     * Published as an SSE event before sub-agents start.
     */
    public record OrchestrationPlan(
            String parsedIntent,
            List<String> selectedAgents,
            List<String> skippedAgents,
            String parallelizationStrategy, // "ALL_PARALLEL", "BLOCKING_FIRST", "SEQUENTIAL"
            String rationale
    ) {}

    // ── SSE Event types streamed during execution ─────────────────────────────
    public sealed interface StreamEvent
            permits StreamEvent.PlanCreated, StreamEvent.AgentStarted,
                    StreamEvent.AgentThinking, StreamEvent.AgentCompleted,
                    StreamEvent.MasterSynthesis, StreamEvent.Done {

        record PlanCreated(String sessionId, OrchestrationPlan plan) implements StreamEvent {}
        record AgentStarted(String sessionId, String agentId, String agentName) implements StreamEvent {}
        record AgentThinking(String sessionId, String agentId, String thought) implements StreamEvent {}
        record AgentCompleted(String sessionId, AgentResult result) implements StreamEvent {}
        record MasterSynthesis(String sessionId, String chunk) implements StreamEvent {} // streaming LLM output
        record Done(String sessionId, MasterAgentResponse response) implements StreamEvent {}
    }
}
