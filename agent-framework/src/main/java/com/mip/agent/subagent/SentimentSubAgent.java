package com.mip.agent.subagent;

import com.mip.agent.*;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.ai.chat.client.ChatClient;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * Sub-Agent: Market Sentiment & Macro
 *
 * Responsibilities:
 *   - FII/DII buy-sell data interpretation
 *   - India VIX trend analysis
 *   - Advance/Decline ratio (market breadth)
 *   - News sentiment scoring
 *   - Global macro risk-on/risk-off classification
 *   - Composite sentiment score (0–100)
 */
@RegisteredSubAgent(
        id          = "sentiment",
        name        = "Market Sentiment & Macro",
        version     = "2.0",
        priority    = 40,
        tags        = {"sentiment","fii","dii","news","macro","breadth","advance","decline","vix","pcr"},
        description = "FII/DII flows, news sentiment, market breadth, VIX trend, composite sentiment score"
)
public class SentimentSubAgent extends AbstractSubAgent {

    public SentimentSubAgent(ChatClient chatClient, MeterRegistry meterRegistry) {
        super(chatClient, meterRegistry);
    }

    @Override public String agentId()   { return "sentiment"; }
    @Override public String agentName() { return "Market Sentiment & Macro"; }
    @Override public AgentCapability capability() { return new AgentCapability.SentimentCapability(); }

    @Override
    protected AgentResult doExecute(AgentTask task) throws Exception {
        Instant start = Instant.now();

        double fiiBuySell  = (double) task.params().getOrDefault("fiiBuySellCr",  0.0); // ₹ Cr
        double diiBuySell  = (double) task.params().getOrDefault("diiBuySellCr",  0.0);
        double adRatio     = (double) task.params().getOrDefault("advDeclineRatio", 1.0);
        double vix         = task.vix();
        double vixPrevious = (double) task.params().getOrDefault("vixPrevious", vix);
        String newsHeadline= (String) task.params().getOrDefault("newsHeadline", "");

        // Composite sentiment score
        double sentimentScore = computeSentimentScore(fiiBuySell, diiBuySell, adRatio, vix, vixPrevious);
        String sentimentLabel = sentimentScore > 65 ? "BULLISH" : sentimentScore < 35 ? "BEARISH" : "NEUTRAL";

        String analysis = callLLM(systemPrompt(), userPrompt(task, fiiBuySell, diiBuySell,
                adRatio, vix, vixPrevious, sentimentScore, sentimentLabel, newsHeadline));

        double confidence = 42.0;  // Sentiment alone has limited confidence for trade execution

        Map<String, Object> data = Map.of(
                "sentimentScore",   sentimentScore,
                "sentimentLabel",   sentimentLabel,
                "fiiNetCr",         fiiBuySell,
                "diiNetCr",         diiBuySell,
                "advDeclineRatio",  adRatio,
                "vix",              vix,
                "vixTrend",         vix < vixPrevious ? "FALLING" : vix > vixPrevious ? "RISING" : "FLAT",
                "institutionalBias",fiiBuySell + diiBuySell > 0 ? "BUYING" : "SELLING"
        );

        return successResult(task, analysis, List.of(), data, confidence,
                confidenceToGrade(confidence), start);
    }

    private double computeSentimentScore(double fii, double dii, double adRatio,
                                          double vix, double prevVix) {
        // Each component contributes 0–25 points
        double fiiScore  = fii > 1000  ? 25 : fii > 0    ? 15 : fii > -1000 ? 10 : 0;
        double diiScore  = dii > 500   ? 20 : dii > 0    ? 12 : dii > -500  ? 8  : 0;
        double adScore   = adRatio > 2 ? 25 : adRatio > 1 ? 15 : adRatio > 0.7 ? 8 : 0;
        double vixScore  = vix < prevVix ? 20 : vix == prevVix ? 10 : 0; // Falling VIX = bullish
        return Math.min(100, fiiScore + diiScore + adScore + vixScore + 10); // 10 = neutral base
    }

    private String systemPrompt() {
        return """
                You are a market sentiment analyst focused on Indian equity and commodity markets.

                Your output structure:
                1. SENTIMENT SCORE — composite 0–100 with interpretation
                2. FII/DII FLOWS — net buy/sell in ₹Cr and trend
                3. MARKET BREADTH — advance/decline ratio and interpretation
                4. VIX TREND — rising/falling VIX implication
                5. NEWS CATALYST — key headline impact assessment
                6. OVERALL BIAS — BULLISH/BEARISH/NEUTRAL with conviction
                7. SESSION IMPLICATIONS — what this means for today's trading
                """;
    }

    private String userPrompt(AgentTask task, double fii, double dii, double ad,
                               double vix, double prevVix, double score, String label, String news) {
        return """
                Sentiment analysis for %s.

                Sentiment data:
                - FII Net: ₹%.0f Cr  DII Net: ₹%.0f Cr
                - Advance/Decline: %.2f
                - VIX: %.1f (prev: %.1f) → %s
                - Composite Score: %.0f/100 → %s
                - Key News: %s

                Context: Confluence %d/100, Regime: %s, Intent: %s
                """.formatted(task.primarySymbol(), fii, dii, ad, vix, prevVix,
                vix < prevVix ? "FALLING ✅" : "RISING ⚠",
                score, label, news.isEmpty() ? "None" : news,
                task.confluenceScore(), task.regime(), task.intent());
    }
}
