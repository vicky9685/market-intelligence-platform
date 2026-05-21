package com.mip.agent.subagent;

import com.mip.agent.*;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.ai.chat.client.ChatClient;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * Sub-Agent: MCX Commodity Analysis
 *
 * Responsibilities:
 *   - MCX Gold/Silver DXY correlation analysis (highest-confidence strategy)
 *   - Crude Oil EIA event plays
 *   - Base metals LME→MCX correlation
 *   - MCX fair value computation (COMEX/USDINR formula)
 *   - Evening session (5 PM) commodity signals
 */
@RegisteredSubAgent(
        id          = "mcx-commodity",
        name        = "MCX Commodity Analyst",
        version     = "2.0",
        priority    = 10,
        tags        = {"mcx", "gold", "silver", "crude", "metals", "comex", "lme", "eia"},
        description = "MCX Gold DXY, Crude EIA, Base Metals with COMEX/LME correlation and fair-value calculation"
)
public class MCXCommoditySubAgent extends AbstractSubAgent {

    // MCX Gold fair-value formula constants
    private static final double TROY_OZ_TO_10G = 10.0 / 31.1035;

    public MCXCommoditySubAgent(ChatClient chatClient, MeterRegistry meterRegistry) {
        super(chatClient, meterRegistry);
    }

    @Override public String agentId()   { return "mcx-commodity"; }
    @Override public String agentName() { return "MCX Commodity Analyst"; }
    @Override public AgentCapability capability() { return new AgentCapability.MCXCapability(); }

    @Override
    protected AgentResult doExecute(AgentTask task) throws Exception {
        Instant start = Instant.now();

        // Extract MCX-specific params
        double comexGold  = (double) task.params().getOrDefault("comexGold",  2320.0);
        double usdInr     = (double) task.params().getOrDefault("usdInr",     84.5);
        double brentCrude = (double) task.params().getOrDefault("brentCrude", 82.0);
        double dxy        = (double) task.params().getOrDefault("dxy",        104.0);
        double dxyChangePct = (double) task.params().getOrDefault("dxyChangePct", -0.3);

        // MCX Gold fair value
        double mcxGoldFair = (comexGold * TROY_OZ_TO_10G) * usdInr;

        // Gold confidence (best strategy: 62% base)
        double goldConfidence = 62.0 + (task.confluenceScore() - 70) * 0.4;
        double dxyBoost = Math.abs(dxyChangePct) > 0.5 ? 5.0 : 0; // Strong DXY move → more predictable
        goldConfidence = Math.min(78, goldConfidence + dxyBoost);

        String analysis = callLLM(systemPrompt(), userPrompt(task, comexGold, mcxGoldFair,
                brentCrude, dxy, dxyChangePct, usdInr));

        List<AgentResult.TradeSignal> signals = generateGoldSignal(task, mcxGoldFair, dxyChangePct, goldConfidence);

        Map<String, Object> data = Map.of(
                "mcxGoldFairValue", mcxGoldFair,
                "comexGold",        comexGold,
                "usdInr",           usdInr,
                "brentCrude",       brentCrude,
                "dxy",              dxy,
                "dxyChangePct",     dxyChangePct,
                "goldConfidencePct",goldConfidence,
                "formula",          "MCXGold = (COMEX/" + TROY_OZ_TO_10G + ") × USDINR"
        );

        return successResult(task, analysis, signals, data, goldConfidence,
                confidenceToGrade(goldConfidence), start);
    }

    private List<AgentResult.TradeSignal> generateGoldSignal(AgentTask task,
                                                               double mcxGoldFair,
                                                               double dxyChangePct,
                                                               double confidence) {
        if (confidence < 45) return List.of();

        // DXY falling → Gold rises (inverse correlation)
        String direction = dxyChangePct < -0.3 ? "BUY" : dxyChangePct > 0.3 ? "SELL" : "NEUTRAL";
        if ("NEUTRAL".equals(direction)) return List.of();

        double entry = mcxGoldFair;
        double sl    = direction.equals("BUY") ? entry * 0.994 : entry * 1.006;
        double t1    = direction.equals("BUY") ? entry * 1.010 : entry * 0.990;
        double t2    = direction.equals("BUY") ? entry * 1.020 : entry * 0.980;
        double t3    = direction.equals("BUY") ? entry * 1.032 : entry * 0.968;

        return List.of(new AgentResult.TradeSignal(
                "GOLD", direction, entry, sl, t1, t2, t3,
                task.confluenceScore(),
                72.0, 140.0,   // Options T1 = 72% ROI, T2 = 140% ROI
                "MCX Gold DXY correlation play. DXY change: " + dxyChangePct + "%. " +
                "Fair value computed from COMEX. Gold lot = 1kg = ₹50/point.",
                "MCX_GOLD_DXY"
        ));
    }

    private String systemPrompt() {
        return """
                You are an expert MCX commodity analyst with deep COMEX/LME correlation knowledge.

                Key formulas you use:
                  MCX Gold (₹/10g) = (COMEX_Gold_USD / 31.1035) × USDINR × 10
                  MCX Crude (₹/bbl) = Brent_USD × USDINR (approx, adjust for quality)
                  MCX Silver (₹/kg) = (COMEX_Silver_USD / 31.1035) × USDINR × 1000

                Your output structure:
                1. FAIR VALUE ANALYSIS — MCX price vs COMEX-derived fair value
                2. DXY IMPACT — DXY direction → commodity direction
                3. TOP COMMODITY SETUP — Gold/Silver/Crude/Base Metals priority
                4. EIA SETUP (if Wednesday evening) — Crude inventory play
                5. TRADE IDEAS — symbol, direction, entry, SL, T1, T2, lot P&L
                6. SESSION NOTE — morning vs evening session differences
                """;
    }

    private String userPrompt(AgentTask task, double comexGold, double mcxFair,
                               double brent, double dxy, double dxyChg, double usdInr) {
        return """
                MCX commodity analysis for session: %s

                Market inputs:
                - COMEX Gold: $%.0f/troy oz → MCX Fair Value: ₹%.0f/10g
                - Brent Crude: $%.1f/bbl
                - DXY: %.2f (change: %+.2f%%)
                - USDINR: %.2f
                - VIX: %.1f  Confluence: %d/100
                - Intent: %s
                """.formatted(task.session(), comexGold, mcxFair, brent, dxy, dxyChg,
                usdInr, task.vix(), task.confluenceScore(), task.intent());
    }
}
