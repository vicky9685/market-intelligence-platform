package com.trading.core.model;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.Objects;

/**
 * Immutable OHLCV (Open-High-Low-Close-Volume) candle record.
 * Used for all timeframes: 1m, 3m, 5m, 15m, 1H, 1D on NSE & MCX.
 *
 * Design Pattern: Value Object — structurally immutable, compared by value.
 * Java 21: records with derived computed methods.
 */
public record OHLCV(
        String symbol,
        Timeframe timeframe,
        BigDecimal open,
        BigDecimal high,
        BigDecimal low,
        BigDecimal close,
        long volume,
        BigDecimal openInterest,         // for F&O instruments
        Instant openTime,
        Instant closeTime,
        boolean isClosed                 // false = live/partial candle
) {
    public OHLCV {
        Objects.requireNonNull(symbol, "symbol");
        Objects.requireNonNull(timeframe, "timeframe");
        Objects.requireNonNull(open, "open");
        Objects.requireNonNull(high, "high");
        Objects.requireNonNull(low, "low");
        Objects.requireNonNull(close, "close");

        if (high.compareTo(low) < 0)
            throw new IllegalArgumentException("high < low for " + symbol);
        if (high.compareTo(open) < 0 || high.compareTo(close) < 0)
            throw new IllegalArgumentException("high is not the highest value for " + symbol);
        if (low.compareTo(open) > 0 || low.compareTo(close) > 0)
            throw new IllegalArgumentException("low is not the lowest value for " + symbol);

        symbol = symbol.toUpperCase().strip();
    }

    // ── Derived analytics (computed, not stored) ──────────────────────────────

    /** Candle body size */
    public BigDecimal body() {
        return close.subtract(open).abs();
    }

    /** Full candle range */
    public BigDecimal range() {
        return high.subtract(low);
    }

    /** Upper wick */
    public BigDecimal upperWick() {
        return high.subtract(close.max(open));
    }

    /** Lower wick */
    public BigDecimal lowerWick() {
        return open.min(close).subtract(low);
    }

    /** Body-to-range ratio (0–1). Doji when close to 0 */
    public BigDecimal bodyRatio() {
        if (range().compareTo(BigDecimal.ZERO) == 0) return BigDecimal.ZERO;
        return body().divide(range(), 4, RoundingMode.HALF_UP);
    }

    /** Bullish candle? */
    public boolean isBullish() { return close.compareTo(open) > 0; }

    /** Bearish candle? */
    public boolean isBearish() { return close.compareTo(open) < 0; }

    /** Doji: body < 10% of range */
    public boolean isDoji() {
        return bodyRatio().compareTo(new BigDecimal("0.10")) < 0;
    }

    /** Typical price used in VWAP, pivot calculations */
    public BigDecimal typicalPrice() {
        return high.add(low).add(close).divide(BigDecimal.valueOf(3), 4, RoundingMode.HALF_UP);
    }

    /** Return % change */
    public BigDecimal changePercent() {
        if (open.compareTo(BigDecimal.ZERO) == 0) return BigDecimal.ZERO;
        return close.subtract(open)
                .divide(open, 6, RoundingMode.HALF_UP)
                .multiply(BigDecimal.valueOf(100));
    }

    /** Pivot High (for breakout detection) */
    public boolean isPivotHigh(OHLCV left, OHLCV right) {
        return high.compareTo(left.high()) > 0 && high.compareTo(right.high()) > 0;
    }

    /** Pivot Low (for support detection) */
    public boolean isPivotLow(OHLCV left, OHLCV right) {
        return low.compareTo(left.low()) < 0 && low.compareTo(right.low()) < 0;
    }

    // ── Timeframe Enum ────────────────────────────────────────────────────────
    public enum Timeframe {
        M1(60), M3(180), M5(300), M10(600), M15(900), M30(1800),
        H1(3600), H4(14400), D1(86400), W1(604800), MONTHLY(2592000);

        public final int seconds;
        Timeframe(int seconds) { this.seconds = seconds; }
    }
}
