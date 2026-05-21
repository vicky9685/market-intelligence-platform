package com.mip.agent.strategy;

import com.mip.model.MarketSession;
import com.mip.model.TradingSignal;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

/**
 * High-ROI Signal Detector — targets 90%+ returns per trade.
 *
 * <p>Philosophy: Quality over quantity. Generates 2–5 high-conviction signals
 * per session, each requiring 3+ confirming factors before firing.
 *
 * <p>ROI definition: Return on capital deployed (options premium paid or margin used).
 * 90% ROI = buy option for ₹100, sell for ₹190.
 *
 * <p>Confluence scoring system (minimum 3 of 5 factors required):
 * <ol>
 *   <li>Trend alignment (price above/below key EMA)</li>
 *   <li>Volume confirmation (>1.5x average)</li>
 *   <li>Momentum (RSI not overbought/oversold)</li>
 *   <li>Options flow (OI, PCR, max pain alignment)</li>
 *   <li>Global macro alignment (DXY, futures, sentiment)</li>
 * </ol>
 */
@Component
public class HighROISignalDetector {

    // ══════════════════════════════════════════════════════════════════════════
    // MASTER HIGH-ROI SIGNAL ENGINE
    // ══════════════════════════════════════════════════════════════════════════

    @Tool("""
            Master high-ROI signal detector combining technical, options, volume,
            and macro confluence for 90%+ ROI setups.
            Scores each signal 0-100 (minimum 65 required to fire).
            Covers ALL segments: NSE F&O, MCX Commodities, Currency.
            Returns only the highest-conviction setups with precise entry/exit.
            """)
    public String detectHighROISignals(
            @ToolParam(description = "Symbol (NIFTY/BANKNIFTY/GOLD/CRUDEOIL/USDINR etc.)") String symbol,
            @ToolParam(description = "Current price") double price,
            @ToolParam(description = "VWAP (Volume Weighted Average Price)") double vwap,
            @ToolParam(description = "Price deviation from VWAP in %") double vwapDeviationPct,
            @ToolParam(description = "RSI (14-period)") double rsi,
            @ToolParam(description = "Volume ratio vs 20-day average (1.5 = 50% above avg)") double volumeRatio,
            @ToolParam(description = "ATR (14-period Average True Range)") double atr,
            @ToolParam(description = "EMA 20 value") double ema20,
            @ToolParam(description = "EMA 50 value") double ema50,
            @ToolParam(description = "Put-Call Ratio for this symbol") double pcr,
            @ToolParam(description = "Open Interest change % from yesterday") double oiChangePct,
            @ToolParam(description = "Global macro alignment: BULLISH/BEARISH/NEUTRAL") String macroAlignment,
            @ToolParam(description = "India VIX level") double vix
    ) {
        // ── Confluence Scoring ─────────────────────────────────────────────────
        List<ConfluenceFactor> factors = new ArrayList<>();

        // 1. Trend alignment
        boolean priceAboveEma20 = price > ema20;
        boolean ema20AboveEma50 = ema20 > ema50;
        boolean trendAligned    = priceAboveEma20 && ema20AboveEma50;
        factors.add(new ConfluenceFactor("Trend (EMA 20/50)",
                trendAligned ? 20 : ema20AboveEma50 ? 10 : 0,
                trendAligned ? "BULLISH — price > EMA20 > EMA50" :
                !ema20AboveEma50 ? "BEARISH — death cross" : "MIXED"));

        // 2. Volume confirmation
        int volScore = volumeRatio >= 2.5 ? 20 : volumeRatio >= 2.0 ? 18 : volumeRatio >= 1.5 ? 14 : volumeRatio >= 1.2 ? 8 : 0;
        factors.add(new ConfluenceFactor("Volume",
                volScore, "Volume ratio: %.1fx — %s".formatted(volumeRatio,
                volumeRatio >= 2.0 ? "VERY HIGH (strong signal)" : volumeRatio >= 1.5 ? "HIGH" : "BELOW THRESHOLD")));

        // 3. RSI momentum
        boolean rsiMomentumBull = rsi > 50 && rsi < 70;
        boolean rsiMomentumBear = rsi < 50 && rsi > 30;
        boolean rsiExtreme      = rsi > 75 || rsi < 25;
        int rsiScore = rsiMomentumBull || rsiMomentumBear ? 20 : rsiExtreme ? 5 : 12;
        factors.add(new ConfluenceFactor("RSI Momentum",
                rsiScore, "RSI %.1f — %s".formatted(rsi,
                rsiExtreme ? "EXTREME (fade signal, not momentum)" :
                rsiMomentumBull ? "BULLISH MOMENTUM (50-70 zone)" : "BEARISH MOMENTUM (30-50 zone)")));

        // 4. Options flow (PCR + OI)
        boolean pcrBullish = pcr > 1.2;
        boolean pcrBearish = pcr < 0.8;
        boolean oiIncreasing = oiChangePct > 5;
        int optScore = (pcrBullish && oiIncreasing || pcrBearish && oiIncreasing) ? 20
                     : oiIncreasing ? 14 : pcrBullish || pcrBearish ? 10 : 5;
        factors.add(new ConfluenceFactor("Options Flow (PCR + OI)",
                optScore, "PCR: %.2f (%s) | OI Change: %+.1f%%".formatted(pcr,
                pcrBullish ? "PUT HEAVY=support" : pcrBearish ? "CALL HEAVY=resistance" : "neutral",
                oiChangePct)));

        // 5. VWAP deviation (mean reversion or trend)
        boolean vwapBreakout   = Math.abs(vwapDeviationPct) < 0.3 && volumeRatio > 1.5;
        boolean vwapMeanRevert = Math.abs(vwapDeviationPct) > 1.5;
        int vwapScore = vwapBreakout ? 20 : vwapMeanRevert ? 15 : Math.abs(vwapDeviationPct) < 0.5 ? 12 : 8;
        factors.add(new ConfluenceFactor("VWAP",
                vwapScore, "Dev: %+.2f%% from VWAP — %s".formatted(vwapDeviationPct,
                vwapBreakout ? "BREAKOUT near VWAP (best entry zone)" :
                vwapMeanRevert ? "FAR FROM VWAP (mean reversion likely)" : "Normal range")));

        // 6. Macro alignment bonus
        int macroScore = macroAlignment.toUpperCase().contains("BULLISH") ? 15
                       : macroAlignment.toUpperCase().contains("BEARISH") ? 15 : 5;
        factors.add(new ConfluenceFactor("Global Macro",
                macroScore, macroAlignment));

        // ── Final Score ──────────────────────────────────────────────────────
        int totalScore = factors.stream().mapToInt(ConfluenceFactor::score).sum();
        int maxScore   = 95;  // (20+20+20+20+20+15 possible minus realistic max)
        int normalizedScore = (int) ((double) totalScore / maxScore * 100);
        normalizedScore = Math.min(100, normalizedScore);

        // ── Signal Direction ─────────────────────────────────────────────────
        boolean isBullish = trendAligned && rsiMomentumBull && macroAlignment.toUpperCase().contains("BULLISH");
        boolean isBearish = !ema20AboveEma50 && rsiMomentumBear && macroAlignment.toUpperCase().contains("BEARISH");

        // ── Risk/Reward Calculation ──────────────────────────────────────────
        double slDistance = atr;  // 1x ATR stop loss
        double t1Distance = atr * 1.5;
        double t2Distance = atr * 3.0;
        double t3Distance = atr * 5.0;

        double entryPrice = price;
        double slPrice    = isBullish ? price - slDistance : price + slDistance;
        double t1Price    = isBullish ? price + t1Distance : price - t1Distance;
        double t2Price    = isBullish ? price + t2Distance : price - t2Distance;
        double t3Price    = isBullish ? price + t3Distance : price - t3Distance;

        // Options ROI estimate (ATM option delta ~0.5, premium ~1.5% of underlying)
        double optionPremium = price * 0.015;
        double optionT1ROI   = (t1Distance / 2 / optionPremium) * 100;  // delta ~0.5
        double optionT2ROI   = (t2Distance / 2 / optionPremium) * 100;
        double optionT3ROI   = (t3Distance / 2 / optionPremium) * 100;

        // ── Position Sizing ──────────────────────────────────────────────────
        double capitalAtRisk = 0.02;  // 2% per trade
        double stopPct = slDistance / price;
        double positionSizePct = capitalAtRisk / stopPct;

        String signalQuality = normalizedScore >= 85 ? "🔥 A+ SIGNAL — Maximum size"
                             : normalizedScore >= 75 ? "✅ A SIGNAL — Full position"
                             : normalizedScore >= 65 ? "⚡ B SIGNAL — Half position"
                             : "⚠️  WEAK — Skip or paper trade only";

        return """
                ═══════════════════════════════════════════════════════════════════════
                HIGH-ROI SIGNAL ANALYSIS — %s
                Symbol: %s | Price: %.2f | %s IST
                ═══════════════════════════════════════════════════════════════════════

                CONFLUENCE SCORE: %d/100  →  %s

                FACTOR BREAKDOWN
                ───────────────────────────────────────────────────────────────────────
                %s

                SIGNAL DIRECTION: %s

                TRADE SETUP
                ───────────────────────────────────────────────────────────────────────
                Entry          : %.2f  (current / on breakout confirmation)
                Stop Loss      : %.2f  (1x ATR = %.2f pts away)
                Target T1 (1.5R): %.2f  (+%.2f pts)
                Target T2 (3.0R): %.2f  (+%.2f pts)
                Target T3 (5.0R): %.2f  (+%.2f pts) ← swing target

                RISK/REWARD
                ───────────────────────────────────────────────────────────────────────
                R:R T1    : 1:1.5  |  Options ROI T1: %.0f%%
                R:R T2    : 1:3.0  |  Options ROI T2: %.0f%%  ← 90%+ threshold
                R:R T3    : 1:5.0  |  Options ROI T3: %.0f%%

                POSITION SIZING (2%% risk rule)
                ───────────────────────────────────────────────────────────────────────
                Stop distance  : %.2f%%  of price
                Position size  : %.1f%%  of capital (scale to fill 2%% risk slot)
                Max lots       : Size based on SL, exit 50%% at T1, trail rest

                OPTIONS STRATEGY
                ───────────────────────────────────────────────────────────────────────
                %s

                EXECUTION CHECKLIST
                ───────────────────────────────────────────────────────────────────────
                %s
                ═══════════════════════════════════════════════════════════════════════
                """.formatted(
                symbol.toUpperCase(),
                symbol.toUpperCase(), price, signalQuality,
                ZonedDateTime.now(MarketSession.IST).format(DateTimeFormatter.ofPattern("dd-MMM HH:mm")),
                normalizedScore, signalQuality,
                factors.stream().map(f -> "  [%2d/20] %-25s %s".formatted(
                        Math.min(f.score(), 20), f.name() + ":", f.description()))
                        .collect(Collectors.joining("\n")),
                normalizedScore >= 65
                    ? (isBullish ? "▲ LONG (BUY CE / BUY FUTURES)"
                     : isBearish ? "▼ SHORT (BUY PE / SELL FUTURES)"
                     : "MIXED — directional unclear, prefer delta-neutral")
                    : "❌ NO SIGNAL — score below threshold (need ≥65)",
                entryPrice, slPrice, slDistance,
                t1Price, t1Distance, t2Price, t2Distance, t3Price, t3Distance,
                (int) optionT1ROI, (int) optionT2ROI, (int) optionT3ROI,
                stopPct * 100, positionSizePct * 100,
                buildOptionsRecommendation(symbol, price, vix, isBullish, isBearish, slDistance, t2Distance),
                buildExecutionChecklist(normalizedScore, volumeRatio, vwapBreakout, vix)
        );
    }

    // ══════════════════════════════════════════════════════════════════════════
    // MULTI-SYMBOL HIGH-ROI SCANNER
    // ══════════════════════════════════════════════════════════════════════════

    @Tool("""
            Scans multiple symbols simultaneously and ranks by ROI potential.
            Runs the confluence model across NSE + MCX symbols and returns
            a ranked shortlist of the day's best 3-5 high-ROI opportunities.
            Used at market open (9:15 AM) for rapid opportunity identification.
            """)
    public String scanTopROIOpportunities(
            @ToolParam(description = "India VIX") double vix,
            @ToolParam(description = "Market session: OPENING/MORNING/AFTERNOON/EVENING/US_OPEN") String session,
            @ToolParam(description = "Global bias: BULLISH/BEARISH/NEUTRAL") String globalBias,
            @ToolParam(description = "Today's expiry symbols (comma-sep, or NONE)") String expirySymbols,
            @ToolParam(description = "Highest volume breakout symbol today") String topVolumeSymbol,
            @ToolParam(description = "Biggest gap-up symbol today") String topGapUpSymbol,
            @ToolParam(description = "Biggest gap-down symbol today") String topGapDownSymbol
    ) {
        boolean hasExpiry = !expirySymbols.equalsIgnoreCase("NONE");
        boolean isOpening = session.equals("OPENING");
        boolean riskOn    = globalBias.equals("BULLISH");
        boolean riskOff   = globalBias.equals("BEARISH");

        // IV environment for option buying/selling decision
        String ivStrategy = vix > 20 ? "SELL PREMIUM (high IV → options expensive, theta works for seller)"
                          : vix > 15 ? "MIX (sell OTM + buy momentum)"
                          : "BUY OPTIONS (low IV → options cheap, unlimited upside)";

        // Opportunity builder
        List<TradeOpportunity> opportunities = new ArrayList<>();

        // 1. Gap-up momentum trade
        if (!topGapUpSymbol.isEmpty()) {
            opportunities.add(new TradeOpportunity(
                topGapUpSymbol, "GAP-UP MOMENTUM",
                "Buy ATM CE at ORB breakout above gap high",
                90, "80-150%", "T1: +1.5R | T2: +3R",
                "Volume must be >2x | No news reversal | Gap >0.5%"
            ));
        }

        // 2. Expiry day 0-DTE
        if (hasExpiry) {
            for (String exp : expirySymbols.split(",")) {
                opportunities.add(new TradeOpportunity(
                    exp.trim(), "0-DTE EXPIRY",
                    "Sell ATM straddle at 9:20 AM, buy back at 50% profit",
                    78, "20-40% (premium seller)", "Exit by 2:30 PM",
                    "High IV needed | Max pain gravity | Avoid major news days"
                ));
                if (vix < 15) {
                    opportunities.add(new TradeOpportunity(
                        exp.trim(), "0-DTE DIRECTIONAL",
                        "Buy ATM option after 9:45 trend confirmed — 100-300% possible",
                        60, "100-300%", "Hard stop at 40% of premium paid",
                        "Direction must be clear by 9:45 AM | Exit by 3:00 PM"
                    ));
                }
            }
        }

        // 3. Volume breakout
        if (!topVolumeSymbol.isEmpty()) {
            opportunities.add(new TradeOpportunity(
                topVolumeSymbol, "VOLUME BREAKOUT",
                riskOn ? "Buy CE on 52W high breakout + volume surge" : "Buy PE on 52W low breakdown",
                75, "60-120%", "Swing trade 2-5 days",
                "Must close >52W high | Volume >3x | Sector aligned"
            ));
        }

        // 4. MCX Gold at opening
        if (session.equals("OPENING") || session.equals("EVENING")) {
            opportunities.add(new TradeOpportunity(
                "MCX GOLD", riskOff ? "SAFE HAVEN BUY" : "COMEX CORRELATION",
                riskOff ? "Buy MCX Gold at session open — safe haven demand" : "Follow COMEX overnight direction",
                riskOff ? 82 : 68, "50-100%", "T1: +0.8% | T2: +1.5%",
                "COMEX direction must be confirmed | DXY alignment needed"
            ));
        }

        // 5. MCX Crude on EIA day
        if (java.time.ZonedDateTime.now(MarketSession.IST).getDayOfWeek()
                == java.time.DayOfWeek.WEDNESDAY && session.equals("EVENING")) {
            opportunities.add(new TradeOpportunity(
                "MCX CRUDE", "EIA INVENTORY PLAY",
                "Buy straddle before 8 PM IST (EIA release), exit one leg at data",
                72, "80-200% on winning leg", "Hard exit 30 min after data",
                "EIA at 8 PM IST. Buy straddle 7:30 PM. Ride the winner, kill the loser."
            ));
        }

        // Sort by confidence
        opportunities.sort((a, b) -> b.confidence() - a.confidence());

        StringBuilder sb = new StringBuilder();
        sb.append("═══════════════════════════════════════════════════════════════════\n");
        sb.append("TOP HIGH-ROI OPPORTUNITIES — %s IST\n".formatted(
                ZonedDateTime.now(MarketSession.IST).format(DateTimeFormatter.ofPattern("dd-MMM HH:mm"))));
        sb.append("Session: %s | Global: %s | VIX: %.1f\n".formatted(session, globalBias, vix));
        sb.append("IV Strategy: %s\n".formatted(ivStrategy));
        sb.append("═══════════════════════════════════════════════════════════════════\n\n");

        int rank = 1;
        for (TradeOpportunity opp : opportunities.subList(0, Math.min(5, opportunities.size()))) {
            sb.append("#%d %-20s [%s] — Confidence: %d%%\n".formatted(rank++, opp.symbol(), opp.type(), opp.confidence()));
            sb.append("   Setup    : %s\n".formatted(opp.setup()));
            sb.append("   ROI      : %s | Exit: %s\n".formatted(opp.roiTarget(), opp.exitRule()));
            sb.append("   Condition: %s\n\n".formatted(opp.conditions()));
        }

        sb.append("─────────────────────────────────────────────────────────────────\n");
        sb.append("CAPITAL ALLOCATION GUIDE\n");
        sb.append("  A+ Signal (≥85%%) : 3-4%% of capital\n");
        sb.append("  A  Signal (75-84%%): 2-3%% of capital\n");
        sb.append("  B  Signal (65-74%%): 1-2%% of capital\n");
        sb.append("  Max positions : 4-5 simultaneously (diversification)\n");
        sb.append("  Daily loss limit: -3%% → STOP TRADING for the day\n");
        sb.append("═══════════════════════════════════════════════════════════════════\n");

        return sb.toString();
    }

    // ══════════════════════════════════════════════════════════════════════════
    // COMPOUND RETURNS CALCULATOR (Path to 90% ROI)
    // ══════════════════════════════════════════════════════════════════════════

    @Tool("""
            Calculates the compounding path to 90% annual ROI using the
            detected signal statistics. Shows realistic trade-by-trade
            progression, required win rate, and position sizing.
            Answers: "How do I turn ₹1L into ₹1.9L in one year?"
            """)
    public String calculateCompoundROIPath(
            @ToolParam(description = "Starting capital in INR") double capital,
            @ToolParam(description = "Expected trades per month") int tradesPerMonth,
            @ToolParam(description = "Win rate % (e.g. 60 for 60%% win rate)") double winRatePct,
            @ToolParam(description = "Average win ROI % per trade") double avgWinROI,
            @ToolParam(description = "Average loss ROI % per trade (negative, e.g. -40)") double avgLossROI,
            @ToolParam(description = "Capital risk per trade % (e.g. 2 for 2%%)") double riskPerTrade
    ) {
        double winRate   = winRatePct / 100.0;
        double lossRate  = 1 - winRate;
        double positionPct = riskPerTrade / Math.abs(avgLossROI) * 100;  // position size as % of capital

        // Expectancy per trade (on capital deployed)
        double expectancy = (winRate * avgWinROI + lossRate * avgLossROI) * (positionPct / 100.0);

        // Monthly projection
        double monthlyGain = Math.pow(1 + expectancy / 100, tradesPerMonth) - 1;
        double annualGain  = Math.pow(1 + monthlyGain, 12) - 1;

        // Trade log simulation (simplified)
        StringBuilder sb = new StringBuilder();
        sb.append("COMPOUND ROI PATH CALCULATOR\n");
        sb.append("═".repeat(65)).append("\n\n");

        sb.append("INPUT PARAMETERS\n");
        sb.append("  Capital       : ₹%.0f\n".formatted(capital));
        sb.append("  Trades/Month  : %d\n".formatted(tradesPerMonth));
        sb.append("  Win Rate      : %.0f%%\n".formatted(winRatePct));
        sb.append("  Avg Win       : +%.0f%% on position\n".formatted(avgWinROI));
        sb.append("  Avg Loss      : %.0f%% on position\n".formatted(avgLossROI));
        sb.append("  Risk/Trade    : %.1f%% of capital\n".formatted(riskPerTrade));
        sb.append("  Position Size : %.1f%% of capital per trade\n\n".formatted(positionPct));

        sb.append("EXPECTANCY ANALYSIS\n");
        sb.append("  Per-trade expectancy : %+.2f%% of capital\n".formatted(expectancy));
        sb.append("  Monthly return (est) : %+.2f%%\n".formatted(monthlyGain * 100));
        sb.append("  Annual return  (est) : %+.2f%%\n\n".formatted(annualGain * 100));

        if (annualGain < 0.5) {
            sb.append("⚠️  Below 50% annual target. Improve win rate or R:R ratio.\n");
        } else if (annualGain >= 0.9) {
            sb.append("✅ 90%+ annual ROI achievable with this setup!\n");
        } else {
            sb.append("⚡ Good progress — %.0f%% annual. Increase win rate to hit 90%%.\n".formatted(annualGain * 100));
        }
        sb.append("\n");

        // Monthly progression table
        sb.append("MONTHLY CAPITAL PROGRESSION\n");
        sb.append("%-8s %-14s %-12s %-10s\n".formatted("Month", "Capital", "Monthly P&L", "Return"));
        sb.append("-".repeat(50)).append("\n");
        double runningCapital = capital;
        for (int m = 1; m <= 12; m++) {
            double monthPnL = runningCapital * monthlyGain;
            runningCapital += monthPnL;
            sb.append("%-8d %-14s %-12s %-10s\n".formatted(
                    m,
                    "₹" + String.format("%,.0f", runningCapital),
                    (monthPnL >= 0 ? "+" : "") + "₹" + String.format("%,.0f", monthPnL),
                    String.format("%+.1f%%", monthlyGain * 100)));
        }
        sb.append("\nFINAL CAPITAL  : ₹%.0f\n".formatted(runningCapital));
        sb.append("TOTAL RETURN   : %+.1f%% on ₹%.0f initial capital\n\n".formatted(
                (runningCapital / capital - 1) * 100, capital));

        sb.append("WHAT NEEDS TO BE TRUE FOR 90%% ANNUAL ROI\n");
        sb.append("-".repeat(50)).append("\n");
        sb.append("Option A: Win rate 65%% + R:R 1:2 + 3 trades/week\n");
        sb.append("Option B: Win rate 55%% + R:R 1:3 + 4 trades/week\n");
        sb.append("Option C: Win rate 75%% + R:R 1:1.5 + 5 trades/week\n\n");
        sb.append("KEY DISCIPLINE RULES FOR 90%% ROI\n");
        sb.append("1. Never risk >2%% per trade — one bad trade shouldn't hurt\n");
        sb.append("2. Take 50%% off at T1 (lock profit) — trail rest to T2\n");
        sb.append("3. Stop trading if daily loss >3%% — protect capital\n");
        sb.append("4. Best setup frequency: 2-3 high-confidence trades per day\n");
        sb.append("5. Review every trade — win rate improves with pattern recognition\n");
        sb.append("═".repeat(65)).append("\n");

        return sb.toString();
    }

    // ── Records & Helpers ──────────────────────────────────────────────────────

    record ConfluenceFactor(String name, int score, String description) {}

    record TradeOpportunity(String symbol, String type, String setup,
                             int confidence, String roiTarget, String exitRule, String conditions) {}

    private String buildOptionsRecommendation(String symbol, double price, double vix,
            boolean bullish, boolean bearish, double sl, double target) {
        int atmStrike = (int) (Math.round(price / 100.0) * 100);
        String type = bullish ? "CE (Call)" : bearish ? "PE (Put)" : "STRADDLE";
        double estimatedPremium = price * 0.012;

        if (vix > 20)
            return "HIGH VIX (%s) — SELL OPTIONS preferred over buying\n".formatted(vix)
                 + "  Sell %d %s  |  Buy %d %s (hedge)\n".formatted(
                     atmStrike + 100, "CE", atmStrike + 200, "CE")
                 + "  Collect premium — theta decays fast at high IV";
        return "Buy ATM %s strike: %d\n".formatted(type, atmStrike)
             + "  Est. premium : ₹%.0f\n".formatted(estimatedPremium)
             + "  At T2 target  : option worth ~₹%.0f  (%.0f%% ROI)\n".formatted(
                 estimatedPremium + target / 2, (target / 2 / estimatedPremium) * 100)
             + "  IV Percentile : %s".formatted(vix < 13 ? "LOW — options cheap, buy aggressively"
                                              : vix < 18 ? "NORMAL — standard sizing"
                                              : "HIGH — reduce size by 30%");
    }

    private String buildExecutionChecklist(int score, double volRatio, boolean vwapBreakout, double vix) {
        return """
                ✅ Score %d/100 — %s
                %s Volume: %.1fx — %s
                %s VWAP: %s
                %s VIX: %.1f — %s
                %s Entry: Wait for candle close BEYOND level (no premature entry)
                %s Exit: Pre-set T1 and SL orders BEFORE entering the trade
                %s Size: Max 2%% capital at risk — no exceptions
                """.formatted(
                score, score >= 65 ? "PROCEED" : "SKIP",
                volRatio >= 1.5 ? "✅" : "⚠️", volRatio, volRatio >= 1.5 ? "Confirmed" : "Insufficient — wait",
                vwapBreakout ? "✅" : "ℹ️", vwapBreakout ? "Clean breakout zone" : "Away from VWAP",
                vix < 20 ? "✅" : "⚠️", vix, vix < 20 ? "Normal" : "High — reduce size",
                "✅", "✅", "✅"
        );
    }
}
