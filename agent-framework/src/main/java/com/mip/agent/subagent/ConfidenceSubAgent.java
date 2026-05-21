package com.mip.agent.subagent;

import com.mip.agent.*;
import com.mip.risk.StrategyConfidenceEvaluator;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.ai.chat.client.ChatClient;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * Sub-Agent: Strategy Confidence Evaluator
 *
 * Responsibilities:
 *   - Monte Carlo ROI confidence for selected strategies
 *   - Portfolio composite confidence (top 6 strategies)
 *   - Grade assignment (A+ to D) per strategy
 *   - P5/P50/P95 annual ROI distribution
 *   - Regime-adjusted confidence scores
 */
@RegisteredSubAgent(
        id          = "confidence-eval",
        name        = "Strategy Confidence Evaluator",
        version     = "2.0",
        priority    = 30,
        tags        = {"confidence", "monte-carlo", "roi", "expectancy", "grade", "probability"},
        description = "Monte Carlo confidence for each strategy + portfolio composite, P5/P50/P95 ROI distribution"
)
public class ConfidenceSubAgent extends AbstractSubAgent {

    private final StrategyConfidenceEvaluator evaluator;

    public ConfidenceSubAgent(ChatClient chatClient, MeterRegistry meterRegistry,
                               StrategyConfidenceEvaluator evaluator) {
        super(chatClient, meterRegistry);
        this.evaluator = evaluator;
    }

    @Override public String agentId()   { return "confidence-eval"; }
    @Override public String agentName() { return "Strategy Confidence Evaluator"; }
    @Override public AgentCapability capability() { return new AgentCapability.ConfidenceCapability(); }

    @Override
    protected AgentResult doExecute(AgentTask task) throws Exception {
        Instant start = Instant.now();

        int confluence   = task.confluenceScore();
        double vix       = task.vix();
        String regime    = task.regime();
        double targetROI = (double) task.params().getOrDefault("targetROIPct", 90.0);

        // Run full evaluation
        var allResults  = evaluator.evaluateAll(confluence, vix, regime, targetROI);
        var portfolio   = evaluator.evaluatePortfolio(confluence, vix, regime);

        // Top 3 strategies by confidence
        var top3 = allResults.stream()
                .filter(r -> r.annualConfidencePct() > 30)
                .limit(3)
                .toList();

        double avgConfidence = allResults.stream()
                .mapToDouble(StrategyConfidenceEvaluator.EvaluationResult::annualConfidencePct)
                .average().orElse(0);

        String grade = confidenceToGrade(portfolio.portfolioConfidencePct());

        String analysis = buildAnalysis(portfolio, top3, avgConfidence, targetROI, confluence, vix, regime);

        Map<String, Object> data = Map.of(
                "portfolioConfidencePct", portfolio.portfolioConfidencePct(),
                "expectedAnnualROI",      portfolio.expectedAnnualROI(),
                "medianROI",              portfolio.p50(),
                "p5ROI",                  portfolio.p5(),
                "p95ROI",                 portfolio.p95(),
                "blowupRiskPct",          portfolio.blowupRiskPct(),
                "profitabilityPct",       portfolio.profitabilityPct(),
                "avgStrategyConfidence",  avgConfidence,
                "topStrategies",          top3.stream().map(r -> Map.of(
                        "name",       r.strategyName(),
                        "confidence", r.annualConfidencePct(),
                        "grade",      r.grade(),
                        "expectancy", r.expectancyPerTrade()
                )).toList()
        );

        return successResult(task, analysis, List.of(), data,
                portfolio.portfolioConfidencePct(), grade, start);
    }

    private String buildAnalysis(StrategyConfidenceEvaluator.PortfolioConfidenceResult p,
                                  List<StrategyConfidenceEvaluator.EvaluationResult> top3,
                                  double avg, double targetROI,
                                  int confluence, double vix, String regime) {
        StringBuilder sb = new StringBuilder();
        sb.append("STRATEGY CONFIDENCE EVALUATION\n\n");
        sb.append("Portfolio Composite:\n");
        sb.append("  Annual Confidence (≥%.0f%% ROI): %.1f%%  Grade: %s\n".formatted(
                targetROI, p.portfolioConfidencePct(), confidenceToGrade(p.portfolioConfidencePct())));
        sb.append("  Median Annual ROI (P50): %.1f%%\n".formatted(p.p50()));
        sb.append("  P5/P95 Range: [%.1f%%, %.1f%%]\n".formatted(p.p5(), p.p95()));
        sb.append("  Blow-up Risk: %.1f%%\n\n".formatted(p.blowupRiskPct()));

        sb.append("Top Strategies (Confluence=%d, VIX=%.1f, Regime=%s):\n".formatted(confluence, vix, regime));
        for (int i = 0; i < top3.size(); i++) {
            var r = top3.get(i);
            sb.append("  %d. %s — Confidence: %.1f%% [Grade: %s]\n".formatted(
                    i + 1, r.strategyName(), r.annualConfidencePct(), r.grade()));
        }
        return sb.toString();
    }
}
