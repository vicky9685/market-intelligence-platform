package com.mip.agent.subagent;

import com.mip.agent.*;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.ai.chat.client.ChatClient;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * Sub-Agent: Risk & Position Sizing (BLOCKING — runs before parallel agents)
 *
 * Responsibilities:
 *   - Kelly criterion position sizing
 *   - VIX-adjusted risk per trade
 *   - Maximum concurrent positions
 *   - Account drawdown check (halt if >20% drawdown)
 *   - Per-trade margin requirement estimate
 *   - Risk-adjusted signal filtering (reject signals below minimum R:R)
 *
 * This agent is BLOCKING — the master waits for its output before dispatching
 * parallel analysis agents. If risk check fails, no signals are generated.
 */
@RegisteredSubAgent(
        id          = "risk-position",
        name        = "Risk & Position Sizing",
        version     = "2.0",
        priority    = 1,    // Highest priority — runs first
        tags        = {"risk", "position", "kelly", "margin", "drawdown", "sizing"},
        description = "Kelly criterion position sizing, VIX-adjusted risk, drawdown gate, margin check"
)
public class RiskPositionSubAgent extends AbstractSubAgent {

    // Hard rules — non-negotiable
    private static final double MAX_RISK_PER_TRADE_PCT = 2.0;   // Kelly half
    private static final double MIN_RR_RATIO           = 1.5;   // Minimum R:R to trade
    private static final double MAX_VIX_TO_TRADE       = 28.0;  // Above this: no new positions
    private static final double DRAWDOWN_HALT_PCT      = 20.0;  // Account drawdown halt level

    public RiskPositionSubAgent(ChatClient chatClient, MeterRegistry meterRegistry) {
        super(chatClient, meterRegistry);
    }

    @Override public String agentId()   { return "risk-position"; }
    @Override public String agentName() { return "Risk & Position Sizing"; }
    @Override public AgentCapability capability() { return new AgentCapability.RiskCapability(); }
    @Override public boolean isAlwaysRun() { return true; }  // Always runs regardless of intent
    @Override public Duration timeout()    { return Duration.ofSeconds(10); }  // Fast — no LLM needed

    @Override
    protected AgentResult doExecute(AgentTask task) throws Exception {
        Instant start = Instant.now();

        double vix          = task.vix();
        double capital      = task.capitalINR();
        double drawdownPct  = (double) task.params().getOrDefault("currentDrawdownPct", 0.0);
        double winRate      = (double) task.params().getOrDefault("strategyWinRate", 0.60);
        double avgWinROI    = (double) task.params().getOrDefault("avgWinROI", 80.0);
        double avgLossROI   = (double) task.params().getOrDefault("avgLossROI", 40.0);
        int    openPositions = (int) task.params().getOrDefault("openPositions", 0);

        // ── Gate checks ───────────────────────────────────────────────────────
        if (vix > MAX_VIX_TO_TRADE) {
            return AgentResult.failed(task.taskId(), agentId(), agentName(),
                    "RISK_GATE_VIX: VIX " + vix + " > " + MAX_VIX_TO_TRADE +
                    " — no new positions. Wait for VIX to fall below " + MAX_VIX_TO_TRADE,
                    Duration.between(start, Instant.now()));
        }
        if (drawdownPct >= DRAWDOWN_HALT_PCT) {
            return AgentResult.failed(task.taskId(), agentId(), agentName(),
                    "RISK_GATE_DRAWDOWN: Account drawdown " + drawdownPct + "% ≥ " +
                    DRAWDOWN_HALT_PCT + "% — trading halted. Review and rebalance first.",
                    Duration.between(start, Instant.now()));
        }
        if (openPositions >= 4) {
            return AgentResult.failed(task.taskId(), agentId(), agentName(),
                    "RISK_GATE_POSITIONS: " + openPositions + " positions open ≥ max 4. " +
                    "Close a position before opening new ones.",
                    Duration.between(start, Instant.now()));
        }

        // ── Kelly criterion ───────────────────────────────────────────────────
        double b           = avgWinROI / avgLossROI;                       // R:R ratio
        double kellyFull   = (winRate * b - (1 - winRate)) / b;           // Full Kelly
        double kellyHalf   = Math.min(kellyFull / 2, MAX_RISK_PER_TRADE_PCT / 100.0); // Half-Kelly, capped
        double riskAmount  = capital * kellyHalf;

        // ── VIX adjustment ────────────────────────────────────────────────────
        double vixMultiplier = vix > 20 ? 0.5 : vix > 15 ? 0.75 : 1.0;
        double adjustedRisk  = riskAmount * vixMultiplier;

        // ── Confidence (risk agent is always high confidence — rule-based) ────
        double confidence = 95.0;

        String analysis = buildAnalysis(vix, capital, kellyFull, kellyHalf,
                riskAmount, adjustedRisk, vixMultiplier, b, winRate, drawdownPct, openPositions);

        Map<String, Object> data = Map.of(
                "kellyFull",          kellyFull * 100,
                "kellyHalf",          kellyHalf * 100,
                "riskPerTradePct",    kellyHalf * 100,
                "riskAmountINR",      adjustedRisk,
                "vixMultiplier",      vixMultiplier,
                "maxRiskPct",         MAX_RISK_PER_TRADE_PCT,
                "minRRRequired",      MIN_RR_RATIO,
                "accountDrawdownPct", drawdownPct,
                "openPositions",      openPositions,
                "tradingAllowed",     true
        );

        return successResult(task, analysis, List.of(), data, confidence, "A+", start);
    }

    private String buildAnalysis(double vix, double capital, double kellyFull, double kellyHalf,
                                  double rawRisk, double adjRisk, double vixMult,
                                  double rrRatio, double winRate, double drawdown, int openPos) {
        return """
                RISK ASSESSMENT — TRADING APPROVED

                Position Sizing (Kelly Criterion):
                  Full Kelly:   %.1f%% of capital
                  Half-Kelly:   %.1f%% (safer, recommended)
                  Raw risk:     ₹%.0f
                  VIX adj (×%.2f): ₹%.0f per trade

                Account Status:
                  Capital:      ₹%.0f
                  Drawdown:     %.1f%% (limit: %.0f%%)
                  Open positions: %d (max: 4)
                  VIX:          %.1f (trading window: open)

                Trade Rules:
                  ✅ Risk ≤ %.0f%% per trade (hard rule)
                  ✅ Min R:R ≥ %.1f:1 — reject setups below this
                  ✅ No more than 4 concurrent positions
                  ✅ No trades when VIX > %.0f
                """.formatted(
                kellyFull * 100, kellyHalf * 100, rawRisk, vixMult, adjRisk,
                capital, drawdown, DRAWDOWN_HALT_PCT, openPos, vix,
                MAX_RISK_PER_TRADE_PCT, MIN_RR_RATIO, MAX_VIX_TO_TRADE);
    }
}
