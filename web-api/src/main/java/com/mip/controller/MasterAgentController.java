package com.mip.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.mip.agent.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.concurrent.*;

/**
 * REST API v2 — Master Agent + Sub-Agent Registry Endpoints
 *
 * Master Agent:
 *   POST /api/v2/master/analyze          — full analysis, blocking, returns complete response
 *   POST /api/v2/master/stream           — same analysis but via SSE stream
 *   GET  /api/v2/master/analyze/quick    — quick structured analysis (symbol + session params)
 *
 * Sub-Agent Registry:
 *   GET  /api/v2/agents                  — list all registered agents with capabilities
 *   GET  /api/v2/agents/{id}             — single agent info
 *   POST /api/v2/agents/{id}/execute     — invoke a specific sub-agent directly
 *   POST /api/v2/agents/{id}/enable      — enable/disable agent at runtime
 *   GET  /api/v2/agents/route?intent=... — preview routing for a given intent
 */
@RestController
@RequestMapping("/api/v2")
@CrossOrigin(origins = "*")
public class MasterAgentController {

    private static final Logger log = LoggerFactory.getLogger(MasterAgentController.class);

    private final MasterAgent masterAgent;
    private final SubAgentRegistry registry;
    private final ObjectMapper mapper;

    public MasterAgentController(MasterAgent masterAgent,
                                  SubAgentRegistry registry,
                                  ObjectMapper mapper) {
        this.masterAgent = masterAgent;
        this.registry    = registry;
        this.mapper      = mapper;
    }

    // ── Master Agent: Synchronous ─────────────────────────────────────────────

    /**
     * POST /api/v2/master/analyze
     * Full multi-agent analysis. Returns when all agents complete.
     *
     * Example:
     *   curl -X POST http://localhost:8080/api/v2/master/analyze \
     *        -H "Content-Type: application/json" \
     *        -d '{"query":"Give me high ROI NSE setups for today","vix":14.5,"confluenceScore":75}'
     */
    @PostMapping("/master/analyze")
    public ResponseEntity<MasterAgentResponse> analyze(@RequestBody MasterAgentRequest request) {
        log.info("[API] POST /master/analyze sessionId={}", request.sessionId());
        MasterAgentResponse response = masterAgent.analyze(request);
        return ResponseEntity.ok(response);
    }

    /**
     * GET /api/v2/master/analyze/quick
     * Convenience endpoint — builds request from query params.
     *
     * Example:
     *   GET /api/v2/master/analyze/quick?symbol=GOLD&session=MCX_EVENING&vix=15&confluence=72
     */
    @GetMapping("/master/analyze/quick")
    public ResponseEntity<MasterAgentResponse> quickAnalyze(
            @RequestParam(defaultValue = "NIFTY")    String symbol,
            @RequestParam(defaultValue = "AUTO")     String session,
            @RequestParam(defaultValue = "TRENDING") String regime,
            @RequestParam(defaultValue = "15.0")     double vix,
            @RequestParam(defaultValue = "70")       int    confluence,
            @RequestParam(defaultValue = "100000")   double capital,
            @RequestParam(defaultValue = "90.0")     double targetROI,
            @RequestParam(defaultValue = "")         String query
    ) {
        MasterAgentRequest req = new MasterAgentRequest(
                null, query.isBlank() ? "Analyze " + symbol + " for " + session : query,
                symbol, session, regime, vix, confluence, capital, targetROI,
                List.of(), false, Map.of()
        );
        return ResponseEntity.ok(masterAgent.analyze(req));
    }

    // ── Master Agent: SSE Streaming ───────────────────────────────────────────

    /**
     * POST /api/v2/master/stream
     * Same analysis as /analyze but streams events as they happen.
     * Events: plan-created, agent-started, agent-completed, master-synthesis, done
     *
     * Example:
     *   curl -N -X POST http://localhost:8080/api/v2/master/stream \
     *        -H "Content-Type: application/json" \
     *        -d '{"query":"MCX Gold analysis","vix":15}'
     */
    @PostMapping(value = "/master/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter streamAnalyze(@RequestBody MasterAgentRequest request) {
        SseEmitter emitter = new SseEmitter(120_000L);  // 2 min timeout

        ExecutorService vt = Executors.newVirtualThreadPerTaskExecutor();
        vt.submit(() -> {
            try {
                masterAgent.analyze(request, event -> {
                    try {
                        String eventName = eventName(event);
                        String data      = mapper.writeValueAsString(event);
                        emitter.send(SseEmitter.event().name(eventName).data(data));
                    } catch (IOException e) {
                        log.warn("[SSE] Send failed: {}", e.getMessage());
                    }
                });
                emitter.complete();
            } catch (Exception e) {
                log.error("[SSE] Stream error: {}", e.getMessage(), e);
                emitter.completeWithError(e);
            } finally {
                vt.shutdown();
            }
        });

        emitter.onTimeout(emitter::complete);
        emitter.onError(e -> log.warn("[SSE] Emitter error: {}", e.getMessage()));
        return emitter;
    }

    // ── Sub-Agent Registry ────────────────────────────────────────────────────

    /**
     * GET /api/v2/agents
     * Returns full catalogue of registered sub-agents.
     */
    @GetMapping("/agents")
    public ResponseEntity<List<SubAgentRegistry.AgentInfo>> listAgents() {
        return ResponseEntity.ok(registry.catalogue());
    }

    /**
     * GET /api/v2/agents/{id}
     * Single agent info by ID.
     */
    @GetMapping("/agents/{id}")
    public ResponseEntity<?> getAgent(@PathVariable String id) {
        return registry.find(id)
                .map(agent -> ResponseEntity.ok(registry.catalogue().stream()
                        .filter(info -> info.id().equals(id))
                        .findFirst().orElseThrow()))
                .orElse(ResponseEntity.notFound().build());
    }

    /**
     * POST /api/v2/agents/{id}/execute
     * Directly invoke a specific sub-agent (bypasses master orchestration).
     * Useful for testing individual agents or building custom flows.
     */
    @PostMapping("/agents/{id}/execute")
    public ResponseEntity<?> executeAgent(@PathVariable String id,
                                           @RequestBody AgentTask task) {
        return registry.find(id)
                .map(agent -> ResponseEntity.ok(agent.execute(task)))
                .orElse(ResponseEntity.notFound().build());
    }

    /**
     * POST /api/v2/agents/{id}/enable?enabled=true|false
     * Toggle agent at runtime without restart.
     */
    @PostMapping("/agents/{id}/enable")
    public ResponseEntity<Map<String, Object>> toggleAgent(
            @PathVariable String id,
            @RequestParam boolean enabled) {
        if (registry.find(id).isEmpty()) {
            return ResponseEntity.notFound().build();
        }
        if (enabled) registry.enable(id); else registry.disable(id);
        return ResponseEntity.ok(Map.of("agentId", id, "enabled", enabled));
    }

    /**
     * GET /api/v2/agents/route?intent=...
     * Preview which agents would be selected for a given intent.
     * Useful for debugging routing decisions.
     */
    @GetMapping("/agents/route")
    public ResponseEntity<Map<String, Object>> previewRoute(
            @RequestParam String intent) {
        List<SubAgent> selected = registry.routeByIntent(intent);
        return ResponseEntity.ok(Map.of(
                "intent",   intent,
                "selected", selected.stream().map(a -> Map.of(
                        "id",      a.agentId(),
                        "name",    a.agentName(),
                        "blocking",a.capability().isBlocking()
                )).toList(),
                "count", selected.size()
        ));
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private String eventName(MasterAgentResponse.StreamEvent event) {
        return switch (event) {
            case MasterAgentResponse.StreamEvent.PlanCreated    e -> "plan-created";
            case MasterAgentResponse.StreamEvent.AgentStarted   e -> "agent-started";
            case MasterAgentResponse.StreamEvent.AgentThinking  e -> "agent-thinking";
            case MasterAgentResponse.StreamEvent.AgentCompleted e -> "agent-completed";
            case MasterAgentResponse.StreamEvent.MasterSynthesis e -> "master-synthesis";
            case MasterAgentResponse.StreamEvent.Done           e -> "done";
        };
    }
}
