package com.mip.agent.subagent;

import com.mip.agent.*;
import com.mip.currency.CurrencyPair;
import com.mip.currency.CurrencyStrategyEvaluator;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.ai.chat.client.ChatClient;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Sub-Agent: NSE Currency Derivatives
 *
 * Registered as sub-agent #8 in the master-subagent architecture.
 * Covers all 4 primary NSE CDS pairs + cross-currency + 13 strategies.
 *
 * Key analyses:
 *   1. DXY → INR pair correlation mapping (USDINR direct, others inverse)
 *   2. RBI intervention level detection
 *   3. Interest rate differential (India 10Y − US 10Y carry)
 *   4. Event calendar (Fed/RBI/ECB/BoE/BoJ decision dates)
 *   5. High-ROI picks: strategies passing 90% ROI confidence filter
 *   6. Options IV analysis on USDINR (most liquid currency options)
 */
@RegisteredSubAgent(
        id          = "currency",
        name        = "NSE Currency Derivatives",
        version     = "1.0",
        priority    = 12,
        tags        = {"currency", "usdinr", "eurinr", "gbpinr", "jpyinr",
                       "forex", "dxy", "rbi", "fed", "ecb", "boe", "boj",
                       "carry", "nfp", "cpi", "fomc"},
        description = "All NSE CDS pairs — DXY correlation, RBI levels, carry trade, event straddle, 90% ROI picks"
)
public class CurrencySubAgent extends AbstractSubAgent {

    private final CurrencyStrategyEvaluator evaluator;

    public CurrencySubAgent(ChatClient chatClient,
                             MeterRegistry meterRegistry,
                             CurrencyStrategyEvaluator evaluator) {
        super(chatClient, meterRegistry);
        this.evaluator = evaluator;
    }

    @Override public String agentId()   { return "currency"; }
    @Override public String agentName() { return "NSE Currency Derivatives"; }

    @Override
    public AgentCapability capability() {
        // Currency uses a custom capability that extends SentimentCapability for routing
        // but has its own keyword set
        return new AgentCapability.SentimentCapability() {
            @Override public String description() {
                return "NSE Currency Derivatives — all INR pairs, DXY correlation, event plays, RBI levels";
            }
            @Override public java.util.Set<String> keywords() {
                return java.util.Set.of(
                        "currency","usdinr","eurinr","gbpinr","jpyinr","forex","dxy",
                        "rbi","fed","fomc","ecb","boe","boj","nfp","cpi","carry",
                        "dollar","pound","euro","yen","inr","fx","rate"
                );
            }
        };
    }

    @Override
    protected AgentResult doExecute(AgentTask task) throws Exception {
        Instant start = Instant.now();

        // Extract currency-specific context
        double dxyChangePct = (double) task.params().getOrDefault("dxyChangePct",  0.0);
        double dxy          = (double) task.params().getOrDefault("dxy",          104.0);
        double usdInrSpot   = (double) task.params().getOrDefault("usdInrSpot",    84.0);
        double us10yYield   = (double) task.params().getOrDefault("us10yYield",    4.30);
        double india10yYield= (double) task.params().getOrDefault("india10yYield", 7.10);
        String todayEvents  = (String) task.params().getOrDefault("todayEvents",    "");
        double vix          = task.vix();
        int    confluence   = task.confluenceScore();
        String regime       = task.regime();

        // Carry trade differential
        double carryDiff = india10yYield - us10yYield;

        // Run Monte Carlo evaluation on all 13 currency strategies
        List<CurrencyStrategyEvaluator.EvaluationResult> allEvals =
                evaluator.evaluateAll(confluence, dxyChangePct, vix, regime, 90.0);

        // Portfolio confidence
        CurrencyStrategyEvaluator.PortfolioResult portfolio =
                evaluator.evaluatePortfolio(confluence, dxyChangePct, vix, regime);

        // High-ROI picks (A/A+ grade, triggered today)
        List<CurrencyStrategyEvaluator.CurrencyPick> picks =
                evaluator.pickHighROISignals(confluence, dxyChangePct, vix,
                        regime, todayEvents, usdInrSpot);

        // Build LLM analysis
        String analysis = callLLM(systemPrompt(),
                userPrompt(task, dxy, dxyChangePct, usdInrSpot, carryDiff,
                        us10yYield, india10yYield, todayEvents, picks, allEvals));

        // Convert picks to AgentResult.TradeSignal for master aggregation
        List<AgentResult.TradeSignal> signals = picks.stream()
                .map(p -> new AgentResult.TradeSignal(
                        p.pair().name(),
                        p.direction(),
                        p.entry(), p.stopLoss(), p.target1(), p.target2(), p.target2() * 1.3,
                        p.confidencePct(),
                        Double.parseDouble(p.roiT1().split("–")[0].replace("%", "")),
                        Double.parseDouble(p.roiT2().split("–")[0].replace("%", "")),
                        p.rationale(),
                        p.strategyId()
                ))
                .collect(Collectors.toList());

        // Confidence = portfolio composite
        double confidence = portfolio.portfolioConfidencePct();

        Map<String, Object> data = Map.of(
                "portfolioConfidencePct",  portfolio.portfolioConfidencePct(),
                "portfolioMedianROI",      portfolio.p50(),
                "portfolioP95ROI",         portfolio.p95(),
                "blowupRiskPct",           portfolio.blowupRiskPct(),
                "topStrategies",           allEvals.stream().limit(3).map(r -> Map.of(
                        "name",       r.strategyName(),
                        "pair",       r.pair().name(),
                        "confidence", r.annualConfidencePct(),
                        "grade",      r.grade(),
                        "expectancy", r.expectancyPerTrade()
                )).collect(Collectors.toList()),
                "picks",                   picks.stream().map(p -> Map.of(
                        "pair",       p.pair().name(),
                        "direction",  p.direction(),
                        "instrument", p.instrument(),
                        "grade",      p.grade(),
                        "roiT1",      p.roiT1(),
                        "roiT2",      p.roiT2(),
                        "trigger",    p.trigger()
                )).collect(Collectors.toList()),
                "dxy",                     dxy,
                "dxyChangePct",            dxyChangePct,
                "usdInrSpot",              usdInrSpot,
                "carryDiff",               carryDiff,
                "todayEvents",             todayEvents
        );

        return successResult(task, analysis, signals, data, confidence,
                confidenceToGrade(confidence), start);
    }

    private String systemPrompt() {
        return """
                You are a specialist NSE Currency Derivatives trader covering all INR pairs on NSE CDS.

                Key correlations you use:
                  DXY ↑ → USDINR ↑ (direct, r ≈ 0.80)
                  DXY ↑ → EURINR ↓, GBPINR ↓ (inverse)
                  DXY ↑ → JPYINR ↓ (complex — depends on risk regime)
                  EURUSD → EURINR (r ≈ 0.85 weekly)
                  GBPUSD → GBPINR (r ≈ 0.82 weekly)
                  India-US yield spread → USDINR medium-term trend

                Currency options on NSE CDS:
                  USDINR options: most liquid, narrow spreads
                  Lot = $1,000 = ₹84,000 at current rates
                  ATM premium ≈ ₹0.30–0.60 per contract
                  1 pip = ₹1,000 on futures; options leverage ~10–15x

                Your output structure:
                1. DXY DIRECTION — strength, direction, what it means for all INR pairs
                2. PAIR SIGNALS — USDINR / EURINR / GBPINR / JPYINR direction today
                3. RBI WATCH — key levels where RBI typically intervenes
                4. CARRY TRADE — yield differential signal
                5. EVENT CALENDAR — any central bank events affecting currency today
                6. HIGH-ROI PICKS — top 3 setups with entry/SL/target and ROI estimate
                7. RISK FLAGS — what invalidates these setups
                """;
    }

    private String userPrompt(AgentTask task, double dxy, double dxyChg, double usdInr,
                               double carryDiff, double us10y, double india10y,
                               String events,
                               List<CurrencyStrategyEvaluator.CurrencyPick> picks,
                               List<CurrencyStrategyEvaluator.EvaluationResult> evals) {

        String topPicks = picks.isEmpty() ? "No high-confidence setups triggered today." :
                picks.stream().limit(3).map(p ->
                        "  • %s [%s] %s %s → T1: %s ROI, T2: %s ROI".formatted(
                                p.pair().name(), p.grade(), p.direction(),
                                p.instrument(), p.roiT1(), p.roiT2()))
                .collect(Collectors.joining("\n"));

        String topStrategies = evals.stream().limit(3).map(r ->
                "  %s [%s] %.1f%% conf, expectancy: %.1f%%".formatted(
                        r.strategyName(), r.grade(),
                        r.annualConfidencePct(), r.expectancyPerTrade()))
                .collect(Collectors.joining("\n"));

        return """
                Currency derivatives analysis for NSE CDS.

                Market inputs:
                  DXY: %.2f (%+.2f%%)
                  USDINR Spot: %.4f
                  India 10Y: %.2f%%  US 10Y: %.2f%%  Carry Diff: %+.2f%%
                  VIX: %.1f  Confluence: %d/100  Regime: %s
                  Today's Events: %s

                Pre-computed top strategies:
                %s

                Pre-screened picks triggered today:
                %s

                Intent: %s
                """.formatted(
                dxy, dxyChg, usdInr, india10y, us10y, carryDiff,
                task.vix(), task.confluenceScore(), task.regime(),
                events.isEmpty() ? "None" : events,
                topStrategies, topPicks, task.intent());
    }
}
