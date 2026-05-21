package com.mip.scheduler;

import com.mip.model.MarketSession;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Scheduled market analysis triggers — fires automatically at key session times.
 *
 * <pre>
 * Cron expressions (IST = UTC+5:30):
 *   MCX Open     : 09:00 AM IST = 03:30 UTC  → "30 3 * * 1-6"  (Mon-Sat)
 *   NSE Open     : 09:15 AM IST = 03:45 UTC  → "45 3 * * 1-5"  (Mon-Fri)
 *   NSE Golden Hr: 09:30 AM IST = 04:00 UTC  → "0  4 * * 1-5"
 *   Mid-morning  : 11:30 AM IST = 06:00 UTC  → "0  6 * * 1-5"
 *   Power Hour   : 02:30 PM IST = 09:00 UTC  → "0  9 * * 1-5"
 *   MCX Evening  : 05:00 PM IST = 11:30 UTC  → "30 11 * * 1-6"
 *   US Pre-mkt   : 07:00 PM IST = 13:30 UTC  → "30 13 * * 1-5"
 *   US Open      : 07:30 PM IST = 14:00 UTC  → "0  14 * * 1-5"  (summer DST)
 *   EIA (Wed)    : 08:00 PM IST = 14:30 UTC  → "30 14 * * 3"    (Wednesday)
 *   MCX Close    : 11:30 PM IST = 18:00 UTC  → "0  18 * * 1-6"
 * </pre>
 *
 * <p>All analyses are published as {@link MarketTimingEvent} for SSE streaming to the UI.
 */
@Component
@EnableScheduling
public class MarketTimingScheduler {

    private static final Logger log = LoggerFactory.getLogger(MarketTimingScheduler.class);
    private static final DateTimeFormatter IST_FMT = DateTimeFormatter.ofPattern("HH:mm:ss");
    private static final ZoneId IST = MarketSession.IST;

    @Autowired private ChatClient chatClient;
    @Autowired private ApplicationEventPublisher eventPublisher;

    // Last analysis cache to avoid duplicate triggers
    private final AtomicReference<String> lastMCXOpenAnalysis   = new AtomicReference<>("");
    private final AtomicReference<String> lastNSEOpenAnalysis   = new AtomicReference<>("");
    private final AtomicReference<String> lastUSOpenAnalysis    = new AtomicReference<>("");

    // ══════════════════════════════════════════════════════════════════════════
    // TRIGGER 1: MCX OPEN — 09:00 AM IST (Mon-Sat)
    // ══════════════════════════════════════════════════════════════════════════

    @Scheduled(cron = "30 3 * * 1-6", zone = "UTC")   // 09:00 AM IST
    public void mcxOpeningBell() {
        String time = ZonedDateTime.now(IST).format(IST_FMT);
        log.info("🔔 MCX OPENING BELL — {} IST", time);

        String analysis = chatClient.prompt()
            .system("""
                    You are an expert MCX commodity trader. The MCX market just opened at 9:00 AM IST.
                    Analyze the current commodity setup for high-ROI morning trades.
                    Focus on: Gold, Silver, Crude Oil, Natural Gas, and base metals.
                    Reference international overnight prices, DXY movement, and Asian session direction.
                    Provide 2-3 specific trade setups with entry, SL, target, and ROI%.
                    Keep it concise and actionable — traders need this in under 60 seconds.
                    """)
            .user("""
                    MCX OPENING BELL — %s IST
                    Trigger: MCX Market Open (09:00 AM) — 15 minutes before NSE equity opens.

                    Analyze all MCX segments:
                    1. PRECIOUS METALS: Gold/Silver — COMEX overnight direction + DXY + INR
                    2. ENERGY: Crude Oil/NatGas — Brent/WTI overnight + API/EIA inventory cycle
                    3. BASE METALS: Copper/Zinc/Lead/Aluminium/Nickel — LME + China PMI

                    For each commodity:
                    - Opening gap analysis (fair value vs overnight international close)
                    - Key support/resistance levels
                    - High-ROI trade setup (target: 50-100%% ROI on position)
                    - Risk management (SL, position size)

                    Session characteristics: Morning session (9 AM–5 PM) = domestic + Asian hours
                    Highest liquidity: Gold, Crude Oil
                    """.formatted(time))
            .call()
            .content();

        lastMCXOpenAnalysis.set(analysis);
        publishEvent("MCX_OPEN", "MCX Opening Bell Analysis", analysis, "HIGH");
        log.info("✅ MCX open analysis published — {} chars", analysis.length());
    }

    // ══════════════════════════════════════════════════════════════════════════
    // TRIGGER 2: NSE OPEN — 09:15 AM IST (Mon-Fri)
    // ══════════════════════════════════════════════════════════════════════════

    @Scheduled(cron = "45 3 * * 1-5", zone = "UTC")   // 09:15 AM IST
    public void nseOpeningBell() {
        String time = ZonedDateTime.now(IST).format(IST_FMT);
        log.info("🔔 NSE OPENING BELL — {} IST", time);

        String analysis = chatClient.prompt()
            .system("""
                    You are an elite NSE derivatives trader with 15+ years experience.
                    The NSE market just opened. This is the GOLDEN HOUR (09:15–09:45 AM).
                    Provide an institutional-grade opening analysis covering ALL NSE segments.
                    Be specific: exact strikes, exact levels, exact ROI targets.
                    Format: concise, actionable, time-sensitive.
                    """)
            .user("""
                    NSE OPENING BELL — %s IST — GOLDEN HOUR BEGINS

                    Perform COMPLETE opening analysis:

                    1. OPENING GAP ANALYSIS
                       - SGX Nifty vs prev close → gap direction and size
                       - Pre-open call auction levels
                       - FII/DII pre-market data
                       - VIX opening level → options strategy (buy vs sell)

                    2. F&O INDEX SETUP (NIFTY, BANKNIFTY, FINNIFTY)
                       - Opening Range Breakout (ORB) levels for each index
                       - Key support/resistance from previous OI
                       - ATM options to watch (CE and PE)
                       - High-ROI trade: 80-150%% target on ATM options

                    3. EXPIRY STATUS
                       - Which index expires today? → 0-DTE strategy
                       - Max Pain level → price gravity direction
                       - PCR → market maker positioning

                    4. SECTOR ROTATION
                       - Leading sectors at open (relative strength)
                       - Avoid sectors (weak RS)
                       - Top 3 stocks to watch with ORB levels

                    5. MCX CORRELATION
                       - What MCX told us 15 min ago at 9 AM open
                       - Gold/Crude direction → Metal/Energy sector bias

                    Target: 90%% ROI setups using options leverage with strict R:R ≥ 1:2
                    """.formatted(time))
            .call()
            .content();

        lastNSEOpenAnalysis.set(analysis);
        publishEvent("NSE_OPEN", "NSE Opening Bell — Golden Hour Analysis", analysis, "CRITICAL");
        log.info("✅ NSE open analysis published");
    }

    // ══════════════════════════════════════════════════════════════════════════
    // TRIGGER 3: NSE GOLDEN HOUR END — 09:45 AM IST
    // ══════════════════════════════════════════════════════════════════════════

    @Scheduled(cron = "45 4 * * 1-5", zone = "UTC")   // 09:45 AM IST (typo fixed: was 04:00, meant 04:15 for 9:45)
    public void goldenHourSummary() {
        log.info("📊 GOLDEN HOUR END — Generating setup confirmation");

        String summary = chatClient.prompt()
            .system("You are an NSE trading expert. Summarize the first 30-min price action and confirm or invalidate the opening setups.")
            .user("""
                    GOLDEN HOUR COMPLETE — 09:15 to 09:45 AM IST

                    First 30-minute analysis:
                    1. Has ORB breakout occurred? Which direction?
                    2. Is volume confirming the breakout? (>1.5x average?)
                    3. Is VWAP acting as support (bullish) or resistance (bearish)?
                    4. Options market: CE or PE premiums expanding?
                    5. CONFIRM or CANCEL the 9:15 AM setups — update entry/SL if needed

                    High-priority: Update live positions with trailing SL levels
                    If no breakout: Define the range for a breakout trade 10-11 AM
                    """)
            .call()
            .content();

        publishEvent("GOLDEN_HOUR_END", "Golden Hour Summary & Setup Confirmation", summary, "HIGH");
    }

    // ══════════════════════════════════════════════════════════════════════════
    // TRIGGER 4: NSE POWER HOUR — 02:30 PM IST
    // ══════════════════════════════════════════════════════════════════════════

    @Scheduled(cron = "0 9 * * 1-5", zone = "UTC")    // 02:30 PM IST
    public void powerHourAlert() {
        log.info("⚡ NSE POWER HOUR — 02:30 PM analysis");

        String analysis = chatClient.prompt()
            .system("NSE Power Hour (2:30–3:30 PM) is the second-best trading window of the day. Generate power hour setups.")
            .user("""
                    NSE POWER HOUR — 02:30 PM IST

                    This is the last major trading window. Analyze:
                    1. Day trend confirmation: Is morning trend continuing?
                    2. Options: What is the time value decay situation? Close OTM shorts.
                    3. F&O: Futures premium/discount to spot (rollover signal?)
                    4. Sector: Any last-hour sector rotation?
                    5. MCX: Crude and Gold direction for evening session setup

                    Key actions:
                    - If trend clear: Add to winners (scale in)
                    - If range: Sell OTM strangles (theta burns before close)
                    - Square off: All naked options by 3:15 PM
                    - MCX: Position for evening session momentum
                    """)
            .call()
            .content();

        publishEvent("POWER_HOUR", "NSE Power Hour Analysis", analysis, "HIGH");
    }

    // ══════════════════════════════════════════════════════════════════════════
    // TRIGGER 5: MCX EVENING SESSION OPEN — 05:00 PM IST (Mon-Sat)
    // ══════════════════════════════════════════════════════════════════════════

    @Scheduled(cron = "30 11 * * 1-6", zone = "UTC")  // 05:00 PM IST
    public void mcxEveningSessionOpen() {
        log.info("🌆 MCX EVENING SESSION OPEN — 05:00 PM IST");

        String analysis = chatClient.prompt()
            .system("""
                    Expert MCX commodity trader. The evening session just opened.
                    This session (5 PM–11:30 PM) is driven by European open, US pre-market,
                    and international commodity futures. Provide specific trade setups.
                    """)
            .user("""
                    MCX EVENING SESSION — 05:00 PM IST

                    Evening session catalyst analysis:
                    1. European market opening impact (5 PM = European midday)
                    2. US pre-market futures direction → commodity signal
                    3. GOLD/SILVER: COMEX pre-market movement
                    4. CRUDE: Nymex overnight + API inventory (Tuesday)
                    5. BASE METALS: LME final settlement prices

                    HIGH-ROI SETUPS for tonight:
                    - Best commodity to trade with entry/SL/target
                    - US economic events today that could cause volatility
                    - EIA crude inventory (Wednesday 8 PM IST) — pre-position
                    - Options setup (buy vs sell based on VIX)

                    Risk reminder: Evening session has lower liquidity — 50-70%% size only
                    """)
            .call()
            .content();

        publishEvent("MCX_EVENING", "MCX Evening Session Open", analysis, "HIGH");
    }

    // ══════════════════════════════════════════════════════════════════════════
    // TRIGGER 6: US MARKET PRE-OPEN — 07:00 PM IST (Mon-Fri)
    // ══════════════════════════════════════════════════════════════════════════

    @Scheduled(cron = "30 13 * * 1-5", zone = "UTC")  // 07:00 PM IST
    public void usPreMarketAnalysis() {
        log.info("🇺🇸 US PRE-MARKET — 07:00 PM IST positioning analysis");

        String analysis = chatClient.prompt()
            .system("""
                    Senior macro strategist. US market opens in 30 minutes (NYSE/NASDAQ).
                    Analyze the pre-market signals and their impact on Indian markets —
                    both MCX tonight and NSE tomorrow.
                    """)
            .user("""
                    US PRE-MARKET ANALYSIS — 07:00 PM IST (30 min before US open)

                    Pre-position analysis for US open:
                    1. US FUTURES: Dow, S&P 500, NASDAQ pre-market direction and magnitude
                    2. US ECONOMIC DATA today: Any major releases? (NFP/CPI/FOMC/GDP)
                    3. SECTOR ETFs: Which US sectors are leading pre-market?
                       - XLK (tech) → NIFTY IT correlation
                       - XLE (energy) → MCX Crude + ONGC/BPCL
                       - GLD (gold ETF) → MCX Gold direction
                    4. DXY movement today → USDINR + MCX Gold impact
                    5. CBOE VIX level → India VIX tomorrow estimate

                    TRADE SETUPS:
                    - MCX Gold/Silver: position for COMEX open (30 min away)
                    - MCX Crude: WTI direction clear? Trade the momentum.
                    - NSE TOMORROW: Which sectors to buy/sell at next open?
                    - USDINR futures: DXY directional trade

                    Target: 60-120%% ROI trades using commodity momentum
                    """)
            .call()
            .content();

        publishEvent("US_PREMARKET", "US Pre-Market Analysis (30 min to US open)", analysis, "HIGH");
    }

    // ══════════════════════════════════════════════════════════════════════════
    // TRIGGER 7: US MARKET OPEN — 07:30 PM IST (Mon-Fri, summer DST)
    // ══════════════════════════════════════════════════════════════════════════

    @Scheduled(cron = "0 14 * * 1-5", zone = "UTC")   // 07:30 PM IST (DST) / 08:30 PM (non-DST)
    public void usMarketOpen() {
        String time = ZonedDateTime.now(IST).format(IST_FMT);
        log.info("🔔 US MARKET OPEN — {} IST (NYSE/NASDAQ opens)", time);

        String analysis = chatClient.prompt()
            .system("""
                    Senior macro analyst. NYSE and NASDAQ just opened. This is the highest
                    volatility window for MCX commodities and creates the directional bias
                    for NSE tomorrow. Provide actionable trades immediately.
                    """)
            .user("""
                    US MARKET OPEN — %s IST

                    NYSE/NASDAQ just opened. Immediate impact analysis:

                    1. OPENING PRINTS:
                       - Dow, S&P, NASDAQ opening direction and momentum
                       - VIX at open — fear or greed?
                       - Is the opening confirming or reversing pre-market?

                    2. MCX IMMEDIATE OPPORTUNITIES (next 60 minutes):
                       - GOLD: COMEX opening momentum → MCX Gold trade
                         Entry/SL/Target with ROI% (target: 80-150%%)
                       - SILVER: Follow or diverge from gold?
                       - CRUDE: WTI opening move → MCX Crude trade
                       - BASE METALS: LME + US open = inflection point?

                    3. NSE TOMORROW SETUP:
                       - IT sector: NASDAQ momentum → INFY/TCS/WIPRO calls/puts
                       - Pharma: USD strength/weakness → export revenue impact
                       - Energy: Crude direction → ONGC/BPCL bias
                       - Financial: Yield + risk sentiment → HDFC/KOTAK

                    4. USDINR:
                       - DXY direction at US open → short-term USDINR forecast
                       - Trade: buy CE or PE with SL and target

                    Priority: Give 3 specific trades with 80-150%% ROI target each.
                    All setups must have R:R ≥ 1:2.5
                    """.formatted(time))
            .call()
            .content();

        lastUSOpenAnalysis.set(analysis);
        publishEvent("US_OPEN", "US Market Open — Cross-Market Opportunities", analysis, "CRITICAL");
        log.info("✅ US open analysis published");
    }

    // ══════════════════════════════════════════════════════════════════════════
    // TRIGGER 8: EIA CRUDE INVENTORY — 08:00 PM IST (Wednesdays only)
    // ══════════════════════════════════════════════════════════════════════════

    @Scheduled(cron = "0 14 * * 3", zone = "UTC")     // 07:30 PM IST on Wednesdays
    public void eiaInventoryPreAlert() {
        log.info("🛢️ EIA INVENTORY PRE-ALERT — Wednesday 07:30 PM IST");

        String setup = chatClient.prompt()
            .system("MCX crude oil expert. EIA crude inventory data releases in 30 minutes at 8 PM IST.")
            .user("""
                    EIA CRUDE INVENTORY PRE-ALERT — 07:30 PM IST (30 min to data)

                    This is the biggest weekly crude oil catalyst!
                    Average crude move on EIA: ±1.5-3%% = ±₹80-150/barrel on MCX

                    PRE-DATA SETUP:
                    1. Consensus expectation: Build or Draw? (check Bloomberg)
                    2. API inventory (Tuesday) gave early signal — confirm direction
                    3. MCX Crude current price and key levels (support/resistance)
                    4. Position for the DATA PLAY:
                       - BUY MCX Crude straddle (both sides) 30 min before
                       - OR: If direction clear from API → directional trade
                    5. Risk management: Set orders BEFORE data; don't trade during spike

                    POST-DATA STRATEGY:
                    - Big draw (>3 Mbbl): BUY aggressively | SL: below data candle | T: +2-4%%
                    - Big build (>3 Mbbl): SELL | SL: above data candle | T: -2-4%%
                    - In-line: Fade the initial spike (mean reversion in 15 min)

                    ROI potential: 100-200%% on the winning directional trade
                    """)
            .call()
            .content();

        publishEvent("EIA_PRE_ALERT", "EIA Crude Inventory Pre-Alert (30 min)", setup, "HIGH");
    }

    // ══════════════════════════════════════════════════════════════════════════
    // TRIGGER 9: DAILY MARKET WRAP — 04:00 PM IST (Mon-Fri)
    // ══════════════════════════════════════════════════════════════════════════

    @Scheduled(cron = "30 10 * * 1-5", zone = "UTC")  // 04:00 PM IST
    public void dailyMarketWrap() {
        log.info("📋 DAILY MARKET WRAP — 04:00 PM IST");

        String wrap = chatClient.prompt()
            .system("Senior market analyst. NSE closed 30 minutes ago. Provide end-of-day analysis and next-day positioning.")
            .user("""
                    DAILY MARKET WRAP — 04:00 PM IST

                    NSE is closed. MCX evening session starts at 5 PM.
                    Provide comprehensive end-of-day review:

                    1. TODAY'S PERFORMANCE:
                       - NIFTY, BANKNIFTY, FINNIFTY, MCX Gold, Crude performance
                       - Key movers (top gainers/losers)
                       - FII/DII net activity today

                    2. CHART PATTERNS FORMED TODAY:
                       - Candlestick pattern at close (bullish/bearish/doji)
                       - Did price respect key support/resistance?
                       - Volume analysis (high/low vs average)

                    3. OVERNIGHT POSITIONS:
                       - Any active F&O positions to review?
                       - MCX evening session: positions to carry or square off?
                       - Risk if large gap overnight?

                    4. TOMORROW'S BIAS:
                       - Technical: chart setup for tomorrow
                       - Macro: any overnight US data or events?
                       - Options: PCR + max pain → bias for opening

                    5. TOP 3 SETUPS FOR TOMORROW'S OPEN:
                       - Pre-marked entry levels, SL, targets
                       - Set price alerts tonight for tomorrow's triggers
                    """)
            .call()
            .content();

        publishEvent("DAILY_WRAP", "Daily Market Wrap & Tomorrow's Setup", wrap, "NORMAL");
    }

    // ── Event Publisher ────────────────────────────────────────────────────────

    private void publishEvent(String trigger, String title, String analysis, String priority) {
        MarketTimingEvent event = new MarketTimingEvent(
                this,
                trigger,
                title,
                analysis,
                priority,
                ZonedDateTime.now(IST)
        );
        eventPublisher.publishEvent(event);
        log.debug("Published MarketTimingEvent: trigger={}, priority={}", trigger, priority);
    }

    // ── Market Timing Event (published to SSE stream) ─────────────────────────

    public static class MarketTimingEvent extends org.springframework.context.ApplicationEvent {
        public final String trigger;
        public final String title;
        public final String analysis;
        public final String priority;  // CRITICAL / HIGH / NORMAL
        public final ZonedDateTime timestamp;

        public MarketTimingEvent(Object source, String trigger, String title,
                                  String analysis, String priority, ZonedDateTime timestamp) {
            super(source);
            this.trigger   = trigger;
            this.title     = title;
            this.analysis  = analysis;
            this.priority  = priority;
            this.timestamp = timestamp;
        }
    }
}
