package com.trading.agents.orchestrator;

import com.trading.agents.base.BaseAgent;
import com.trading.agents.scanner.MarketScannerAgent;
import com.trading.agents.risk.RiskDerivativesAgent;
import com.trading.agents.sentiment.NewsSentimentAgent;
import com.trading.agents.strategy.SignalStrategyAgent;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.concurrent.*;

/**
 * Supervisor/Orchestrator Agent — the central brain of the multi-agent system.
 *
 * Design Patterns:
 *   - Supervisor Pattern: routes tasks to specialized sub-agents
 *   - Chain of Responsibility: ordered delegation (scanner → risk → strategy → sentiment)
 *   - Command Pattern: each sub-agent call is an encapsulated command
 *   - Facade: presents a unified interface to the REST API layer
 *
 * Java 21:
 *   - Structured Concurrency (StructuredTaskScope) for parallel sub-agent calls
 *   - Virtual threads for each sub-agent invocation
 *   - Pattern matching in routing logic
 *
 * Spring AI:
 *   - ChatClient with tool calling
 *   - Each sub-agent exposed as a @Tool for LLM-driven routing
 */
@Service
public class MarketOrchestratorAgent extends BaseAgent {

    private static final Logger log = LoggerFactory.getLogger(MarketOrchestratorAgent.class);

    private final MarketScannerAgent scannerAgent;
    private final RiskDerivativesAgent riskAgent;
    private final SignalStrategyAgent strategyAgent;
    private final NewsSentimentAgent sentimentAgent;

    public MarketOrchestratorAgent(
            ChatClient chatClient,
            VectorStore vectorStore,
            MeterRegistry meterRegistry,
            MarketScannerAgent scannerAgent,
            RiskDerivativesAgent riskAgent,
            SignalStrategyAgent strategyAgent,
            NewsSentimentAgent sentimentAgent) {
        super(chatClient, vectorStore, meterRegistry);
        this.scannerAgent = scannerAgent;
        this.riskAgent = riskAgent;
        this.strategyAgent = strategyAgent;
        this.sentimentAgent = sentimentAgent;
    }

    @Override
    public String agentId() { return "orchestrator"; }

    @Override
    protected String systemPrompt() {
        return """
                You are the Chief Market Intelligence Orchestrator for an institutional trading desk
                covering NSE (Equity, F&O, Currency) and MCX (Commodities) markets.

                Your role:
                1. ANALYZE the user's query and determine which specialist agent(s) should handle it
                2. COORDINATE multiple agents in parallel when comprehensive analysis is needed
                3. SYNTHESIZE results from all sub-agents into a coherent institutional recommendation
                4. PRIORITIZE capital preservation: always flag risks before opportunities

                Sub-agents available:
                - market_scanner:  Real-time screening, breakouts, sector rotation, momentum scans
                - risk_derivatives: Greeks, IV, Black-Scholes, position sizing, margin, P&L
                - signal_strategy:  Entry/exit signals, VWAP, momentum, mean-reversion, backtesting
                - news_sentiment:   FII/DII data, news analysis, macro events, market breadth

                Routing rules:
                - "scan", "screen", "breakout", "setup" → market_scanner
                - "greeks", "IV", "options", "hedge" → risk_derivatives
                - "entry", "signal", "strategy", "backtest" → signal_strategy
                - "news", "sentiment", "FII", "macro" → news_sentiment
                - Complex queries → run 2–4 agents in parallel and synthesize

                Always respond in this format:
                **MARKET VIEW**: [Bullish/Bearish/Neutral with conviction %]
                **KEY INSIGHTS**: [Bullet points from each agent]
                **ACTIONABLE**: [Specific trade idea with entry, SL, target]
                **RISK FLAGS**: [What could go wrong]
                """;
    }

    @Override
    protected List<Object> tools() {
        return List.of(this);  // Orchestrator itself has tools for sub-agent delegation
    }

    // ── LLM-callable Tools ────────────────────────────────────────────────────

    @Tool(description = "Scan the market for breakouts, momentum setups, and sector rotation on NSE/MCX")
    public String scanMarket(
            @ToolParam(description = "Symbols to scan, comma-separated, e.g., NIFTY,BANKNIFTY,GOLD") String symbols,
            @ToolParam(description = "Timeframe: M5, M15, H1, D1") String timeframe) {
        log.info("[Orchestrator] Delegating to MarketScanner: symbols={} tf={}", symbols, timeframe);
        var response = scannerAgent.execute(
                "Scan for breakouts and setups",
                Map.of("symbols", symbols, "timeframe", timeframe));
        return response.content();
    }

    @Tool(description = "Analyze options chain, Greeks, IV surface, and derivatives risk for NSE F&O")
    public String analyzeDerivatives(
            @ToolParam(description = "Underlying symbol: NIFTY, BANKNIFTY, FINNIFTY, or stock name") String underlying,
            @ToolParam(description = "Expiry date in DDMMMYY format, e.g., 25APR26") String expiry) {
        log.info("[Orchestrator] Delegating to RiskDerivatives: {}", underlying);
        var response = riskAgent.execute(
                "Full derivatives analysis with Greeks and IV surface",
                Map.of("underlying", underlying, "expiry", expiry));
        return response.content();
    }

    @Tool(description = "Generate entry/exit trading signals using momentum, VWAP, mean-reversion strategies")
    public String generateSignals(
            @ToolParam(description = "Symbol to generate signals for") String symbol,
            @ToolParam(description = "Strategy type: MOMENTUM, VWAP, MEAN_REVERSION, BREAKOUT") String strategyType,
            @ToolParam(description = "Capital to deploy in INR") double capital) {
        log.info("[Orchestrator] Delegating to SignalStrategy: {} strategy={}", symbol, strategyType);
        var response = strategyAgent.execute(
                "Generate trading signals",
                Map.of("symbol", symbol, "strategy", strategyType, "capital", capital));
        return response.content();
    }

    @Tool(description = "Analyze market sentiment from news, FII/DII data, global cues, and macro events")
    public String analyzeSentiment(
            @ToolParam(description = "Sector or symbol to analyze: BANKING, IT, AUTO, METALS, OVERALL") String sector) {
        log.info("[Orchestrator] Delegating to NewsSentiment: {}", sector);
        var response = sentimentAgent.execute(
                "Sentiment analysis for " + sector,
                Map.of("sector", sector));
        return response.content();
    }

    @Tool(description = "Run comprehensive market intelligence: scan + derivatives + signals + sentiment in parallel")
    public String runFullAnalysis(
            @ToolParam(description = "Primary symbol/index: NIFTY, BANKNIFTY, GOLD, CRUDEOIL") String symbol,
            @ToolParam(description = "Trading objective: INTRADAY, SWING, POSITIONAL, HEDGING") String objective) {

        log.info("[Orchestrator] Running full parallel analysis for {} ({})", symbol, objective);

        // Java 21 Structured Concurrency — all sub-agents run in parallel
        try (var scope = new StructuredTaskScope.ShutdownOnFailure()) {

            var scanFuture = scope.fork(() ->
                    scannerAgent.execute("Full market scan", Map.of("symbol", symbol)).content());

            var riskFuture = scope.fork(() ->
                    riskAgent.execute("Full risk analysis", Map.of("symbol", symbol)).content());

            var stratFuture = scope.fork(() ->
                    strategyAgent.execute("Generate " + objective + " signals",
                            Map.of("symbol", symbol, "objective", objective)).content());

            var sentFuture = scope.fork(() ->
                    sentimentAgent.execute("Sentiment for " + symbol,
                            Map.of("symbol", symbol)).content());

            scope.join().throwIfFailed();

            // Synthesize all results
            return """
                    === FULL MARKET INTELLIGENCE REPORT: %s ===
                    Objective: %s

                    [SCANNER]
                    %s

                    [DERIVATIVES / RISK]
                    %s

                    [SIGNALS / STRATEGY]
                    %s

                    [SENTIMENT / MACRO]
                    %s
                    """.formatted(symbol, objective,
                    scanFuture.get(), riskFuture.get(),
                    stratFuture.get(), sentFuture.get());

        } catch (InterruptedException | ExecutionException e) {
            Thread.currentThread().interrupt();
            log.error("Parallel analysis failed: {}", e.getMessage(), e);
            return "Analysis failed: " + e.getMessage();
        }
    }

    @Tool(description = "Run Walk-Forward backtest for a given strategy and symbol combination")
    public String runBacktest(
            @ToolParam(description = "Symbol to backtest") String symbol,
            @ToolParam(description = "Strategy: VWAP_MOMENTUM, ORBO, IRON_CONDOR, MEAN_REVERSION") String strategy,
            @ToolParam(description = "Backtest start date YYYY-MM-DD") String fromDate,
            @ToolParam(description = "Backtest end date YYYY-MM-DD") String toDate) {
        log.info("[Orchestrator] Routing backtest: {} {} {}-{}", symbol, strategy, fromDate, toDate);
        var response = strategyAgent.execute(
                "Run walk-forward backtest",
                Map.of("symbol", symbol, "strategy", strategy,
                        "fromDate", fromDate, "toDate", toDate, "mode", "BACKTEST"));
        return response.content();
    }
}
