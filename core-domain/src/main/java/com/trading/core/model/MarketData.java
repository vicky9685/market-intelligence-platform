package com.trading.core.model;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;

/**
 * Immutable tick-level market data record using Java 21 Record.
 * Represents a single price tick for any NSE/MCX instrument.
 *
 * Design Pattern: Value Object (DDD) — immutable, equality by value.
 * Java 21: record compact constructor for validation.
 */
public record MarketData(
        String symbol,
        Exchange exchange,
        BigDecimal lastTradedPrice,
        BigDecimal bidPrice,
        BigDecimal askPrice,
        long bidQty,
        long askQty,
        long volume,
        BigDecimal openInterest,
        BigDecimal changePercent,
        Instant timestamp
) {
    // Compact constructor for validation (Java 21 record feature)
    public MarketData {
        Objects.requireNonNull(symbol, "symbol must not be null");
        Objects.requireNonNull(exchange, "exchange must not be null");
        Objects.requireNonNull(lastTradedPrice, "lastTradedPrice must not be null");
        Objects.requireNonNull(timestamp, "timestamp must not be null");

        if (lastTradedPrice.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("lastTradedPrice must be positive: " + lastTradedPrice);
        }
        if (volume < 0) {
            throw new IllegalArgumentException("volume must not be negative");
        }
        // Normalize symbol to uppercase
        symbol = symbol.toUpperCase().strip();
    }

    /** Spread in absolute terms */
    public BigDecimal spread() {
        if (bidPrice == null || askPrice == null) return BigDecimal.ZERO;
        return askPrice.subtract(bidPrice);
    }

    /** Mid price */
    public BigDecimal midPrice() {
        if (bidPrice == null || askPrice == null) return lastTradedPrice;
        return bidPrice.add(askPrice).divide(BigDecimal.TWO);
    }

    /** Quick check: is this an options tick? */
    public boolean isOptions() {
        return symbol.matches(".*\\d{2}[A-Z]{3}\\d{2}(CE|PE)$");
    }

    public enum Exchange {
        NSE, BSE, MCX, NCDEX, CDS
    }
}
