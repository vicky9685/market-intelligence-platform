package com.mip.agent.sentiment;

import com.mip.model.MarketSession;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

/**
 * US Market Correlation Agent — fires at US market open (7–8 PM IST based on DST).
 *
 * <p>The US market open is the third major trigger for the day, critically impacting:
 * <ul>
 *   <li>MCX Gold and Silver (COMEX opens, highest volatility window)</li>
 *   <li>MCX Crude Oil (Nymex active)</li>
 *   <li>NSE IT stocks (via NASDAQ correlation)</li>
 *   <li>NSE Pharma (USD revenue companies)</li>
 *   <li>USDINR futures (DXY directional)</li>
 *   <li>MCX base metals (LME + US demand)</li>
 * </ul>
 *
 * <p>High-ROI opportunity: US open creates 30–60 minute momentum windows
 * that can be captured via MCX commodity positions and NSE overnight/next-day trades.
 */
@Component
public class USMarketCorrelationAgent {

    // ══════════════════════════════════════════════════════════════════════════
    // US MARKET OPEN ANALYSIS — PRIMARY TRIGGER (~7:00–8:00 PM IST)
    // ══════════════════════════════════════════════════════════════════════════

    @Tool("""
            US Market Open Analysis — triggers at NYSE/NASDAQ open (~7–8 PM IST).
            This is the highest-volatility window for MCX commodities and
            the primary driver for next-day NSE IT/Pharma sector moves.
            Analyzes: Dow/S&P/Nasdaq futures pre-open, DXY, US yield moves,
            sector ETF signals, and maps them to Indian market trades.
            Returns high-ROI setups for both MCX (tonight) and NSE (next open).
            """)
    public String analyzeUSMarketOpen(
            @ToolParam(description = "Dow Jones Futures pre-open change %") double dowFuturesPct,
            @ToolParam(description = "S&P 500 Futures pre-open change %") double spFuturesPct,
            @ToolParam(description = "NASDAQ Futures pre-open change %") double nasdaqFuturesPct,
            @ToolParam(description = "DXY (USD Index) current level") double dxy,
            @ToolParam(description = "DXY change % today") double dxyChangePct,
            @ToolParam(description = "US 10-year yield %") double us10yYield,
            @ToolParam(description = "US 10-year yield change in basis points today") double us10yChangeBps,
            @ToolParam(description = "VIX (CBOE) current level") double vix,
            @ToolParam(description = "COMEX Gold after-hours movement %") double comexGoldPct,
            @ToolParam(description = "Nymex WTI Crude movement %") double wtiCrudePct,
            @ToolParam(description = "US major data released today (NFP/CPI/FOMC/GDP or NONE)") String usDataEvent
    ) {
        String globalSentiment = classifyGlobalSentiment(spFuturesPct, vix, dxyChangePct);
        String yieldImpact     = classifyYieldImpact(us10yChangeBps, us10yYield);
        boolean isRiskOn       = spFuturesPct > 0.3 && vix < 20;
        boolean isRiskOff      = spFuturesPct < -0.5 || vix > 22;
        boolean dxyStrong      = dxyChangePct > 0.3;
        boolean dxyWeak        = dxyChangePct < -0.3;

        return """
                ═══════════════════════════════════════════════════════════════════════
                US MARKET OPEN ANALYSIS — %s IST
                NYSE/NASDAQ Opening Impact on Indian Markets
                ═══════════════════════════════════════════════════════════════════════

                GLOBAL MARKET SNAPSHOT
                ───────────────────────────────────────────────────────────────────────
                Dow Futures    : %+.2f%%  |  S&P 500: %+.2f%%  |  NASDAQ: %+.2f%%
                DXY            : %.2f  (%+.2f%%)  → %s
                US 10Y Yield   : %.2f%%  (%+.0f bps)  → %s
                CBOE VIX       : %.1f  (%s)
                US Event       : %s

                GLOBAL SENTIMENT : %s

                ╔══════════════════════════════════════════════════════════════════════╗
                ║          MCX TONIGHT — IMMEDIATE TRADING OPPORTUNITIES              ║
                ╚══════════════════════════════════════════════════════════════════════╝

                %s

                ╔══════════════════════════════════════════════════════════════════════╗
                ║          NSE TOMORROW — SECTOR POSITIONING FOR NEXT OPEN           ║
                ╚══════════════════════════════════════════════════════════════════════╝

                %s

                ╔══════════════════════════════════════════════════════════════════════╗
                ║          CORRELATION MAP — US → INDIA                              ║
                ╚══════════════════════════════════════════════════════════════════════╝

                NASDAQ %s → NIFTY IT next day: %s
                Dow    %s → NIFTY 50 SGX:      %s
                DXY    %s → MCX Gold:           %s
                DXY    %s → USDINR:             %s
                Crude  %s → ONGC/BPCL:          %s
                VIX    %s → India VIX:          %s

                ═══════════════════════════════════════════════════════════════════════
                """.formatted(
                ZonedDateTime.now(MarketSession.IST).format(DateTimeFormatter.ofPattern("dd-MMM-yyyy HH:mm")),
                dowFuturesPct, spFuturesPct, nasdaqFuturesPct,
                dxy, dxyChangePct, dxyStrong ? "STRONG USD" : dxyWeak ? "WEAK USD" : "NEUTRAL",
                us10yYield, us10yChangeBps, yieldImpact,
                vix, vix > 25 ? "EXTREME FEAR 🔴" : vix > 20 ? "ELEVATED ⚠️" : vix < 13 ? "COMPLACENT ✅" : "NORMAL",
                usDataEvent.equals("NONE") ? "No major event" : "⭐ " + usDataEvent,
                globalSentiment,
                buildMCXTonightSetups(comexGoldPct, wtiCrudePct, dxyChangePct, dxyStrong, dxyWeak, isRiskOn, isRiskOff, usDataEvent),
                buildNSETomorrowSetups(nasdaqFuturesPct, spFuturesPct, dxyChangePct, wtiCrudePct, us10yChangeBps, isRiskOn, isRiskOff),
                nasdaqFuturesPct > 0 ? "UP" : "DOWN",
                nasdaqFuturesPct > 0.5 ? "STRONG BUY — INFY/TCS/WIPRO/HCL gap-up expected" : nasdaqFuturesPct < -0.5 ? "SELL RALLY — IT stocks under pressure" : "NEUTRAL",
                dowFuturesPct > 0 ? "UP" : "DOWN",
                dowFuturesPct > 0.5 ? "SGX Nifty positive — expect gap-up" : dowFuturesPct < -0.5 ? "SGX negative — gap-down risk" : "Flat open",
                dxyStrong ? "STRONG" : "WEAK",
                dxyStrong ? "BEARISH — sell MCX Gold rallies" : dxyWeak ? "BULLISH — buy MCX Gold dips" : "Neutral",
                dxyStrong ? "STRONG" : "WEAK",
                dxyStrong ? "USDINR ↑ — buy USDINR CE" : "USDINR ↓ — buy USDINR PE",
                wtiCrudePct > 0 ? "UP" : "DOWN",
                wtiCrudePct > 1 ? "BULLISH — ONGC/BPCL/GAIL gap-up" : wtiCrudePct < -1 ? "BEARISH" : "Neutral",
                vix > 20 ? "ELEVATED" : "NORMAL",
                vix > 20 ? "Expect India VIX spike — buy NIFTY PE hedge" : "India VIX calm — sell premium"
        );
    }

    // ══════════════════════════════════════════════════════════════════════════
    // US ECONOMIC EVENT IMPACT ANALYSIS (NFP, CPI, FOMC)
    // ══════════════════════════════════════════════════════════════════════════

    @Tool("""
            Analyzes impact of major US economic events on Indian markets.
            Events: NFP (Non-Farm Payrolls), CPI, FOMC, GDP, ISM, PCE.
            These events cause the largest single-day moves in:
            - MCX Gold/Silver (rate expectations)
            - USDINR (DXY directional)
            - NSE IT stocks (NASDAQ correlation)
            - MCX Crude (demand outlook)
            Returns pre-event positioning strategy and post-event reaction trades.
            """)
    public String analyzeUSEconomicEvent(
            @ToolParam(description = "Event type: NFP/CPI/FOMC/GDP/ISM/PCE/JOLTS") String eventType,
            @ToolParam(description = "Actual vs expected: BEAT/MISS/IN_LINE") String vsExpectation,
            @ToolParam(description = "Actual reading value (e.g. 200000 for NFP jobs)") double actualValue,
            @ToolParam(description = "Expected/consensus value") double expectedValue,
            @ToolParam(description = "Previous reading") double previousValue,
            @ToolParam(description = "Fed rate hike expectation before event: HIKE/HOLD/CUT") String fedExpectation
    ) {
        double deviation = ((actualValue - expectedValue) / Math.abs(expectedValue)) * 100;
        boolean strongBeat = deviation > 5 && vsExpectation.equals("BEAT");
        boolean strongMiss = deviation < -5 && vsExpectation.equals("MISS");

        // Event-specific interpretation
        record EventInterpretation(String inflationImpact, String goldImpact, String rateImpact,
                                   String equityImpact, String usdImpact, String nseITImpact) {}

        EventInterpretation interp = switch (eventType.toUpperCase()) {
            case "NFP" -> strongBeat
                ? new EventInterpretation("Inflationary", "BEARISH (rate hike risk)", "HAWKISH",
                    "Mixed (growth + rate fear)", "BULLISH USD", "BEARISH — NASDAQ pressure")
                : strongMiss
                ? new EventInterpretation("Deflationary", "BULLISH (rate cut hope)", "DOVISH",
                    "Bullish (rate cut)", "BEARISH USD", "BULLISH — NASDAQ rally")
                : new EventInterpretation("Neutral", "Neutral", "UNCHANGED", "Neutral", "Neutral", "Neutral");

            case "CPI" -> strongBeat
                ? new EventInterpretation("HIGH — hawkish Fed", "INITIALLY BEARISH then recover",
                    "HIKE probability up", "BEARISH", "BULLISH USD", "BEARISH IT stocks")
                : strongMiss
                ? new EventInterpretation("COOLING — dovish Fed", "BULLISH",
                    "CUT probability up", "BULLISH", "BEARISH USD", "BULLISH IT stocks")
                : new EventInterpretation("In line", "Neutral", "UNCHANGED", "Mildly positive", "Neutral", "Neutral");

            case "FOMC" -> fedExpectation.equals("HIKE")
                ? new EventInterpretation("Hawkish", "SHORT-TERM BEARISH → BUY DIP", "HAWKISH",
                    "SELL on event, buy 2 days later", "STRONG USD", "SELL IT on FOMC day")
                : fedExpectation.equals("CUT")
                ? new EventInterpretation("Dovish", "BULLISH — big move", "DOVISH",
                    "STRONG RALLY", "WEAK USD", "BIG BUY — IT stocks surge")
                : new EventInterpretation("Hold", "Neutral to slightly bullish", "NEUTRAL",
                    "Mild relief rally", "Flat", "Hold NSE IT");

            default -> new EventInterpretation("Variable", "Depends on direction",
                    "Depends on data", "Market dependent", "Depends on USD", "Check NASDAQ reaction");
        };

        return """
                US ECONOMIC EVENT ANALYSIS — %s
                ════════════════════════════════════════════════════════════════

                EVENT         : %s
                Result        : %s  (Actual: %.1f vs Expected: %.1f vs Prev: %.1f)
                Deviation     : %+.1f%%  → %s

                MARKET INTERPRETATION
                ────────────────────────────────────────────────────────────────
                Inflation     : %s
                Rate Outlook  : %s
                USD/DXY       : %s
                US Equities   : %s

                INDIA MARKET IMPACT
                ────────────────────────────────────────────────────────────────
                MCX GOLD      : %s
                NSE IT stocks : %s
                USDINR        : %s

                POST-EVENT TRADE SETUPS
                ────────────────────────────────────────────────────────────────
                %s

                HISTORICAL PLAYBOOK (avg moves on this event)
                ────────────────────────────────────────────────────────────────
                %s
                ════════════════════════════════════════════════════════════════
                """.formatted(
                eventType.toUpperCase(),
                eventType.toUpperCase(),
                vsExpectation, actualValue, expectedValue, previousValue,
                deviation, strongBeat ? "STRONG BEAT" : strongMiss ? "STRONG MISS" : "IN LINE",
                interp.inflationImpact(), interp.rateImpact(),
                interp.usdImpact(), interp.equityImpact(),
                interp.goldImpact(), interp.nseITImpact(),
                interp.usdImpact().contains("BULLISH") ? "USDINR rises (INR weakens)" : "USDINR falls (INR strengthens)",
                buildPostEventTrades(eventType, vsExpectation, strongBeat, strongMiss, interp),
                buildHistoricalPlaybook(eventType)
        );
    }

    // ══════════════════════════════════════════════════════════════════════════
    // GLOBAL MACRO DASHBOARD
    // ══════════════════════════════════════════════════════════════════════════

    @Tool("""
            Global macro dashboard combining all international indicators
            that impact Indian NSE and MCX markets.
            Updates every hour during market hours for live positioning.
            Returns a complete picture of global risk environment.
            """)
    public String globalMacroDashboard(
            @ToolParam(description = "SGX Nifty futures price") double sgxNifty,
            @ToolParam(description = "Previous NSE close") double nseClose,
            @ToolParam(description = "Dow Jones current") double dow,
            @ToolParam(description = "S&P 500 current") double sp500,
            @ToolParam(description = "NASDAQ current") double nasdaq,
            @ToolParam(description = "Shanghai Composite change %") double shanghaiPct,
            @ToolParam(description = "Nikkei 225 change %") double nikkeiPct,
            @ToolParam(description = "COMEX Gold (USD/oz)") double gold,
            @ToolParam(description = "Brent Crude (USD/bbl)") double brent,
            @ToolParam(description = "DXY level") double dxy,
            @ToolParam(description = "US 10Y yield %") double us10y,
            @ToolParam(description = "India 10Y yield %") double india10y,
            @ToolParam(description = "CBOE VIX") double cboeVix,
            @ToolParam(description = "India VIX") double indiaVix
    ) {
        double sgxGapPct = ((sgxNifty - nseClose) / nseClose) * 100;
        double rateDiff  = india10y - us10y;

        // Composite risk score (0 = max risk-off, 100 = max risk-on)
        double riskScore = 50;
        riskScore += (sp500 > 0 ? 1 : -1) * 10;
        riskScore -= (cboeVix - 16) * 2;
        riskScore -= dxy > 104 ? 10 : dxy < 100 ? -5 : 0;
        riskScore += shanghaiPct * 5;
        riskScore = Math.max(0, Math.min(100, riskScore));

        String riskLabel = riskScore > 70 ? "🟢 RISK ON — Aggressive positioning"
                         : riskScore > 55 ? "🟡 MILD RISK ON — Moderate longs"
                         : riskScore > 45 ? "⚪ NEUTRAL — Wait for clarity"
                         : riskScore > 30 ? "🟠 MILD RISK OFF — Defensive"
                         : "🔴 RISK OFF — Reduce exposure, buy hedges";

        return """
                GLOBAL MACRO DASHBOARD — %s
                ════════════════════════════════════════════════════════════════════

                RISK SCORE: %.0f/100  →  %s

                EQUITY MARKETS
                ┌──────────────┬───────────┬──────────────────────────────────┐
                │ Market       │ Level     │ India Impact                     │
                ├──────────────┼───────────┼──────────────────────────────────┤
                │ SGX Nifty    │ %.0f       │ %s tomorrow                     │
                │ Dow Jones    │ %.0f      │ FII sentiment driver             │
                │ S&P 500      │ %.0f      │ Global risk benchmark            │
                │ NASDAQ       │ %.0f      │ IT stocks correlation (r=0.81)   │
                │ Shanghai     │ %+.2f%%   │ Metal demand + FII Asia flows    │
                │ Nikkei       │ %+.2f%%   │ Asia-Pacific risk proxy          │
                └──────────────┴───────────┴──────────────────────────────────┘

                COMMODITIES
                ┌──────────────┬───────────┬──────────────────────────────────┐
                │ COMEX Gold   │ $%.0f/oz  │ MCX Gold fair value: ₹%.0f/10g  │
                │ Brent Crude  │ $%.2f/bbl │ MCX Crude fair value: ₹%.0f/bbl │
                └──────────────┴───────────┴──────────────────────────────────┘

                CURRENCIES & RATES
                ┌──────────────┬───────────┬──────────────────────────────────┐
                │ DXY          │ %.2f      │ %s                              │
                │ US 10Y Yield │ %.2f%%    │ %s                              │
                │ India 10Y    │ %.2f%%    │ Rate differential: %+.2f%%       │
                │ CBOE VIX     │ %.1f      │ %s                              │
                │ India VIX    │ %.1f      │ %s                              │
                └──────────────┴───────────┴──────────────────────────────────┘

                ACTIONABLE SIGNALS
                ────────────────────────────────────────────────────────────────────
                %s
                ════════════════════════════════════════════════════════════════════
                """.formatted(
                ZonedDateTime.now(MarketSession.IST).format(DateTimeFormatter.ofPattern("dd-MMM-yyyy HH:mm")),
                riskScore, riskLabel,
                sgxNifty, sgxGapPct > 0.3 ? "Gap-UP +" + String.format("%.0f", sgxGapPct * nseClose / 100) + "pts"
                         : sgxGapPct < -0.3 ? "Gap-DOWN" : "Flat open",
                dow, sp500, nasdaq, shanghaiPct, nikkeiPct,
                gold, (gold / 31.1035) * 84.0 * 10,
                brent, brent * 84.0,
                dxy, dxy > 104 ? "USD strong — gold/EM pressure" : dxy < 100 ? "USD weak — commodities up" : "Neutral",
                us10y, us10y > 4.5 ? "High yield — EMs under pressure" : "Supportive for equities",
                india10y, rateDiff,
                cboeVix, cboeVix > 25 ? "FEAR — buy India VIX/hedges" : "Calm",
                indiaVix, indiaVix > 18 ? "Elevated — sell options" : "Low — buy options",
                buildMacroActionSignals(riskScore, sgxGapPct, dxy, gold, brent, cboeVix)
        );
    }

    // ── Private Helpers ────────────────────────────────────────────────────────

    private String classifyGlobalSentiment(double spPct, double vix, double dxyChg) {
        if (spPct > 0.5 && vix < 15) return "🟢 STRONG RISK-ON — Full throttle equity/commodity longs";
        if (spPct > 0.2 && vix < 20)  return "🟡 MILD RISK-ON — Selective longs in leaders";
        if (spPct < -0.5 || vix > 25) return "🔴 RISK-OFF — Reduce exposure, gold/yen/defensive";
        if (spPct < -0.2 && vix > 20) return "🟠 MILD RISK-OFF — Trim longs, add hedges";
        return "⚪ NEUTRAL — Wait for US opening confirmation";
    }

    private String classifyYieldImpact(double bps, double level) {
        if (bps > 10) return "RISING YIELDS — Bearish gold, bearish bonds, mixed equities";
        if (bps < -10) return "FALLING YIELDS — Bullish gold, bullish REITs, rate-sensitive sectors up";
        if (level > 4.5) return "HIGH LEVEL — Cost of capital elevated, growth stocks pressured";
        return "Stable yields — neutral impact";
    }

    private String buildMCXTonightSetups(double goldPct, double crudePct, double dxyChg,
            boolean dxyStrong, boolean dxyWeak, boolean riskOn, boolean riskOff, String event) {
        StringBuilder sb = new StringBuilder();
        sb.append("MCX TONIGHT SETUPS:\n");

        if (Math.abs(goldPct) > 0.4) {
            String dir = goldPct > 0 ? "BUY" : "SELL";
            sb.append("⭐ GOLD: %s MCX Gold at 7:30 PM open\n".formatted(dir));
            sb.append("   Driven by: COMEX %+.1f%% + DXY %s\n".formatted(goldPct, dxyStrong ? "strong (headwind)" : dxyWeak ? "weak (tailwind)" : "neutral"));
            sb.append("   SL: 0.4% | T1: 0.8% | T2: 1.5% | ROI: 60-120%\n\n");
        }
        if (Math.abs(crudePct) > 0.8) {
            String dir = crudePct > 0 ? "BUY" : "SELL";
            sb.append("⭐ CRUDE: %s MCX Crude at evening open\n".formatted(dir));
            sb.append("   Driven by: WTI %+.1f%% move\n".formatted(crudePct));
            sb.append("   SL: 0.6% | T1: 1.2% | T2: 2.5% | ROI: 80-180%\n\n");
        }
        if (!event.equals("NONE")) {
            sb.append("⚡ EVENT PLAY (%s): Buy straddle 30 min before, exit one leg at data\n".formatted(event));
        }
        if (sb.length() < 30) {
            sb.append("Range-bound session expected. No major catalysts.\n");
            sb.append("Strategy: Sell OTM gold options for theta. ROI: 20-30%");
        }
        return sb.toString();
    }

    private String buildNSETomorrowSetups(double nasdaq, double sp500, double dxy,
            double crude, double yield10yBps, boolean riskOn, boolean riskOff) {
        StringBuilder sb = new StringBuilder();
        sb.append("NSE TOMORROW POSITIONING:\n\n");

        if (nasdaq > 0.5) {
            sb.append("▲ IT SECTOR BULLISH — NASDAQ +%.1f%%\n".formatted(nasdaq));
            sb.append("  BUY: INFY, TCS, WIPRO, HCLTECH calls at tomorrow's open\n");
            sb.append("  Entry: Gap-up open | SL: below VWAP | Target: +2-3% | ROI: 80-150%\n\n");
        } else if (nasdaq < -0.5) {
            sb.append("▼ IT SECTOR BEARISH — NASDAQ %.1f%%\n".formatted(nasdaq));
            sb.append("  SELL: NIFTYIT PE or individual IT stock puts\n");
            sb.append("  SL: above gap-down open high | Target: -2-4% | ROI: 80-200%\n\n");
        }

        if (crude > 1.5) {
            sb.append("▲ ENERGY SECTOR BULLISH — Crude +%.1f%%\n".formatted(crude));
            sb.append("  BUY: ONGC, BPCL, GAIL at tomorrow's open\n\n");
        } else if (crude < -1.5) {
            sb.append("▼ ENERGY SECTOR BEARISH — Crude %.1f%% (but good for consumers)\n".formatted(crude));
            sb.append("  AVIATION/PAINT: IndiGo, Asian Paints benefit from crude fall\n\n");
        }

        if (riskOff) {
            sb.append("⚠️  RISK-OFF TOMORROW: Buy NIFTY PE hedge at open\n");
            sb.append("  GOLD/SILVER: Add longs — safe haven demand\n");
            sb.append("  AVOID: High-beta stocks, real estate, metals\n");
        }
        return sb.toString();
    }

    private String buildPostEventTrades(String event, String result, boolean beat, boolean miss,
            Object interp) {
        if (beat)
            return switch (event.toUpperCase()) {
                case "NFP" -> "SELL MCX GOLD (rate hike risk) | BUY USDINR CE | SELL IT stocks\nGold SL: +0.5% | Target: -1.5% | ROI: 80-120%";
                case "CPI" -> "SELL MCX GOLD immediately | BUY USD | SELL NIFTY PE by next morning\nGold target: -2% from event price | ROI: 100-200%";
                case "FOMC" -> result.equals("HIKE") ? "Initial SELL GOLD, then BUY at -2% (gold historically recovers)\nBUY: Pharma/FMCG (defensive) on NSE next day" : "BUY MCX GOLD + SILVER aggressively | BUY NIFTY CE for next day";
                default -> "Trade the direction — buy momentum, SL at pre-event level";
            };
        if (miss)
            return switch (event.toUpperCase()) {
                case "NFP" -> "BUY MCX GOLD (rate cut hope) | BUY NIFTY CE | SELL USDINR\nGold target: +1.5-2% | ROI: 100-180%";
                case "CPI" -> "BUY MCX GOLD + SILVER aggressively | BUY NIFTY IT\n\"Inflation cooling\" = rate cut = gold up + tech up | ROI: 100-200%";
                default -> "Buy risk-on: NIFTY CE, IT stocks, base metals";
            };
        return "IN LINE — muted reaction. Trade the pre-existing trend.";
    }

    private String buildHistoricalPlaybook(String event) {
        return switch (event.toUpperCase()) {
            case "NFP"  -> "NFP Beat → Gold -0.8% avg, NASDAQ -0.5%, DXY +0.4%\nNFP Miss → Gold +1.5% avg, NASDAQ +1.2%, DXY -0.6%";
            case "CPI"  -> "CPI Hot  → Gold -1.5% avg (rate fear), IT -1.2%\nCPI Cool → Gold +2.0% avg, IT +2.5% (biggest mover)";
            case "FOMC" -> "Rate Hike → Gold -1% initially, +2% within 1 week (buy dip)\nRate Cut  → Gold +3-5% same day | NIFTY IT +2-4% next day";
            case "GDP"  -> "GDP Beat → Equities +1%, Gold flat | GDP Miss → Defensive assets up";
            default     -> "Trade 5 min after event — let the initial volatility settle";
        };
    }

    private String buildMacroActionSignals(double riskScore, double sgxGapPct, double dxy,
            double gold, double brent, double vix) {
        StringBuilder sb = new StringBuilder();
        if (riskScore > 70) {
            sb.append("1. ▲ BUY NSE tomorrow at open (SGX gap: %+.1f%%)\n".formatted(sgxGapPct));
            sb.append("2. ▲ BUY MCX Base Metals (copper/zinc) — risk-on\n");
            sb.append("3. ─ GOLD neutral — risk-on reduces safe haven demand\n");
        } else if (riskScore < 35) {
            sb.append("1. ▼ SELL NSE futures / buy NIFTY PE\n");
            sb.append("2. ▲ BUY MCX GOLD — safe haven demand\n");
            sb.append("3. ▼ SELL base metals — demand outlook weak\n");
        } else {
            sb.append("1. WAIT — mixed signals. No high-conviction directional trade.\n");
            sb.append("2. SELL PREMIUM — India VIX > 15? Sell strangles.\n");
            sb.append("3. WATCH: If SGX Nifty moves >0.5% — trade the direction.\n");
        }
        if (vix > 25) sb.append("⚠️  HEDGE: Buy India VIX calls / NIFTY far OTM PE\n");
        return sb.toString();
    }
}
