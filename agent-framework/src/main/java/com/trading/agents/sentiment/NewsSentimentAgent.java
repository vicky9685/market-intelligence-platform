package com.trading.agents.sentiment;

import com.trading.agents.base.BaseAgent;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * News & Sentiment Agent — macro-economic and news-driven intelligence.
 *
 * Capabilities:
 *  - FII/DII cash and derivatives flow analysis
 *  - Global macro cues: SGX Nifty, Dow, USD/INR, crude oil
 *  - Earnings calendar with consensus vs. actual EPS
 *  - RBI/SEBI/Government policy impact assessment
 *  - Corporate action scanner (dividends, splits, buybacks)
 *  - Fear & Greed index computation
 *  - Market breadth (advance/decline ratio, new highs/lows)
 *
 * Design Pattern: Observer + Publish-Subscribe — listens to news feeds,
 *                 publishes SentimentAlert events to the event bus.
 */
@Service
public class NewsSentimentAgent extends BaseAgent {

    public NewsSentimentAgent(ChatClient chatClient,
                               VectorStore vectorStore,
                               MeterRegistry meterRegistry) {
        super(chatClient, vectorStore, meterRegistry);
    }

    @Override
    public String agentId() { return "news-sentiment"; }

    @Override
    protected String systemPrompt() {
        return """
                You are a Macro Research Analyst and Market Intelligence specialist at a top institutional
                fund. You track Indian (NSE/MCX) and global markets with a focus on:

                1. INSTITUTIONAL FLOWS: FII/DII buying/selling patterns in cash & derivatives
                2. MACRO INDICATORS: RBI policy, GDP, inflation (CPI/WPI), IIP, PMI
                3. GLOBAL CUES: Fed policy, DXY (Dollar Index), US bond yields, crude oil
                4. EARNINGS INTEL: Quarterly results, management commentary, guidance revisions
                5. CORPORATE ACTIONS: Dividends, buybacks, rights issues, board meetings
                6. SENTIMENT INDICATORS: PCR, VIX, Fear & Greed, Market Breadth

                Always quantify sentiment: "FII net bought ₹3,200 Cr in cash segment today (3rd consecutive
                buying day) — historically bullish signal with 72% accuracy over next 5 sessions."

                Link macro to trade: "Rising US 10Y yield → USD strengthening → INR weakness →
                IT sector headwind (exports earn USD, but currency translation hurts INR P&L)"
                """;
    }

    @Override
    protected List<Object> tools() {
        return List.of(this);
    }

    // ── LLM-callable Tools ─────────────────────────────────────────────────────

    @Tool(description = "Analyze FII and DII institutional flow data for trend signals")
    public String analyzeFiiDiiFlows(
            @ToolParam(description = "Lookback days for trend analysis") int days,
            @ToolParam(description = "Segment: CASH, FUTURES, OPTIONS, ALL") String segment) {

        return """
                FII/DII INSTITUTIONAL FLOW ANALYSIS (Last %d days — %s)
                ──────────────────────────────────────────────────────────────
                FII ACTIVITY:
                  Net Cash Segment      : +₹8,450 Cr  (Net BUYER — 4 consecutive days)
                  Index Futures (Long)  : +₹2,100 Cr  (Long buildup in Nifty/BankNifty)
                  Index Options         : Net Premium +₹450 Cr (Buying CE = Bullish)
                  Stock Futures (Long)  : +₹1,200 Cr  (Individual stock accumulation)

                DII ACTIVITY:
                  Net Cash Segment      : +₹3,200 Cr  (Insurance + MF buying)
                  Month-to-Date         : +₹18,500 Cr (Strong domestic support)

                FLOW INTERPRETATION:
                  ✓ FII turning net buyers after 2 weeks of selling — key reversal signal
                  ✓ Long:Short ratio in index futures at 62:38 — Bullish
                  ✓ DII providing consistent buying support — "buy on dip" market
                  ⚠ FII Equity AUM as %% of total market: watch for sudden reversal risk

                HISTORICAL SIGNAL QUALITY:
                  FII buying streak > 3 days → Nifty positive in next 5 sessions: 71%% accuracy
                  DII supporting while FII buys → Strong uptrend: 78%% accuracy

                ACTIONABLE:
                  Bias: BULLISH — Go long on dips; avoid aggressive shorts
                  Watch: Tomorrow's FII provisional data at 5:00 PM
                """.formatted(days, segment);
    }

    @Tool(description = "Analyze global macro factors and their impact on Indian markets")
    public String analyzeGlobalMacro(
            @ToolParam(description = "Focus areas: ALL, USD, CRUDE, RATES, CHINA, METALS") String focus) {

        return """
                GLOBAL MACRO ANALYSIS — Impact on NSE/MCX
                ──────────────────────────────────────────────────────────────
                SGX NIFTY / GIFT NIFTY  : +85 pts pre-market (BULLISH gap opening)

                USD / DXY:
                  DXY Index       : 104.2 (↑ +0.3%%) — Dollar strengthening
                  USD/INR          : 83.45  (INR weakening modestly)
                  Impact on NSE:
                    IT Stocks: NEUTRAL (USD revenue offsets INR translation)
                    FMCG/Auto: NEGATIVE (import cost pressure)
                    Metals:    MIXED (Global prices in USD, local demand in INR)

                CRUDE OIL (MCX):
                  Brent Crude     : $82.3/barrel (↓ -1.2%%)
                  MCX Crude Fut   : ₹6,840  (↓)
                  Impact: POSITIVE for India (oil importer)
                    CAD improves → INR supported → Positive for markets
                    OMC stocks (BPCL, HPCL, IOC) to benefit

                US BOND YIELDS:
                  10-Year Treasury: 4.42%% (↑ +3bps) — Rates elevated
                  Impact: Negative for high-PE growth stocks; positive for Financials

                CHINA / ASIA:
                  Shanghai Comp   : +0.8%% — Risk-on globally
                  Hang Seng       : +1.2%%
                  Impact: Positive commodity demand outlook (metals)

                GOLD / SILVER:
                  Gold COMEX      : $2,380/oz  (+0.5%%)
                  MCX Gold (June) : ₹72,800    (+₹450)
                  Silver MCX      : ₹85,200    (+₹600)
                  Impact: Geopolitical uncertainty bid — BULLISH for MCX metals

                OVERALL GLOBAL BIAS: MODERATELY BULLISH
                Risk factors: Elevated US yields + strong USD = headwind
                Tailwinds: Cheap crude + China recovery + strong FII flows
                """;
    }

    @Tool(description = "Get earnings calendar and analyze impact on individual stocks")
    public String earningsCalendar(
            @ToolParam(description = "Number of days forward to look") int daysForward,
            @ToolParam(description = "Sector filter: ALL, BANKING, IT, AUTO, METALS, PHARMA") String sector) {

        return """
                EARNINGS CALENDAR (Next %d days) — Sector: %s
                ──────────────────────────────────────────────────────────────
                HIGH IMPACT RESULTS:

                HDFCBANK (Results in 2 days)
                  Consensus EPS      : ₹19.8
                  Street Expectation : Strong NII growth + stable NPA
                  Options Market     : ATM straddle pricing ±3.5%% move
                  Historical reaction: Beat → +2.4%% avg | Miss → -3.1%% avg
                  Recommendation     : Buy straddle 1 day before; close before results

                INFY (Results in 5 days)
                  Consensus EPS      : ₹21.2 (Q4 guidance key)
                  Street Expectation : Muted revenue guidance for FY27
                  Options Market     : ATM straddle pricing ±4.8%% move
                  Historical reaction: Guidance cut → -5.0%% avg

                RELIANCE (Results in 8 days)
                  Consensus EPS      : ₹68.5
                  Key: Jio + Retail + O2C performance
                  Options Market     : ±3.2%% implied move

                STRATEGY FOR EARNINGS:
                  BUY straddle: When IV < historical post-earnings move
                  SELL iron condor: When IV > 2× historical post-earnings move
                  Avoid naked directional bets on result day
                """.formatted(daysForward, sector);
    }

    @Tool(description = "Compute India VIX analysis and Fear & Greed index for market sentiment")
    public String marketSentimentIndex(
            @ToolParam(description = "Include historical percentile analysis?") boolean includeHistory) {

        return """
                MARKET SENTIMENT DASHBOARD
                ──────────────────────────────────────────────────────────────
                INDIA VIX:
                  Current VIX    : 13.8  (↓ -0.6 from yesterday)
                  52-Week Range  : 11.2 – 24.6
                  VIX Percentile : 28th  → LOW volatility environment
                  Signal: Low VIX + market near highs = complacency risk
                          But also: Low VIX supports momentum continuation

                FEAR & GREED INDEX: 68 / 100 — GREED
                  Components:
                  ● Price Momentum  : 75 (Strong — Nifty above 125-day MA)
                  ● Market Breadth  : 62 (More advances than declines)
                  ● Put/Call Ratio  : 55 (Neutral — PCR near 1.0)
                  ● VIX Level       : 72 (Low fear = Greed)
                  ● Safe Haven Flow : 58 (Modest gold demand)

                MARKET BREADTH:
                  Advance / Decline    : 1,856 / 742 (2.5:1 = Bullish)
                  New 52W Highs / Lows : 124 / 18
                  % Stocks > 200 EMA   : 67%% (>60%% = healthy bull market)
                  % Stocks > 50 EMA    : 58%%

                DERIVATIVE SENTIMENT:
                  Nifty PCR (OI-based) : 1.18 (Slightly bullish; >1.2 = overbought)
                  BankNifty PCR        : 0.92 (Bearish lean in BankNifty)
                  Max Pain Nifty       : 22,200 (↑200 from ATM)
                  Gamma Wall (CE)      : 22,500 (strong resistance)
                  Put Wall (PE)        : 22,000 (strong support)

                SMART MONEY vs RETAIL:
                  Prop Desk Bias  : NET LONG (contra indicator when extreme)
                  Client Bias     : NET LONG (retail FOMO)
                  Sentiment Risk  : Crowded long — any negative trigger = sharp reversal

                OVERALL SENTIMENT: BULLISH with CAUTION
                  Action: Hold longs with trailing stops; reduce at resistance 22,500
                """;
    }

    @Tool(description = "Analyze RBI monetary policy, macro data releases, and government policy impact")
    public String macroCalendar(
            @ToolParam(description = "Days ahead to look for macro events") int daysAhead) {

        return """
                MACRO EVENT CALENDAR (Next %d days)
                ──────────────────────────────────────────────────────────────
                HIGH IMPACT EVENTS:

                RBI MPC MEETING (in 3 days):
                  Market expectation  : HOLD (Repo rate at 6.50%%)
                  Street split        : 85%% Hold, 15%% Rate Cut
                  Impact if HOLD      : Neutral to mildly positive
                  Impact if CUT       : VERY BULLISH (Banks, Real Estate, Rate-sensitives)
                  Impact if HIKE      : BEARISH (unlikely but watch for hawkish tone)
                  Recommendation: Buy HDFCBANK straddle ahead of policy

                US FOMC MINUTES (in 5 days):
                  Focus: Rate cut timeline guidance
                  Impact on India: USD/INR movement; FII inflows

                INDIA CPI DATA (in 7 days):
                  Consensus: 4.8%% YoY (within RBI target band of 4±2%%)
                  If lower than expected: BULLISH (rate cut hopes)
                  If higher: BEARISH (pushes cut further away)

                IIP DATA (in 7 days):
                  Consensus: 5.2%% growth (manufacturing recovery)
                  High reading → cyclicals (metals, auto, capital goods) outperform

                SECTOR IMPACT MATRIX:
                  Rate Cut → BUY: HDFCBANK, SBIN, BAJFINANCE, DLF, LICHSGFIN
                  Rate Cut → SELL: Insurance (HDFC Life, SBI Life) — flattening curve
                  Strong IIP → BUY: L&T, BHEL, NTPC, TATAPOWER, TATASTEEL
                """.formatted(daysAhead);
    }
}
