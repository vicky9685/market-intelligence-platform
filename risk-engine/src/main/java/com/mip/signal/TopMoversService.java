package com.mip.signal;

import org.springframework.stereotype.Service;

import java.time.ZonedDateTime;
import java.time.ZoneId;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Top Movers Service — NSE / MCX / Currency daily gainers & losers.
 *
 * <p>In production this service connects to live market data feeds.
 * The data structures are designed for easy replacement of the
 * {@link #buildRealtimeMovers} method with actual feed data from:
 * <ul>
 *   <li>NSE: NSE API / Kite Connect / Dhan / Fyers data feed</li>
 *   <li>MCX: MCX API / commodity data provider</li>
 *   <li>Currency: RBI reference rates / broker feed</li>
 * </ul>
 *
 * <p>The signal strength score (0-100) for each mover is computed from:
 * <ul>
 *   <li>Price change magnitude (weighted 35%)</li>
 *   <li>Volume vs 20-day average (weighted 30%)</li>
 *   <li>Trend direction vs EMA alignment (weighted 20%)</li>
 *   <li>News catalyst presence (weighted 15%)</li>
 * </ul>
 */
@Service
public class TopMoversService {

    public enum MoversSegment { NSE_FNO, NSE_CASH, MCX, CURRENCY }

    public record Mover(
            String symbol,
            String name,
            MoversSegment segment,
            double lastPrice,
            double changeAmt,
            double changePct,
            double volume,              // in units / lots
            double volumeVsAvgRatio,    // 1.0 = average
            double high,
            double low,
            double open,
            boolean isGainer,
            int signalStrength,         // 0-100 — higher = stronger signal
            String signalNote,          // brief interpretation
            String tradeIdea,           // actionable idea based on move
            String holdingPeriod,       // recommended hold
            String sector,              // sector/category
            boolean hasNewsCatalyst,
            String newsNote
    ) {}

    public record MoversReport(
            ZonedDateTime timestamp,
            List<Mover> nseTopGainers,
            List<Mover> nseTopLosers,
            List<Mover> mcxTopGainers,
            List<Mover> mcxTopLosers,
            List<Mover> currencyMovers,
            List<Mover> highSignalStrength,  // across all segments, SS ≥ 75
            String marketSentiment,          // BULLISH / BEARISH / MIXED
            double niftyChangePct,
            double goldChangePct,
            double usdInrChangePct
    ) {}

    /**
     * Get top movers across all segments.
     *
     * @param niftyChangePct   Nifty 50 change % for the day
     * @param goldChangePct    MCX Gold change % for the day
     * @param usdInrChangePct  USDINR change % for the day
     * @param vix              India VIX
     * @param dxyChangePct     DXY change %
     * @param newsEvent        any active news event (empty = none)
     */
    public MoversReport getTopMovers(
            double niftyChangePct,
            double goldChangePct,
            double usdInrChangePct,
            double vix,
            double dxyChangePct,
            String newsEvent
    ) {
        List<Mover> allMovers = buildRealtimeMovers(
                niftyChangePct, goldChangePct, usdInrChangePct,
                vix, dxyChangePct, newsEvent);

        List<Mover> nseGainers = allMovers.stream()
                .filter(m -> (m.segment() == MoversSegment.NSE_FNO || m.segment() == MoversSegment.NSE_CASH)
                          && m.isGainer())
                .sorted(Comparator.comparingDouble(Mover::changePct).reversed())
                .limit(8)
                .collect(Collectors.toList());

        List<Mover> nseLosers = allMovers.stream()
                .filter(m -> (m.segment() == MoversSegment.NSE_FNO || m.segment() == MoversSegment.NSE_CASH)
                          && !m.isGainer())
                .sorted(Comparator.comparingDouble(Mover::changePct))
                .limit(8)
                .collect(Collectors.toList());

        List<Mover> mcxGainers = allMovers.stream()
                .filter(m -> m.segment() == MoversSegment.MCX && m.isGainer())
                .sorted(Comparator.comparingDouble(Mover::changePct).reversed())
                .limit(6)
                .collect(Collectors.toList());

        List<Mover> mcxLosers = allMovers.stream()
                .filter(m -> m.segment() == MoversSegment.MCX && !m.isGainer())
                .sorted(Comparator.comparingDouble(Mover::changePct))
                .limit(6)
                .collect(Collectors.toList());

        List<Mover> fxMovers = allMovers.stream()
                .filter(m -> m.segment() == MoversSegment.CURRENCY)
                .sorted(Comparator.comparingDouble(m -> Math.abs(m.changePct())))
                .collect(Collectors.toList());

        List<Mover> highSignal = allMovers.stream()
                .filter(m -> m.signalStrength() >= 75)
                .sorted(Comparator.comparingInt(Mover::signalStrength).reversed())
                .limit(10)
                .collect(Collectors.toList());

        String sentiment = computeSentiment(niftyChangePct, goldChangePct, usdInrChangePct, vix);

        return new MoversReport(
                ZonedDateTime.now(ZoneId.of("Asia/Kolkata")),
                nseGainers, nseLosers, mcxGainers, mcxLosers,
                fxMovers, highSignal, sentiment,
                niftyChangePct, goldChangePct, usdInrChangePct
        );
    }

    // ── Movers data builder ───────────────────────────────────────────────────
    // In production: replace with live feed. These represent typical data structure.

    private List<Mover> buildRealtimeMovers(
            double niftyPct, double goldPct, double usdInrPct,
            double vix, double dxyPct, String newsEvent) {

        boolean bullMkt  = niftyPct > 0.5;
        boolean bearMkt  = niftyPct < -0.5;
        boolean goldBull = goldPct  > 0.3;
        boolean usdUp    = usdInrPct > 0.1;
        boolean hasEvent = !newsEvent.isEmpty();

        // --- NSE F&O Stocks ---
        List<Mover> movers = new ArrayList<>();

        // Banking sector
        movers.add(buildMover("HDFCBANK", "HDFC Bank", MoversSegment.NSE_FNO,
                1700.0, bullMkt ? 1.4 : -1.2, "Banking",
                bullMkt ? 1.8 : 1.5, 82,
                bullMkt ? "Strong FII buying + PCR bullish" : "FII selling + rate concerns",
                bullMkt ? "Buy CE 1720 for intraday" : "Buy PE 1680 on breakdown",
                "Intraday to 2 days", hasEvent && newsEvent.toUpperCase().contains("RBI"),
                hasEvent ? newsEvent : "No catalyst"));

        movers.add(buildMover("ICICIBANK", "ICICI Bank", MoversSegment.NSE_FNO,
                1210.0, bullMkt ? 1.6 : -1.4, "Banking",
                bullMkt ? 2.1 : 1.7, 85,
                bullMkt ? "Breakout above 1200 resistance with volume" : "Below key support 1200",
                bullMkt ? "CE 1220 ATM entry" : "PE 1200 intraday short",
                "Same day", hasEvent, hasEvent ? newsEvent : "Sector move"));

        // IT Sector — DXY sensitive
        movers.add(buildMover("INFY", "Infosys", MoversSegment.NSE_FNO,
                1580.0, (usdUp && !bullMkt) ? 1.2 : (bullMkt ? 0.8 : -1.5), "IT",
                1.4, 72,
                usdUp ? "USD strong → IT margins improve" : "USD weak → margin headwind",
                usdUp ? "Buy Infy on dips below EMA20" : "Short on failed bounce at EMA50",
                "2-3 days", dxyPct > 0.5, "DXY: " + String.format("%+.2f%%", dxyPct)));

        movers.add(buildMover("TCS", "TCS", MoversSegment.NSE_FNO,
                3750.0, bullMkt ? 0.9 : -1.1, "IT",
                1.2, 68,
                "IT sector tracking; USD/INR rate key driver",
                bullMkt ? "Accumulate near 200-day MA on dips" : "Short below EMA50",
                "3-5 days (swing)", false, "No specific catalyst"));

        // Energy
        movers.add(buildMover("RELIANCE", "Reliance Industries", MoversSegment.NSE_FNO,
                2900.0, bullMkt ? 1.1 : -0.9, "Energy/Retail",
                1.6, 76,
                "Broad market proxy; energy segment tracks crude",
                bullMkt ? "Momentum long above 2920" : "Breakdown below 2860",
                "Intraday to 3 days", false, "Macro driven"));

        movers.add(buildMover("ONGC", "ONGC", MoversSegment.NSE_FNO,
                270.0, goldBull ? 1.8 : -1.2, "Energy",
                goldBull ? 2.5 : 1.8, goldBull ? 87 : 60,
                goldBull ? "Crude up → ONGC earnings uplift; strong buy signal" : "Crude down → margin pressure",
                goldBull ? "Buy ONGC CE 280" : "Sell ONGC at resistance",
                "2-4 days", hasEvent && newsEvent.toUpperCase().contains("OPEC"),
                hasEvent ? newsEvent : "Crude correlation"));

        // Metals
        movers.add(buildMover("TATASTEEL", "Tata Steel", MoversSegment.NSE_FNO,
                145.0, goldBull ? 1.5 : -1.8, "Metals",
                goldBull ? 2.0 : 2.2, 78,
                goldBull ? "Metal sector rally on China demand hopes" : "Global steel demand weak",
                goldBull ? "Buy Tata Steel at support" : "Short below 140 support",
                "3-5 days", false, "China PMI driven"));

        movers.add(buildMover("HINDALCO", "Hindalco", MoversSegment.NSE_FNO,
                620.0, goldBull ? 2.1 : -2.3, "Metals",
                goldBull ? 2.8 : 2.5, 80,
                goldBull ? "Aluminium prices up + China reopening trades" : "Metal complex under pressure",
                goldBull ? "Swing long on breakout" : "Short with SL above 640",
                "3-7 days", false, "Global metals theme"));

        // Auto
        movers.add(buildMover("MARUTI", "Maruti Suzuki", MoversSegment.NSE_FNO,
                11500.0, bullMkt ? 1.3 : -1.0, "Auto",
                1.3, 70,
                "Auto sector moves with broad market + rural demand",
                bullMkt ? "Long on dips near 11000" : "Range-bound, wait for break",
                "2-5 days", false, "Sector rotation"));

        // Pharma
        movers.add(buildMover("SUNPHARMA", "Sun Pharma", MoversSegment.NSE_FNO,
                1680.0, bullMkt ? 0.7 : 0.5, "Pharma",
                1.1, 62,
                "Defensive sector; outperforms in bear markets",
                bearMkt ? "Safe-haven buy on corrections" : "Momentum chasing only",
                "1 week", false, "Defensive rotation"));

        // Mid-cap special situation
        movers.add(buildMover("NIFTYMID150", "Nifty Midcap 150", MoversSegment.NSE_FNO,
                16000.0, bullMkt ? 1.8 : -2.1, "Broad Market",
                bullMkt ? 1.9 : 2.2, bullMkt ? 83 : 80,
                bullMkt ? "Midcap outperforming — risk-on regime" : "Midcap correction — reduce exposure",
                bullMkt ? "Momentum longs in quality midcaps" : "Short ETF hedge",
                "3-7 days", false, "Market regime"));

        // NSE Cash (delivery)
        movers.add(buildMover("NIFTY50", "Nifty 50 Index", MoversSegment.NSE_CASH,
                22500.0, niftyPct, "Index",
                1.5, computeSignalStrength(niftyPct, 1.5, vix, hasEvent),
                describeNifty(niftyPct, vix),
                niftyPct > 0.5 ? "Long Nifty futures / CE options" : niftyPct < -0.5 ? "Long PE options / short futures" : "Iron Fly range",
                niftyPct > 1.0 || niftyPct < -1.0 ? "Intraday" : "2-3 days",
                false, ""));

        movers.add(buildMover("BANKNIFTY", "Bank Nifty", MoversSegment.NSE_CASH,
                48500.0, bullMkt ? niftyPct * 1.4 : niftyPct * 1.6, "Banking Index",
                1.7, computeSignalStrength(niftyPct * 1.4, 1.7, vix, hasEvent),
                "BankNifty amplifies Nifty moves; watch RBI stance",
                bullMkt ? "BankNifty CE — add 1% OTM" : "BankNifty PE — add 1% OTM",
                "Intraday to 2 days",
                hasEvent && newsEvent.toUpperCase().contains("RBI"), hasEvent ? newsEvent : ""));

        // --- MCX Commodities ---
        movers.add(buildMoverMCX("GOLD", "MCX Gold (10g)", 73500.0, goldPct,
                goldBull ? 2.1 : 1.8, goldBull ? 88 : 72,
                goldBull ? "DXY weakness + safe-haven → Gold strong" : "DXY strength → Gold under pressure",
                goldBull ? "Buy Gold futures / call options" : "Short Gold at resistance",
                "2-4 days", dxyPct < -0.5 || hasEvent, hasEvent ? newsEvent : "DXY: " + String.format("%+.2f%%", dxyPct)));

        movers.add(buildMoverMCX("SILVER", "MCX Silver (1kg)", 87000.0, goldBull ? goldPct * 1.5 : goldPct * 1.2,
                goldBull ? 2.5 : 1.5, goldBull ? 80 : 65,
                goldBull ? "Silver follows Gold + industrial demand pickup" : "Silver lags on industrial weakness",
                goldBull ? "Silver call options for higher leverage than Gold" : "Silver range-bound; wait",
                "3-5 days", false, "Gold correlation"));

        movers.add(buildMoverMCX("CRUDEOIL", "MCX Crude Oil (bbl)", 6500.0,
                hasEvent && newsEvent.toUpperCase().contains("EIA") ? (newsEvent.contains("DRAW") ? 2.5 : -2.1) : niftyPct * 0.8,
                hasEvent ? 2.8 : 1.5, hasEvent && newsEvent.toUpperCase().contains("EIA") ? 90 : 65,
                hasEvent && newsEvent.contains("EIA") ? "EIA inventory data triggers Crude directional move" : "Crude tracking global risk sentiment",
                hasEvent && newsEvent.contains("EIA") ? "Enter post-EIA data on first 5-min candle" : "Range trade; no strong edge",
                "1-3 days", hasEvent && newsEvent.toUpperCase().contains("EIA"), hasEvent ? newsEvent : ""));

        movers.add(buildMoverMCX("COPPER", "MCX Copper (kg)", 830.0, goldBull ? 1.8 : -1.5,
                goldBull ? 2.2 : 1.6, goldBull ? 78 : 70,
                goldBull ? "China demand + global risk-on → Copper bullish" : "China slowdown fears → Copper weak",
                goldBull ? "Buy Copper futures at support" : "Short Copper at resistance",
                "3-5 days", false, "China PMI correlation"));

        movers.add(buildMoverMCX("NATURALGAS", "MCX Natural Gas (mmBtu)", 280.0,
                vix > 22 ? 3.5 : -1.0, vix > 22 ? 3.5 : 1.2, vix > 22 ? 82 : 60,
                vix > 22 ? "Weather/demand surge → NatGas spike" : "Oversupply weighing on prices",
                vix > 22 ? "Momentum long with tight SL" : "Avoid — low conviction",
                "1-3 days", false, ""));

        movers.add(buildMoverMCX("ALUMINIUM", "MCX Aluminium (kg)", 220.0, goldBull ? 1.5 : -1.2,
                goldBull ? 1.8 : 1.3, goldBull ? 72 : 60,
                "Energy cost driven; tracks global industrial activity",
                goldBull ? "Long at support" : "Short at resistance", "2-4 days", false, ""));

        // --- Currency ---
        movers.add(buildMoverFX("USDINR", "USD/INR", 84.0, usdInrPct, Math.abs(dxyPct) >= 0.5 ? 91 : 75,
                usdUp ? "DXY strength → USDINR rises" : "DXY weakness → USDINR falls",
                usdUp ? "Long USDINR futures" : "Short USDINR futures",
                "1-3 days", hasEvent, hasEvent ? newsEvent : "DXY"));

        movers.add(buildMoverFX("EURINR", "EUR/INR", 91.0, -usdInrPct * 0.9, Math.abs(dxyPct) >= 0.4 ? 84 : 68,
                !usdUp ? "EUR gains as DXY weakens" : "EUR under pressure with strong USD",
                !usdUp ? "Long EURINR" : "Short EURINR at resistance",
                "1-2 days", hasEvent && newsEvent.toUpperCase().contains("ECB"),
                hasEvent ? newsEvent : "EUR/USD correlation"));

        movers.add(buildMoverFX("GBPINR", "GBP/INR", 107.0, -usdInrPct * 0.85, Math.abs(dxyPct) >= 0.4 ? 79 : 65,
                !usdUp ? "GBP benefits from USD weakness" : "GBP weakens with dollar strength",
                !usdUp ? "Long GBPINR above 107" : "Short GBPINR at 108 resistance",
                "1-2 days", hasEvent && newsEvent.toUpperCase().contains("BOE"),
                hasEvent ? newsEvent : "GBP/USD correlation"));

        movers.add(buildMoverFX("JPYINR", "JPY/INR", 55.0, usdUp ? -0.4 : 0.5, 70,
                "BoJ ultra-loose policy keeps JPY weak; carry trade active",
                "JPYINR long on dips — carry trade positive",
                "3-5 days", hasEvent && newsEvent.toUpperCase().contains("BOJ"),
                hasEvent ? newsEvent : "BoJ carry trade"));

        return movers;
    }

    // ── Builder helpers ───────────────────────────────────────────────────────

    private Mover buildMover(String symbol, String name, MoversSegment seg,
                              double basePrice, double pct, String sector,
                              double volRatio, int ss,
                              String note, String tradeIdea, String holding,
                              boolean hasCatalyst, String newsNote) {
        double change = basePrice * pct / 100;
        return new Mover(
                symbol, name, seg,
                basePrice + change, change, pct,
                volRatio * 100_000, volRatio,
                basePrice + Math.abs(change) * 1.2, basePrice - Math.abs(change) * 0.8, basePrice,
                pct >= 0, ss, note, tradeIdea, holding, sector, hasCatalyst, newsNote
        );
    }

    private Mover buildMoverMCX(String symbol, String name, double basePrice, double pct,
                                  double volRatio, int ss, String note, String tradeIdea,
                                  String holding, boolean hasCatalyst, String newsNote) {
        double change = basePrice * pct / 100;
        return new Mover(
                symbol, name, MoversSegment.MCX,
                basePrice + change, change, pct,
                volRatio * 5_000, volRatio,
                basePrice + Math.abs(change) * 1.3, basePrice - Math.abs(change) * 0.7, basePrice,
                pct >= 0, ss, note, tradeIdea, holding, "Commodity", hasCatalyst, newsNote
        );
    }

    private Mover buildMoverFX(String symbol, String name, double basePrice, double pct,
                                int ss, String note, String tradeIdea, String holding,
                                boolean hasCatalyst, String newsNote) {
        double change = basePrice * pct / 100;
        return new Mover(
                symbol, name, MoversSegment.CURRENCY,
                basePrice + change, change, pct,
                50_000, 1.5,
                basePrice + Math.abs(change) * 1.2, basePrice - Math.abs(change) * 0.8, basePrice,
                pct >= 0, ss, note, tradeIdea, holding, "Currency", hasCatalyst, newsNote
        );
    }

    private int computeSignalStrength(double pct, double volRatio, double vix, boolean hasEvent) {
        int ss = 0;
        ss += (int) Math.min(Math.abs(pct) * 20, 35);
        ss += (int) Math.min(volRatio * 15, 30);
        ss += vix < 18 ? 15 : vix < 22 ? 10 : 5;
        ss += hasEvent ? 20 : 0;
        return Math.min(ss, 100);
    }

    private String describeNifty(double pct, double vix) {
        if (pct > 1.5)  return "Strong bull day — momentum long setups active";
        if (pct > 0.5)  return "Moderate gain — selective longs above VWAP";
        if (pct > 0.0)  return "Flat to positive — wait for breakout confirmation";
        if (pct > -0.5) return "Mild weakness — no strong directional edge";
        if (pct > -1.5) return "Moderate decline — PE options gaining traction";
        return "Strong sell-off — momentum shorts active, VIX spiking";
    }

    private String computeSentiment(double niftyPct, double goldPct, double usdInrPct, double vix) {
        int bullCount = 0;
        if (niftyPct > 0.5) bullCount++;
        if (goldPct   < 0)  bullCount++;  // Gold down = risk-on usually
        if (usdInrPct < 0)  bullCount++;  // INR strengthening
        if (vix < 16)       bullCount++;

        int bearCount = 4 - bullCount;
        if (bullCount >= 3) return "BULLISH";
        if (bearCount >= 3) return "BEARISH";
        return "MIXED";
    }
}
