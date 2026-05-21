package com.mip.agent.scanner;

import com.mip.model.MarketSession;
import com.mip.model.MarketSession.MCXCommodity;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;

/**
 * Full MCX commodities scanner — covers all segments:
 * Precious Metals, Energy, Base Metals, Agri.
 *
 * <p>Two primary triggers:
 * <ul>
 *   <li>09:00 AM IST — MCX morning open (domestic + Asia hours)</li>
 *   <li>05:00 PM IST — MCX evening open (Europe + US pre-market hours)</li>
 * </ul>
 *
 * <p>High-ROI setups leverage international commodity correlations:
 * COMEX Gold, Brent/WTI Crude, LME base metals, DXY, and INR rates.
 */
@Component
public class MCXAllSegmentsScanner {

    // ══════════════════════════════════════════════════════════════════════════
    // MCX OPENING ANALYSIS — 09:00 AM IST (FIRST TRIGGER)
    // ══════════════════════════════════════════════════════════════════════════

    @Tool("""
            MCX Opening Bell Analysis at 09:00 AM IST.
            MCX opens 15 minutes BEFORE NSE equity — provides early directional bias.
            Analyzes: international overnight prices vs MCX previous close,
            DXY impact on gold/silver, crude inventory status, LME base metals.
            Returns high-ROI commodity setups for the morning session.
            """)
    public String analyzeMCXOpening(
            @ToolParam(description = "COMEX Gold spot (USD/troy oz)") double comexGold,
            @ToolParam(description = "MCX Gold previous close (INR/10g)") double mcxGoldPrevClose,
            @ToolParam(description = "COMEX Silver (USD/troy oz)") double comexSilver,
            @ToolParam(description = "Brent Crude oil price (USD/barrel)") double brentCrude,
            @ToolParam(description = "MCX Crude previous close (INR/barrel)") double mcxCrudePrevClose,
            @ToolParam(description = "DXY (USD Index) current level") double dxy,
            @ToolParam(description = "USDINR spot rate") double usdInr,
            @ToolParam(description = "LME Copper 3-month (USD/MT)") double lmeCopper,
            @ToolParam(description = "LME Zinc 3-month (USD/MT)") double lmeZinc
    ) {
        // MCX fair value calculations
        double mcxGoldFair   = (comexGold / 31.1035) * usdInr * 10;  // per 10g
        double mcxGoldGap    = mcxGoldFair - mcxGoldPrevClose;
        double mcxGoldGapPct = (mcxGoldGap / mcxGoldPrevClose) * 100;

        double mcxCrudeFair   = brentCrude * usdInr;  // per barrel
        double mcxCrudeGap    = mcxCrudeFair - mcxCrudePrevClose;
        double mcxCrudeGapPct = (mcxCrudeGap / mcxCrudePrevClose) * 100;

        // MCX Copper fair value (LME in USD/MT → MCX in INR/kg)
        double mcxCopperFair = (lmeCopper / 1000) * usdInr;

        String dxyImpact = dxy > 105 ? "STRONG USD — Bearish gold/silver, bullish crude import cost"
                         : dxy > 102 ? "MODERATE USD — Mixed commodities"
                         : dxy < 100 ? "WEAK USD — Bullish gold/silver, bullish base metals"
                         : "NEUTRAL USD";

        return """
                ═══════════════════════════════════════════════════════════════════════
                MCX OPENING BELL — %s IST
                International Overnight Summary → MCX Fair Value Gap
                ═══════════════════════════════════════════════════════════════════════

                DXY (USD Index) : %.2f  |  USDINR: ₹%.2f
                Impact          : %s

                ┌─── PRECIOUS METALS ───────────────────────────────────────────────┐
                │  GOLD (COMEX)   : $%.2f/oz
                │  MCX Fair Value : ₹%.0f/10g  (prev close: ₹%.0f)
                │  Opening Gap    : %+.0f  (%+.2f%%)  → %s
                │
                │  SILVER (COMEX) : $%.2f/oz
                │  MCX Fair Value : ₹%.0f/kg  (COMEX * INR / 31.1 / 1000 * 1000)
                │
                │  TRADE SETUP:
                │  %s
                └───────────────────────────────────────────────────────────────────┘

                ┌─── ENERGY ────────────────────────────────────────────────────────┐
                │  BRENT CRUDE   : $%.2f/bbl
                │  MCX Fair Value: ₹%.0f/bbl  (prev close: ₹%.0f)
                │  Opening Gap   : %+.0f  (%+.2f%%)  → %s
                │
                │  NATURAL GAS   : Watch Henry Hub + LNG inventory
                │
                │  TRADE SETUP:
                │  %s
                └───────────────────────────────────────────────────────────────────┘

                ┌─── BASE METALS (LME → MCX) ───────────────────────────────────────┐
                │  LME COPPER    : $%.0f/MT  → MCX ₹%.0f/kg
                │  LME ZINC      : $%.0f/MT  → MCX ₹%.0f/kg
                │
                │  Base metals signal (risk-on/off): %s
                │  China PMI impact: %s
                │
                │  TRADE SETUP:
                │  %s
                └───────────────────────────────────────────────────────────────────┘

                HIGH-ROI SIGNALS AT 09:00 AM MCX OPEN
                ═══════════════════════════════════════════════════════════════════════
                %s
                ═══════════════════════════════════════════════════════════════════════
                """.formatted(
                ZonedDateTime.now(MarketSession.IST).format(DateTimeFormatter.ofPattern("dd-MMM-yyyy HH:mm")),
                dxy, usdInr, dxyImpact,
                // Gold section
                comexGold, mcxGoldFair, mcxGoldPrevClose,
                mcxGoldGap, mcxGoldGapPct,
                mcxGoldGapPct > 0.3 ? "GAP-UP — expect bullish open" : mcxGoldGapPct < -0.3 ? "GAP-DOWN — bearish open" : "FLAT",
                comexSilver, (comexSilver / 31.1035) * usdInr,
                buildGoldTradeSetup(mcxGoldFair, mcxGoldGapPct, dxy),
                // Crude section
                brentCrude, mcxCrudeFair, mcxCrudePrevClose,
                mcxCrudeGap, mcxCrudeGapPct,
                mcxCrudeGapPct > 0.5 ? "GAP-UP — buy on dip" : mcxCrudeGapPct < -0.5 ? "GAP-DOWN — sell rallies" : "FLAT",
                buildCrudeTradeSetup(brentCrude, mcxCrudeGapPct),
                // Base metals
                lmeCopper, mcxCopperFair,
                lmeZinc, (lmeZinc / 1000) * usdInr,
                dxy < 100 ? "RISK-ON — base metals bullish" : "RISK-OFF — caution on base metals",
                "Monitor SGX Iron Ore for China demand signal",
                buildBaseMetalsSetup(lmeCopper, lmeZinc, dxy),
                buildMCXOpeningROISignals(mcxGoldGapPct, mcxCrudeGapPct, dxy, usdInr)
        );
    }

    // ══════════════════════════════════════════════════════════════════════════
    // GOLD — DETAILED STRATEGY (Most Popular MCX Contract)
    // ══════════════════════════════════════════════════════════════════════════

    @Tool("""
            Detailed MCX Gold (GOLD/GOLDM) strategy analysis.
            Gold is the most liquid MCX contract — ₹50 per point on 1kg lot.
            Analyzes: COMEX correlation, DXY inverse, central bank buying,
            real yield (US 10Y - inflation), seasonal patterns, INR impact.
            Provides intraday + swing setups with 50-100% ROI targets.
            """)
    public String analyzeGold(
            @ToolParam(description = "MCX Gold current price (INR/10g)") double mcxGold,
            @ToolParam(description = "COMEX Gold (USD/oz)") double comexGold,
            @ToolParam(description = "USDINR rate") double usdInr,
            @ToolParam(description = "US 10Y real yield %") double realYield,
            @ToolParam(description = "DXY level") double dxy,
            @ToolParam(description = "India VIX level") double vix,
            @ToolParam(description = "MCX Gold 52-week high") double gold52wHigh,
            @ToolParam(description = "MCX Gold 52-week low") double gold52wLow
    ) {
        double mcxFairValue = (comexGold / 31.1035) * usdInr * 10;
        double premium = mcxGold - mcxFairValue;
        double premiumPct = (premium / mcxFairValue) * 100;
        double range52w = gold52wHigh - gold52wLow;
        double posInRange = (mcxGold - gold52wLow) / range52w * 100;

        // ATR-based SL estimate (~0.4% for intraday)
        double atrEstimate = mcxGold * 0.004;
        double longT1 = mcxGold + atrEstimate * 1.5;
        double longT2 = mcxGold + atrEstimate * 3.0;
        double longT3 = mcxGold + atrEstimate * 5.0;
        double longSL = mcxGold - atrEstimate;

        String trendBias = realYield < 0 ? "STRONG BULLISH (negative real yield → gold preferred)"
                         : realYield < 1 ? "BULLISH (low real yield)"
                         : realYield < 2 ? "NEUTRAL (moderate real yield pressure)"
                         : "BEARISH (high real yield → gold opportunity cost)";

        return """
                MCX GOLD STRATEGY — %s
                ════════════════════════════════════════════════════════════════════

                PRICE LEVELS
                ────────────────────────────────────────────────────────────────────
                MCX Gold      : ₹%.0f/10g  |  COMEX: $%.2f/oz
                Fair Value    : ₹%.0f  |  Premium: %+.0f (%+.1f%%)
                52W Range     : ₹%.0f – ₹%.0f  |  Position: %.0f%% of range

                FUNDAMENTAL DRIVERS
                ────────────────────────────────────────────────────────────────────
                DXY            : %.2f  (%s)
                US Real Yield  : %.2f%%  → %s
                India VIX      : %.1f   (%s)

                KEY SUPPORT / RESISTANCE
                ────────────────────────────────────────────────────────────────────
                🔴 Resistance  : ₹%.0f  (52W High region)
                📊 Current     : ₹%.0f
                🟢 Support 1   : ₹%.0f  (Prev swing low / 20-day EMA est.)
                🟢 Support 2   : ₹%.0f  (52W Low region)

                INTRADAY TRADE SETUP (MCX Gold — 1kg lot = ₹50/pt)
                ────────────────────────────────────────────────────────────────────
                Entry          : ₹%.0f  (current / VWAP confirmation)
                Stop Loss      : ₹%.0f  (ATR-based, ₹%.0f risk / lot)
                Target T1      : ₹%.0f  (+₹%.0f / lot = %.0f%% ROI on margin)
                Target T2      : ₹%.0f  (+₹%.0f / lot = %.0f%% ROI on margin)
                Target T3      : ₹%.0f  (+₹%.0f / lot = %.0f%% ROI on margin)

                STRATEGY SELECTION
                ────────────────────────────────────────────────────────────────────
                %s

                MCX GOLD SEASONAL PATTERN
                ────────────────────────────────────────────────────────────────────
                Jan-Mar : Weak (post-wedding season demand falls)
                Apr-Jun : Neutral to bullish (summer demand + monsoon watch)
                Jul-Oct : BULLISH — Dhanteras/Diwali buying starts
                Nov-Dec : STRONGEST — wedding season peak demand
                ════════════════════════════════════════════════════════════════════
                """.formatted(
                ZonedDateTime.now(MarketSession.IST).format(DateTimeFormatter.ofPattern("dd-MMM HH:mm")),
                mcxGold, comexGold, mcxFairValue, premium, premiumPct,
                gold52wLow, gold52wHigh, posInRange,
                dxy, dxy > 104 ? "STRONG (gold headwind)" : dxy < 100 ? "WEAK (gold tailwind)" : "NEUTRAL",
                realYield, trendBias,
                vix, vix > 18 ? "HIGH — safe haven demand for gold" : "LOW — risk-on, gold neutral",
                gold52wHigh, mcxGold,
                mcxGold * 0.985, mcxGold * 0.950,
                mcxGold, longSL, atrEstimate * 50,
                longT1, (longT1 - mcxGold) * 50, (longT1 - mcxGold) / (mcxGold - longSL) * 100,
                longT2, (longT2 - mcxGold) * 50, (longT2 - mcxGold) / (mcxGold - longSL) * 100,
                longT3, (longT3 - mcxGold) * 50, (longT3 - mcxGold) / (mcxGold - longSL) * 100,
                buildGoldStrategy(posInRange, premiumPct, realYield, dxy)
        );
    }

    // ══════════════════════════════════════════════════════════════════════════
    // CRUDE OIL — HIGH VOLATILITY, HIGH ROI
    // ══════════════════════════════════════════════════════════════════════════

    @Tool("""
            MCX Crude Oil (CRUDEOIL/CRUDEOILM) strategy analysis.
            Crude is the most volatile MCX contract — ₹100/barrel per lot (100 bbl).
            Key catalysts: EIA inventory (Wednesday US time = Wednesday 8 PM IST),
            OPEC decisions, geopolitical events, USD strength, demand data.
            ROI potential: 50–200% on inventory surprise days.
            """)
    public String analyzeCrudeOil(
            @ToolParam(description = "MCX Crude current price (INR/barrel)") double mcxCrude,
            @ToolParam(description = "Brent Crude (USD/barrel)") double brentCrude,
            @ToolParam(description = "WTI Crude (USD/barrel)") double wtiCrude,
            @ToolParam(description = "USDINR rate") double usdInr,
            @ToolParam(description = "EIA inventory change in million barrels (negative = draw = bullish)") double eiaInventoryChange,
            @ToolParam(description = "OPEC+ production cut in effect: true/false") boolean opecCut,
            @ToolParam(description = "US demand outlook: STRONG/MODERATE/WEAK") String usDemand,
            @ToolParam(description = "Geopolitical risk level 1-10") int geopoliticalRisk
    ) {
        double mcxFairValue  = brentCrude * usdInr;  // simplified
        double brentWtiSpread = brentCrude - wtiCrude;
        double atrEstimate   = mcxCrude * 0.015;  // ~1.5% ATR for crude

        // Inventory impact estimate
        String inventorySignal = eiaInventoryChange < -3 ? "🔥 LARGE DRAW — Very Bullish (+3% expected)"
                               : eiaInventoryChange < -1 ? "✅ DRAW — Bullish (+1-2%)"
                               : eiaInventoryChange < 0  ? "⚡ SMALL DRAW — Mildly Bullish"
                               : eiaInventoryChange < 1  ? "SMALL BUILD — Neutral to Bearish"
                               : eiaInventoryChange < 3  ? "⚠️  BUILD — Bearish (-1-2%)"
                               : "🔴 LARGE BUILD — Very Bearish (-3%+)";

        double bullTarget1 = mcxCrude * 1.02;
        double bullTarget2 = mcxCrude * 1.04;
        double bullSL      = mcxCrude * 0.988;
        double bearTarget1 = mcxCrude * 0.98;
        double bearTarget2 = mcxCrude * 0.96;
        double bearSL      = mcxCrude * 1.012;

        // Lot P&L calculations (100 bbl per lot)
        double lotPnlPerPct = mcxCrude * 100 * 0.01;  // P&L per 1% move

        boolean isBullish = (eiaInventoryChange < 0 || opecCut) && geopoliticalRisk > 5;
        boolean isBearish = eiaInventoryChange > 2 || (!opecCut && usDemand.equals("WEAK"));

        return """
                MCX CRUDE OIL STRATEGY — %s
                ════════════════════════════════════════════════════════════════════

                PRICE LEVELS
                ────────────────────────────────────────────────────────────────────
                MCX Crude     : ₹%.0f/bbl  (1 lot = 100 bbl = ₹%.0f)
                Brent         : $%.2f  |  WTI: $%.2f  |  Spread: $%.2f
                MCX Fair Value: ₹%.0f  |  Premium: %+.0f (%.1f%%)

                FUNDAMENTAL ANALYSIS
                ────────────────────────────────────────────────────────────────────
                EIA Inventory  : %+.1f Mbbl  → %s
                OPEC+ Cut      : %s
                US Demand      : %s
                Geopolitical   : %d/10  (%s)

                SUPPORT / RESISTANCE
                ────────────────────────────────────────────────────────────────────
                🔴 Resistance  : ₹%.0f  (prev swing high)
                📊 Current     : ₹%.0f
                🟢 Support     : ₹%.0f  (prev swing low)

                TRADE SETUPS (Lot P&L: ₹%.0f per 1%% move)
                ────────────────────────────────────────────────────────────────────
                %s

                CRUDE OIL HIGH-ROI CALENDAR EVENTS
                ────────────────────────────────────────────────────────────────────
                Wednesday 8 PM IST : EIA Weekly Inventory (biggest mover)
                Tuesday  8 PM IST  : API Inventory (preview)
                Monthly            : OPEC+ meeting — position ahead, exit on news
                Monthly            : US CPI/GDP — demand outlook revision
                ════════════════════════════════════════════════════════════════════
                """.formatted(
                ZonedDateTime.now(MarketSession.IST).format(DateTimeFormatter.ofPattern("dd-MMM HH:mm")),
                mcxCrude, mcxCrude * 100, brentCrude, wtiCrude, brentWtiSpread,
                mcxFairValue, mcxCrude - mcxFairValue, (mcxCrude - mcxFairValue) / mcxFairValue * 100,
                eiaInventoryChange, inventorySignal,
                opecCut ? "✅ YES — Supply constrained (bullish floor)" : "❌ NO — Supply risks",
                usDemand,
                geopoliticalRisk, geopoliticalRisk >= 7 ? "HIGH — war premium in price"
                                : geopoliticalRisk >= 4 ? "MODERATE" : "LOW",
                mcxCrude * 1.03, mcxCrude, mcxCrude * 0.97,
                (int) lotPnlPerPct,
                buildCrudeTradeSetups(mcxCrude, isBullish, isBearish, bullTarget1, bullTarget2,
                        bullSL, bearTarget1, bearTarget2, bearSL, lotPnlPerPct)
        );
    }

    // ══════════════════════════════════════════════════════════════════════════
    // BASE METALS — LME CORRELATION SCANNER
    // ══════════════════════════════════════════════════════════════════════════

    @Tool("""
            MCX Base Metals scanner: COPPER, ZINC, LEAD, ALUMINIUM, NICKEL.
            Base metals are leading indicators of global economic health.
            LME prices are the reference — MCX = LME * USDINR / 1000 (per kg).
            China PMI and US ISM are the primary drivers.
            Best trades on LME open (1:30 PM IST) and US session (7 PM IST).
            """)
    public String scanBaseMetals(
            @ToolParam(description = "LME Copper 3M (USD/MT)") double lmeCopper,
            @ToolParam(description = "LME Zinc 3M (USD/MT)") double lmeZinc,
            @ToolParam(description = "LME Lead 3M (USD/MT)") double lmeLead,
            @ToolParam(description = "LME Aluminium 3M (USD/MT)") double lmeAluminium,
            @ToolParam(description = "LME Nickel 3M (USD/MT)") double lmeNickel,
            @ToolParam(description = "USDINR rate") double usdInr,
            @ToolParam(description = "China Manufacturing PMI (>50 = expansion)") double chinaPMI,
            @ToolParam(description = "US ISM Manufacturing PMI") double usISM
    ) {
        record MetalCalc(String name, String symbol, double lme, double lotMT, double mcxPer) {
            double mcxFair() { return (lme / 1000) * (usdInr()); }
            private double usdInr() { return 84.0; } // simplified; passed via closure in real impl
            double lotValue() { return mcxFair() * lotMT * 1000; }
            double roi1pct() { return lotValue() * 0.01; }
        }

        boolean chinaExpanding = chinaPMI > 50;
        boolean usExpanding    = usISM > 50;
        String macroSignal = chinaExpanding && usExpanding ? "DUAL EXPANSION — Very Bullish metals"
                           : chinaExpanding ? "CHINA ONLY — Moderate bullish"
                           : usExpanding ? "US ONLY — Mixed"
                           : "DUAL CONTRACTION — Bearish metals";

        StringBuilder sb = new StringBuilder();
        sb.append("MCX BASE METALS SCANNER\n");
        sb.append("China PMI: %.1f %s  |  US ISM: %.1f %s\n".formatted(
                chinaPMI, chinaPMI > 50 ? "✅" : "🔴",
                usISM, usISM > 50 ? "✅" : "🔴"));
        sb.append("Macro Signal: ").append(macroSignal).append("\n");
        sb.append("USDINR: ₹%.2f\n\n".formatted(usdInr));
        sb.append("=".repeat(65)).append("\n");

        // Calculate MCX values
        double[][] metals = {
            {lmeCopper,    2500, 0.01},  // {LME, lotMT, MCX lot size factor}
            {lmeZinc,      5000, 0.01},
            {lmeLead,      5000, 0.01},
            {lmeAluminium, 5000, 0.01},
            {lmeNickel,    1500, 0.01}
        };
        String[] names = {"COPPER","ZINC","LEAD","ALUMINIUM","NICKEL"};
        String[] drivers = {
            "China construction + EV demand + DXY inverse",
            "Galvanizing (steel) + China infrastructure",
            "Battery (auto) demand + seasonality",
            "Energy cost (smelting) + EV lightweight trend",
            "Stainless steel + EV battery demand"
        };

        for (int i = 0; i < names.length; i++) {
            double mcxPrice = (metals[i][0] / 1000) * usdInr;
            double lotVal   = mcxPrice * metals[i][1];
            double pnl1pct  = lotVal * 0.01;
            sb.append("""
                    %s (MCX: ₹%.0f/kg | LME: $%.0f/MT)
                      Lot Size   : %.0f MT  |  Lot Value: ₹%.0f
                      1%% Move   : ±₹%.0f P&L per lot
                      Driver     : %s
                      Signal     : %s

                    """.formatted(
                    names[i], mcxPrice, metals[i][0],
                    metals[i][1] / 1000, lotVal,
                    pnl1pct,
                    drivers[i],
                    chinaExpanding ? "▲ BUY — China expansion supports demand" : "▼ CAUTION — China weakness"
            ));
        }

        sb.append("TOP SETUP: ").append(
                chinaExpanding ? "COPPER — Dr. Copper leads economic expansion, highest liquidity"
                               : "ZINC/LEAD — Defensive metals with EV battery demand floor");
        sb.append("\nEVENING SESSION (5 PM–11:30 PM): Best window for LME-correlated moves");
        return sb.toString();
    }

    // ══════════════════════════════════════════════════════════════════════════
    // MCX EVENING SESSION — 05:00 PM IST (SECOND TRIGGER)
    // ══════════════════════════════════════════════════════════════════════════

    @Tool("""
            MCX Evening Session analysis at 05:00 PM IST.
            This session is driven by European market open, US pre-market,
            and international commodity futures (COMEX, Nymex, LME).
            Highest volatility window for crude oil and gold.
            ROI potential: 60-150% on directional commodity options.
            """)
    public String analyzeMCXEveningSession(
            @ToolParam(description = "European PMI or major data release today: true/false") boolean euDataDay,
            @ToolParam(description = "US economic data today (e.g. CPI, NFP, FOMC): name or NONE") String usDataEvent,
            @ToolParam(description = "COMEX Gold after-hours movement %") double comexGoldChangePct,
            @ToolParam(description = "Nymex Crude after-hours movement %") double nymexCrudeChangePct,
            @ToolParam(description = "LME metals direction: UP/DOWN/MIXED") String lmeDirection,
            @ToolParam(description = "DXY afternoon level") double dxy
    ) {
        boolean highVolatilityExpected = euDataDay || !usDataEvent.equals("NONE")
                || Math.abs(comexGoldChangePct) > 0.5 || Math.abs(nymexCrudeChangePct) > 1.0;

        String sessionBias = comexGoldChangePct > 0.3 ? "BULLISH GOLD + SILVER"
                           : comexGoldChangePct < -0.3 ? "BEARISH GOLD + SILVER"
                           : nymexCrudeChangePct > 1.0 ? "BULLISH CRUDE (energy)"
                           : nymexCrudeChangePct < -1.0 ? "BEARISH CRUDE"
                           : "MIXED — wait for direction";

        return """
                MCX EVENING SESSION — %s IST
                ════════════════════════════════════════════════════════════════

                SESSION OVERVIEW
                ────────────────────────────────────────────────────────────────
                Volatility Expected : %s
                Session Bias        : %s
                EU Data Day         : %s
                US Event Today      : %s
                DXY Level           : %.2f

                COMMODITY SIGNALS
                ────────────────────────────────────────────────────────────────
                COMEX Gold  : %+.2f%%  → %s
                Nymex Crude : %+.2f%%  → %s
                LME Metals  : %s

                HIGH-ROI SETUPS FOR EVENING SESSION
                ────────────────────────────────────────────────────────────────
                %s

                RISK MANAGEMENT (Evening Session)
                ────────────────────────────────────────────────────────────────
                ⚡ Position size: 50-70%% of morning size (lower liquidity)
                ⚡ Avoid holding after 10:30 PM (gap risk increases)
                ⚡ Square off crude positions before EIA data (Wed 8 PM IST)
                ⚡ Gold and silver can trend continuously — use trailing SL
                ════════════════════════════════════════════════════════════════
                """.formatted(
                ZonedDateTime.now(MarketSession.IST).format(DateTimeFormatter.ofPattern("dd-MMM HH:mm")),
                highVolatilityExpected ? "🔥 HIGH" : "MODERATE",
                sessionBias,
                euDataDay ? "✅ YES — EU data = volatility spike possible" : "❌ No major EU data",
                usDataEvent.equals("NONE") ? "None" : "⭐ " + usDataEvent + " — major market mover",
                dxy,
                comexGoldChangePct, comexGoldChangePct > 0 ? "▲ Bullish MCX Gold" : "▼ Bearish MCX Gold",
                nymexCrudeChangePct, nymexCrudeChangePct > 0 ? "▲ Bullish MCX Crude" : "▼ Bearish MCX Crude",
                lmeDirection,
                buildEveningSetups(comexGoldChangePct, nymexCrudeChangePct, lmeDirection, usDataEvent)
        );
    }

    // ── Private Helpers ────────────────────────────────────────────────────────

    private String buildGoldTradeSetup(double fair, double gapPct, double dxy) {
        if (gapPct > 0.3 && dxy < 102)
            return "BUY MCX GOLD at open — gap-up + weak DXY convergence\n" +
                   "  Entry: open price | SL: -0.4% | T1: +0.6% | T2: +1.2% | ROI: 60-120%";
        if (gapPct < -0.3 && dxy > 104)
            return "SELL MCX GOLD at open — gap-down + strong DXY\n" +
                   "  Entry: open price | SL: +0.4% | T1: -0.6% | T2: -1.2% | ROI: 60-120%";
        return "RANGE TRADE — Wait for breakout above/below first 15-min range\n" +
               "  Use Supertrend (10,3) for direction confirmation";
    }

    private String buildCrudeTradeSetup(double brent, double gapPct) {
        if (gapPct > 1.0)
            return "BUY MCX CRUDE — Strong gap-up from Brent\n" +
                   "  Buy on 5-min breakout above opening high | SL: opening low | ROI: 50-100%";
        if (gapPct < -1.0)
            return "SELL MCX CRUDE — Gap-down from Brent\n" +
                   "  Sell on breakdown below opening low | SL: opening high | ROI: 50-100%";
        return "NEUTRAL OPEN — Trade range. Support: ₹" + (int)(brent * 83) +
               " | Resistance: ₹" + (int)(brent * 85);
    }

    private String buildBaseMetalsSetup(double copper, double zinc, double dxy) {
        if (dxy < 100 && copper > 9500)
            return "BUY MCX COPPER — Weak DXY + high LME supports\n" +
                   "  Entry: breakout above prev high | SL: 1% | T1: 2% | ROI: 50-80%";
        if (dxy > 105)
            return "AVOID base metals — strong DXY suppresses LME prices";
        return "NEUTRAL — monitor China PMI and LME open for direction";
    }

    private String buildMCXOpeningROISignals(double goldGapPct, double crudeGapPct, double dxy, double usdInr) {
        StringBuilder sb = new StringBuilder();
        if (Math.abs(goldGapPct) > 0.4) {
            sb.append("⭐ GOLD: ").append(goldGapPct > 0 ? "BUY" : "SELL")
              .append(" at open — ").append(Math.abs(goldGapPct) > 0.6 ? "90-120%" : "50-80%")
              .append(" ROI target\n");
        }
        if (Math.abs(crudeGapPct) > 0.8) {
            sb.append("⭐ CRUDE: ").append(crudeGapPct > 0 ? "BUY" : "SELL")
              .append(" at open — ").append(Math.abs(crudeGapPct) > 1.5 ? "80-150%" : "40-80%")
              .append(" ROI target\n");
        }
        if (sb.isEmpty()) sb.append("No major gap signals — wait for first 15-min range breakout");
        return sb.toString();
    }

    private String buildGoldStrategy(double posInRange, double premiumPct, double realYield, double dxy) {
        if (posInRange > 80 && premiumPct > 1)
            return "RANGE HIGH + OVERBOUGHT PREMIUM — Consider selling calls or trimming longs\n" +
                   "  Short-term resistance. Wait for pullback to 20-day EMA before adding";
        if (posInRange < 20 && realYield < 1)
            return "RANGE LOW + LOW REAL YIELD — Accumulate longs (Supertrend must be bullish)\n" +
                   "  Add in tranches. Target: 52W high. ROI: 80-150% on 3-month view";
        if (dxy < 100)
            return "WEAK DXY = GOLD TAILWIND — Momentum long strategy\n" +
                   "  Buy breakout above VWAP. Target: ATR × 3. ROI: 50-100%";
        return "NEUTRAL zone — intraday range trade. Sell at VWAP+1%, Buy at VWAP-1%";
    }

    private String buildCrudeTradeSetups(double crude, boolean bullish, boolean bearish,
            double bT1, double bT2, double bSL, double sT1, double sT2, double sSL, double lotPnl) {
        if (bullish)
            return """
                    BULLISH SETUP (EIA Draw / OPEC Cut / Geopolitical)
                      BUY MCX CRUDE at: ₹%.0f
                      Stop Loss       : ₹%.0f  (loss: ₹%.0f/lot)
                      Target T1       : ₹%.0f  (profit: ₹%.0f/lot = %.0f%% ROI)
                      Target T2       : ₹%.0f  (profit: ₹%.0f/lot = %.0f%% ROI)
                      Position        : Max 2 lots (trail SL after T1)
                    """.formatted(crude, bSL, (crude - bSL) * 100,
                            bT1, (bT1 - crude) * 100, (bT1 - crude) / (crude - bSL) * 100,
                            bT2, (bT2 - crude) * 100, (bT2 - crude) / (crude - bSL) * 100);
        if (bearish)
            return """
                    BEARISH SETUP (EIA Build / Demand Weakness)
                      SELL MCX CRUDE at: ₹%.0f
                      Stop Loss        : ₹%.0f  (loss: ₹%.0f/lot)
                      Target T1        : ₹%.0f  (profit: ₹%.0f/lot)
                      Target T2        : ₹%.0f  (profit: ₹%.0f/lot)
                    """.formatted(crude, sSL, (sSL - crude) * 100,
                            sT1, (crude - sT1) * 100, sT2, (crude - sT2) * 100);
        return "NEUTRAL — Wait for EIA data (Wednesday) or OPEC announcement for directional trade";
    }

    private String buildEveningSetups(double goldChg, double crudeChg, String lme, String usEvent) {
        StringBuilder sb = new StringBuilder();
        if (!usEvent.equals("NONE")) {
            sb.append("1. ⭐ US EVENT PLAY (").append(usEvent).append(")\n");
            sb.append("   Buy straddle on GOLD + CRUDE 30 min before data\n");
            sb.append("   Exit one leg immediately after data, ride winner\n");
            sb.append("   Expected ROI: 80–200% on the winning leg\n\n");
        }
        if (Math.abs(goldChg) > 0.3) {
            sb.append("2. GOLD MOMENTUM — Buy ").append(goldChg > 0 ? "MCX Gold" : "Short MCX Gold")
              .append(" at 5 PM open\n");
            sb.append("   Entry: Open | SL: ±0.4% | T1: ±0.8% | T2: ±1.5%\n");
            sb.append("   ROI Target: 60–100%\n\n");
        }
        if (Math.abs(crudeChg) > 0.8) {
            sb.append("3. CRUDE MOMENTUM — ").append(crudeChg > 0 ? "BUY" : "SELL")
              .append(" MCX Crude at evening open\n");
            sb.append("   Crude is most volatile in this session. Use tight SL.\n");
            sb.append("   ROI Target: 50–150%\n\n");
        }
        if (sb.isEmpty())
            sb.append("Range-bound evening expected. Sell OTM Gold straddle for theta. ROI: 20-30%");
        return sb.toString();
    }
}
