package com.trading.core.model;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Sealed Instrument hierarchy — exhaustive type system for all tradeable instruments.
 *
 * Design Pattern: Algebraic Data Type via Java 21 Sealed Interfaces + Records.
 * Enables exhaustive pattern matching with no "else" fallback needed.
 *
 * Usage:
 *   switch (instrument) {
 *       case Equity eq      -> handleEquity(eq);
 *       case Future fut     -> handleFuture(fut);
 *       case Option opt     -> handleOption(opt);
 *       case Commodity cmd  -> handleCommodity(cmd);
 *       case Currency ccy   -> handleCurrency(ccy);
 *   }
 */
public sealed interface Instrument
        permits Instrument.Equity,
                Instrument.Future,
                Instrument.Option,
                Instrument.Commodity,
                Instrument.Currency {

    String symbol();
    String exchange();
    BigDecimal lotSize();
    BigDecimal tickSize();

    // ── NSE Equity ────────────────────────────────────────────────────────────
    record Equity(
            String symbol,
            String exchange,         // "NSE" or "BSE"
            String isin,
            String sector,
            String series,           // EQ, BE, SM, etc.
            BigDecimal lotSize,
            BigDecimal tickSize,
            BigDecimal faceValue,
            boolean isFnoEnabled
    ) implements Instrument {}

    // ── NSE Futures (Index + Stock) ───────────────────────────────────────────
    record Future(
            String symbol,
            String exchange,
            String underlyingSymbol,
            LocalDate expiry,
            BigDecimal lotSize,
            BigDecimal tickSize,
            ContractType contractType    // NEAR, MID, FAR
    ) implements Instrument {

        public boolean isIndexFuture() {
            return underlyingSymbol.equals("NIFTY")
                    || underlyingSymbol.equals("BANKNIFTY")
                    || underlyingSymbol.equals("FINNIFTY")
                    || underlyingSymbol.equals("MIDCPNIFTY");
        }

        public enum ContractType { NEAR, MID, FAR }
    }

    // ── NSE Options (Weekly + Monthly) ───────────────────────────────────────
    record Option(
            String symbol,
            String exchange,
            String underlyingSymbol,
            LocalDate expiry,
            BigDecimal strikePrice,
            OptionType optionType,       // CE or PE
            BigDecimal lotSize,
            BigDecimal tickSize,
            boolean isWeeklyExpiry
    ) implements Instrument {

        public boolean isATM(BigDecimal spotPrice, BigDecimal strikeDiff) {
            return strikePrice.subtract(spotPrice).abs().compareTo(strikeDiff) <= 0;
        }

        public boolean isITM(BigDecimal spotPrice) {
            return switch (optionType) {
                case CE -> strikePrice.compareTo(spotPrice) < 0;
                case PE -> strikePrice.compareTo(spotPrice) > 0;
            };
        }

        public boolean isOTM(BigDecimal spotPrice) {
            return !isITM(spotPrice) && !isATM(spotPrice, tickSize);
        }

        public int moneyness(BigDecimal spotPrice, BigDecimal strikeDiff) {
            // Negative = ITM, 0 = ATM, Positive = OTM (in strike increments)
            BigDecimal diff = switch (optionType) {
                case CE -> strikePrice.subtract(spotPrice);
                case PE -> spotPrice.subtract(strikePrice);
            };
            return diff.divide(strikeDiff, 0, java.math.RoundingMode.HALF_UP).intValue();
        }

        public enum OptionType { CE, PE }
    }

    // ── MCX Commodity Futures ─────────────────────────────────────────────────
    record Commodity(
            String symbol,
            String exchange,            // "MCX"
            CommodityType type,
            LocalDate expiry,
            BigDecimal lotSize,
            BigDecimal tickSize,
            String unit,                // "gm", "kg", "barrel", "mmBtu"
            BigDecimal deliveryMargin
    ) implements Instrument {

        public enum CommodityType {
            GOLD, SILVER, GOLD_MINI, SILVER_MINI, SILVER_MICRO,
            CRUDE_OIL, CRUDE_OIL_MINI,
            NATURAL_GAS, NATURAL_GAS_MINI,
            COPPER, ZINC, LEAD, NICKEL, ALUMINIUM,
            MENTHA_OIL, COTTON, CASTOR_SEED
        }
    }

    // ── Currency Derivatives ──────────────────────────────────────────────────
    record Currency(
            String symbol,
            String exchange,            // "CDS" (Currency Derivatives Segment)
            CurrencyPair pair,
            LocalDate expiry,
            BigDecimal lotSize,
            BigDecimal tickSize,
            boolean isFuture           // true=future, false=option
    ) implements Instrument {

        public enum CurrencyPair {
            USDINR, EURINR, GBPINR, JPYINR,
            EURUSD, GBPUSD, USDJPY
        }
    }
}
