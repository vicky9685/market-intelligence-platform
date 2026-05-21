package com.mip.agent.subagent;

import com.mip.agent.*;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.ai.chat.client.ChatClient;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * Sub-Agent: US Market Correlation
 *
 * Responsibilities:
 *   - US open (7:30 PM IST) impact on MCX tonight + NSE tomorrow
 *   - NASDAQ → NIFTY IT sector correlation
 *   - DXY → MCX Gold/Crude correlation
 *   - Federal Reserve event analysis (FOMC, NFP, CPI, GDP)
 *   - Risk-on/risk-off signal for global macro positioning
 */
@RegisteredSubAgent(
        id          = "us-correlation",
        name        = "US Market Correlation Agent",
        version     = "2.0",
        priority    = 20,
        tags        = {"us", "nasdaq", "dow", "sp500", "fed", "fomc", "nfp", "cpi", "dxy", "global"},
        description = "US market open impact on Indian markets — NASDAQ→NIFTY IT, DXY→Gold, Fed events"
)
public class USCorrelationSubAgent extends AbstractSubAgent {

    public USCorrelationSubAgent(ChatClient chatClient, MeterRegistry meterRegistry) {
        super(chatClient, meterRegistry);
    }

    @Override public String agentId()   { return "us-correlation"; }
    @Override public String agentName() { return "US Market Correlation Agent"; }
    @Override public AgentCapability capability() { return new AgentCapability.USMarketCapability(); }

    @Override
    protected AgentResult doExecute(AgentTask task) throws Exception {
        Instant start = Instant.now();

        double nasdaqPct  = (double) task.params().getOrDefault("nasdaqFuturesPct", 0.0);
        double dxy        = (double) task.params().getOrDefault("dxy", 104.0);
        double dxyChangePct = (double) task.params().getOrDefault("dxyChangePct", 0.0);
        double vix        = task.vix();
        String usEvent    = (String) task.params().getOrDefault("usDataEvent", "NONE");

        // NASDAQ→IT correlation confidence (base: 54%)
        double confidence = 54.0 + (task.confluenceScore() - 70) * 0.3;
        // Strong NASDAQ move → more predictable IT sector follow-through
        double momentumBoost = Math.abs(nasdaqPct) > 1.5 ? 8.0 : Math.abs(nasdaqPct) > 0.8 ? 4.0 : 0;
        confidence = Math.min(72, Math.max(28, confidence + momentumBoost));

        String analysis = callLLM(systemPrompt(), userPrompt(task, nasdaqPct, dxy, dxyChangePct, usEvent));

        List<AgentResult.TradeSignal> signals = generateITSignal(task, nasdaqPct, confidence);

        Map<String, Object> data = Map.of(
                "nasdaqFuturesPct", nasdaqPct,
                "dxy",              dxy,
                "dxyChangePct",     dxyChangePct,
                "usEvent",          usEvent,
                "itSectorBias",     nasdaqPct > 0.5 ? "BULLISH" : nasdaqPct < -0.5 ? "BEARISH" : "NEUTRAL",
                "goldBias",         dxyChangePct < -0.3 ? "BULLISH" : "NEUTRAL",
                "confidence",       confidence
        );

        return successResult(task, analysis, signals, data, confidence,
                confidenceToGrade(confidence), start);
    }

    private List<AgentResult.TradeSignal> generateITSignal(AgentTask task, double nasdaqPct, double confidence) {
        if (confidence < 40 || Math.abs(nasdaqPct) < 0.8) return List.of();

        String direction = nasdaqPct > 0.8 ? "BUY" : "SELL";
        String symbol    = "NIFTYIT";  // NIFTY IT index as proxy

        return List.of(new AgentResult.TradeSignal(
                symbol, direction,
                0, 0, 0, 0, 0,   // Live price needed; zeroes as placeholders
                task.confluenceScore(),
                54.0, 92.0,
                "NASDAQ " + (nasdaqPct > 0 ? "+" : "") + nasdaqPct + "% overnight. " +
                "NIFTY IT follows with ~0.82 weekly correlation. " +
                "Enter at NSE open (9:15 AM IST) on IT heavyweights: TCS/Infy/HCLTECH.",
                "NASDAQ_NIFTY_IT"
        ));
    }

    private String systemPrompt() {
        return """
                You are a global macro analyst specialising in US-India market correlations.

                Key correlations you use:
                  NASDAQ → NIFTY IT (r ≈ 0.82 weekly)
                  DXY ↓  → MCX Gold ↑ (r ≈ -0.75 weekly)
                  VIX ↑  → Risk-off → India FII outflows
                  US 10Y yield ↑ → IT stocks under pressure

                Your output structure:
                1. US MARKET DIRECTION — bullish/bearish/neutral with magnitude
                2. INDIA IMPACT — NSE sectors affected + magnitude
                3. MCX TONIGHT — commodity direction based on DXY/US close
                4. NSE TOMORROW — sector bias + index gap-up/gap-down estimate
                5. FED EVENT ANALYSIS — if applicable, impact and playbook
                6. RISK-ON/RISK-OFF — global positioning signal
                """;
    }

    private String userPrompt(AgentTask task, double nasdaq, double dxy, double dxyChg, String event) {
        return """
                US market correlation analysis.

                US inputs:
                - NASDAQ futures: %+.2f%%
                - DXY: %.2f (%+.2f%%)
                - US Economic event: %s
                - VIX: %.1f  Confluence: %d/100

                India context:
                - Primary symbol: %s
                - Regime: %s
                - Intent: %s
                """.formatted(nasdaq, dxy, dxyChg, event, task.vix(),
                task.confluenceScore(), task.primarySymbol(), task.regime(), task.intent());
    }
}
