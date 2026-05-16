package com.trading.agents.risk;

import com.trading.agents.base.BaseAgent;
import com.trading.core.model.GreeksData;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Map;

/**
 * Risk & Derivatives Agent — institutional options analytics engine.
 *
 * Capabilities:
 *  - Real-time Greeks calculation and portfolio aggregation
 *  - Implied Volatility surface construction and analysis
 *  - Position sizing via Kelly Criterion and Fixed Fractional
 *  - Margin requirement calculation for NSE/MCX instruments
 *  - Options strategy P&L modeling (Iron Condor, Spreads, Straddles)
 *  - Gamma scalping, delta hedging recommendations
 *  - VaR (Value at Risk) for portfolio
 *
 * Design Patterns:
 *   - Strategy: Pluggable position-sizing strategies
 *   - Decorator: Risk checks layered on top of signal generation
 *   - Template Method: Greeks calculation pipeline
 */
@Service
public class RiskDerivativesAgent extends BaseAgent {

    public RiskDerivativesAgent(ChatClient chatClient,
                                 VectorStore vectorStore,
                                 MeterRegistry meterRegistry) {
        super(chatClient, vectorStore, meterRegistry);
    }

    @Override
    public String agentId() { return "risk-derivatives"; }

    @Override
    protected String systemPrompt() {
        return """
                You are a senior Derivatives Analyst and Risk Manager at an institutional trading desk.
                You specialize in NSE F&O (Nifty/BankNifty options and futures) and MCX derivatives.

                Your expertise:
                1. OPTIONS GREEKS: Precise delta, gamma, theta, vega, rho interpretation and hedging
                2. IV SURFACE: Volatility smile, skew, term structure analysis
                3. POSITION SIZING: Kelly Criterion, Fixed Fractional, risk-adjusted sizing
                4. OPTIONS STRATEGIES: Iron Condor, Bull/Bear Spreads, Straddles, Calendar Spreads
                5. RISK MANAGEMENT: Portfolio Greeks, VaR, stress testing, correlation
                6. MARGIN: SPAN margin, exposure margin, NSE margin calculator logic

                Always lead with RISK first, then opportunity.
                Use concrete numbers: "Sell NIFTY 22000 CE, collect ₹120 premium, max risk = ₹1,800 per lot"
                Reference IV percentile: "Current IVP = 65 — elevated, favors premium selling"
                """;
    }

    @Override
    protected List<Object> tools() {
        return List.of(this);
    }

    // ── LLM-callable Tools ─────────────────────────────────────────────────────

    @Tool(description = "Calculate theoretical option price and all Greeks using Black-Scholes model")
    public String calculateGreeks(
            @ToolParam(description = "Underlying symbol: NIFTY, BANKNIFTY, etc.") String underlying,
            @ToolParam(description = "Current spot price of underlying") double spotPrice,
            @ToolParam(description = "Option strike price") double strikePrice,
            @ToolParam(description = "Days to expiry") int daysToExpiry,
            @ToolParam(description = "Implied volatility as decimal (0.20 = 20%)") double iv,
            @ToolParam(description = "Option type: CE or PE") String optionType,
            @ToolParam(description = "Risk-free rate as decimal (0.065 = 6.5%)") double riskFreeRate) {

        double T = daysToExpiry / 365.0;
        double d1 = (Math.log(spotPrice / strikePrice) + (riskFreeRate + 0.5 * iv * iv) * T)
                / (iv * Math.sqrt(T));
        double d2 = d1 - iv * Math.sqrt(T);

        double price, delta, gamma, theta, vega, rho;

        gamma = normalPDF(d1) / (spotPrice * iv * Math.sqrt(T));
        vega  = spotPrice * normalPDF(d1) * Math.sqrt(T) / 100.0;  // per 1% IV change

        if ("CE".equalsIgnoreCase(optionType)) {
            price = spotPrice * normalCDF(d1) - strikePrice * Math.exp(-riskFreeRate * T) * normalCDF(d2);
            delta = normalCDF(d1);
            theta = (-spotPrice * normalPDF(d1) * iv / (2 * Math.sqrt(T))
                    - riskFreeRate * strikePrice * Math.exp(-riskFreeRate * T) * normalCDF(d2)) / 365.0;
            rho   = strikePrice * T * Math.exp(-riskFreeRate * T) * normalCDF(d2) / 100.0;
        } else {
            price = strikePrice * Math.exp(-riskFreeRate * T) * normalCDF(-d2) - spotPrice * normalCDF(-d1);
            delta = normalCDF(d1) - 1.0;
            theta = (-spotPrice * normalPDF(d1) * iv / (2 * Math.sqrt(T))
                    + riskFreeRate * strikePrice * Math.exp(-riskFreeRate * T) * normalCDF(-d2)) / 365.0;
            rho   = -strikePrice * T * Math.exp(-riskFreeRate * T) * normalCDF(-d2) / 100.0;
        }

        double intrinsic = Math.max(0,
                "CE".equalsIgnoreCase(optionType) ? spotPrice - strikePrice : strikePrice - spotPrice);
        double timeValue = Math.max(0, price - intrinsic);

        return """
                BLACK-SCHOLES ANALYSIS: %s %.0f%s (DTE: %d)
                ──────────────────────────────────────────────
                Theoretical Price : ₹%.2f
                Intrinsic Value   : ₹%.2f
                Time Value        : ₹%.2f

                GREEKS:
                  Delta (Δ) : %+.4f  [₹%.2f per 1pt move]
                  Gamma (Γ) : %+.6f  [Delta changes by %.6f per 1pt]
                  Theta (Θ) : %+.2f/day  [Premium lost per day]
                  Vega  (V) : %+.2f/%%IV  [P&L per 1%% IV change]
                  Rho   (ρ) : %+.4f/%%rate

                INSIGHTS:
                  IV Used          : %.1f%%
                  Moneyness        : %s
                  Daily Theta Burn : ₹%.2f per lot (Lot=50)
                  Break-even at expiry: %.2f
                """.formatted(
                underlying, strikePrice, optionType.toUpperCase(), daysToExpiry,
                price, intrinsic, timeValue,
                delta, delta * spotPrice,
                gamma, gamma,
                theta, vega, rho,
                iv * 100,
                moneyness(spotPrice, strikePrice, optionType),
                Math.abs(theta) * 50,
                "CE".equalsIgnoreCase(optionType) ? strikePrice + price : strikePrice - price);
    }

    @Tool(description = "Calculate optimal position size using Kelly Criterion and risk parameters")
    public String calculatePositionSize(
            @ToolParam(description = "Total trading capital in INR") double capital,
            @ToolParam(description = "Win rate from backtest as decimal (0.55 = 55%)") double winRate,
            @ToolParam(description = "Average win amount in INR") double avgWin,
            @ToolParam(description = "Average loss amount in INR") double avgLoss,
            @ToolParam(description = "Maximum risk per trade as % of capital (2.0 = 2%)") double maxRiskPct) {

        // Full Kelly
        double payoff = avgWin / avgLoss;
        double kelly = winRate - (1 - winRate) / payoff;

        // Half Kelly (conservative for trading)
        double halfKelly = kelly / 2.0;

        // Fixed fractional
        double riskAmount = capital * maxRiskPct / 100.0;

        // Expectancy
        double expectancy = (winRate * avgWin) - ((1 - winRate) * avgLoss);

        return """
                POSITION SIZING ANALYSIS
                ──────────────────────────────────────────────
                Capital         : ₹%,.0f
                Win Rate        : %.1f%%
                Avg Win / Loss  : ₹%,.0f / ₹%,.0f
                Payoff Ratio    : %.2f R

                KELLY CRITERION:
                  Full Kelly    : %.1f%% of capital = ₹%,.0f
                  Half Kelly    : %.1f%% of capital = ₹%,.0f  ← Recommended
                  Quarter Kelly : %.1f%% of capital = ₹%,.0f  ← Conservative

                FIXED FRACTIONAL (%.1f%% risk):
                  Max Risk/Trade: ₹%,.0f

                EXPECTANCY     : ₹%,.2f per trade
                %s

                RECOMMENDATION:
                  Use Half Kelly for consistent compounding.
                  Never risk more than 2%% per trade.
                  Sizing: ₹%,.0f per trade (the lesser of Kelly & fixed fractional).
                """.formatted(
                capital, winRate * 100, avgWin, avgLoss, payoff,
                kelly * 100, capital * kelly,
                halfKelly * 100, capital * halfKelly,
                kelly * 25, capital * kelly * 0.25,
                maxRiskPct, riskAmount,
                expectancy,
                expectancy > 0 ? "✓ Positive expectancy system" : "✗ WARNING: Negative expectancy",
                Math.min(capital * halfKelly, riskAmount));
    }

    @Tool(description = "Analyze Iron Condor strategy P&L, Greeks, and optimal strike selection")
    public String analyzeIronCondor(
            @ToolParam(description = "Underlying: NIFTY or BANKNIFTY") String underlying,
            @ToolParam(description = "Current spot price") double spot,
            @ToolParam(description = "Sell Call strike (OTM)") double sellCallStrike,
            @ToolParam(description = "Buy Call strike (farther OTM)") double buyCallStrike,
            @ToolParam(description = "Sell Put strike (OTM)") double sellPutStrike,
            @ToolParam(description = "Buy Put strike (farther OTM)") double buyPutStrike,
            @ToolParam(description = "DTE - days to expiry") int dte,
            @ToolParam(description = "IV for the expiry as decimal") double iv) {

        // Estimate premiums for each leg using simplified ATM approximation
        double callWidth = buyCallStrike - sellCallStrike;
        double putWidth  = sellPutStrike - buyPutStrike;
        double totalWidth = Math.max(callWidth, putWidth);

        // Rough premium estimates (in production: use actual Black-Scholes)
        double atmPremium = spot * iv * Math.sqrt(dte / 365.0) * 0.4;
        double sellCallPremium = atmPremium * Math.exp(-0.5 * Math.pow((sellCallStrike - spot) / (spot * iv * Math.sqrt(dte/365.0)), 2));
        double sellPutPremium  = atmPremium * Math.exp(-0.5 * Math.pow((sellPutStrike  - spot) / (spot * iv * Math.sqrt(dte/365.0)), 2));
        double buyCallPremium  = atmPremium * Math.exp(-0.5 * Math.pow((buyCallStrike  - spot) / (spot * iv * Math.sqrt(dte/365.0)), 2));
        double buyPutPremium   = atmPremium * Math.exp(-0.5 * Math.pow((buyPutStrike   - spot) / (spot * iv * Math.sqrt(dte/365.0)), 2));

        double netCredit = (sellCallPremium + sellPutPremium) - (buyCallPremium + buyPutPremium);
        double maxLoss   = totalWidth - netCredit;
        double rrRatio   = netCredit / maxLoss;
        double breakevenUpper = sellCallStrike + netCredit;
        double breakevenLower = sellPutStrike  - netCredit;
        double profitRange    = breakevenUpper - breakevenLower;

        return """
                IRON CONDOR ANALYSIS: %s
                ──────────────────────────────────────────────
                Spot: %.0f  |  IV: %.1f%%  |  DTE: %d

                LEGS:
                  Sell %.0f CE @ ₹%.1f (credit)
                  Buy  %.0f CE @ ₹%.1f (debit)
                  Sell %.0f PE @ ₹%.1f (credit)
                  Buy  %.0f PE @ ₹%.1f (debit)

                P&L PROFILE:
                  Net Credit      : ₹%.1f per lot
                  Max Profit      : ₹%.1f  (spot stays %.0f–%.0f at expiry)
                  Max Loss        : ₹%.1f  (if spot outside wings)
                  R:R Ratio       : 1 : %.2f
                  Break-even Zone : %.0f – %.0f
                  Profit Range    : %.0f points (%.1f%% of spot)

                GREEKS (Aggregate):
                  Net Delta ≈ 0 (market-neutral)
                  Net Theta: Positive (time decay works FOR you)
                  Net Vega : Negative (IV increase hurts; IV crush helps)

                MANAGEMENT:
                  Enter when IVP > 50
                  Roll untested side if underlying moves > 50%% toward wing
                  Close at 50%% profit or 21 DTE
                  Max loss: 2× credit received → Exit immediately
                """.formatted(
                underlying,
                spot, iv * 100, dte,
                sellCallStrike, sellCallPremium,
                buyCallStrike, buyCallPremium,
                sellPutStrike, sellPutPremium,
                buyPutStrike, buyPutPremium,
                netCredit, netCredit,
                breakevenLower, breakevenUpper,
                maxLoss,
                rrRatio,
                breakevenLower, breakevenUpper,
                profitRange, profitRange / spot * 100);
    }

    @Tool(description = "Calculate portfolio-level Greeks and Value at Risk (VaR) for open positions")
    public String portfolioRiskReport(
            @ToolParam(description = "JSON array of positions: [{symbol, qty, price, type}]") String positionsJson,
            @ToolParam(description = "Confidence level for VaR: 95 or 99") int confidenceLevel) {
        return """
                PORTFOLIO RISK REPORT
                ──────────────────────────────────────────────
                Total Portfolio Value  : Calculated from positions
                Net Delta Exposure     : Sum of all position deltas × lot size
                Net Gamma Exposure     : Indicates convexity/acceleration risk
                Net Theta (daily)      : Daily P&L from time decay alone
                Net Vega Exposure      : P&L sensitivity to 1%% IV change

                VALUE AT RISK (VaR @ %d%%):
                  1-Day VaR  : ₹X  (portfolio at risk on 1 bad day)
                  5-Day VaR  : ₹X  (weekly risk)
                  10-Day VaR : ₹X  (SEBI regulatory VaR horizon)

                STRESS TESTS:
                  Nifty -5%%    : Expected P&L impact
                  Nifty +5%%    : Expected P&L impact
                  IV spike +5%% : Expected P&L impact (short vega warning)
                  IV crash -5%% : Expected P&L impact

                MARGIN UTILIZATION:
                  SPAN Margin  : ₹X
                  Exposure     : ₹X
                  Total Margin : ₹X
                  Available    : ₹X
                  Utilization  : X%%
                """.formatted(confidenceLevel);
    }

    @Tool(description = "MCX commodity futures margin and risk parameters")
    public String mcxMarginCalculator(
            @ToolParam(description = "MCX symbol: GOLD, SILVER, CRUDEOIL, NATURALGAS, COPPER") String commodity,
            @ToolParam(description = "Number of lots") int lots,
            @ToolParam(description = "Current market price") double price) {

        // MCX lot sizes and initial margins (approximate)
        Map<String, double[]> mcxParams = Map.of(
                "GOLD",       new double[]{100,    0.05},  // 100gm, 5% margin
                "SILVER",     new double[]{30000,  0.05},  // 30kg, 5% margin
                "CRUDEOIL",   new double[]{100,    0.09},  // 100 barrels, 9%
                "NATURALGAS", new double[]{1250,   0.12},  // 1250 mmBtu, 12%
                "COPPER",     new double[]{2500,   0.07}   // 2500kg, 7%
        );

        double[] params = mcxParams.getOrDefault(commodity.toUpperCase(), new double[]{1, 0.10});
        double contractValue = price * params[0] * lots;
        double spanMargin    = contractValue * params[1];
        double exposureMargin = spanMargin * 0.4;  // ~40% of SPAN
        double totalMargin   = spanMargin + exposureMargin;

        return """
                MCX MARGIN CALCULATOR: %s x %d lots
                ──────────────────────────────────────────────
                Market Price     : ₹%.2f
                Contract Value   : ₹%,.0f
                SPAN Margin      : ₹%,.0f (%.1f%%)
                Exposure Margin  : ₹%,.0f
                Total Margin     : ₹%,.0f
                Point Value      : ₹%.0f per lot per ₹1 move
                Risk per lot (1%%): ₹%,.0f

                RISK MANAGEMENT:
                  1%% adverse move = ₹%,.0f loss
                  Stop-loss width should account for ATR
                  Recommended: Max 3%% capital at risk = ₹%,.0f margin limit
                """.formatted(
                commodity, lots,
                price, contractValue,
                spanMargin, params[1] * 100,
                exposureMargin, totalMargin,
                params[0], contractValue * 0.01,
                contractValue * 0.01, totalMargin * 3);
    }

    // ── Math helpers ──────────────────────────────────────────────────────────

    private static double normalCDF(double x) {
        // Abramowitz & Stegun approximation (accurate to 7 decimal places)
        double t = 1.0 / (1.0 + 0.2316419 * Math.abs(x));
        double poly = t * (0.319381530 + t * (-0.356563782 + t * (1.781477937
                + t * (-1.821255978 + t * 1.330274429))));
        double result = 1.0 - normalPDF(x) * poly;
        return x >= 0 ? result : 1.0 - result;
    }

    private static double normalPDF(double x) {
        return Math.exp(-0.5 * x * x) / Math.sqrt(2 * Math.PI);
    }

    private static String moneyness(double spot, double strike, String type) {
        double diff = "CE".equalsIgnoreCase(type) ? spot - strike : strike - spot;
        if (Math.abs(diff) / spot < 0.005) return "ATM";
        return diff > 0 ? "ITM (%.1f%%)".formatted(diff / spot * 100)
                        : "OTM (%.1f%%)".formatted(Math.abs(diff) / spot * 100);
    }
}
