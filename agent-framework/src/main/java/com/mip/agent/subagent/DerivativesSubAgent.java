package com.mip.agent.subagent;

import com.mip.agent.*;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.ai.chat.client.ChatClient;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * Sub-Agent: Options & Derivatives Strategy
 *
 * Responsibilities:
 *   - Expiry day options strategy (Iron Fly, 0-DTE directional)
 *   - IV rank / IV percentile assessment
 *   - Straddle vs directional play decision
 *   - Max pain analysis
 *   - PCR (Put-Call Ratio) signal
 *   - Strike selection for ATM/OTM options
 */
@RegisteredSubAgent(
        id          = "derivatives",
        name        = "Options & Derivatives Strategist",
        version     = "2.0",
        priority    = 15,
        tags        = {"options","iv","straddle","iron condor","call","put","atm","otm","premium","pcr","expiry"},
        description = "IV analysis, expiry strategies, straddle vs directional, strike selection, PCR, max pain"
)
public class DerivativesSubAgent extends AbstractSubAgent {

    public DerivativesSubAgent(ChatClient chatClient, MeterRegistry meterRegistry) {
        super(chatClient, meterRegistry);
    }

    @Override public String agentId()   { return "derivatives"; }
    @Override public String agentName() { return "Options & Derivatives Strategist"; }
    @Override public AgentCapability capability() { return new AgentCapability.DerivativesCapability(); }

    @Override
    protected AgentResult doExecute(AgentTask task) throws Exception {
        Instant start = Instant.now();

        double vix         = task.vix();
        double atmIV       = (double) task.params().getOrDefault("atmIV", vix * 1.1);
        double pcr         = (double) task.params().getOrDefault("pcr", 1.0);
        double maxPain     = (double) task.params().getOrDefault("maxPain", 0.0);
        double spot        = (double) task.params().getOrDefault("spot", 0.0);
        boolean isExpiry   = (boolean) task.params().getOrDefault("isExpiry", false);
        int confluenceScore = task.confluenceScore();

        // Determine strategy recommendation
        String strategy = selectStrategy(vix, atmIV, pcr, isExpiry, confluenceScore);
        double confidence = computeConfidence(strategy, vix, confluenceScore);

        String analysis = callLLM(systemPrompt(), userPrompt(task, atmIV, pcr, maxPain, spot, isExpiry, strategy));

        Map<String, Object> data = Map.of(
                "recommendedStrategy", strategy,
                "atmIV",              atmIV,
                "pcr",                pcr,
                "maxPain",            maxPain,
                "isExpiryDay",        isExpiry,
                "ivAssessment",       atmIV > 20 ? "HIGH_IV" : atmIV < 12 ? "LOW_IV" : "NORMAL_IV",
                "pcrSignal",          pcr > 1.3 ? "BULLISH" : pcr < 0.7 ? "BEARISH" : "NEUTRAL",
                "confidence",         confidence
        );

        return successResult(task, analysis, List.of(), data, confidence,
                confidenceToGrade(confidence), start);
    }

    private String selectStrategy(double vix, double atmIV, double pcr,
                                   boolean isExpiry, int confluence) {
        if (isExpiry) {
            // Expiry day: Iron Fly (high IV expected to collapse) vs 0-DTE directional
            if (atmIV > 18 && confluence > 65) return "IRON_FLY_EXPIRY";
            return "ZERO_DTE_DIRECTIONAL";
        }
        if (vix > 22) return "LONG_STRADDLE";    // High VIX = buy premium (event expected)
        if (vix < 13) return "SELL_CONDOR";       // Low VIX = sell premium
        if (pcr > 1.3) return "BUY_CALL";
        if (pcr < 0.7) return "BUY_PUT";
        if (confluence >= 75) return "ORB_DIRECTIONAL";
        return "LONG_STRADDLE";                   // Default: buy premium when unsure
    }

    private double computeConfidence(String strategy, double vix, int confluence) {
        return switch (strategy) {
            case "IRON_FLY_EXPIRY"    -> 55.0 + (confluence - 70) * 0.4;
            case "ZERO_DTE_DIRECTIONAL"-> 46.0 + (confluence - 70) * 0.4;
            case "LONG_STRADDLE"       -> 42.0 + (vix - 20) * 0.8;      // Higher VIX = more expected move
            case "SELL_CONDOR"         -> 38.0;                           // Never a 90% ROI vehicle
            case "ORB_DIRECTIONAL"     -> 48.0 + (confluence - 70) * 0.5;
            case "BUY_CALL", "BUY_PUT" -> 44.0 + (confluence - 70) * 0.4;
            default -> 40.0;
        };
    }

    private String systemPrompt() {
        return """
                You are an expert NSE options and derivatives strategist.

                Key rules you follow:
                  - NEVER recommend Iron Condor as primary 90% ROI vehicle (R:R 0.25:1 — negative expectancy at retail win rates)
                  - PREFER buying options (buyer has defined risk) over selling naked options
                  - High IV → consider buying straddle or directional
                  - Low IV → consider selling condor ONLY with strict hedges
                  - Expiry day → Iron Fly or 0-DTE directional with tight SL

                Your output structure:
                1. IV ASSESSMENT — current IV vs historical, rank
                2. PCR SIGNAL — put-call ratio interpretation
                3. MAX PAIN — level and its relevance
                4. RECOMMENDED STRATEGY — with reasoning
                5. SPECIFIC SETUP — entry, SL, T1, T2, max loss, max gain
                6. RISK WARNING — what invalidates the setup
                """;
    }

    private String userPrompt(AgentTask task, double atmIV, double pcr, double maxPain,
                               double spot, boolean isExpiry, String recommended) {
        return """
                Derivatives analysis for %s.

                Options data:
                - ATM IV: %.1f%%  PCR: %.2f  Max Pain: %.0f  Spot: %.0f
                - Expiry Day: %s  VIX: %.1f
                - Recommended strategy (pre-screened): %s
                - Confluence: %d/100  Regime: %s

                Intent: %s
                """.formatted(task.primarySymbol(), atmIV, pcr, maxPain, spot,
                isExpiry, task.vix(), recommended, task.confluenceScore(), task.regime(), task.intent());
    }
}
