package com.trading.core.model;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Objects;

/**
 * Greeks snapshot for a single options position.
 * All five standard Greeks: Δ Delta, Γ Gamma, Θ Theta, V Vega, ρ Rho.
 * Plus IV (Implied Volatility) and derived portfolio-level metrics.
 *
 * Design Pattern: Value Object — immutable snapshot at a point in time.
 * Java 21: record with rich derived analytics.
 */
public record GreeksData(
        String symbol,
        String underlyingSymbol,
        BigDecimal strikePrice,
        Instrument.Option.OptionType optionType,
        LocalDate expiry,

        // ── Core Greeks ──────────────────────────────────────────────────────
        BigDecimal delta,           // Rate of change of option price wrt underlying
        BigDecimal gamma,           // Rate of change of delta wrt underlying
        BigDecimal theta,           // Time decay per day (usually negative)
        BigDecimal vega,            // Sensitivity to 1% change in IV
        BigDecimal rho,             // Sensitivity to 1% change in interest rate

        // ── Volatility ───────────────────────────────────────────────────────
        BigDecimal impliedVolatility,       // in decimal (0.20 = 20% IV)
        BigDecimal historicalVolatility,    // 30-day HV
        BigDecimal ivPercentile,            // IV rank vs 1-year range (0–100)
        BigDecimal ivRank,                  // IV Rank

        // ── Pricing ──────────────────────────────────────────────────────────
        BigDecimal theoreticalPrice,        // Black-Scholes theoretical value
        BigDecimal marketPrice,             // Current market LTP
        BigDecimal intrinsicValue,
        BigDecimal extrinsicValue,          // Time Value + Volatility Value

        Instant calculatedAt
) {
    public GreeksData {
        Objects.requireNonNull(symbol, "symbol");
        Objects.requireNonNull(delta, "delta");
        Objects.requireNonNull(gamma, "gamma");
        Objects.requireNonNull(theta, "theta");
        Objects.requireNonNull(vega, "vega");

        // Delta bounds: CE in [0,1], PE in [-1, 0]
        if (optionType != null) {
            switch (optionType) {
                case CE -> {
                    if (delta.compareTo(BigDecimal.ZERO) < 0 || delta.compareTo(BigDecimal.ONE) > 0)
                        throw new IllegalArgumentException("CE delta out of [0,1]: " + delta);
                }
                case PE -> {
                    if (delta.compareTo(BigDecimal.ONE.negate()) < 0 || delta.compareTo(BigDecimal.ZERO) > 0)
                        throw new IllegalArgumentException("PE delta out of [-1,0]: " + delta);
                }
            }
        }
    }

    // ── Derived Analytics ─────────────────────────────────────────────────────

    /** Days to expiry */
    public long daysToExpiry() {
        return expiry == null ? 0 : ChronoUnit.DAYS.between(LocalDate.now(), expiry);
    }

    /** Option edge = market price - theoretical price */
    public BigDecimal edge() {
        if (marketPrice == null || theoreticalPrice == null) return BigDecimal.ZERO;
        return marketPrice.subtract(theoreticalPrice);
    }

    /** Premium decay today (Theta in rupees for 1 lot) */
    public BigDecimal dailyDecayForLot(BigDecimal lotSize) {
        return theta.multiply(lotSize).abs();
    }

    /** IV vs HV spread — positive means options are "rich" */
    public BigDecimal ivHvSpread() {
        if (historicalVolatility == null) return BigDecimal.ZERO;
        return impliedVolatility.subtract(historicalVolatility);
    }

    /** Is option overpriced? (IV > HV) */
    public boolean isRichOption() {
        return ivHvSpread().compareTo(BigDecimal.ZERO) > 0;
    }

    /** Is option underpriced? (IV < HV) */
    public boolean isCheapOption() {
        return ivHvSpread().compareTo(BigDecimal.ZERO) < 0;
    }

    /** Gamma scalping potential: daily move needed to break-even on theta */
    public BigDecimal breakEvenMove(BigDecimal underlyingPrice) {
        if (gamma.compareTo(BigDecimal.ZERO) == 0) return BigDecimal.ZERO;
        // Break-even move = sqrt(2 * |theta| / gamma)
        double thetaAbs = theta.abs().doubleValue();
        double gammaVal = gamma.doubleValue();
        double result = Math.sqrt(2.0 * thetaAbs / gammaVal);
        return BigDecimal.valueOf(result).setScale(2, RoundingMode.HALF_UP);
    }

    /** High IV rank = sell premium; Low IV rank = buy premium */
    public VolatilityRegime volatilityRegime() {
        if (ivRank == null) return VolatilityRegime.UNKNOWN;
        int rank = ivRank.intValue();
        if (rank >= 80) return VolatilityRegime.HIGH;
        if (rank >= 50) return VolatilityRegime.ELEVATED;
        if (rank >= 30) return VolatilityRegime.MODERATE;
        return VolatilityRegime.LOW;
    }

    public enum VolatilityRegime {
        HIGH,       // Sell premium strategies (Iron Condor, Strangle)
        ELEVATED,   // Neutral to sell
        MODERATE,   // Neutral
        LOW,        // Buy premium strategies (Long Straddle, Debit Spreads)
        UNKNOWN
    }
}
