package com.mip.controller;

import com.mip.currency.CurrencyPair;
import com.mip.currency.CurrencyStrategyEvaluator;
import org.springframework.web.bind.annotation.*;

import java.util.*;
import java.util.stream.Collectors;

/**
 * REST API — NSE Currency Derivatives Trading
 *
 * Endpoints:
 *   GET  /api/v1/currency/pairs            — all pairs with metadata
 *   GET  /api/v1/currency/strategies       — all 13 strategies evaluated with context
 *   GET  /api/v1/currency/picks            — filtered 90% ROI picks for today
 *   GET  /api/v1/currency/portfolio        — portfolio composite confidence
 *   GET  /api/v1/currency/summary          — quick dashboard card
 *   POST /api/v1/currency/analyze/{pair}   — deep analysis of a specific pair
 *
 * The key endpoint is /picks — it returns only strategies that:
 *   1. Have A or A+ grade (annual confidence ≥ 45%)
 *   2. Have positive expectancy
 *   3. Are triggered by today's market conditions (DXY, events)
 */
@RestController
@RequestMapping("/api/v1/currency")
@CrossOrigin(origins = "*")
public class CurrencyTradingController {

    private final CurrencyStrategyEvaluator evaluator;

    public CurrencyTradingController(CurrencyStrategyEvaluator evaluator) {
        this.evaluator = evaluator;
    }

    // ── Pair catalogue ────────────────────────────────────────────────────────

    /**
     * GET /api/v1/currency/pairs
     * All NSE CDS pairs with lot sizes, pip values, key drivers, notes.
     */
    @GetMapping("/pairs")
    public List<Map<String, Object>> allPairs() {
        return Arrays.stream(CurrencyPair.values())
                .map(p -> Map.of(
                        "name",             p.name(),
                        "symbol",           p.symbol,
                        "description",      p.description,
                        "lotSize",          p.lotSize,
                        "tickSize",         p.tickSize,
                        "pipValuePerLot",   p.pipValuePerLot,
                        "optionsAvailable", p.optionsAvailable,
                        "dxySensitivity",   p.dxySensitivity.name(),
                        "keyDrivers",       p.keyDrivers,
                        "notes",            p.notes,
                        "isPrimary",        p.isPrimary()
                ))
                .collect(Collectors.toList());
    }

    // ── Strategy evaluation ───────────────────────────────────────────────────

    /**
     * GET /api/v1/currency/strategies
     * All 13 strategies evaluated with current market context.
     *
     * Example:
     *   GET /api/v1/currency/strategies?dxyChangePct=-0.6&vix=15&confluence=72
     */
    @GetMapping("/strategies")
    public List<CurrencyStrategyEvaluator.EvaluationResult> allStrategies(
            @RequestParam(defaultValue = "70")      int    confluence,
            @RequestParam(defaultValue = "0.0")     double dxyChangePct,
            @RequestParam(defaultValue = "15.0")    double vix,
            @RequestParam(defaultValue = "TRENDING") String regime,
            @RequestParam(defaultValue = "90.0")    double targetROI
    ) {
        return evaluator.evaluateAll(confluence, dxyChangePct, vix, regime, targetROI);
    }

    // ── ★ HIGH-ROI PICKS — the main signal endpoint ───────────────────────────

    /**
     * GET /api/v1/currency/picks
     * Returns ONLY strategies triggered today with A/A+ grade.
     * This is the core "90% ROI signal picker" endpoint.
     *
     * Parameters reflect real-time market conditions.
     * Returns empty list when no quality setups are present — do not trade.
     *
     * Example:
     *   GET /api/v1/currency/picks?dxyChangePct=-0.8&usdInrSpot=84.25&todayEvents=NFP
     */
    @GetMapping("/picks")
    public Map<String, Object> highROIPicks(
            @RequestParam(defaultValue = "70")       int    confluence,
            @RequestParam(defaultValue = "0.0")      double dxyChangePct,
            @RequestParam(defaultValue = "15.0")     double vix,
            @RequestParam(defaultValue = "TRENDING")  String regime,
            @RequestParam(defaultValue = "84.0")     double usdInrSpot,
            @RequestParam(defaultValue = "")         String todayEvents
    ) {
        List<CurrencyStrategyEvaluator.CurrencyPick> picks =
                evaluator.pickHighROISignals(confluence, dxyChangePct, vix,
                        regime, todayEvents, usdInrSpot);

        String overallBias = computeBias(dxyChangePct);
        String marketCondition = vix > 22 ? "HIGH_VIX" : Math.abs(dxyChangePct) > 0.6 ? "STRONG_DXY_MOVE" : "NORMAL";
        boolean tradingRecommended = !picks.isEmpty() && vix <= 28 && confluence >= 60;

        return Map.of(
                "picks",               picks,
                "pickCount",           picks.size(),
                "overallBias",         overallBias,
                "marketCondition",     marketCondition,
                "tradingRecommended",  tradingRecommended,
                "noTradeReason",       tradingRecommended ? "" : computeNoTradeReason(picks, vix, confluence),
                "dxyChangePct",        dxyChangePct,
                "usdInrSpot",          usdInrSpot,
                "todayEvents",         todayEvents,
                "timestamp",           java.time.ZonedDateTime.now(java.time.ZoneId.of("Asia/Kolkata"))
                                               .format(java.time.format.DateTimeFormatter.ofPattern("dd-MMM-yyyy HH:mm:ss z"))
        );
    }

    // ── Portfolio composite ───────────────────────────────────────────────────

    /**
     * GET /api/v1/currency/portfolio
     * Monte Carlo composite confidence for diversified currency portfolio.
     */
    @GetMapping("/portfolio")
    public CurrencyStrategyEvaluator.PortfolioResult portfolio(
            @RequestParam(defaultValue = "70")       int    confluence,
            @RequestParam(defaultValue = "0.0")      double dxyChangePct,
            @RequestParam(defaultValue = "15.0")     double vix,
            @RequestParam(defaultValue = "TRENDING")  String regime
    ) {
        return evaluator.evaluatePortfolio(confluence, dxyChangePct, vix, regime);
    }

    // ── Dashboard summary card ────────────────────────────────────────────────

    /**
     * GET /api/v1/currency/summary
     * Quick aggregated card for the dashboard — picks, portfolio, bias.
     */
    @GetMapping("/summary")
    public Map<String, Object> summary(
            @RequestParam(defaultValue = "70")       int    confluence,
            @RequestParam(defaultValue = "0.0")      double dxyChangePct,
            @RequestParam(defaultValue = "15.0")     double vix,
            @RequestParam(defaultValue = "TRENDING")  String regime,
            @RequestParam(defaultValue = "84.0")     double usdInrSpot,
            @RequestParam(defaultValue = "")         String todayEvents
    ) {
        var portfolio = evaluator.evaluatePortfolio(confluence, dxyChangePct, vix, regime);
        var allStrats = evaluator.evaluateAll(confluence, dxyChangePct, vix, regime, 90.0);
        var picks     = evaluator.pickHighROISignals(confluence, dxyChangePct, vix,
                regime, todayEvents, usdInrSpot);

        var top3 = allStrats.stream().limit(3).map(r -> Map.of(
                "name",       r.strategyName(),
                "pair",       r.pair().name(),
                "confidence", r.annualConfidencePct(),
                "grade",      r.grade(),
                "signal",     r.signal()
        )).collect(Collectors.toList());

        return Map.of(
                "portfolioConfidencePct",  portfolio.portfolioConfidencePct(),
                "portfolioMedianROI",      portfolio.p50(),
                "portfolioP95ROI",         portfolio.p95(),
                "blowupRiskPct",           portfolio.blowupRiskPct(),
                "profitabilityPct",        portfolio.profitabilityPct(),
                "activePicksCount",        picks.size(),
                "topPick",                 picks.isEmpty() ? null : Map.of(
                        "pair",       picks.get(0).pair().name(),
                        "direction",  picks.get(0).direction(),
                        "grade",      picks.get(0).grade(),
                        "roiT2",      picks.get(0).roiT2()
                ),
                "top3Strategies",          top3,
                "overallBias",             computeBias(dxyChangePct),
                "marketInputs",            Map.of(
                        "dxyChangePct", dxyChangePct, "vix", vix,
                        "confluence", confluence, "regime", regime,
                        "usdInrSpot", usdInrSpot
                )
        );
    }

    // ── Pair-specific analysis ────────────────────────────────────────────────

    /**
     * GET /api/v1/currency/analyze/{pair}
     * Deep analysis of a single currency pair (all strategies for that pair).
     *
     * Example: GET /api/v1/currency/analyze/USDINR?dxyChangePct=-0.5
     */
    @GetMapping("/analyze/{pair}")
    public Map<String, Object> analyzePair(
            @PathVariable  String pair,
            @RequestParam(defaultValue = "70")       int    confluence,
            @RequestParam(defaultValue = "0.0")      double dxyChangePct,
            @RequestParam(defaultValue = "15.0")     double vix,
            @RequestParam(defaultValue = "TRENDING")  String regime,
            @RequestParam(defaultValue = "84.0")     double spotPrice
    ) {
        CurrencyPair cp;
        try {
            cp = CurrencyPair.valueOf(pair.toUpperCase());
        } catch (IllegalArgumentException e) {
            return Map.of("error", "Unknown pair: " + pair,
                    "validPairs", Arrays.stream(CurrencyPair.values())
                            .map(Enum::name).collect(Collectors.toList()));
        }

        List<CurrencyStrategyEvaluator.EvaluationResult> pairStrategies =
                evaluator.evaluateAll(confluence, dxyChangePct, vix, regime, 90.0)
                        .stream()
                        .filter(r -> r.pair() == cp)
                        .collect(Collectors.toList());

        double bestConfidence = pairStrategies.stream()
                .mapToDouble(CurrencyStrategyEvaluator.EvaluationResult::annualConfidencePct)
                .max().orElse(0);

        return Map.of(
                "pair",             cp.symbol,
                "description",      cp.description,
                "lotSize",          cp.lotSize,
                "optionsAvailable", cp.optionsAvailable,
                "dxySensitivity",   cp.dxySensitivity.name(),
                "keyDrivers",       cp.keyDrivers,
                "spotPrice",        spotPrice,
                "pipValue",         cp.pnlINR(1.0, 1),
                "bestStrategyConfidence", bestConfidence,
                "strategies",       pairStrategies,
                "currentBias",      computePairBias(cp, dxyChangePct)
        );
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private String computeBias(double dxyChangePct) {
        if (dxyChangePct > 0.5)  return "USD_BULLISH — USDINR up, EURINR/GBPINR down";
        if (dxyChangePct < -0.5) return "USD_BEARISH — USDINR down, EURINR/GBPINR up";
        return "NEUTRAL — DXY flat, low-confidence for directional currency trades";
    }

    private String computePairBias(CurrencyPair pair, double dxyChangePct) {
        boolean dxyUp = dxyChangePct > 0.3;
        boolean dxyDown = dxyChangePct < -0.3;
        return switch (pair.dxySensitivity()) {
            case DIRECT  -> dxyUp ? "BULLISH" : dxyDown ? "BEARISH" : "NEUTRAL";
            case INVERSE -> dxyUp ? "BEARISH" : dxyDown ? "BULLISH" : "NEUTRAL";
            case COMPLEX -> dxyUp ? "BEARISH (JPY safe-haven demand)" : dxyDown ? "BULLISH" : "NEUTRAL";
        };
    }

    private String computeNoTradeReason(List<CurrencyStrategyEvaluator.CurrencyPick> picks,
                                         double vix, int confluence) {
        if (vix > 28)      return "VIX " + vix + " > 28 — currency options too expensive, skip new entries";
        if (confluence < 60) return "Confluence " + confluence + " < 60 — insufficient setup quality";
        if (picks.isEmpty()) return "No A/A+ grade setups triggered today. Wait for DXY move ≥ 0.5% or event day.";
        return "";
    }
}
