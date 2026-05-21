package com.mip.controller;

import com.mip.risk.StrategyConfidenceEvaluator;
import com.mip.risk.StrategyConfidenceEvaluator.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

import java.util.*;

/**
 * REST API for strategy confidence evaluation.
 *
 * Endpoints:
 *   GET  /api/v1/confidence/all            — evaluate all strategies
 *   GET  /api/v1/confidence/portfolio      — composite portfolio score
 *   POST /api/v1/confidence/strategy       — evaluate single strategy
 *   GET  /api/v1/confidence/summary        — quick confidence summary card
 */
@RestController
@RequestMapping("/api/v1/confidence")
@CrossOrigin(origins = "*")
public class ConfidenceController {

    @Autowired private StrategyConfidenceEvaluator evaluator;

    @GetMapping("/all")
    public List<EvaluationResult> evaluateAll(
            @RequestParam(defaultValue = "70")      int    confluence,
            @RequestParam(defaultValue = "15.0")    double vix,
            @RequestParam(defaultValue = "TRENDING") String regime,
            @RequestParam(defaultValue = "90.0")    double targetROI
    ) {
        return evaluator.evaluateAll(confluence, vix, regime, targetROI);
    }

    @GetMapping("/portfolio")
    public PortfolioConfidenceResult portfolio(
            @RequestParam(defaultValue = "70")       int    confluence,
            @RequestParam(defaultValue = "15.0")     double vix,
            @RequestParam(defaultValue = "TRENDING")  String regime
    ) {
        return evaluator.evaluatePortfolio(confluence, vix, regime);
    }

    @GetMapping("/summary")
    public Map<String, Object> summary(
            @RequestParam(defaultValue = "70")       int    confluence,
            @RequestParam(defaultValue = "15.0")     double vix,
            @RequestParam(defaultValue = "TRENDING")  String regime
    ) {
        var portfolio   = evaluator.evaluatePortfolio(confluence, vix, regime);
        var allResults  = evaluator.evaluateAll(confluence, vix, regime, 90.0);
        var top3        = allResults.subList(0, Math.min(3, allResults.size()));
        var avgConfidence = allResults.stream()
                .mapToDouble(EvaluationResult::annualConfidencePct)
                .average().orElse(0);

        return Map.of(
                "portfolioConfidencePct", portfolio.portfolioConfidencePct(),
                "expectedAnnualROI",      portfolio.expectedAnnualROI(),
                "profitabilityPct",       portfolio.profitabilityPct(),
                "blowupRiskPct",          portfolio.blowupRiskPct(),
                "avgStrategyConfidence",  avgConfidence,
                "topStrategies",          top3.stream().map(r -> Map.of(
                        "name",       r.strategyName(),
                        "confidence", r.annualConfidencePct(),
                        "grade",      r.grade(),
                        "expectancy", r.expectancyPerTrade()
                )).toList(),
                "p50AnnualROI",  portfolio.p50(),
                "p95AnnualROI",  portfolio.p95(),
                "marketInputs",  Map.of("vix", vix, "regime", regime, "confluence", confluence)
        );
    }
}
