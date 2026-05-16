# Market Intelligence Platform — Architecture Blueprint
## Java 21 + Spring AI Multi-Agent System for NSE/MCX Institutional Trading

---

## Table of Contents
1. [System Overview](#system-overview)
2. [Architecture Diagram](#architecture-diagram)
3. [Module Structure](#module-structure)
4. [Java 21 Design Patterns](#java-21-design-patterns)
5. [Multi-Agent Framework](#multi-agent-framework)
6. [Data Structures & Algorithms](#data-structures--algorithms)
7. [Strategy Engine](#strategy-engine)
8. [Risk & Derivatives Engine](#risk--derivatives-engine)
9. [Event-Driven Pipeline](#event-driven-pipeline)
10. [RAG & Vector Store](#rag--vector-store)
11. [Configuration & Deployment](#configuration--deployment)
12. [Institutional Strategy Reference](#institutional-strategy-reference)

---

## 1. System Overview

The **Market Intelligence Platform** is an institutional-grade, AI-powered trading analytics system built on:

| Component | Technology |
|-----------|-----------|
| Language  | Java 21 (LTS) with Virtual Threads (Project Loom) |
| AI Framework | Spring AI 1.0 with OpenAI GPT-4o / Claude |
| Application | Spring Boot 3.4 + Spring WebFlux |
| Messaging | Apache Kafka 3.7 (event-driven market data) |
| Vector Store | pgvector + Spring AI VectorStore (RAG) |
| Build | Maven 3.x multi-module |
| Monitoring | Micrometer + Prometheus + Grafana |

**Markets covered:** NSE Equity, NSE F&O (Nifty/BankNifty/FinNifty), MCX Commodities (Gold/Silver/Crude/NatGas), Currency Derivatives

---

## 2. Architecture Diagram

```
┌─────────────────────────────────────────────────────────────────────────────┐
│                     MARKET INTELLIGENCE PLATFORM                            │
│                        Java 21 + Spring AI                                 │
└─────────────────────────────────────────────────────────────────────────────┘

    User / Dashboard / REST Clients
           │  POST /api/v1/analyze
           │  SSE  /api/v1/analyze/stream
           ▼
┌──────────────────────────────────────────────────────────┐
│              WebFlux REST API Layer                       │
│        MarketIntelligenceController (ReactorΩ)           │
└────────────────────────┬─────────────────────────────────┘
                         │
                         ▼
┌──────────────────────────────────────────────────────────┐
│          ORCHESTRATOR AGENT (Supervisor Pattern)         │
│   ┌─────────────────────────────────────────────────┐   │
│   │  Spring AI ChatClient + Tool Calling            │   │
│   │  Structured Concurrency (Java 21 Loom)          │   │
│   │  Chain of Responsibility Routing                │   │
│   └─────────────────────────────────────────────────┘   │
└───┬──────────────┬───────────────┬──────────────┬────────┘
    │ (parallel)   │               │              │
    ▼              ▼               ▼              ▼
┌────────┐  ┌────────────┐  ┌──────────┐  ┌──────────────┐
│SCANNER │  │   RISK /   │  │ SIGNAL / │  │    NEWS /    │
│ AGENT  │  │DERIVATIVES │  │STRATEGY  │  │ SENTIMENT    │
│        │  │   AGENT    │  │  AGENT   │  │   AGENT      │
│• ORB   │  │• B-S model │  │• VWAP    │  │• FII/DII     │
│• VWAP  │  │• Greeks    │  │• STrend  │  │• Macro cues  │
│• OI    │  │• IV Surface│  │• BackTest│  │• Earnings    │
│• Sector│  │• Iron Cond │  │• Monte C │  │• RBI/FOMC    │
└────────┘  └────────────┘  └──────────┘  └──────────────┘
    │              │               │              │
    └──────────────┴───────────────┴──────────────┘
                         │
              ┌──────────┴──────────┐
              ▼                     ▼
    ┌─────────────────┐   ┌─────────────────────┐
    │  STRATEGY ENGINE│   │   RISK ENGINE       │
    │  (Sealed Types) │   │   (Black-Scholes)   │
    │  VwapMomentum   │   │   Greeks Calculator  │
    │  Supertrend     │   │   IV Surface         │
    │  MeanReversionBB│   │   Kelly Criterion    │
    │  OpeningRangeBO │   │   VaR / Stress Test  │
    │  IronCondor     │   │   MCX Margin Calc    │
    └────────┬────────┘   └──────────┬──────────┘
             │                       │
             └──────────┬────────────┘
                        ▼
    ┌───────────────────────────────────────────┐
    │         EVENT-DRIVEN DATA PIPELINE        │
    │  ┌─────────────┐   ┌──────────────────┐  │
    │  │ Ring Buffer │   │  Kafka Topics    │  │
    │  │ (OHLCV)     │   │  market.ticks.*  │  │
    │  │ O(1) push   │   │  trading.signals │  │
    │  │ O(1) read   │   │  analysis.*      │  │
    │  └─────────────┘   └──────────────────┘  │
    └───────────────────────────────────────────┘
                        │
                        ▼
    ┌───────────────────────────────────────────┐
    │         RAG / VECTOR STORE (pgvector)     │
    │  ┌─────────────────────────────────────┐  │
    │  │  Strategy Knowledge Base            │  │
    │  │  • VWAP rules + historical setups   │  │
    │  │  • Iron Condor playbook             │  │
    │  │  • Risk management guidelines       │  │
    │  │  • MCX seasonality patterns         │  │
    │  │  Spring AI EmbeddingModel (3072-d)  │  │
    │  └─────────────────────────────────────┘  │
    └───────────────────────────────────────────┘
```

---

## 3. Module Structure

```
market-intelligence-platform/           ← Parent Maven POM
├── core-domain/                        ← Shared domain models (Java 21 Records)
│   └── com.trading.core
│       ├── model/
│       │   ├── MarketData.java         ← Tick data record
│       │   ├── OHLCV.java              ← Candle record with derived analytics
│       │   ├── Instrument.java         ← Sealed: Equity|Future|Option|Commodity|Currency
│       │   ├── TradingSignal.java      ← Signal record with R:R, expiry, confidence
│       │   ├── Order.java              ← Sealed: Market|Limit|SL|BracketOrder|etc.
│       │   └── GreeksData.java         ← Options Greeks snapshot record
│       └── events/
│           └── MarketEvent.java        ← Sealed event hierarchy for Kafka/EventBus
│
├── risk-engine/                        ← Options analytics engine
│   └── com.trading.risk
│       ├── BlackScholesCalculator.java ← European pricing + full Greeks
│       ├── GreeksCalculator.java       ← Portfolio-level aggregation
│       ├── VolatilitySurface.java      ← IV surface construction
│       ├── PositionRiskManager.java    ← VaR, stress tests, drawdown
│       └── MarginCalculator.java       ← NSE SPAN + MCX margin logic
│
├── strategy-engine/                    ← Trading strategies (sealed type hierarchy)
│   └── com.trading.strategy
│       ├── base/
│       │   └── TradingStrategy.java    ← Sealed: VWAP|Supertrend|MeanReversion|ORB|IC|BCS
│       ├── backtest/
│       │   ├── BacktestEngine.java     ← Walk-forward backtester
│       │   └── MonteCarloSimulator.java← Forward test distribution
│       └── indicators/
│           └── IndicatorService.java   ← RSI, MACD, ADX, BB, EMA, ATR
│
├── agent-framework/                    ← Spring AI multi-agent system
│   └── com.trading.agents
│       ├── base/BaseAgent.java         ← Abstract: Template Method + metrics
│       ├── orchestrator/
│       │   └── MarketOrchestratorAgent.java ← Supervisor + Structured Concurrency
│       ├── scanner/
│       │   └── MarketScannerAgent.java ← Breakouts, ORB, VWAP, sector rotation
│       ├── risk/
│       │   └── RiskDerivativesAgent.java ← Greeks, Iron Condor, position sizing
│       ├── strategy/
│       │   └── SignalStrategyAgent.java ← Signals, backtest, Monte Carlo
│       └── sentiment/
│           └── NewsSentimentAgent.java  ← FII/DII, macro, earnings, VIX
│
├── data-pipeline/                      ← Kafka + reactive data pipeline
│   └── com.trading.data
│       ├── feed/
│       │   └── RingBuffer.java         ← Thread-safe O(1) circular buffer
│       ├── kafka/
│       │   ├── MarketDataProducer.java ← Pattern-matched topic routing
│       │   └── MarketDataConsumer.java ← Streaming candle builder
│       └── rag/
│           └── StrategyVectorStore.java← Spring AI VectorStore + knowledge seeding
│
└── web-api/                            ← REST + SSE endpoints
    └── com.trading.api
        ├── MarketIntelligenceApplication.java ← Spring Boot entry point
        ├── MarketIntelligenceController.java  ← WebFlux REST + SSE
        └── resources/application.yml          ← Full configuration
```

---

## 4. Java 21 Design Patterns

### 4.1 Sealed Interfaces + Records = Algebraic Data Types

The platform uses Java 21's **sealed interfaces** combined with **records** to create safe, exhaustive type hierarchies that eliminate null-checks and enable compiler-verified pattern matching.

```java
// Sealed Instrument hierarchy — exhaustive switch, no defaults needed
public sealed interface Instrument
    permits Instrument.Equity, Instrument.Future,
            Instrument.Option, Instrument.Commodity, Instrument.Currency { }

// Usage — compiler verifies ALL cases handled
String margin = switch (instrument) {
    case Equity eq       -> "No margin (cash)";
    case Future fut      -> "SPAN + Exposure";
    case Option opt      -> "Option buyer: premium; Seller: SPAN";
    case Commodity cmd   -> "MCX SPAN margin";
    case Currency ccy    -> "CDS margin";
};  // ← No default needed — compiler guarantees exhaustiveness
```

### 4.2 Virtual Threads (Project Loom) — Java 21

Virtual threads are used throughout for **non-blocking concurrent agent execution**:

```java
// Structured Concurrency: run all 4 agents in parallel, fail-fast if any fails
try (var scope = new StructuredTaskScope.ShutdownOnFailure()) {
    var scan = scope.fork(() -> scannerAgent.execute(query, ctx).content());
    var risk = scope.fork(() -> riskAgent.execute(query, ctx).content());
    var strat = scope.fork(() -> strategyAgent.execute(query, ctx).content());
    var sent = scope.fork(() -> sentimentAgent.execute(query, ctx).content());
    scope.join().throwIfFailed();
    return synthesize(scan.get(), risk.get(), strat.get(), sent.get());
}

// Virtual threads for background tasks (non-blocking, no OS thread waste)
Thread.ofVirtual().name("rag-seeder").start(vectorStore::seedKnowledgeBase);
```

### 4.3 Records for Value Objects

All domain objects are **immutable records** — thread-safe, no defensive copying needed:

```java
public record OHLCV(
    String symbol, Timeframe timeframe,
    BigDecimal open, BigDecimal high, BigDecimal low, BigDecimal close,
    long volume, BigDecimal openInterest, Instant openTime, Instant closeTime,
    boolean isClosed
) {
    // Compact constructor for validation
    public OHLCV {
        if (high.compareTo(low) < 0)
            throw new IllegalArgumentException("high < low");
    }
    // Derived methods — computed, not stored
    public BigDecimal body()        { return close.subtract(open).abs(); }
    public BigDecimal typicalPrice(){ return high.add(low).add(close).divide(BD3); }
    public boolean isDoji()         { return bodyRatio().compareTo(new BigDecimal("0.10")) < 0; }
}
```

### 4.4 Pattern Matching in Switch (Java 21)

Used extensively for type-safe domain logic:

```java
// Pattern matching for Order description — exhaustive, type-safe
static String describe(Order order) {
    return switch (order) {
        case MarketOrder mo        -> "MKT %s %s x%.0f".formatted(mo.side(), mo.symbol(), mo.quantity());
        case LimitOrder lo         -> "LMT %s %s @ %.2f".formatted(lo.side(), lo.symbol(), lo.limitPrice());
        case StopLossOrder sl      -> "SL trigger=%.2f".formatted(sl.triggerPrice());
        case BracketOrder bo       -> "BO entry=%.2f sl=%.2f".formatted(bo.entryPrice(), bo.stopLossOffset());
        case CoverOrder co         -> "CO sl=%.2f".formatted(co.stopLossPrice());
        case OptionsOrder oo       -> "OPT %s %.0f%s".formatted(oo.underlyingSymbol(), oo.strikePrice(), oo.optionType());
        case StopLossLimitOrder sl -> "SLL %.2f/%.2f".formatted(sl.triggerPrice(), sl.limitPrice());
    };
}
```

---

## 5. Multi-Agent Framework

### 5.1 Agent Hierarchy & Design Patterns

| Pattern | Application |
|---------|------------|
| **Template Method** | `BaseAgent` defines the pipeline; subclasses plug in system prompt + tools |
| **Supervisor** | `MarketOrchestratorAgent` routes to specialized sub-agents |
| **Strategy** | Each `TradingStrategy` implementation is interchangeable |
| **Decorator** | Micrometer metrics wrap all agent executions transparently |
| **Chain of Responsibility** | Signal validation pipeline: scanner → risk check → strategy → sentiment confirmation |
| **Observer / Pub-Sub** | `MarketEvent` published to Kafka; agents subscribe to relevant topics |
| **Command** | Each backtest run is an encapsulated, replayable command object |
| **Repository + RAG** | `StrategyVectorStore` retrieves relevant knowledge before each agent call |

### 5.2 Spring AI Integration

```
ChatClient (Spring AI)
    └── system(prompt)           ← Domain expertise injected per agent
        └── user(enrichedQuery)  ← Context + RAG + conversation history
            └── tools(...)       ← @Tool methods = callable functions
                └── stream()/call() ← Streaming or sync LLM response
```

**Tool Calling Flow (ReAct Loop):**
```
User Query → LLM decides which @Tool to call → Tool executes (market data/calculations)
          → LLM receives tool result → LLM decides if more tools needed
          → Final synthesis → Agent Response
```

### 5.3 Memory Architecture

Each `BaseAgent` maintains:
- **Short-term memory:** `ArrayDeque<Map>` — last 20 conversation turns (in-memory)
- **Long-term memory:** `VectorStore` (pgvector) — strategy knowledge, trade outcomes
- **Working memory:** `Map<String, Object> context` — current market state, symbol, timeframe

---

## 6. Data Structures & Algorithms

### 6.1 Ring Buffer (Circular Buffer) for OHLCV Data

**Why Ring Buffer?** Market data streams are infinite. We need the last N candles for indicator computation with O(1) push and no garbage-collection pressure.

```
Ring Buffer internal layout (capacity=8, size=8, writeIdx=3):

Physical array: [ C6 | C7 | C8 | C1 | C2 | C3 | C4 | C5 ]
                  0    1    2    3←writeIdx  ...
Logical order:  [oldest=C1 ... newest=C8]
                  (writeIdx is the oldest when full)

push(C9): buffer[3] = C9; writeIdx = (3+1)%8 = 4
         → C2 becomes oldest, C9 is newest
```

**Operations:**
- `push(T)` — O(1) amortized; no allocation
- `get(i)` — O(1) via index arithmetic `(writeIdx + i) % capacity`
- `lastN(n)` — O(N) snapshot for indicator computation
- `computeRolling()` — O(N) rolling statistic without holding the lock

**Concurrent safety:** `ReentrantReadWriteLock` — multiple readers, single writer.

### 6.2 Order Book — Priority Queue

```java
// Bid book: max-heap by price (highest bid first)
PriorityQueue<Order> bids = new PriorityQueue<>(
    Comparator.comparing((Order o) -> ((LimitOrder) o).limitPrice()).reversed()
);
// Ask book: min-heap by price (lowest ask first)
PriorityQueue<Order> asks = new PriorityQueue<>(
    Comparator.comparing((Order o) -> ((LimitOrder) o).limitPrice())
);
```

### 6.3 Concurrent Data Structures

| Structure | Usage |
|-----------|-------|
| `ConcurrentHashMap<String, RingBuffer<OHLCV>>` | Per-symbol OHLCV cache |
| `ConcurrentHashMap<String, AtomicReference<MarketData>>` | Latest tick per symbol |
| `LinkedBlockingDeque` | Agent conversation history (bounded) |
| `StructuredTaskScope` | Java 21 parallel agent execution with lifecycle management |
| `AtomicLong` | Thread-safe metrics counters |

### 6.4 Indicator Computation Algorithms

| Indicator | Algorithm | Complexity |
|-----------|-----------|-----------|
| VWAP | Running cumulative (TPV/Volume) | O(1) per tick |
| EMA | Exponential smoothing k=2/(n+1) | O(1) per tick |
| RSI | Wilder's smoothing on up/down moves | O(n) init, O(1) update |
| ATR | True Range with RMA smoothing | O(1) per candle |
| Bollinger Bands | Rolling SMA + std dev | O(n) rolling window |
| Supertrend | ATR-based upper/lower bands with persistence | O(1) per candle |

---

## 7. Strategy Engine

### 7.1 Sealed Strategy Hierarchy

```
TradingStrategy (sealed interface)
├── VwapMomentum       — record(vwapDeviationEntry, volumeRatioMin, rsiMin, rsiMax, ...)
├── Supertrend         — record(atrPeriod, multiplier, confirmationCandles)
├── MeanReversionBB    — record(bbPeriod, bbStdDev, rsiOversold, rsiOverbought, ...)
├── OpeningRangeBreak  — record(orbMinutes, volumeMultiplier, minRangePct)
├── IronCondor         — record(targetDelta, wingWidth, minIvRank, entryDte, ...)
└── BullCallSpread     — record(longStrikeDeltaTarget, shortStrikeDeltaTarget, ...)
```

Each strategy is a **pure record** — zero mutable state. Configuration via constructor, evaluation via `evaluate(List<OHLCV>)`.

### 7.2 Walk-Forward Backtesting

```
Total data period:  [─────────────────────────────────────────────]
                     2022-01-01                            2025-12-31

Walk-Forward Folds (6 folds, 60-day in-sample + 20-day out-of-sample):

Fold 1: [IN-SAMPLE: 60d][OOS: 20d]
Fold 2:         [IN-SAMPLE: 60d][OOS: 20d]
Fold 3:                 [IN-SAMPLE: 60d][OOS: 20d]
...and so on

Metrics per fold: Sharpe, Sortino, Calmar, Win Rate, Profit Factor, Max DD
Aggregate: Average of OOS metrics = true out-of-sample performance
```

### 7.3 Monte Carlo Simulation

- N=10,000 simulation paths over T=252 trading days
- Each path: random win/loss draws from empirical distribution
- Output: P5/P25/P50/P75/P95 equity distribution + max drawdown percentiles
- Use: Forward-test confidence intervals, probability of ruin calculation

---

## 8. Risk & Derivatives Engine

### 8.1 Black-Scholes Implementation

Inputs: S (spot), K (strike), T (time), r (rate), v (IV), q (dividend), type (CE/PE)

```
d1 = [ln(S/K) + (r - q + σ²/2)·T] / (σ·√T)
d2 = d1 - σ·√T

Call price = S·e^(-q·T)·N(d1) - K·e^(-r·T)·N(d2)
Put  price = K·e^(-r·T)·N(-d2) - S·e^(-q·T)·N(-d1)

Delta (CE) = e^(-q·T)·N(d1)       Delta (PE) = e^(-q·T)·[N(d1) - 1]
Gamma      = e^(-q·T)·n(d1) / (S·σ·√T)
Theta (CE) = -[S·e^(-q·T)·n(d1)·σ / (2√T)] - r·K·e^(-r·T)·N(d2) + q·S·e^(-q·T)·N(d1)
Vega       = S·e^(-q·T)·n(d1)·√T / 100        (per 1% IV change)
Rho (CE)   = K·T·e^(-r·T)·N(d2) / 100
```

Normal CDF: Abramowitz & Stegun approximation (accurate to 7 decimal places)
IV Solver: Newton-Raphson with bisection fallback (100 iterations, 1e-8 tolerance)

### 8.2 Position Sizing Formulas

**Kelly Criterion:**
```
f* = W - (1-W)/R        where W = win rate, R = avg_win/avg_loss
Half Kelly = f*/2       (conservative — recommended for trading)
```

**Fixed Fractional:**
```
Shares = (Capital × Risk%) / (Entry - StopLoss)
```

**Value at Risk (VaR):**
```
Daily VaR (95%) = Portfolio Value × σ_daily × 1.645
```

---

## 9. Event-Driven Pipeline

### 9.1 Kafka Topic Architecture

| Topic | Partition Key | Purpose |
|-------|--------------|---------|
| `market.ticks.nse` | symbol | NSE equity + F&O ticks |
| `market.ticks.mcx` | symbol | MCX commodity ticks |
| `market.candles.m1` | symbol | 1-min OHLCV candles |
| `market.candles.m5` | symbol | 5-min OHLCV candles |
| `market.candles.h1` | symbol | 1-hour candles |
| `trading.signals` | symbol | Agent-generated signals |
| `trading.orders` | orderId | Order lifecycle events |
| `analysis.breakouts` | symbol | Breakout detection alerts |
| `analysis.volatility` | symbol | IV regime alerts |
| `analysis.oi` | symbol | Open Interest spikes |
| `analysis.sentiment` | sector | Sentiment alerts |
| `system.alerts` | component | System health events |

**Pattern-matched topic routing** (Java 21):
```java
String topic = switch (event) {
    case TickReceived e      -> TOPIC_NSE_TICKS;
    case CandleFormed e      -> "market.candles." + e.candle().timeframe().name().toLowerCase();
    case SignalGenerated e   -> TOPIC_SIGNALS;
    case BreakoutDetected e  -> TOPIC_BREAKOUTS;
    // ... all cases handled by compiler
};
```

### 9.2 WebFlux Reactive Pipeline

```
NSE/MCX Feed → [Kafka Consumer] → [Reactive Stream (Flux)]
    → [Candle Builder (5-min window)] → [RingBuffer.push()]
    → [Indicator Calculator] → [Strategy.evaluate()]
    → [Signal if triggered] → [Kafka Producer → trading.signals]
    → [SSE Stream to Dashboard]
```

---

## 10. RAG & Vector Store

### 10.1 Knowledge Base Categories

| Category | Content |
|----------|---------|
| `vwap_momentum` | VWAP strategy rules, entry/exit conditions, win rates |
| `iron_condor` | IC setup rules, management, adjustment playbook |
| `supertrend` | Supertrend parameters, entry conditions, exit rules |
| `orb` | ORB window sizes, confirmation rules, time stops |
| `mcx_gold` | Gold MCX seasonal patterns, correlation with COMEX, margins |
| `risk_management` | Kelly criterion, position sizing, daily loss limits |
| `market_breadth` | PCR interpretation, advance/decline, VIX levels |
| `trade_outcome` | Historical trade setups with actual outcomes (ongoing learning) |

### 10.2 RAG Flow per Agent Call

```
User Query: "What is the best setup for Nifty today?"
    ↓
EmbeddingModel.embed(query) → [3072-dim vector]
    ↓
pgvector.similaritySearch(vector, topK=3, threshold=0.60)
    ↓
Retrieved docs: ["VWAP strategy rules", "Market breadth interpretation", ...]
    ↓
Injected into system prompt → enriched context → LLM generates response
```

---

## 11. Configuration & Deployment

### 11.1 Key application.yml Settings

```yaml
spring.threads.virtual.enabled: true   # Java 21 virtual threads for ALL thread pools
spring.ai.openai.chat.options.model: gpt-4o
spring.ai.openai.chat.options.temperature: 0.1   # Low for deterministic trading analysis
spring.ai.vectorstore.pgvector.index-type: HNSW  # Approximate nearest neighbor
resilience4j.ratelimiter.instances.llm-calls.limit-for-period: 60  # LLM rate limiting
```

### 11.2 Deployment Stack

```
┌─────────────────────────────────────────────┐
│  Docker Compose / Kubernetes                │
│                                             │
│  ┌──────────────┐  ┌─────────────────────┐ │
│  │  App Server  │  │  PostgreSQL + pgvec │ │
│  │  Java 21     │  │  (VectorStore + DB)  │ │
│  │  Spring Boot │  └─────────────────────┘ │
│  └──────────────┘                           │
│  ┌──────────────┐  ┌─────────────────────┐ │
│  │  Kafka 3.7   │  │  Prometheus/Grafana │ │
│  │  (3 brokers) │  │  (Monitoring)        │ │
│  └──────────────┘  └─────────────────────┘ │
└─────────────────────────────────────────────┘
```

---

## 12. Institutional Strategy Reference

### 12.1 NSE Intraday Strategies

| Strategy | Timeframe | Win Rate* | R:R | Market Regime |
|----------|-----------|-----------|-----|---------------|
| VWAP Momentum | 5m, 15m | 58% | 1.8 | Trending |
| Opening Range Breakout (15min) | 15m | 55% | 1.7 | Trending |
| Supertrend (3×ATR) | 15m, H1 | 56% | 2.1 | Trending |
| Bollinger Band Reversion | H1, D1 | 63% | 1.4 | Ranging |

*Historical backtest estimates on Nifty/BankNifty 2022–2024

### 12.2 NSE F&O Premium Selling

| Strategy | DTE Entry | IV Rank | Win Rate* | Notes |
|----------|-----------|---------|-----------|-------|
| Iron Condor (Nifty weekly) | 25–35 | >50 | 68–72% | Close at 50% profit |
| Short Strangle (BankNifty) | 7–14 | >65 | 62% | Wide strikes, strict SL |
| Bull Call Spread | 20–30 | Any | 54% | Defined risk, low cost |
| Covered Call (stock) | Monthly | >50 | 75% | Reduces equity cost |

### 12.3 MCX Commodity Strategies

| Commodity | Strategy | Key Driver |
|-----------|----------|-----------|
| Gold | Trend-following (Supertrend D1) | COMEX Gold + USD/INR |
| Silver | Mean reversion intraday | Gold:Silver ratio reversion |
| Crude Oil | Momentum (H1) | OPEC news + USD + inventory data |
| Natural Gas | Range strategy (BB 4H) | Weather seasonality + storage data |

### 12.4 Risk Parameters (Institutional)

| Parameter | Value | Rule |
|-----------|-------|------|
| Max risk per trade | 2% of capital | Hard limit |
| Daily loss limit | 3% of capital | Stop trading for day |
| Margin utilization | < 40% | NSE requirement + buffer |
| Options overnight | SL mandatory | Never hold naked short overnight |
| Weekly expiry exit | By 2:30 PM | Gamma risk management |
| Drawdown rule | >10% DD → 50% size reduction | Capital preservation |

---

*Built with Java 21 + Spring AI 1.0 + Spring Boot 3.4*
*© 2026 Market Intelligence Platform — NSE/MCX Institutional Grade*
