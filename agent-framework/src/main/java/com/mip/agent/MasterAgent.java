package com.mip.agent;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;
import java.util.stream.Collectors;

/**
 * Master Agent — the central orchestrator of the sub-agent network.
 *
 * Architecture:
 *   1. INTENT PARSING  — LLM extracts structured intent from natural-language query
 *   2. PLAN CREATION   — selects sub-agents based on intent + registry routing
 *   3. BLOCKING PHASE  — runs blocking agents (Risk) first; halts on gate failure
 *   4. PARALLEL PHASE  — runs all non-blocking agents simultaneously
 *                        via Java 21 StructuredTaskScope on virtual threads
 *   5. SYNTHESIS       — LLM synthesizes all sub-agent results into final response
 *   6. STREAMING       — each phase emits SSE events to connected UI clients
 *
 * Design Patterns:
 *   - Orchestrator (Master coordinates, Sub-agents execute)
 *   - Strategy (pluggable sub-agents via SubAgent interface)
 *   - Observer (Consumer<StreamEvent> for SSE fan-out)
 *   - Template Method (execute() is fixed; sub-agents implement doExecute())
 *   - Facade (single entry point: analyze())
 */
@Service
public class MasterAgent {

    private static final Logger log = LoggerFactory.getLogger(MasterAgent.class);
    private static final Duration OVERALL_TIMEOUT = Duration.ofSeconds(60);

    private final ChatClient chatClient;
    private final SubAgentRegistry registry;
    private final MeterRegistry meterRegistry;

    public MasterAgent(ChatClient chatClient,
                       SubAgentRegistry registry,
                       MeterRegistry meterRegistry) {
        this.chatClient    = chatClient;
        this.registry      = registry;
        this.meterRegistry = meterRegistry;
    }

    // ── Public API ────────────────────────────────────────────────────────────

    /**
     * Synchronous analysis — returns complete response when all agents finish.
     * Used by REST endpoint: POST /api/v2/master/analyze
     */
    public MasterAgentResponse analyze(MasterAgentRequest request) {
        return analyze(request, event -> {});  // No-op stream listener
    }

    /**
     * Streaming analysis — emits StreamEvents to the consumer as work progresses.
     * Used by SSE endpoint: GET /api/v2/master/stream
     */
    public MasterAgentResponse analyze(MasterAgentRequest request,
                                        Consumer<MasterAgentResponse.StreamEvent> stream) {
        Instant start = Instant.now();
        Timer.Sample timer = Timer.start(meterRegistry);

        log.info("[Master] Request sessionId={} query='{}' symbol={} vix={} confluence={}",
                request.sessionId(), request.query(), request.primarySymbol(),
                request.vix(), request.confluenceScore());

        try {
            // ── Phase 1: Parse intent ─────────────────────────────────────────
            String parsedIntent = parseIntent(request);
            log.debug("[Master] Parsed intent: {}", parsedIntent);

            // ── Phase 2: Create orchestration plan ────────────────────────────
            List<SubAgent> selected = selectAgents(request, parsedIntent);
            List<SubAgent> blocking  = registry.blockingAgents(selected);
            List<SubAgent> parallel  = registry.parallelAgents(selected);
            List<String>   skipped   = computeSkipped(selected);

            MasterAgentResponse.OrchestrationPlan plan = new MasterAgentResponse.OrchestrationPlan(
                    parsedIntent,
                    selected.stream().map(SubAgent::agentId).toList(),
                    skipped,
                    blocking.isEmpty() ? "ALL_PARALLEL" : "BLOCKING_FIRST",
                    explainPlan(selected, blocking)
            );

            stream.accept(new MasterAgentResponse.StreamEvent.PlanCreated(request.sessionId(), plan));
            log.info("[Master] Plan: blocking={} parallel={}", blocking.size(), parallel.size());

            // ── Phase 3: Run blocking agents (Risk gate) ──────────────────────
            List<AgentResult> blockingResults = runBlocking(request, blocking, stream);
            boolean riskGatePassed = blockingResults.stream().allMatch(AgentResult::isSuccess);

            if (!riskGatePassed) {
                // Risk gate failed — return early with risk warning
                AgentResult riskFailure = blockingResults.stream()
                        .filter(AgentResult::hasFailed).findFirst().orElseThrow();
                return earlyReturn(request, plan, blockingResults, riskFailure.analysis(),
                        start, stream);
            }

            // ── Phase 4: Run parallel agents simultaneously ───────────────────
            List<AgentResult> parallelResults = runParallel(request, parallel, stream);

            // ── Phase 5: Collect + synthesize ────────────────────────────────
            List<AgentResult> allResults = new ArrayList<>();
            allResults.addAll(blockingResults);
            allResults.addAll(parallelResults);

            stream.accept(new MasterAgentResponse.StreamEvent.MasterSynthesis(
                    request.sessionId(), "Synthesizing results from " + allResults.size() + " agents..."));

            MasterAgentResponse response = synthesize(request, plan, allResults,
                    Duration.between(start, Instant.now()));

            stream.accept(new MasterAgentResponse.StreamEvent.Done(request.sessionId(), response));

            timer.stop(meterRegistry.timer("master.analysis.duration",
                    "status", "success"));
            meterRegistry.counter("master.analyses", "status", "success").increment();

            log.info("[Master] Complete sessionId={} agents={} elapsed={}ms",
                    request.sessionId(), allResults.size(),
                    Duration.between(start, Instant.now()).toMillis());

            return response;

        } catch (Exception e) {
            log.error("[Master] Failed sessionId={}: {}", request.sessionId(), e.getMessage(), e);
            timer.stop(meterRegistry.timer("master.analysis.duration", "status", "error"));
            meterRegistry.counter("master.analyses", "status", "error").increment();
            throw new RuntimeException("Master agent analysis failed: " + e.getMessage(), e);
        }
    }

    // ── Phase implementations ─────────────────────────────────────────────────

    /**
     * Phase 1: Use LLM to extract structured intent from natural language.
     * For structured requests (explicit symbol), returns the intent directly.
     */
    private String parseIntent(MasterAgentRequest req) {
        if (req.query() == null || req.query().isBlank()) {
            return "Analyze " + req.primarySymbol() + " for " + req.session();
        }
        // Fast-path: if query already references specific agents, skip LLM
        String lower = req.query().toLowerCase();
        if (lower.contains("confidence") || lower.contains("roi"))
            return "Evaluate strategy confidence and ROI probability for " + req.primarySymbol();
        if (lower.contains("risk") || lower.contains("position size"))
            return "Assess risk and position sizing for " + req.primarySymbol();

        // LLM-driven intent extraction (structured output)
        return chatClient.prompt()
                .system("""
                        You are an intent classifier for a trading system.
                        Extract a clear, structured intent from the user's query.
                        Respond with ONE sentence: "Analyze [what] for [purpose] using [approach]"
                        """)
                .user("Query: " + req.query() + "\nSymbol: " + req.primarySymbol())
                .call().content();
    }

    /**
     * Phase 2: Select agents — either from explicit filter or intent-based routing.
     */
    private List<SubAgent> selectAgents(MasterAgentRequest req, String intent) {
        if (!req.agentFilter().isEmpty()) {
            return registry.routeByIds(req.agentFilter());
        }
        List<SubAgent> routed = registry.routeByIntent(intent);
        // Always include RiskPositionSubAgent (isAlwaysRun) if not already present
        registry.find("risk-position").ifPresent(risk -> {
            if (risk.isAlwaysRun() && routed.stream().noneMatch(a -> a.agentId().equals("risk-position"))) {
                routed.add(0, risk);
            }
        });
        return routed.isEmpty()
                ? registry.routeByIds(List.of("nse-opening", "mcx-commodity", "risk-position", "confidence-eval"))
                : routed;
    }

    /**
     * Phase 3: Run blocking agents sequentially; stop if any fail.
     */
    private List<AgentResult> runBlocking(MasterAgentRequest req,
                                           List<SubAgent> agents,
                                           Consumer<MasterAgentResponse.StreamEvent> stream) {
        List<AgentResult> results = new ArrayList<>();
        for (SubAgent agent : agents) {
            stream.accept(new MasterAgentResponse.StreamEvent.AgentStarted(
                    req.sessionId(), agent.agentId(), agent.agentName()));

            AgentTask task = AgentTask.from(req, "Risk check for " + req.primarySymbol());
            AgentResult result = agent.execute(task);
            results.add(result);

            stream.accept(new MasterAgentResponse.StreamEvent.AgentCompleted(req.sessionId(), result));

            if (result.hasFailed()) {
                log.warn("[Master] Blocking agent '{}' failed — halting pipeline: {}",
                        agent.agentId(), result.error());
                break;
            }
        }
        return results;
    }

    /**
     * Phase 4: Run all non-blocking agents in parallel using Java 21 StructuredTaskScope.
     * Each agent runs on its own virtual thread. Master waits for all to complete
     * (or timeout individually via AbstractSubAgent.executeWithTimeout).
     */
    private List<AgentResult> runParallel(MasterAgentRequest req,
                                           List<SubAgent> agents,
                                           Consumer<MasterAgentResponse.StreamEvent> stream)
            throws InterruptedException {

        if (agents.isEmpty()) return List.of();

        agents.forEach(a -> stream.accept(
                new MasterAgentResponse.StreamEvent.AgentStarted(req.sessionId(), a.agentId(), a.agentName())));

        try (var scope = new StructuredTaskScope.ShutdownOnSuccess<Void>()) {
            // Fork one virtual-thread task per agent
            List<StructuredTaskScope.Subtask<AgentResult>> subtasks = agents.stream()
                    .map(agent -> scope.fork(() -> {
                        AgentTask task = AgentTask.from(req, req.query());
                        return agent.execute(task);
                    }))
                    .toList();

            // Wait up to OVERALL_TIMEOUT for all agents
            scope.joinUntil(Instant.now().plus(OVERALL_TIMEOUT));

            // Collect results and fan-out completed events
            List<AgentResult> results = new ArrayList<>();
            for (int i = 0; i < subtasks.size(); i++) {
                var subtask = subtasks.get(i);
                AgentResult result = subtask.state() == StructuredTaskScope.Subtask.State.SUCCESS
                        ? subtask.get()
                        : AgentResult.timeout(req.sessionId(), agents.get(i).agentId(),
                                agents.get(i).agentName(), OVERALL_TIMEOUT);
                results.add(result);
                stream.accept(new MasterAgentResponse.StreamEvent.AgentCompleted(req.sessionId(), result));
            }
            return results;
        }
    }

    /**
     * Phase 5: LLM synthesizes all agent results into a coherent trading recommendation.
     */
    private MasterAgentResponse synthesize(MasterAgentRequest req,
                                            MasterAgentResponse.OrchestrationPlan plan,
                                            List<AgentResult> results,
                                            Duration elapsed) {
        String agentsSummary = results.stream()
                .map(r -> "[%s]\n%s".formatted(r.agentName(), r.analysis()))
                .collect(Collectors.joining("\n\n"));

        String synthesis = chatClient.prompt()
                .system(masterSystemPrompt())
                .user(synthesisUserPrompt(req, agentsSummary))
                .call().content();

        // Parse synthesis sections
        String marketView  = extractSection(synthesis, "MARKET VIEW");
        String conviction  = extractConviction(synthesis);
        String actionable  = extractSection(synthesis, "ACTIONABLE");
        String riskFlags   = extractSection(synthesis, "RISK FLAGS");

        // Rank all signals by confluence score
        List<AgentResult.TradeSignal> rankedSignals = results.stream()
                .flatMap(r -> r.signals().stream())
                .sorted(Comparator.comparingDouble(AgentResult.TradeSignal::confluenceScore).reversed())
                .toList();

        double avgConfidence = results.stream()
                .filter(AgentResult::isSuccess)
                .mapToDouble(AgentResult::confidencePct)
                .average().orElse(0);

        return new MasterAgentResponse(
                req.sessionId(), req.query(),
                marketView, conviction, (int) avgConfidence,
                synthesis, actionable, riskFlags,
                results, rankedSignals, plan, elapsed, Instant.now(),
                Map.of(
                        "agentCount",     results.size(),
                        "successCount",   results.stream().filter(AgentResult::isSuccess).count(),
                        "signalCount",    rankedSignals.size(),
                        "session",        req.session(),
                        "vix",            req.vix(),
                        "confluence",     req.confluenceScore(),
                        "elapsedMs",      elapsed.toMillis()
                )
        );
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private MasterAgentResponse earlyReturn(MasterAgentRequest req,
                                             MasterAgentResponse.OrchestrationPlan plan,
                                             List<AgentResult> results, String reason,
                                             Instant start,
                                             Consumer<MasterAgentResponse.StreamEvent> stream) {
        MasterAgentResponse resp = new MasterAgentResponse(
                req.sessionId(), req.query(),
                "NEUTRAL", "LOW", 0, reason,
                "No trade recommended — risk gate failed.", reason,
                results, List.of(), plan,
                Duration.between(start, Instant.now()), Instant.now(),
                Map.of("riskGate", "FAILED")
        );
        stream.accept(new MasterAgentResponse.StreamEvent.Done(req.sessionId(), resp));
        return resp;
    }

    private List<String> computeSkipped(List<SubAgent> selected) {
        return registry.catalogue().stream()
                .map(SubAgentRegistry.AgentInfo::id)
                .filter(id -> selected.stream().noneMatch(a -> a.agentId().equals(id)))
                .toList();
    }

    private String explainPlan(List<SubAgent> selected, List<SubAgent> blocking) {
        return "Selected %d agents: %s. %s run first as blocking gate.".formatted(
                selected.size(),
                selected.stream().map(SubAgent::agentName).collect(Collectors.joining(", ")),
                blocking.isEmpty() ? "No blocking agents" :
                        blocking.stream().map(SubAgent::agentName).collect(Collectors.joining(", "))
        );
    }

    private String extractSection(String text, String section) {
        int idx = text.indexOf(section);
        if (idx < 0) return "";
        int end = text.indexOf("\n**", idx + section.length());
        return end > 0 ? text.substring(idx + section.length(), end).replaceAll("\\*\\*[:\\s]*", "").strip()
                       : text.substring(idx + section.length()).replaceAll("\\*\\*[:\\s]*", "").strip();
    }

    private String extractConviction(String text) {
        if (text.contains("HIGH")) return "HIGH";
        if (text.contains("MEDIUM")) return "MEDIUM";
        return "LOW";
    }

    private String masterSystemPrompt() {
        return """
                You are the Chief Market Intelligence Officer synthesizing inputs from 7 specialized AI agents.

                Your role is to produce ONE coherent institutional recommendation.
                Prioritize: Risk → Confidence → Signal quality → Actionability.

                ALWAYS structure your response exactly as:
                **MARKET VIEW**: [BULLISH/BEARISH/NEUTRAL] with [HIGH/MEDIUM/LOW] conviction
                **KEY INSIGHTS**: [3–5 bullet points — most important findings across all agents]
                **ACTIONABLE**: [Specific trade: symbol, direction, entry zone, SL, T1, T2, strategy tag]
                **RISK FLAGS**: [What invalidates this analysis — max 3 points]
                **CONFIDENCE**: [Portfolio confidence % and which strategy is ranked highest]
                """;
    }

    private String synthesisUserPrompt(MasterAgentRequest req, String agentsSummary) {
        return """
                Synthesize the following sub-agent reports into ONE institutional recommendation.

                Request context:
                  Symbol: %s  VIX: %.1f  Confluence: %d/100  Regime: %s  Session: %s
                  Capital: ₹%.0f  Target ROI: %.0f%%

                Sub-Agent Reports:
                %s
                """.formatted(
                req.primarySymbol(), req.vix(), req.confluenceScore(),
                req.regime(), req.session(), req.capitalINR(), req.targetROIPct(),
                agentsSummary
        );
    }
}
