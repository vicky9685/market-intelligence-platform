package com.trading.core.model;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * Sealed Order hierarchy — models all order types used in NSE/MCX trading.
 *
 * Design Pattern: Algebraic Data Type via Sealed Interface.
 * Each order type carries only the fields it needs — no nulls for unused fields.
 *
 * Java 21: Sealed + Records + Pattern Matching enable safe exhaustive handling.
 */
public sealed interface Order
        permits Order.MarketOrder,
                Order.LimitOrder,
                Order.StopLossOrder,
                Order.StopLossLimitOrder,
                Order.BracketOrder,
                Order.CoverOrder,
                Order.OptionsOrder {

    String orderId();
    String symbol();
    String exchange();
    OrderSide side();
    BigDecimal quantity();
    OrderStatus status();
    Instant createdAt();

    // ── Market Order ──────────────────────────────────────────────────────────
    record MarketOrder(
            String orderId,
            String symbol,
            String exchange,
            OrderSide side,
            BigDecimal quantity,
            OrderStatus status,
            String signalId,
            Instant createdAt
    ) implements Order {
        public static MarketOrder of(String symbol, String exchange, OrderSide side, BigDecimal qty) {
            return new MarketOrder(UUID.randomUUID().toString(), symbol, exchange,
                    side, qty, OrderStatus.PENDING, null, Instant.now());
        }
    }

    // ── Limit Order ───────────────────────────────────────────────────────────
    record LimitOrder(
            String orderId,
            String symbol,
            String exchange,
            OrderSide side,
            BigDecimal quantity,
            BigDecimal limitPrice,
            OrderValidity validity,
            OrderStatus status,
            String signalId,
            Instant createdAt
    ) implements Order {
        public LimitOrder {
            Objects.requireNonNull(limitPrice, "limitPrice");
            if (limitPrice.compareTo(BigDecimal.ZERO) <= 0)
                throw new IllegalArgumentException("limitPrice must be positive");
        }
    }

    // ── Stop-Loss Market ──────────────────────────────────────────────────────
    record StopLossOrder(
            String orderId,
            String symbol,
            String exchange,
            OrderSide side,
            BigDecimal quantity,
            BigDecimal triggerPrice,
            OrderStatus status,
            String parentOrderId,
            Instant createdAt
    ) implements Order {}

    // ── Stop-Loss Limit ───────────────────────────────────────────────────────
    record StopLossLimitOrder(
            String orderId,
            String symbol,
            String exchange,
            OrderSide side,
            BigDecimal quantity,
            BigDecimal triggerPrice,
            BigDecimal limitPrice,
            OrderStatus status,
            String parentOrderId,
            Instant createdAt
    ) implements Order {}

    // ── Bracket Order (Entry + SL + Target in one) ────────────────────────────
    record BracketOrder(
            String orderId,
            String symbol,
            String exchange,
            OrderSide side,
            BigDecimal quantity,
            BigDecimal entryPrice,
            BigDecimal stopLossOffset,   // ticks from entry
            BigDecimal targetOffset,     // ticks from entry
            BigDecimal trailingOffset,   // optional trailing SL
            OrderStatus status,
            Instant createdAt
    ) implements Order {}

    // ── Cover Order (Entry + compulsory SL) ──────────────────────────────────
    record CoverOrder(
            String orderId,
            String symbol,
            String exchange,
            OrderSide side,
            BigDecimal quantity,
            BigDecimal stopLossPrice,
            OrderStatus status,
            Instant createdAt
    ) implements Order {}

    // ── Options Multi-Leg Order ───────────────────────────────────────────────
    record OptionsOrder(
            String orderId,
            String symbol,
            String exchange,
            String underlyingSymbol,
            String expiry,               // "DDMMMYY" format
            BigDecimal strikePrice,
            Instrument.Option.OptionType optionType,
            OrderSide side,
            BigDecimal quantity,
            BigDecimal limitPrice,
            OptionsOrderType orderType,
            OrderStatus status,
            Instant createdAt
    ) implements Order {
        public enum OptionsOrderType {
            SINGLE_LEG,
            SPREAD,         // Bull/Bear Call or Put Spread
            STRADDLE,       // ATM CE + ATM PE
            STRANGLE,       // OTM CE + OTM PE
            IRON_CONDOR,    // Short strangle + Long strangle
            BUTTERFLY
        }
    }

    // ── Shared Enums ─────────────────────────────────────────────────────────
    enum OrderSide { BUY, SELL }
    enum OrderStatus { PENDING, OPEN, PARTIAL, FILLED, CANCELLED, REJECTED }
    enum OrderValidity { DAY, IOC, GTC }

    // ── Pattern-matched order description ────────────────────────────────────
    static String describe(Order order) {
        return switch (order) {
            case MarketOrder mo        -> "MKT %s %s x%.0f".formatted(mo.side(), mo.symbol(), mo.quantity());
            case LimitOrder lo         -> "LMT %s %s x%.0f @ %.2f".formatted(lo.side(), lo.symbol(), lo.quantity(), lo.limitPrice());
            case StopLossOrder sl      -> "SL  %s %s x%.0f trigger=%.2f".formatted(sl.side(), sl.symbol(), sl.quantity(), sl.triggerPrice());
            case StopLossLimitOrder sl -> "SLL %s %s @ %.2f/%.2f".formatted(sl.side(), sl.symbol(), sl.triggerPrice(), sl.limitPrice());
            case BracketOrder bo       -> "BO  %s %s entry=%.2f sl=%.2f".formatted(bo.side(), bo.symbol(), bo.entryPrice(), bo.stopLossOffset());
            case CoverOrder co         -> "CO  %s %s sl=%.2f".formatted(co.side(), co.symbol(), co.stopLossPrice());
            case OptionsOrder oo       -> "OPT %s %s %.0f%s".formatted(oo.side(), oo.underlyingSymbol(), oo.strikePrice(), oo.optionType());
        };
    }
}
