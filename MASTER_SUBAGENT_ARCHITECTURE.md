# Master-SubAgent API Architecture
## Market Intelligence Platform v2.0

---

## Architecture Overview

```
                         ┌─────────────────────────────────────────┐
                         │           CLIENT (React UI / curl)       │
                         └──────────────┬──────────────────────────┘
                                        │ POST /api/v2/master/analyze
                                        │ POST /api/v2/master/stream (SSE)
                                        │ GET  /api/v2/agents
                         ┌──────────────▼──────────────────────────┐
                         │         MasterAgentController            │
                         │         /api/v2/master/*                 │
                         │         /api/v2/agents/*                 │
                         └──────────────┬──────────────────────────┘
                                        │
                         ┌──────────────▼──────────────────────────┐
                         │              MasterAgent                 │
                         │                                          │
                         │  1. parseIntent(query) → LLM            │
                         │  2. selectAgents(intent) → Registry      │
                         │  3. runBlocking(RiskAgent) → gate check  │
                         │  4. runParallel(StructuredTaskScope)     │
                         │  5. synthesize(LLM) → response          │
                         └──────────────┬──────────────────────────┘
                                        │
                         ┌──────────────▼──────────────────────────┐
                         │           SubAgentRegistry               │
                         │  Auto-discovers @RegisteredSubAgent beans│
                         │  Routes by intent keyword matching       │
                         │  Manages enable/disable at runtime       │
                         └──┬──────┬──────┬──────┬──────┬──────────┘
    ┌──────────────────┐    │      │      │      │      │      ┌────────────────┐
    │  BLOCKING (runs  │    │      │      │      │      │      │ PARALLEL (runs │
    │  first, gates    │    │      │      │      │      │      │ simultaneously │
    │  all others)     │    │      │      │      │      │      │ on vthreads)   │
    └──────────────────┘    │      │      │      │      │      └────────────────┘
           │                │      │      │      │      │
    ┌──────▼────────┐  ┌───▼──┐ ┌─▼───┐ ┌▼────┐ ┌▼────┐ ┌▼──────────┐ ┌▼────────┐
    │  RiskPosition │  │ NSE  │ │ MCX │ │ US  │ │Deriv│ │Confidence │ │Sentiment│
    │  SubAgent     │  │Opening│ │Comm │ │Corr │ │     │ │Evaluator  │ │& Macro  │
    │               │  │      │ │     │ │     │ │     │ │           │ │         │
    │ Kelly sizing  │  │ORB   │ │Gold │ │NASDAQ│ │IV   │ │Monte Carlo│ │FII/DII  │
    │ VIX gate      │  │Expiry│ │DXY  │ │→IT  │ │PCR  │ │P5/P50/P95 │ │Breadth  │
    │ Drawdown halt │  │Sector│ │Crude│ │Fed  │ │MaxP │ │Grade A-D  │ │VIX trend│
    │               │  │Idx20 │ │EIA  │ │DXY  │ │Strk │ │           │ │         │
    │ id: risk-pos  │  │id:nse│ │id:mcx│ │id:us│ │id:drv│ │id:conf  │ │id:sent  │
    │ priority: 1   │  │ p:10 │ │ p:10│ │p:20 │ │p:15 │ │ p:30    │ │ p:40    │
    │ blocking: YES │  │      │ │     │ │     │ │     │ │           │ │         │
    └───────────────┘  └──────┘ └─────┘ └─────┘ └─────┘ └───────────┘ └─────────┘
           │                │      │      │      │      │
           └────────────────┴──────┴──────┴──────┴──────┘
                                        │
                         ┌──────────────▼──────────────────────────┐
                         │         MasterAgent.synthesize()         │
                         │  LLM combines all AgentResult.analysis() │
                         │  → MARKET VIEW / ACTIONABLE / RISK FLAGS │
                         └──────────────┬──────────────────────────┘
                                        │
                         ┌──────────────▼──────────────────────────┐
                         │         MasterAgentResponse              │
                         │  - synthesis (LLM narrative)             │
                         │  - rankedSignals (sorted by confluence)   │
                         │  - agentResults[] (all 7 outputs)        │
                         │  - orchestrationPlan (what ran & why)    │
                         │  - metadata (elapsed, session, VIX)      │
                         └─────────────────────────────────────────┘
```

---

## Maven Module Structure

```
market-intelligence-platform/
├── core-domain/                    ← Domain contracts (no Spring)
│   └── com.mip.agent/
│       ├── AgentCapability.java    ← Sealed: NSE/MCX/US/Risk/Confidence/Derivatives/Sentiment
│       ├── AgentTask.java          ← Immutable task: Master → SubAgent
│       ├── AgentResult.java        ← Immutable result: SubAgent → Master
│       ├── SubAgent.java           ← Interface all sub-agents implement
│       ├── RegisteredSubAgent.java ← Meta-annotation for auto-discovery
│       ├── MasterAgentRequest.java ← Inbound API request
│       └── MasterAgentResponse.java← Outbound response + StreamEvent sealed hierarchy
│
├── agent-framework/                ← All sub-agents + registry + master
│   └── com.mip.agent/
│       ├── AbstractSubAgent.java   ← Template: timing + timeout + metrics + error wrapping
│       ├── SubAgentRegistry.java   ← Auto-discovery + routing + lifecycle management
│       ├── MasterAgent.java        ← Orchestrator: intent → plan → parallel execute → synthesize
│       └── subagent/
│           ├── NSEOpeningSubAgent.java    ← ORB, expiry, sector, 20 indices
│           ├── MCXCommoditySubAgent.java  ← Gold DXY, Crude EIA, Base Metals
│           ├── USCorrelationSubAgent.java ← NASDAQ→IT, DXY→Gold, Fed events
│           ├── RiskPositionSubAgent.java  ← Kelly, VIX gate, drawdown halt [BLOCKING]
│           ├── ConfidenceSubAgent.java    ← Monte Carlo P5/P50/P95, grade
│           ├── DerivativesSubAgent.java   ← IV, PCR, max pain, strike selection
│           └── SentimentSubAgent.java     ← FII/DII, breadth, VIX trend
│
├── master-agent/                   ← New module: master agent + API v2
│   └── pom.xml                     ← Depends on core-domain + agent-framework
│
└── web-api/                        ← Spring Boot app
    └── com.mip.controller/
        ├── MasterAgentController.java ← /api/v2/master/* + /api/v2/agents/*
        └── [existing v1 controllers still work]
```

---

## API Reference (v2)

### Master Agent

| Method | Endpoint | Description |
|---|---|---|
| `POST` | `/api/v2/master/analyze` | Full analysis, synchronous |
| `POST` | `/api/v2/master/stream` | Full analysis, SSE streaming |
| `GET` | `/api/v2/master/analyze/quick` | Quick analysis via query params |

### Sub-Agent Registry

| Method | Endpoint | Description |
|---|---|---|
| `GET` | `/api/v2/agents` | List all agents + capabilities |
| `GET` | `/api/v2/agents/{id}` | Single agent info |
| `POST` | `/api/v2/agents/{id}/execute` | Direct sub-agent invocation |
| `POST` | `/api/v2/agents/{id}/enable?enabled=true` | Runtime toggle |
| `GET` | `/api/v2/agents/route?intent=...` | Preview routing for intent |

---

## Request / Response Examples

### POST /api/v2/master/analyze

**Request:**
```json
{
  "query": "Give me high ROI NSE setups for today with 90% confidence",
  "primarySymbol": "NIFTY",
  "session": "NSE_OPEN",
  "regime": "TRENDING",
  "vix": 14.5,
  "confluenceScore": 75,
  "capitalINR": 200000,
  "targetROIPct": 90.0,
  "streamResponse": false
}
```

**Response:**
```json
{
  "sessionId": "uuid-...",
  "marketView": "BULLISH",
  "conviction": "HIGH",
  "convictionPct": 68,
  "synthesis": "**MARKET VIEW**: BULLISH with HIGH conviction...",
  "actionable": "BUY NIFTY ATM Call at ORB breakout above 22,350...",
  "riskFlags": "1. VIX spike above 20 invalidates ORB setup...",
  "agentResults": [
    {
      "agentId": "risk-position",
      "agentName": "Risk & Position Sizing",
      "status": "SUCCESS",
      "analysis": "RISK ASSESSMENT — TRADING APPROVED...",
      "confidencePct": 95.0,
      "grade": "A+"
    },
    {
      "agentId": "nse-opening",
      "agentName": "NSE Opening Scanner",
      "status": "SUCCESS",
      "confidencePct": 67.0,
      "grade": "A",
      "signals": [{ "symbol": "NIFTY", "direction": "BUY", "roiTargetT2Pct": 95.0 }]
    }
  ],
  "rankedSignals": [...],
  "plan": {
    "parsedIntent": "Analyze NIFTY for NSE opening with ORB and high-confidence signals",
    "selectedAgents": ["risk-position", "nse-opening", "mcx-commodity", "confidence-eval"],
    "parallelizationStrategy": "BLOCKING_FIRST",
    "rationale": "4 agents selected. risk-position runs first as blocking gate."
  },
  "totalElapsed": "PT4.823S",
  "metadata": { "agentCount": 4, "signalCount": 2, "session": "NSE_OPEN", "vix": 14.5 }
}
```

---

## SSE Event Stream (POST /api/v2/master/stream)

```
event: plan-created
data: {"sessionId":"...","plan":{"selectedAgents":["risk-position","nse-opening","mcx-commodity"],"parallelizationStrategy":"BLOCKING_FIRST"}}

event: agent-started
data: {"sessionId":"...","agentId":"risk-position","agentName":"Risk & Position Sizing"}

event: agent-completed
data: {"sessionId":"...","agentId":"risk-position","status":"SUCCESS","analysis":"TRADING APPROVED...","confidencePct":95.0}

event: agent-started
data: {"sessionId":"...","agentId":"nse-opening","agentName":"NSE Opening Scanner"}

event: agent-started
data: {"sessionId":"...","agentId":"mcx-commodity","agentName":"MCX Commodity Analyst"}

event: agent-completed
data: {"sessionId":"...","agentId":"mcx-commodity","status":"SUCCESS","confidencePct":62.0}

event: agent-completed
data: {"sessionId":"...","agentId":"nse-opening","status":"SUCCESS","confidencePct":67.0}

event: master-synthesis
data: {"sessionId":"...","chunk":"Synthesizing results from 3 agents..."}

event: done
data: {"sessionId":"...","marketView":"BULLISH","synthesis":"...full response..."}
```

---

## Key Design Decisions

### Why Blocking Phase for Risk Agent?

The `RiskPositionSubAgent` is marked `isBlocking = true` and `priority = 1`. This means:
1. It always runs **before** any parallel analysis agents
2. If VIX > 28, drawdown > 20%, or positions ≥ 4 — **all other agents are skipped**
3. No signals are generated when the risk gate fails
4. This prevents the system from generating trade ideas it can't safely execute

### Why Java 21 StructuredTaskScope?

Parallel agents use `StructuredTaskScope.ShutdownOnSuccess<Void>` (Java 21):
- Each sub-agent gets its own virtual thread (no thread pool exhaustion)
- Master waits for **all** to complete within `OVERALL_TIMEOUT` (60s)
- Individual agents enforce their own timeout via `AbstractSubAgent.executeWithTimeout()`
- If any agent times out, it returns `AgentResult.timeout()` — others continue
- No `CompletableFuture` chains, no callback hell

### Why Sealed `AgentCapability`?

Pattern-matching on sealed types (`switch (capability)`) is exhaustive at compile time.
Adding a new capability type forces the compiler to require handling in all switch expressions.
No more `default` catch-all that silently ignores new capability types.

### Agent Priority System

| Priority | Agent | Reason |
|---|---|---|
| 1 | RiskPosition | Always first — gate for all others |
| 10 | NSEOpening | Primary signal source for equity |
| 10 | MCXCommodity | Primary signal source for commodities |
| 15 | Derivatives | Builds on NSE/MCX context |
| 20 | USCorrelation | Context for tomorrow's NSE setup |
| 30 | ConfidenceEval | Evaluates strategy quality after signals |
| 40 | Sentiment | Supporting context, lowest urgency |

---

## Adding a New Sub-Agent (3 steps)

1. **Create the class** extending `AbstractSubAgent`:
   ```java
   @RegisteredSubAgent(id = "my-agent", name = "My Agent", priority = 25, tags = {"custom"})
   public class MySubAgent extends AbstractSubAgent {
       @Override public String agentId() { return "my-agent"; }
       @Override public AgentCapability capability() { return new AgentCapability.NSECapability(); }
       @Override protected AgentResult doExecute(AgentTask task) { /* your logic */ }
   }
   ```

2. **Register as Spring bean** — `@RegisteredSubAgent` includes `@Component`, so Spring will auto-detect it.

3. **Test routing** — hit `GET /api/v2/agents/route?intent=your+intent+here` to confirm the new agent appears in the selected list.

No changes to `MasterAgent`, `SubAgentRegistry`, or any controller required.
