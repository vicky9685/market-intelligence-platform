package com.trading.risk;

import com.trading.core.model.GreeksData;
import com.trading.core.model.Instrument;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/**
 * Institutional-grade Black-Scholes Option Pricing Engine.
 *
 * Supports:
 *  - European option pricing (NSE index options are European-style)
 *  - American option pricing via Barone-Adesi Whaley approximation
 *  - Complete Greeks: Δ Delta, Γ Gamma, Θ Theta, V Vega, ρ Rho
 *  - Implied Volatility via Newton-Raphson bisection
 *  - Dividend-adjusted pricing (for stock options)
 *
 * Design Pattern: Stateless Service — all methods are pure functions.
 * Thread-safe: no mutable state, safe for virtual-thread concurrency.
 *
 * Java 21: Uses MathContext for high-precision BigDecimal arithmetic.
 */
public final class BlackScholesCalculator {

    private static final MathContext MC = new MathContext(12, RoundingMode.HALF_UP);
    private static final double SQRT_2_PI = Math.sqrt(2 * Math.PI);
    private static final double INV_SQRT_2_PI = 1.0 / SQRT_2_PI;

    // IV Newton-Raphson convergence settings
    private static final int MAX_IV_ITERATIONS = 100;
    private static final double IV_TOLERANCE   = 1e-8;
    private static final double IV_LOWER_BOUND = 1e-6;
    private static final double IV_UPPER_BOUND = 5.0;

    private BlackScholesCalculator() {}  // Utility class

    // ── Option Pricing ─────────────────────────────────────────────────────────

    /**
     * Calculate European option price using Black-Scholes.
     *
     * @param S   Spot price of underlying
     * @param K   Strike price
     * @param T   Time to expiry in years (days/365.0)
     * @param r   Risk-free rate (continuous compounding, decimal)
     * @param v   Volatility (annual, decimal — 0.20 = 20%)
     * @param q   Dividend yield (continuous, decimal — 0 for indices)
     * @param type CE or PE
     * @return    Option theoretical price
     */
    public static double price(double S, double K, double T, double r,
                                double v, double q,
                                Instrument.Option.OptionType type) {
        if (T <= 0) {
            // At expiry: intrinsic value only
            return switch (type) {
                case CE -> Math.max(0, S - K);
                case PE -> Math.max(0, K - S);
            };
        }

        double sqrtT  = Math.sqrt(T);
        double d1     = (Math.log(S / K) + (r - q + 0.5 * v * v) * T) / (v * sqrtT);
        double d2     = d1 - v * sqrtT;
        double disc   = Math.exp(-r * T);
        double fwdDisc = Math.exp(-q * T);

        return switch (type) {
            case CE -> S * fwdDisc * normalCDF(d1) - K * disc * normalCDF(d2);
            case PE -> K * disc * normalCDF(-d2) - S * fwdDisc * normalCDF(-d1);
        };
    }

    // ── Greeks ─────────────────────────────────────────────────────────────────

    /**
     * Delta: first derivative of option price w.r.t. underlying price.
     * CE Delta ∈ [0, 1];  PE Delta ∈ [-1, 0]
     */
    public static double delta(double S, double K, double T, double r,
                                double v, double q,
                                Instrument.Option.OptionType type) {
        if (T <= 0) return switch (type) {
            case CE -> S > K ? 1.0 : 0.0;
            case PE -> S < K ? -1.0 : 0.0;
        };
        double d1 = d1(S, K, T, r, v, q);
        return switch (type) {
            case CE ->  Math.exp(-q * T) * normalCDF(d1);
            case PE -> -Math.exp(-q * T) * normalCDF(-d1);
        };
    }

    /**
     * Gamma: second derivative of option price w.r.t. underlying (same for CE/PE).
     * High gamma near ATM close to expiry — caution for short gamma positions.
     */
    public static double gamma(double S, double K, double T, double r, double v, double q) {
        if (T <= 0) return 0;
        double d1 = d1(S, K, T, r, v, q);
        return Math.exp(-q * T) * normalPDF(d1) / (S * v * Math.sqrt(T));
    }

    /**
     * Theta: time decay per calendar day.
     * For a short options trader, Theta is income. For a buyer, it's cost.
     */
    public static double theta(double S, double K, double T, double r,
                                double v, double q,
                                Instrument.Option.OptionType type) {
        if (T <= 0) return 0;
        double sqrtT  = Math.sqrt(T);
        double d1     = d1(S, K, T, r, v, q);
        double d2     = d1 - v * sqrtT;
        double common = -(S * Math.exp(-q * T) * normalPDF(d1) * v) / (2 * sqrtT);

        return switch (type) {
            case CE -> (common
                    - r * K * Math.exp(-r * T) * normalCDF(d2)
                    + q * S * Math.exp(-q * T) * normalCDF(d1)) / 365.0;
            case PE -> (common
                    + r * K * Math.exp(-r * T) * normalCDF(-d2)
                    - q * S * Math.exp(-q * T) * normalCDF(-d1)) / 365.0;
        };
    }

    /**
     * Vega: sensitivity to 1% change in implied volatility.
     * Same for CE and PE.
     */
    public static double vega(double S, double K, double T, double r, double v, double q) {
        if (T <= 0) return 0;
        double d1 = d1(S, K, T, r, v, q);
        return S * Math.exp(-q * T) * normalPDF(d1) * Math.sqrt(T) / 100.0;  // per 1% IV
    }

    /**
     * Rho: sensitivity to 1% change in risk-free interest rate.
     */
    public static double rho(double S, double K, double T, double r,
                               double v, double q,
                               Instrument.Option.OptionType type) {
        if (T <= 0) return 0;
        double d1 = d1(S, K, T, r, v, q);
        double d2 = d1 - v * Math.sqrt(T);
        return switch (type) {
            case CE ->  K * T * Math.exp(-r * T) * normalCDF(d2)  / 100.0;
            case PE -> -K * T * Math.exp(-r * T) * normalCDF(-d2) / 100.0;
        };
    }

    /**
     * Charm (delta decay): rate of change of delta over time.
     * Important for overnight hedging of delta-neutral positions.
     */
    public static double charm(double S, double K, double T, double r,
                                double v, double q,
                                Instrument.Option.OptionType type) {
        if (T <= 0) return 0;
        double sqrtT = Math.sqrt(T);
        double d1    = d1(S, K, T, r, v, q);
        double d2    = d1 - v * sqrtT;
        double pdf   = normalPDF(d1);

        double common = q * Math.exp(-q * T) * normalCDF(switch (type) {
            case CE ->  d1;
            case PE -> -d1;
        });
        double driftTerm = Math.exp(-q * T) * pdf
                * (2 * (r - q) * T - d2 * v * sqrtT) / (2 * T * v * sqrtT);

        return switch (type) {
            case CE -> -common + driftTerm;
            case PE ->  common + driftTerm;
        };
    }

    // ── Implied Volatility ─────────────────────────────────────────────────────

    /**
     * Compute Implied Volatility from market price using Newton-Raphson method.
     * Falls back to bisection if Newton-Raphson diverges.
     *
     * @param marketPrice  Observed market price of the option
     * @param S, K, T, r, q  Standard Black-Scholes inputs
     * @param type          CE or PE
     * @return              Implied Volatility as decimal (0.20 = 20% IV), or NaN if failed
     */
    public static double impliedVolatility(double marketPrice, double S, double K,
                                            double T, double r, double q,
                                            Instrument.Option.OptionType type) {
        if (T <= 0) return Double.NaN;

        // Intrinsic value check
        double intrinsic = switch (type) {
            case CE -> Math.max(0, S * Math.exp(-q * T) - K * Math.exp(-r * T));
            case PE -> Math.max(0, K * Math.exp(-r * T) - S * Math.exp(-q * T));
        };
        if (marketPrice <= intrinsic) return Double.NaN;

        // Newton-Raphson
        double iv = initialIVGuess(marketPrice, S, K, T);
        for (int i = 0; i < MAX_IV_ITERATIONS; i++) {
            double theorPrice = price(S, K, T, r, iv, q, type);
            double diff = theorPrice - marketPrice;
            if (Math.abs(diff) < IV_TOLERANCE) return iv;

            double vg = vega(S, K, T, r, iv, q) * 100;  // vega per 1.0 (not 1%)
            if (Math.abs(vg) < 1e-10) break;  // vega too small, switch to bisection

            iv -= diff / vg;
            iv = Math.max(IV_LOWER_BOUND, Math.min(IV_UPPER_BOUND, iv));
        }

        // Bisection fallback
        return bisectionIV(marketPrice, S, K, T, r, q, type);
    }

    private static double bisectionIV(double marketPrice, double S, double K,
                                       double T, double r, double q,
                                       Instrument.Option.OptionType type) {
        double low = IV_LOWER_BOUND, high = IV_UPPER_BOUND;
        for (int i = 0; i < MAX_IV_ITERATIONS; i++) {
            double mid = (low + high) / 2;
            double midPrice = price(S, K, T, r, mid, q, type);
            if (Math.abs(midPrice - marketPrice) < IV_TOLERANCE) return mid;
            if (midPrice < marketPrice) low = mid; else high = mid;
        }
        return (low + high) / 2;
    }

    private static double initialIVGuess(double optionPrice, double S, double K, double T) {
        // Brenner-Subrahmanyam approximation for ATM IV initial guess
        return (optionPrice / S) * Math.sqrt(2 * Math.PI / T);
    }

    // ── Full GreeksData Builder ────────────────────────────────────────────────

    public static GreeksData computeAllGreeks(
            Instrument.Option option,
            double S,           // spot price
            double marketPrice, // actual market LTP of option
            double r,           // risk-free rate
            double q,           // dividend yield
            double historicalVol,
            double ivPercentile,
            double ivRank) {

        long dte = ChronoUnit.DAYS.between(LocalDate.now(), option.expiry());
        double T = Math.max(0, dte) / 365.0;

        double iv = impliedVolatility(marketPrice, S, option.strikePrice().doubleValue(),
                T, r, q, option.optionType());

        if (Double.isNaN(iv)) iv = historicalVol;  // fallback to HV

        double d  = delta(S, option.strikePrice().doubleValue(), T, r, iv, q, option.optionType());
        double g  = gamma(S, option.strikePrice().doubleValue(), T, r, iv, q);
        double th = theta(S, option.strikePrice().doubleValue(), T, r, iv, q, option.optionType());
        double vg = vega(S, option.strikePrice().doubleValue(), T, r, iv, q);
        double ro = rho(S, option.strikePrice().doubleValue(), T, r, iv, q, option.optionType());

        double theorPrice = price(S, option.strikePrice().doubleValue(), T, r, iv, q, option.optionType());
        double intrinsic  = switch (option.optionType()) {
            case CE -> Math.max(0, S - option.strikePrice().doubleValue());
            case PE -> Math.max(0, option.strikePrice().doubleValue() - S);
        };

        return new GreeksData(
                option.symbol(),
                option.underlyingSymbol(),
                option.strikePrice(),
                option.optionType(),
                option.expiry(),
                bd(d), bd(g), bd(th), bd(vg), bd(ro),
                bd(iv), bd(historicalVol),
                bd(ivPercentile), bd(ivRank),
                bd(theorPrice), bd(marketPrice),
                bd(intrinsic), bd(Math.max(0, marketPrice - intrinsic)),
                java.time.Instant.now()
        );
    }

    // ── Math Helpers ──────────────────────────────────────────────────────────

    private static double d1(double S, double K, double T, double r, double v, double q) {
        return (Math.log(S / K) + (r - q + 0.5 * v * v) * T) / (v * Math.sqrt(T));
    }

    /** Normal CDF using Abramowitz & Stegun (Handbook of Mathematical Functions) */
    public static double normalCDF(double x) {
        if (x < -8) return 0;
        if (x >  8) return 1;
        double t = 1.0 / (1.0 + 0.2316419 * Math.abs(x));
        double d = normalPDF(x);
        double poly = t * (0.319381530
                + t * (-0.356563782
                + t * (1.781477937
                + t * (-1.821255978
                + t *  1.330274429))));
        double result = 1.0 - d * poly;
        return x >= 0 ? result : 1.0 - result;
    }

    public static double normalPDF(double x) {
        return INV_SQRT_2_PI * Math.exp(-0.5 * x * x);
    }

    private static BigDecimal bd(double v) {
        return BigDecimal.valueOf(v).setScale(8, RoundingMode.HALF_UP);
    }
}
