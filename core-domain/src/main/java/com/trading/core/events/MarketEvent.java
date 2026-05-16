package com.trading.core.events;

import com.trading.core.model.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * Sealed MarketEvent hierarchy — all domain events in the trading system.
 *
 * Design Pattern: Event Sourcing + Domain Events.
 * Java 21: Sealed interfaces enable exhaustive event handling with pattern matching.
 * Used with Spring ApplicationEventPublisher, Kafka topics, and reactive streams.
 *
 * Topic mapping:
 *   TickReceived     → market.ticks.{exchange}
 *   CandleFormed     → market.candles.{exchange}.{timeframe}
 *   SignalGenerated  → trading.signals
 *   OrderEvent       → trading.orders
 *   BreakoutDetected → analysis.breakouts
 *   AnomalyDetected  → analysis.anomalies
 */
public sealed interface MarketEvent
        permits MarketEvent.TickReceived,
                MarketEvent.CandleFormed,
                MarketEvent.SignalGenerated,
                MarketEvent.OrderEvent,
                MarketEvent.PositionEvent,
                MarketEvent.BreakoutDetected,
                MarketEvent.VolatilityAlert,
                MarketEvent.OISpike,
                MarketEvent.SentimentAlert,
                MarketEvent.SystemAlert {

    String eventId();
    Instant occurredAt();

    // ── Raw Tick ──────────────────────────────────────────────────────────────
    record TickReceived(
            String eventId,
            MarketData tick,
            Instant occurredAt
    ) implements MarketEvent {}

    // ── OHLCV Candle closed ───────────────────────────────────────────────────
    record CandleFormed(
            String eventId,
            OHLCV candle,
            boolean isConfirmed,    // false if candle updated mid-formation
            Instant occurredAt
    ) implements MarketEvent {}

    // ── Trading signal from any agent ─────────────────────────────────────────
    record SignalGenerated(
            String eventId,
            TradingSignal signal,
            String sourceAgentId,
            Instant occurredAt
    ) implements MarketEvent {}

    // ── Order lifecycle ───────────────────────────────────────────────────────
    record OrderEvent(
            String eventId,
            Order order,
            OrderEventType type,
            String brokerOrderId,
            BigDecimal executionPrice,
            long executedQty,
            String rejectReason,
            Instant occurredAt
    ) implements MarketEvent {
        public enum OrderEventType {
            PLACED, ACKNOWLEDGED, PARTIAL_FILL, FILLED, CANCELLED, REJECTED
        }
    }

    // ── Position changes ──────────────────────────────────────────────────────
    record PositionEvent(
            String eventId,
            String symbol,
            String positionId,
            BigDecimal quantity,
            BigDecimal averagePrice,
            BigDecimal unrealisedPnL,
            BigDecimal realisedPnL,
            PositionEventType type,
            Instant occurredAt
    ) implements MarketEvent {
        public enum PositionEventType {
            OPENED, INCREASED, DECREASED, CLOSED, STOP_HIT, TARGET_HIT
        }
    }

    // ── Technical breakout ────────────────────────────────────────────────────
    record BreakoutDetected(
            String eventId,
            String symbol,
            BreakoutType breakoutType,
            BigDecimal breakoutLevel,
            BigDecimal currentPrice,
            BigDecimal volume,
            BigDecimal volumeRatio,      // current vs avg volume
            OHLCV.Timeframe timeframe,
            String description,
            Instant occurredAt
    ) implements MarketEvent {
        public enum BreakoutType {
            RESISTANCE_BREAK, SUPPORT_BREAK,
            PIVOT_HIGH_BREAK, PIVOT_LOW_BREAK,
            CONSOLIDATION_BREAK, TREND_LINE_BREAK,
            VWAP_CROSS_ABOVE, VWAP_CROSS_BELOW,
            VOLUME_SURGE, OPEN_INTEREST_SPIKE
        }
    }

    // ── IV / Volatility alert ─────────────────────────────────────────────────
    record VolatilityAlert(
            String eventId,
            String underlyingSymbol,
            BigDecimal currentIV,
            BigDecimal previousIV,
            BigDecimal ivChange,
            BigDecimal ivRank,
            GreeksData.VolatilityRegime regime,
            String recommendation,
            Instant occurredAt
    ) implements MarketEvent {}

    // ── Open Interest spike ───────────────────────────────────────────────────
    record OISpike(
            String eventId,
            String symbol,
            BigDecimal openInterest,
            BigDecimal oiChange,
            BigDecimal oiChangePercent,
            BigDecimal priceChange,
            OIInterpretation interpretation,
            Instant occurredAt
    ) implements MarketEvent {
        public enum OIInterpretation {
            LONG_BUILDUP,       // OI up, Price up
            SHORT_BUILDUP,      // OI up, Price down
            LONG_UNWINDING,     // OI down, Price down
            SHORT_COVERING      // OI down, Price up
        }
    }

    // ── News / Sentiment ──────────────────────────────────────────────────────
    record SentimentAlert(
            String eventId,
            String symbol,
            SentimentType sentiment,
            BigDecimal sentimentScore,   // -1.0 to 1.0
            List<String> triggers,       // news headlines, FII data
            String summary,
            Instant occurredAt
    ) implements MarketEvent {
        public enum SentimentType {
            VERY_BULLISH, BULLISH, NEUTRAL, BEARISH, VERY_BEARISH
        }
    }

    // ── System-level alert ────────────────────────────────────────────────────
    record SystemAlert(
            String eventId,
            AlertLevel level,
            String component,
            String message,
            Instant occurredAt
    ) implements MarketEvent {
        public enum AlertLevel { INFO, WARNING, ERROR, CRITICAL }
    }
}
