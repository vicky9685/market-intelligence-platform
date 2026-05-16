package com.trading.strategy.base;

import com.trading.core.model.OHLCV;
import com.trading.core.model.TradingSignal;

import java.util.List;
import java.util.Optional;

/**
 * Sealed TradingStrategy hierarchy — exhaustive, type-safe strategy system.
 *
 * Design Pattern: Strategy + Sealed Interfaces (Java 21).
 * Every strategy is a record (immutable configuration) implementing this interface.
 *
 * Usage in pattern matching:
 *   Signal result = switch (strategy) {
 *       case VwapMomentum vm   -> vm.evaluate(candles);
 *       case Supertrend st     -> st.evaluate(candles);
 *       case MeanReversion mr  -> mr.evaluate(candles);
 *       case IronCondor ic     -> ic.evaluate(candles);
 *       case OpeningRangeBreak orb -> orb.evaluate(candles);
 *   }
 */
public sealed interface TradingStrategy
        permits TradingStrategy.VwapMomentum,
                TradingStrategy.Supertrend,
                TradingStrategy.MeanReversionBB,
                TradingStrategy.OpeningRangeBreak,
                TradingStrategy.IronCondor,
                TradingStrategy.BullCallSpread {

    /** Strategy unique ID */
    String strategyId();

    /** Human-readable name */
    String name();

    /** Market regime where this strategy works best */
    MarketRegime optimalRegime();

    /** Evaluate candles and produce a signal (or empty if no setup) */
    Optional<TradingSignal> evaluate(List<OHLCV> candles);

    /** Minimum candles required to initialize indicators */
    int minCandlesRequired();

    // ── Concrete Strategy Implementations ────────────────────────────────────

    /**
     * VWAP Momentum Strategy.
     * Entry: Price crosses above/below VWAP with 1.5x+ volume surge.
     * Target: VWAP ± 2 standard deviations.
     * Stop: VWAP ± 0.5 std dev.
     */
    record VwapMomentum(
            double vwapDeviationEntry,     // Min % deviation from VWAP to enter
            double volumeRatioMin,         // Min volume ratio vs 20-period avg
            double rsiMin, double rsiMax,  // RSI filter to avoid overbought/oversold entries
            int rsiPeriod,
            boolean requireTrendAlignment  // Must be above 50 EMA for longs
    ) implements TradingStrategy {

        @Override public String strategyId() { return "VWAP_MOMENTUM"; }
        @Override public String name()       { return "VWAP Momentum Intraday"; }
        @Override public MarketRegime optimalRegime() { return MarketRegime.TRENDING; }
        @Override public int minCandlesRequired()     { return 50; }

        @Override
        public Optional<TradingSignal> evaluate(List<OHLCV> candles) {
            if (candles.size() < minCandlesRequired()) return Optional.empty();

            OHLCV latest = candles.getLast();
            double vwap  = VwapCalculator.compute(candles);
            double std   = VwapCalculator.stdDev(candles, vwap);
            double vol   = VolumeAnalyzer.volumeRatio(candles, 20);
            double rsi   = RsiCalculator.compute(candles, rsiPeriod);
            double ema50 = EmaCalculator.compute(candles, 50);

            boolean priceAboveVwap = latest.close().doubleValue() > vwap;
            boolean volumeOk       = vol >= volumeRatioMin;
            boolean rsiOk          = rsi >= rsiMin && rsi <= rsiMax;
            boolean trendOk        = !requireTrendAlignment || latest.close().doubleValue() > ema50;

            if (priceAboveVwap && volumeOk && rsiOk && trendOk) {
                return Optional.of(TradingSignal.bullish(
                        latest.symbol(), strategyId(),
                        latest.close(),
                        java.math.BigDecimal.valueOf(vwap - 0.5 * std),
                        java.math.BigDecimal.valueOf(vwap + 2 * std)));
            }

            boolean priceBelowVwap = latest.close().doubleValue() < vwap;
            if (priceBelowVwap && volumeOk && !rsiOk && !trendOk) {
                return Optional.of(TradingSignal.bearish(
                        latest.symbol(), strategyId(),
                        latest.close(),
                        java.math.BigDecimal.valueOf(vwap + 0.5 * std),
                        java.math.BigDecimal.valueOf(vwap - 2 * std)));
            }

            return Optional.empty();
        }
    }

    /**
     * Supertrend Strategy.
     * ATR-based dynamic trailing stop. Trend-following, good for momentum markets.
     */
    record Supertrend(
            int atrPeriod,
            double multiplier,
            int confirmationCandles   // Number of candles signal must hold to confirm
    ) implements TradingStrategy {

        @Override public String strategyId() { return "SUPERTREND"; }
        @Override public String name()       { return "ATR Supertrend Trend Following"; }
        @Override public MarketRegime optimalRegime() { return MarketRegime.TRENDING; }
        @Override public int minCandlesRequired()     { return atrPeriod + confirmationCandles + 5; }

        @Override
        public Optional<TradingSignal> evaluate(List<OHLCV> candles) {
            if (candles.size() < minCandlesRequired()) return Optional.empty();

            double[] st     = SupertrendCalculator.compute(candles, atrPeriod, multiplier);
            double atr      = AtrCalculator.compute(candles, atrPeriod);
            OHLCV latest    = candles.getLast();
            double close    = latest.close().doubleValue();
            boolean isLong  = close > st[st.length - 1];
            boolean prevIsLong = close > st[st.length - 2];

            if (isLong && !prevIsLong) {
                // Bullish crossover (Supertrend flipped from bearish to bullish)
                return Optional.of(TradingSignal.bullish(
                        latest.symbol(), strategyId(),
                        latest.close(),
                        java.math.BigDecimal.valueOf(st[st.length - 1]),
                        java.math.BigDecimal.valueOf(close + 2 * atr)));
            }
            if (!isLong && prevIsLong) {
                // Bearish crossover
                return Optional.of(TradingSignal.bearish(
                        latest.symbol(), strategyId(),
                        latest.close(),
                        java.math.BigDecimal.valueOf(st[st.length - 1]),
                        java.math.BigDecimal.valueOf(close - 2 * atr)));
            }
            return Optional.empty();
        }
    }

    /**
     * Mean Reversion Bollinger Band Strategy.
     * Entry: Price touches lower/upper band + RSI oversold/overbought.
     * Works best in range-bound markets with high IV rank (sell premium).
     */
    record MeanReversionBB(
            int bbPeriod,
            double bbStdDev,
            double rsiOversold,
            double rsiOverbought,
            int rsiPeriod
    ) implements TradingStrategy {

        @Override public String strategyId() { return "MEAN_REVERSION_BB"; }
        @Override public String name()       { return "Bollinger Band Mean Reversion"; }
        @Override public MarketRegime optimalRegime() { return MarketRegime.RANGING; }
        @Override public int minCandlesRequired()     { return bbPeriod + 5; }

        @Override
        public Optional<TradingSignal> evaluate(List<OHLCV> candles) {
            if (candles.size() < minCandlesRequired()) return Optional.empty();

            double[] bb  = BollingerBandCalculator.compute(candles, bbPeriod, bbStdDev);
            double mid = bb[0], upper = bb[1], lower = bb[2];
            double rsi  = RsiCalculator.compute(candles, rsiPeriod);
            OHLCV latest = candles.getLast();
            double close = latest.close().doubleValue();

            if (close <= lower && rsi <= rsiOversold) {
                return Optional.of(TradingSignal.bullish(
                        latest.symbol(), strategyId(),
                        latest.close(),
                        java.math.BigDecimal.valueOf(lower - (mid - lower) * 0.3),
                        java.math.BigDecimal.valueOf(mid)));
            }
            if (close >= upper && rsi >= rsiOverbought) {
                return Optional.of(TradingSignal.bearish(
                        latest.symbol(), strategyId(),
                        latest.close(),
                        java.math.BigDecimal.valueOf(upper + (upper - mid) * 0.3),
                        java.math.BigDecimal.valueOf(mid)));
            }
            return Optional.empty();
        }
    }

    /**
     * Opening Range Breakout (ORB) Strategy.
     * First N minutes establish the opening range; trade breakouts from it.
     */
    record OpeningRangeBreak(
            int orbMinutes,          // ORB window (5, 15, 30)
            double volumeMultiplier, // Required volume vs 20-day avg
            double minRangePct       // Minimum ORB range size as % of price
    ) implements TradingStrategy {

        @Override public String strategyId() { return "ORB_" + orbMinutes + "MIN"; }
        @Override public String name()       { return "Opening Range Breakout " + orbMinutes + "min"; }
        @Override public MarketRegime optimalRegime() { return MarketRegime.TRENDING; }
        @Override public int minCandlesRequired()     { return orbMinutes + 10; }

        @Override
        public Optional<TradingSignal> evaluate(List<OHLCV> candles) {
            if (candles.size() < minCandlesRequired()) return Optional.empty();
            // ORB evaluation — simplified (production would use session time)
            List<OHLCV> orbCandles = candles.subList(0, Math.min(orbMinutes, candles.size()));
            double orbHigh = orbCandles.stream().mapToDouble(c -> c.high().doubleValue()).max().orElse(0);
            double orbLow  = orbCandles.stream().mapToDouble(c -> c.low().doubleValue()).min().orElse(0);
            OHLCV latest   = candles.getLast();
            double close   = latest.close().doubleValue();

            if (close > orbHigh) {
                return Optional.of(TradingSignal.bullish(
                        latest.symbol(), strategyId(),
                        latest.close(),
                        java.math.BigDecimal.valueOf(orbLow),
                        java.math.BigDecimal.valueOf(orbHigh + (orbHigh - orbLow))));
            }
            if (close < orbLow) {
                return Optional.of(TradingSignal.bearish(
                        latest.symbol(), strategyId(),
                        latest.close(),
                        java.math.BigDecimal.valueOf(orbHigh),
                        java.math.BigDecimal.valueOf(orbLow - (orbHigh - orbLow))));
            }
            return Optional.empty();
        }
    }

    /**
     * Iron Condor Options Strategy.
     * Sell strangle + buy wings. Profits when underlying stays in range.
     * Optimal: IVR > 50, DTE 30–45, Nifty/BankNifty weekly options.
     */
    record IronCondor(
            double targetDelta,        // Delta of short options (0.15–0.30 typical)
            double wingWidth,          // Distance from short to long strike (in strike increments)
            double minIvRank,          // Minimum IV Rank to enter (e.g., 50)
            int entryDte,              // DTE to enter (e.g., 30–45)
            int exitDte,               // DTE to exit (e.g., 21)
            double targetProfitPct     // Close at this % of max profit (e.g., 0.5 = 50%)
    ) implements TradingStrategy {

        @Override public String strategyId() { return "IRON_CONDOR"; }
        @Override public String name()       { return "Iron Condor Premium Selling"; }
        @Override public MarketRegime optimalRegime() { return MarketRegime.RANGING; }
        @Override public int minCandlesRequired()     { return 30; }

        @Override
        public Optional<TradingSignal> evaluate(List<OHLCV> candles) {
            // Iron Condor evaluation requires options chain data, not just OHLCV
            // In production: injected via OptionsChainService
            // Placeholder — actual evaluation done via RiskDerivativesAgent tools
            return Optional.empty();
        }
    }

    /**
     * Bull Call Spread.
     * Debit spread — buy lower strike CE, sell higher strike CE.
     * Optimal when directional but IV is high (reduces cost vs. naked call).
     */
    record BullCallSpread(
            double longStrikeDeltaTarget,   // Delta of long call (e.g., 0.50 = ATM)
            double shortStrikeDeltaTarget,  // Delta of short call (e.g., 0.30 = OTM)
            double maxDebitPct,             // Max premium to pay as % of spread width
            int maxDte                      // Maximum DTE to enter
    ) implements TradingStrategy {

        @Override public String strategyId() { return "BULL_CALL_SPREAD"; }
        @Override public String name()       { return "Bull Call Debit Spread"; }
        @Override public MarketRegime optimalRegime() { return MarketRegime.TRENDING; }
        @Override public int minCandlesRequired()     { return 20; }

        @Override
        public Optional<TradingSignal> evaluate(List<OHLCV> candles) {
            // Requires options chain — delegated to RiskDerivativesAgent
            return Optional.empty();
        }
    }

    // ── Market Regime Enum ────────────────────────────────────────────────────
    enum MarketRegime { TRENDING, RANGING, VOLATILE, LOW_VOLATILITY }

    // ── Default Strategy Configurations ─────────────────────────────────────

    /** Standard intraday VWAP momentum for Nifty/BankNifty */
    static VwapMomentum defaultVwap() {
        return new VwapMomentum(0.2, 1.5, 40, 70, 14, true);
    }

    /** Standard Supertrend (3.0 × ATR) for swing trading */
    static Supertrend defaultSupertrend() {
        return new Supertrend(10, 3.0, 2);
    }

    /** Standard Bollinger Band mean reversion for range markets */
    static MeanReversionBB defaultMeanReversion() {
        return new MeanReversionBB(20, 2.0, 30, 70, 14);
    }

    /** Standard Iron Condor for Nifty weekly options */
    static IronCondor defaultIronCondor() {
        return new IronCondor(0.20, 5, 50, 35, 21, 0.50);
    }
}

// ── Indicator Helper Stubs (full implementations in IndicatorService) ─────────

class VwapCalculator {
    static double compute(List<OHLCV> candles) {
        double tpvSum = 0, volSum = 0;
        for (OHLCV c : candles) {
            tpvSum += c.typicalPrice().doubleValue() * c.volume();
            volSum += c.volume();
        }
        return volSum == 0 ? 0 : tpvSum / volSum;
    }
    static double stdDev(List<OHLCV> candles, double vwap) {
        double variance = candles.stream()
                .mapToDouble(c -> Math.pow(c.typicalPrice().doubleValue() - vwap, 2))
                .average().orElse(0);
        return Math.sqrt(variance);
    }
}

class RsiCalculator {
    static double compute(List<OHLCV> candles, int period) {
        if (candles.size() < period + 1) return 50;
        double gains = 0, losses = 0;
        for (int i = candles.size() - period; i < candles.size(); i++) {
            double change = candles.get(i).close().doubleValue() - candles.get(i - 1).close().doubleValue();
            if (change > 0) gains += change; else losses -= change;
        }
        if (losses == 0) return 100;
        double rs = (gains / period) / (losses / period);
        return 100 - (100 / (1 + rs));
    }
}

class EmaCalculator {
    static double compute(List<OHLCV> candles, int period) {
        if (candles.size() < period) return candles.getLast().close().doubleValue();
        double k = 2.0 / (period + 1);
        double ema = candles.get(candles.size() - period).close().doubleValue();
        for (int i = candles.size() - period + 1; i < candles.size(); i++) {
            ema = candles.get(i).close().doubleValue() * k + ema * (1 - k);
        }
        return ema;
    }
}

class AtrCalculator {
    static double compute(List<OHLCV> candles, int period) {
        if (candles.size() < 2) return 0;
        double atr = 0;
        int start = Math.max(1, candles.size() - period);
        for (int i = start; i < candles.size(); i++) {
            OHLCV c = candles.get(i), p = candles.get(i - 1);
            double tr = Math.max(c.high().doubleValue() - c.low().doubleValue(),
                        Math.max(Math.abs(c.high().doubleValue() - p.close().doubleValue()),
                                 Math.abs(c.low().doubleValue() - p.close().doubleValue())));
            atr += tr;
        }
        return atr / (candles.size() - start);
    }
}

class VolumeAnalyzer {
    static double volumeRatio(List<OHLCV> candles, int avgPeriod) {
        if (candles.size() < 2) return 1;
        long avgVol = candles.subList(Math.max(0, candles.size() - avgPeriod - 1),
                candles.size() - 1).stream().mapToLong(OHLCV::volume).sum() / avgPeriod;
        return avgVol == 0 ? 1 : (double) candles.getLast().volume() / avgVol;
    }
}

class BollingerBandCalculator {
    static double[] compute(List<OHLCV> candles, int period, double stdDevMultiplier) {
        if (candles.size() < period) return new double[]{0, 0, 0};
        List<OHLCV> window = candles.subList(candles.size() - period, candles.size());
        double sma = window.stream().mapToDouble(c -> c.close().doubleValue()).average().orElse(0);
        double variance = window.stream().mapToDouble(c -> Math.pow(c.close().doubleValue() - sma, 2))
                .average().orElse(0);
        double std = Math.sqrt(variance);
        return new double[]{sma, sma + stdDevMultiplier * std, sma - stdDevMultiplier * std};
    }
}

class SupertrendCalculator {
    static double[] compute(List<OHLCV> candles, int period, double mult) {
        double[] result = new double[candles.size()];
        for (int i = period; i < candles.size(); i++) {
            double atr    = AtrCalculator.compute(candles.subList(0, i + 1), period);
            double midHL  = (candles.get(i).high().doubleValue() + candles.get(i).low().doubleValue()) / 2;
            result[i]     = midHL - mult * atr;  // simplified — in production use full Supertrend algo
        }
        return result;
    }
}
