package com.mip.agent;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Inbound request to the Master Agent API.
 *
 * Clients can send either:
 *   A) Natural language query — master parses intent and routes to sub-agents
 *   B) Structured request — explicit symbol + session + params
 *
 * Java 21: Record with compact constructor + builder-style factory methods.
 */
public record MasterAgentRequest(
        String sessionId,               // Groups SSE events for this request
        String query,                   // Natural-language: "Give me high ROI NSE setups"
        String primarySymbol,           // Override: "NIFTY", "GOLD", "BANKNIFTY"
        String session,                 // Override: NSE_OPEN, MCX_EVENING, US_OPEN
        String regime,                  // TRENDING, SIDEWAYS, HIGH_VOLATILITY, EXPIRY_WEEK
        double vix,                     // India VIX (default 15.0)
        int confluenceScore,            // Required confluence (default 70)
        double capitalINR,              // Capital to deploy (default 100,000)
        double targetROIPct,            // Target annual ROI % (default 90.0)
        List<String> agentFilter,       // Optional: run only these agent IDs
        boolean streamResponse,         // Stream via SSE or return as single JSON?
        Map<String, Object> params      // Extra agent-specific overrides
) {
    public MasterAgentRequest {
        if (sessionId == null || sessionId.isBlank()) sessionId = UUID.randomUUID().toString();
        if (query == null) query = "";
        if (primarySymbol == null) primarySymbol = "NIFTY";
        if (session == null || session.isBlank()) session = "AUTO";
        if (regime == null) regime = "TRENDING";
        if (vix <= 0) vix = 15.0;
        if (confluenceScore <= 0 || confluenceScore > 100) confluenceScore = 70;
        if (capitalINR <= 0) capitalINR = 100_000.0;
        if (targetROIPct <= 0) targetROIPct = 90.0;
        if (agentFilter == null) agentFilter = List.of();
        if (params == null) params = Map.of();
    }

    // ── Factory helpers ───────────────────────────────────────────────────────

    /** Minimal request from a natural-language query. */
    public static MasterAgentRequest fromQuery(String query) {
        return new MasterAgentRequest(
                UUID.randomUUID().toString(), query, "NIFTY", "AUTO",
                "TRENDING", 15.0, 70, 100_000.0, 90.0, List.of(), false, Map.of()
        );
    }

    /** Structured request for a specific symbol + session. */
    public static MasterAgentRequest structured(String symbol, String session,
                                                 double vix, int confluence) {
        return new MasterAgentRequest(
                UUID.randomUUID().toString(),
                "Analyze " + symbol + " for " + session,
                symbol, session, "TRENDING", vix, confluence,
                100_000.0, 90.0, List.of(), false, Map.of()
        );
    }
}
