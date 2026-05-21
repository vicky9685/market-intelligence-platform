package com.mip.currency;

import java.util.List;
import java.util.Set;

/**
 * NSE Currency Derivatives Segment — all tradeable currency pairs.
 *
 * NSE CDS (Currency Derivatives Segment) trading hours: 09:00–17:00 IST
 * Settlement: Cash settled in INR on RBI reference rate
 * Options available on: USDINR (most liquid), EURINR, GBPINR, JPYINR
 *
 * Lot sizes and pip values are per NSE specifications (as of 2024).
 */
public enum CurrencyPair {

    // ── Primary pairs (highest liquidity, options available) ──────────────────

    USDINR(
            "USD/INR", "US Dollar / Indian Rupee",
            1_000,                          // lot size = $1,000
            0.25,                           // tick size = ₹0.0025
            25.0,                           // pip value per lot ≈ ₹25
            true,                           // options available
            DxySensitivity.DIRECT,          // DXY ↑ → USDINR ↑
            List.of("DXY", "US_10Y_YIELD", "FED_RATE", "RBI_POLICY", "NFP", "CPI"),
            "Most liquid INR pair. RBI actively manages the rate band. " +
            "DXY is the primary driver (r ≈ 0.80). Lot P&L: ₹1,000 per ₹1 move.",
            Set.of("USDINR", "USD", "DOLLAR", "DXY")
    ),

    EURINR(
            "EUR/INR", "Euro / Indian Rupee",
            1_000,                          // lot size = €1,000
            0.25,
            25.0,
            true,
            DxySensitivity.INVERSE,         // DXY ↑ → EUR/USD ↓ → EURINR often ↓
            List.of("EURUSD", "ECB_RATE", "DXY", "EUROZONE_CPI", "ECB_MEETING"),
            "Second most liquid. EURUSD correlation ≈ 0.85. ECB meetings are high-impact. " +
            "Lot P&L: ₹1,000 per ₹1 move.",
            Set.of("EURINR", "EUR", "EURO", "ECB", "EURUSD")
    ),

    GBPINR(
            "GBP/INR", "British Pound / Indian Rupee",
            1_000,                          // lot size = £1,000
            0.25,
            25.0,
            true,
            DxySensitivity.INVERSE,
            List.of("GBPUSD", "BOE_RATE", "UK_CPI", "BOE_MEETING", "UK_GDP"),
            "High volatility pair. BoE policy + UK macro data are key drivers. " +
            "Post-Brexit still shows elevated volatility. Lot P&L: ₹1,000 per ₹1 move.",
            Set.of("GBPINR", "GBP", "POUND", "BOE", "GBPUSD", "STERLING")
    ),

    JPYINR(
            "JPY/INR", "Japanese Yen / Indian Rupee",
            100_000,                        // lot size = ¥100,000
            0.0025,                         // smaller tick (quoted per 100 JPY)
            2.5,                            // lower pip value per lot
            true,
            DxySensitivity.COMPLEX,         // JPY is safe-haven; behavior depends on risk regime
            List.of("USDJPY", "BOJ_POLICY", "JAPAN_CPI", "US_YIELDS", "RISK_SENTIMENT"),
            "Safe-haven carry trade pair. BoJ ultra-loose policy drives carry trades. " +
            "Risk-off = JPY strengthens → JPYINR falls. Lot P&L: ₹250 per ₹0.0025 tick.",
            Set.of("JPYINR", "JPY", "YEN", "BOJ", "USDJPY", "CARRY")
    ),

    // ── Cross currency pairs (settled in INR, lower liquidity) ────────────────

    EURUSD_CROSS(
            "EUR/USD (NSE Cross)", "Euro / US Dollar — cross currency on NSE",
            1_000,
            0.0001,
            0.1,
            false,
            DxySensitivity.INVERSE,
            List.of("EURUSD", "DXY", "ECB_RATE", "FED_RATE"),
            "Cross currency pair. Lower liquidity than direct INR pairs. " +
            "Useful for pure EUR/USD directional plays without INR exposure.",
            Set.of("EURUSD", "EURO_DOLLAR")
    ),

    GBPUSD_CROSS(
            "GBP/USD (NSE Cross)", "British Pound / US Dollar — cross currency on NSE",
            1_000,
            0.0001,
            0.1,
            false,
            DxySensitivity.INVERSE,
            List.of("GBPUSD", "DXY", "BOE_RATE", "FED_RATE"),
            "Cross currency pair. Useful for pure GBP/USD directional plays.",
            Set.of("GBPUSD", "POUND_DOLLAR", "CABLE")
    ),

    USDJPY_CROSS(
            "USD/JPY (NSE Cross)", "US Dollar / Japanese Yen — cross currency on NSE",
            1_000,
            0.01,
            10.0,
            false,
            DxySensitivity.DIRECT,
            List.of("USDJPY", "US_YIELDS", "BOJ_POLICY", "RISK_SENTIMENT"),
            "Cross pair. USD/JPY is the world's most traded pair. BoJ yield curve control is key.",
            Set.of("USDJPY", "DOLLAR_YEN")
    );

    // ── Fields ────────────────────────────────────────────────────────────────

    public final String symbol;
    public final String description;
    public final int lotSize;              // units of base currency per lot
    public final double tickSize;          // minimum price movement
    public final double pipValuePerLot;    // ₹ P&L per pip per lot
    public final boolean optionsAvailable;
    public final DxySensitivity dxySensitivity;
    public final List<String> keyDrivers;
    public final String notes;
    public final Set<String> keywords;     // for intent matching

    CurrencyPair(String symbol, String description, int lotSize, double tickSize,
                  double pipValuePerLot, boolean optionsAvailable,
                  DxySensitivity dxySensitivity, List<String> keyDrivers,
                  String notes, Set<String> keywords) {
        this.symbol           = symbol;
        this.description      = description;
        this.lotSize          = lotSize;
        this.tickSize         = tickSize;
        this.pipValuePerLot   = pipValuePerLot;
        this.optionsAvailable = optionsAvailable;
        this.dxySensitivity   = dxySensitivity;
        this.keyDrivers       = keyDrivers;
        this.notes            = notes;
        this.keywords         = keywords;
    }

    /** DXY impact direction on this pair. */
    public enum DxySensitivity {
        DIRECT,    // DXY ↑ → pair ↑ (USDINR, USDJPY)
        INVERSE,   // DXY ↑ → pair ↓ (EURINR, GBPINR)
        COMPLEX    // Depends on risk regime (JPYINR — safe-haven dynamics)
    }

    /** P&L in INR for a given price move and number of lots. */
    public double pnlINR(double priceMovePips, int lots) {
        return priceMovePips * pipValuePerLot * lots;
    }

    /** Whether this is a primary NSE CDS liquid pair. */
    public boolean isPrimary() {
        return this == USDINR || this == EURINR || this == GBPINR || this == JPYINR;
    }

    /** All primary pairs (highest liquidity + options available). */
    public static CurrencyPair[] primaryPairs() {
        return new CurrencyPair[]{ USDINR, EURINR, GBPINR, JPYINR };
    }

    /** Find pair by keyword match. */
    public static java.util.Optional<CurrencyPair> findByKeyword(String keyword) {
        String upper = keyword.toUpperCase();
        for (CurrencyPair p : values()) {
            if (p.keywords.stream().anyMatch(k -> k.equalsIgnoreCase(upper) || upper.contains(k))) {
                return java.util.Optional.of(p);
            }
        }
        return java.util.Optional.empty();
    }
}
