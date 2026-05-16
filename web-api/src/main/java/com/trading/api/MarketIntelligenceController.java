package com.trading.api;

import com.trading.agents.orchestrator.MarketOrchestratorAgent;
import com.trading.agents.base.BaseAgent.AgentResponse;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.Map;

/**
 * REST API Controller — exposes the multi-agent system via HTTP.
 *
 * Endpoints:
 *  POST /api/v1/analyze        — Full market analysis (streaming or sync)
 *  POST /api/v1/scan           — Market breakout scan
 *  POST /api/v1/options        — Options/derivatives analysis
 *  POST /api/v1/signals        — Trading signal generation
 *  POST /api/v1/backtest       — Backtest execution
 *  GET  /api/v1/sentiment      — Market sentiment dashboard
 *  GET  /api/v1/stream/signals — SSE stream of live signals
 *
 * Java 21: Virtual threads + WebFlux for reactive non-blocking I/O.
 * Spring AI: Streaming responses via Flux<String> for real-time agent output.
 */
@RestController
@RequestMapping("/api/v1")
@CrossOrigin(origins = "*")
public class MarketIntelligenceController {

    private final MarketOrchestratorAgent orchestrator;

    public MarketIntelligenceController(MarketOrchestratorAgent orchestrator) {
        this.orchestrator = orchestrator;
    }

    /**
     * Full market intelligence query — synchronous response.
     *
     * Request body: { "query": "What is the setup for BANKNIFTY today?",
     *                 "symbol": "BANKNIFTY",
     *                 "objective": "INTRADAY" }
     */
    @PostMapping("/analyze")
    public Mono<AgentResponse> analyze(@RequestBody AnalysisRequest request) {
        return Mono.fromCallable(() ->
                orchestrator.execute(request.query(),
                        Map.of("symbol", request.symbol(),
                               "objective", request.objective(),
                               "marketState", "OPEN")));
    }

    /**
     * Full analysis with Server-Sent Events (SSE) streaming — real-time output.
     * Client receives chunks as the LLM generates them.
     */
    @PostMapping(value = "/analyze/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public Flux<String> analyzeStream(@RequestBody AnalysisRequest request) {
        return orchestrator.executeStreaming(request.query(),
                Map.of("symbol", request.symbol(), "objective", request.objective()));
    }

    /**
     * Run a full parallel analysis via orchestrator tools.
     */
    @PostMapping("/analyze/full")
    public Mono<AgentResponse> fullAnalysis(@RequestBody FullAnalysisRequest request) {
        return Mono.fromCallable(() ->
                orchestrator.execute(
                        "Run full analysis for " + request.symbol() + " objective=" + request.objective(),
                        Map.of("symbol", request.symbol(), "objective", request.objective())));
    }

    /**
     * Backtest execution endpoint.
     */
    @PostMapping("/backtest")
    public Mono<AgentResponse> runBacktest(@RequestBody BacktestRequest request) {
        return Mono.fromCallable(() ->
                orchestrator.execute(
                        "Run backtest: symbol=%s strategy=%s from=%s to=%s"
                                .formatted(request.symbol(), request.strategy(),
                                           request.fromDate(), request.toDate()),
                        Map.of("symbol", request.symbol(), "strategy", request.strategy(),
                               "fromDate", request.fromDate(), "toDate", request.toDate(),
                               "capital", request.capital(), "mode", "BACKTEST")));
    }

    /**
     * Options chain analysis endpoint.
     */
    @PostMapping("/options")
    public Mono<AgentResponse> optionsAnalysis(@RequestBody OptionsRequest request) {
        return Mono.fromCallable(() ->
                orchestrator.execute(
                        "Options analysis for " + request.underlying() + " expiry=" + request.expiry(),
                        Map.of("underlying", request.underlying(), "expiry", request.expiry())));
    }

    /**
     * Market sentiment endpoint.
     */
    @GetMapping("/sentiment")
    public Mono<AgentResponse> sentiment(@RequestParam(defaultValue = "OVERALL") String sector) {
        return Mono.fromCallable(() ->
                orchestrator.execute("Market sentiment analysis for " + sector,
                        Map.of("sector", sector)));
    }

    // ── Request / Response records (Java 21 records) ──────────────────────────

    public record AnalysisRequest(String query, String symbol, String objective) {}
    public record FullAnalysisRequest(String symbol, String objective) {}
    public record BacktestRequest(
            String symbol, String strategy,
            String fromDate, String toDate, double capital) {}
    public record OptionsRequest(String underlying, String expiry) {}
}
