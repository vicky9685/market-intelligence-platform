package com.trading.data.kafka;

import com.trading.core.events.MarketEvent;
import com.trading.core.model.MarketData;
import com.trading.core.model.OHLCV;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;
import org.springframework.stereotype.Service;

import java.util.concurrent.CompletableFuture;

/**
 * Market Data Kafka Producer — publishes all market events to the correct topics.
 *
 * Topic Strategy:
 *   market.ticks.nse          — NSE equity/F&O real-time ticks
 *   market.ticks.mcx          — MCX commodity real-time ticks
 *   market.candles.{tf}       — OHLCV candles by timeframe
 *   trading.signals           — Generated trading signals
 *   trading.orders            — Order lifecycle events
 *   analysis.breakouts        — Breakout alerts
 *   analysis.sentiment        — Sentiment alerts from news agent
 *
 * Design Pattern: Publisher in Publish-Subscribe.
 * Java 21: Virtual threads for non-blocking sends (CompletableFuture).
 * Spring Kafka: KafkaTemplate with async callbacks and dead-letter handling.
 */
@Service
public class MarketDataProducer {

    private static final Logger log = LoggerFactory.getLogger(MarketDataProducer.class);

    // Kafka topics
    public static final String TOPIC_NSE_TICKS       = "market.ticks.nse";
    public static final String TOPIC_MCX_TICKS        = "market.ticks.mcx";
    public static final String TOPIC_CANDLES_PREFIX   = "market.candles.";
    public static final String TOPIC_SIGNALS          = "trading.signals";
    public static final String TOPIC_ORDERS           = "trading.orders";
    public static final String TOPIC_BREAKOUTS        = "analysis.breakouts";
    public static final String TOPIC_VOLATILITY       = "analysis.volatility";
    public static final String TOPIC_SENTIMENT        = "analysis.sentiment";
    public static final String TOPIC_OI               = "analysis.oi";
    public static final String TOPIC_SYSTEM           = "system.alerts";

    private final KafkaTemplate<String, Object> kafkaTemplate;
    private final Counter publishCounter;
    private final Counter publishErrorCounter;

    public MarketDataProducer(KafkaTemplate<String, Object> kafkaTemplate,
                               MeterRegistry meterRegistry) {
        this.kafkaTemplate   = kafkaTemplate;
        this.publishCounter  = Counter.builder("kafka.published.total").register(meterRegistry);
        this.publishErrorCounter = Counter.builder("kafka.publish.errors").register(meterRegistry);
    }

    // ── Tick publishing ───────────────────────────────────────────────────────

    /**
     * Publish a raw market tick.
     * Partition key = symbol (ensures ordering per instrument).
     */
    public CompletableFuture<SendResult<String, Object>> publishTick(MarketData tick) {
        String topic = switch (tick.exchange()) {
            case MCX, NCDEX -> TOPIC_MCX_TICKS;
            default          -> TOPIC_NSE_TICKS;
        };
        return send(topic, tick.symbol(), new MarketEvent.TickReceived(
                java.util.UUID.randomUUID().toString(), tick, tick.timestamp()));
    }

    // ── OHLCV candle publishing ───────────────────────────────────────────────

    /**
     * Publish a closed OHLCV candle to the appropriate timeframe topic.
     * Topic: market.candles.{timeframe_lowercase}
     */
    public CompletableFuture<SendResult<String, Object>> publishCandle(OHLCV candle) {
        String topic = TOPIC_CANDLES_PREFIX + candle.timeframe().name().toLowerCase();
        return send(topic, candle.symbol(), new MarketEvent.CandleFormed(
                java.util.UUID.randomUUID().toString(), candle, candle.isClosed(), candle.closeTime()));
    }

    // ── Event publishing ──────────────────────────────────────────────────────

    /**
     * Publish any MarketEvent to the appropriate topic using pattern matching.
     */
    public CompletableFuture<SendResult<String, Object>> publishEvent(MarketEvent event) {
        String topic = switch (event) {
            case MarketEvent.TickReceived e       -> TOPIC_NSE_TICKS;
            case MarketEvent.CandleFormed e       -> TOPIC_CANDLES_PREFIX + e.candle().timeframe().name().toLowerCase();
            case MarketEvent.SignalGenerated e    -> TOPIC_SIGNALS;
            case MarketEvent.OrderEvent e         -> TOPIC_ORDERS;
            case MarketEvent.PositionEvent e      -> TOPIC_ORDERS;
            case MarketEvent.BreakoutDetected e   -> TOPIC_BREAKOUTS;
            case MarketEvent.VolatilityAlert e    -> TOPIC_VOLATILITY;
            case MarketEvent.OISpike e            -> TOPIC_OI;
            case MarketEvent.SentimentAlert e     -> TOPIC_SENTIMENT;
            case MarketEvent.SystemAlert e        -> TOPIC_SYSTEM;
        };

        String key = eventKey(event);
        return send(topic, key, event);
    }

    // ── Batch publishing ──────────────────────────────────────────────────────

    /**
     * Publish multiple events in bulk.
     * Uses Java 21 virtual threads for parallel sends.
     */
    public void publishBatch(java.util.List<MarketEvent> events) {
        events.forEach(event ->
                publishEvent(event)
                        .exceptionally(ex -> {
                            log.error("Failed to publish event {}: {}", event.eventId(), ex.getMessage());
                            publishErrorCounter.increment();
                            return null;
                        })
        );
    }

    // ── Private helpers ───────────────────────────────────────────────────────

    private CompletableFuture<SendResult<String, Object>> send(String topic, String key, Object value) {
        var record = new ProducerRecord<String, Object>(topic, key, value);

        return kafkaTemplate.send(record)
                .whenComplete((result, ex) -> {
                    if (ex != null) {
                        publishErrorCounter.increment();
                        log.error("Failed to send to topic={} key={}: {}", topic, key, ex.getMessage());
                    } else {
                        publishCounter.increment();
                        log.trace("Published to {}:{} offset={}", topic, key,
                                result.getRecordMetadata().offset());
                    }
                });
    }

    private String eventKey(MarketEvent event) {
        return switch (event) {
            case MarketEvent.TickReceived e      -> e.tick().symbol();
            case MarketEvent.CandleFormed e      -> e.candle().symbol();
            case MarketEvent.SignalGenerated e   -> e.signal().symbol();
            case MarketEvent.OrderEvent e        -> e.order().symbol();
            case MarketEvent.PositionEvent e     -> e.symbol();
            case MarketEvent.BreakoutDetected e  -> e.symbol();
            case MarketEvent.VolatilityAlert e   -> e.underlyingSymbol();
            case MarketEvent.OISpike e           -> e.symbol();
            case MarketEvent.SentimentAlert e    -> e.symbol();
            case MarketEvent.SystemAlert e       -> e.component();
        };
    }
}
