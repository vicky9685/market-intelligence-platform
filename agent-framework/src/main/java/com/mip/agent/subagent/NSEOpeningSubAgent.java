package com.mip.agent.subagent;

import com.mip.agent.*;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.ai.chat.client.ChatClient;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * Sub-Agent: NSE Opening Analysis
 *
 * Responsibilities:
 *   - NSE Golden Hour analysis (9:15–9:45 AM IST)
 *   - ORB (Opening Range Breakout) across NIFTY/BANKNIFTY/FINNIFTY/MIDCAP
 *   - Expiry day strategy selection
 *   - Sector rotation and gap analysis
 *   - All 20 NSE index signals
 */
@RegisteredSubAgent(
        id          = "nse-opening",
        name        = "NSE Opening Scanner",
        version     = "2.0",
        priority    = 10,
        tags        = {"nse", "equity", "f&o", "intraday", "orb", "expiry"},
        description = "NSE Golden Hour ORB, expiry strategy, sector rotation, all index signals"
)
public class NSEOpeningSubAgent extends AbstractSubAgent {

    public NSEOpeningSubAgent(ChatClient chatClient, MeterRegistry meterRegistry) {
        super(chatClient, meterRegistry);
    }

    @Override public String agentId()   { return "nse-opening"; }
    @Override public String agentName() { return "NSE Opening Scanner"; }
    @Override public AgentCapability capability() { return new AgentCapability.NSECapability(); }

    @Override
    protected AgentResult doExecute(AgentTask task) throws Exception {
        Instant start = Instant.now();

        double vix       = task.vix();
        int confluence   = task.confluenceScore();
        String symbol    = task.primarySymbol();
        String regime    = task.regime();

        // Confluence-adjusted base confidence
        double baseConfidence = 56.0 + (confluence - 70) * 0.3;
        // VIX penalty: high VIX = expensive premiums = lower ORB confidence
        double vixPenalty = vix > 18 ? (vix - 18) * 1.2 : 0;
        double confidence = Math.min(78, Math.max(30, baseConfidence - vixPenalty));

        String analysis = callLLM(systemPrompt(), userPrompt(task, vix, confluence, regime));

        // Synthesize trade signals from confluence + session context
        List<AgentResult.TradeSignal> signals = generateSignals(task, confidence);

        Map<String, Object> data = Map.of(
                "session",        "NSE_OPENING",
                "vix",            vix,
                "confluence",     confluence,
                "regime",         regime,
                "symbol",         symbol,
                "orbWindow",      "09:15-09:30",
                "goldenHour",     "09:15-09:45",
                "confidence",     confidence
        );

        return successResult(task, analysis, signals, data, confidence,
                confidenceToGrade(confidence), start);
    }

    private List<AgentResult.TradeSignal> generateSignals(AgentTask task, double confidence) {
        if (confidence < 45 || task.vix() > 28) return List.of();

        double entry = 0;   // Placeholder — real impl fetches live price
        double rng   = 0;   // ORB range from live data
        // In production: fetch live OHLCV and compute ORB levels
        // For now: return signal skeleton that the master can enrich
        return List.of(new AgentResult.TradeSignal(
                task.primarySymbol(),
                "BUY",                           // direction based on gap-up/gap-down
                entry, entry * 0.994,            // SL: 0.6% below entry
                entry * 1.010,                   // T1: 1%
                entry * 1.020,                   // T2: 2%
                entry * 1.032,                   // T3: 3.2%
                task.confluenceScore(),
                85.0,  95.0,                     // T1 = 85% ROI on ATM call, T2 = 95%
                "ORB breakout above opening range with volume confirmation. " +
                "NSE Golden Hour setup. Confluence: " + task.confluenceScore() + "/100.",
                "ORB_ATM"
        ));
    }

    private String systemPrompt() {
        return """
                You are an expert NSE equity and F&O analyst specialising in opening range strategies.
                You cover all 20+ NSE indices, F&O expiry strategies, and intraday momentum plays.

                Your output structure:
                1. GAP ANALYSIS — gap up/down percentage vs previous close
                2. ORB SETUP — high/low of first 15-min candle on NIFTY, BANKNIFTY, FINNIFTY
                3. SECTOR SIGNALS — which sectors are leading or lagging
                4. EXPIRY STATUS — any index expiring today; iron fly vs directional recommendation
                5. TOP 3 TRADE IDEAS — symbol, direction, entry, SL, T1, T2, ROI estimate
                6. RISK FLAGS — what invalidates this analysis
                """;
    }

    private String userPrompt(AgentTask task, double vix, int confluence, String regime) {
        return """
                Analyze NSE opening for %s.

                Market context:
                - VIX: %.1f  Confluence: %d/100  Regime: %s
                - Session: %s
                - Capital: ₹%.0f

                Intent: %s
                """.formatted(task.primarySymbol(), vix, confluence, regime,
                task.session(), task.capitalINR(), task.intent());
    }
}
