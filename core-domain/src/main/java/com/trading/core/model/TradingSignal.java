package com.trading.core.model;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Immutable TradingSignal produced by any Strategy Agent.
 * Carries all information needed for order generation and risk validation.
 *
 * Design Pattern: Value Object + Builder (via compact constructor + static factories).
 * Java 21: Record with rich derived logic, exhaustive signal type matching.
 */
public record TradingSignal(
        String id,
        String symbol,
        String strategyId,
        String agentId,
        SignalType type,
        Direction direction,
        BigDecimal entryPrice,
        BigDecimal stopLoss,
        BigDecimal target1,
        BigDecimal target2,
        BigDecimal target3,
        BigDecimal quantity,
        BigDecimal confidence,          // 0.0 – 1.0
        Timeframe timeframe,
        String rationale,               // LLM-generated explanation
        Map<String, Object> metadata,   // strategy-specific extras
        List<String> confirmingFactors, // e.g., ["VWAP above", "RSI > 60"]
        List<String> riskFactors,       // e.g., ["High OI at 22000CE"]
        Instant generatedAt,
        Instant expiresAt
) {
    public TradingSignal {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(symbol, "symbol");
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(direction, "direction");
        Objects.requireNonNull(generatedAt, "generatedAt");

        if (confidence != null && (confidence.compareTo(BigDecimal.ZERO) < 0
                || confidence.compareTo(BigDecimal.ONE) > 0)) {
            throw new IllegalArgumentException("confidence must be in [0,1]");
        }
        if (stopLoss != null && entryPrice != null) {
            boolean invalidSL = switch (direction) {
                case LONG  -> stopLoss.compareTo(entryPrice) >= 0;
                case SHORT -> stopLoss.compareTo(entryPrice) <= 0;
            };
            if (invalidSL)
                throw new IllegalArgumentException("Invalid stop-loss for " + direction + " signal on " + symbol);
        }
        metadata = metadata == null ? Map.of() : Map.copyOf(metadata);
        confirmingFactors = confirmingFactors == null ? List.of() : List.copyOf(confirmingFactors);
        riskFactors = riskFactors == null ? List.of() : List.copyOf(riskFactors);
    }

    // ── Derived helpers ───────────────────────────────────────────────────────

    /** Risk-Reward Ratio to Target 1 */
    public BigDecimal rrRatioT1() {
        if (entryPrice == null || stopLoss == null || target1 == null) return BigDecimal.ZERO;
        BigDecimal risk   = entryPrice.subtract(stopLoss).abs();
        BigDecimal reward = target1.subtract(entryPrice).abs();
        if (risk.compareTo(BigDecimal.ZERO) == 0) return BigDecimal.ZERO;
        return reward.divide(risk, 2, java.math.RoundingMode.HALF_UP);
    }

    /** Is signal still valid? */
    public boolean isExpired() {
        return expiresAt != null && Instant.now().isAfter(expiresAt);
    }

    public boolean isHighConfidence() {
        return confidence != null && confidence.compareTo(new BigDecimal("0.75")) >= 0;
    }

    // ── Static Factory Methods ────────────────────────────────────────────────

    public static TradingSignal bullish(String symbol, String strategyId,
                                        BigDecimal entry, BigDecimal sl, BigDecimal target) {
        return new TradingSignal(
                UUID.randomUUID().toString(), symbol, strategyId, "system",
                SignalType.ENTRY, Direction.LONG,
                entry, sl, target, null, null,
                BigDecimal.ONE, new BigDecimal("0.70"),
                Timeframe.H1, "Bullish signal from " + strategyId,
                Map.of(), List.of(), List.of(),
                Instant.now(), Instant.now().plusSeconds(3600)
        );
    }

    public static TradingSignal bearish(String symbol, String strategyId,
                                         BigDecimal entry, BigDecimal sl, BigDecimal target) {
        return new TradingSignal(
                UUID.randomUUID().toString(), symbol, strategyId, "system",
                SignalType.ENTRY, Direction.SHORT,
                entry, sl, target, null, null,
                BigDecimal.ONE, new BigDecimal("0.70"),
                Timeframe.H1, "Bearish signal from " + strategyId,
                Map.of(), List.of(), List.of(),
                Instant.now(), Instant.now().plusSeconds(3600)
        );
    }

    // ── Enums ─────────────────────────────────────────────────────────────────

    public enum SignalType {
        ENTRY,          // New position entry
        EXIT,           // Close existing position
        SCALE_IN,       // Add to winning position
        SCALE_OUT,      // Partial profit booking
        STOP_ADJUST,    // Trail stop-loss
        ALERT           // Watch-only, no order
    }

    public enum Direction { LONG, SHORT }

    public enum Timeframe {
        M1, M5, M15, M30, H1, H4, D1, W1
    }
}
