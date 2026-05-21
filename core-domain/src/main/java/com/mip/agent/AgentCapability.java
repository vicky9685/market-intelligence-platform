package com.mip.agent;

import java.util.Set;

/**
 * Sealed hierarchy describing what each sub-agent is capable of.
 *
 * The Master Agent uses these capabilities to:
 *   1. Route incoming requests to the right sub-agent(s)
 *   2. Decide which agents to run in parallel vs. sequentially
 *   3. Explain to the LLM what tools are available
 *
 * Pattern: Algebraic Data Type (sealed + permits) — Java 21
 */
public sealed interface AgentCapability
        permits AgentCapability.NSECapability,
                AgentCapability.MCXCapability,
                AgentCapability.USMarketCapability,
                AgentCapability.RiskCapability,
                AgentCapability.ConfidenceCapability,
                AgentCapability.SentimentCapability,
                AgentCapability.DerivativesCapability {

    /** Short human-readable description for LLM routing prompt. */
    String description();

    /** Keywords the master uses to match this agent to a user intent. */
    Set<String> keywords();

    /** Execution priority when multiple agents are selected. */
    Priority priority();

    /** Whether this agent must finish before downstream agents can start. */
    boolean isBlocking();

    // ── Capability Implementations ────────────────────────────────────────────

    record NSECapability() implements AgentCapability {
        public String description()  { return "NSE equity and F&O analysis — all indices, expiry, ORB, sector rotation"; }
        public Set<String> keywords(){ return Set.of("nse","nifty","banknifty","finnifty","midcap","equity","f&o","expiry","orb","sector","opening"); }
        public Priority priority()   { return Priority.HIGH; }
        public boolean isBlocking()  { return false; }
    }

    record MCXCapability() implements AgentCapability {
        public String description()  { return "MCX commodity analysis — Gold, Silver, Crude, Base Metals with COMEX/LME correlation"; }
        public Set<String> keywords(){ return Set.of("mcx","gold","silver","crude","copper","zinc","lead","aluminium","nickel","commodity","comex","lme"); }
        public Priority priority()   { return Priority.HIGH; }
        public boolean isBlocking()  { return false; }
    }

    record USMarketCapability() implements AgentCapability {
        public String description()  { return "US market correlation — NASDAQ, DJI, S&P500, DXY impact on Indian markets"; }
        public Set<String> keywords(){ return Set.of("us","nasdaq","dow","sp500","dxy","fed","fomc","nfp","cpi","global","correlation","usd"); }
        public Priority priority()   { return Priority.NORMAL; }
        public boolean isBlocking()  { return false; }
    }

    record RiskCapability() implements AgentCapability {
        public String description()  { return "Position sizing, Kelly criterion, Black-Scholes Greeks, margin, drawdown analysis"; }
        public Set<String> keywords(){ return Set.of("risk","position","kelly","margin","greeks","delta","gamma","theta","vega","drawdown","sizing","lot"); }
        public Priority priority()   { return Priority.CRITICAL; }
        public boolean isBlocking()  { return true; }  // Risk check must pass before execution
    }

    record ConfidenceCapability() implements AgentCapability {
        public String description()  { return "Monte Carlo strategy confidence — probability of achieving target ROI, expectancy, grade"; }
        public Set<String> keywords(){ return Set.of("confidence","probability","roi","expectancy","monte","carlo","backtest","grade","edge","win rate"); }
        public Priority priority()   { return Priority.NORMAL; }
        public boolean isBlocking()  { return false; }
    }

    record SentimentCapability() implements AgentCapability {
        public String description()  { return "Market sentiment — FII/DII flows, news impact, macro events, India VIX, PCR analysis"; }
        public Set<String> keywords(){ return Set.of("sentiment","fii","dii","news","macro","vix","pcr","breadth","advance","decline","options flow"); }
        public Priority priority()   { return Priority.LOW; }
        public boolean isBlocking()  { return false; }
    }

    record DerivativesCapability() implements AgentCapability {
        public String description()  { return "Options strategies — Iron Condor, Straddle, ORB options, expiry day plays, IV analysis"; }
        public Set<String> keywords(){ return Set.of("options","iv","straddle","strangle","iron condor","butterfly","call","put","atm","otm","itm","premium","strike"); }
        public Priority priority()   { return Priority.HIGH; }
        public boolean isBlocking()  { return false; }
    }

    // ── Priority Enum ─────────────────────────────────────────────────────────
    enum Priority { CRITICAL, HIGH, NORMAL, LOW }
}
