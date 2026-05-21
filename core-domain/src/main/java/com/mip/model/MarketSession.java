package com.mip.model;

import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Set;

/**
 * All market session windows for NSE, MCX, and US markets in IST.
 *
 * <pre>
 * ┌─────────────────────────────────────────────────────────────────────┐
 * │  TIME (IST)   SESSION                                               │
 * ├─────────────────────────────────────────────────────────────────────┤
 * │  08:45 AM     NSE Pre-Open (order collection)                       │
 * │  09:00 AM     MCX Opens (Agri + Metals)       ← trigger             │
 * │  09:00 AM     NSE Pre-Open call auction                             │
 * │  09:15 AM     NSE Regular Market Opens         ← trigger            │
 * │  09:15–09:45  GOLDEN HOUR — highest volatility/volume               │
 * │  11:30 AM     Mid-morning — momentum fades                          │
 * │  01:00–02:00  Lunch zone — low volume                               │
 * │  02:30 PM     US Pre-market opens (impact on IT/pharma)             │
 * │  03:30 PM     NSE Closes                                            │
 * │  05:00 PM     MCX Evening Session opens (int'l commodities)         │
 * │  06:30–07:00  SGX Nifty / international impact window               │
 * │  07:30 PM     US Pre-market active (impact on gold/crude)           │
 * │  09:30 PM     US Market Opens (NYSE/NASDAQ)    ← trigger            │
 * │  10:00–10:30  US Opening momentum window                            │
 * │  11:30 PM     MCX Closes (international commodities)                │
 * │  11:00 PM     US Mid-session                                        │
 * └─────────────────────────────────────────────────────────────────────┘
 * </pre>
 */
public final class MarketSession {

    public static final ZoneId IST = ZoneId.of("Asia/Kolkata");
    public static final ZoneId EST = ZoneId.of("America/New_York");
    public static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("HH:mm");

    // ── NSE Session Windows ────────────────────────────────────────────────────
    public static final LocalTime NSE_PRE_OPEN_START  = LocalTime.of(8, 45);
    public static final LocalTime NSE_OPEN            = LocalTime.of(9, 15);
    public static final LocalTime NSE_GOLDEN_END      = LocalTime.of(9, 45);
    public static final LocalTime NSE_MIDMORNING      = LocalTime.of(11, 30);
    public static final LocalTime NSE_LUNCH_START     = LocalTime.of(13, 0);
    public static final LocalTime NSE_LUNCH_END       = LocalTime.of(14, 0);
    public static final LocalTime NSE_POWER_HOUR      = LocalTime.of(14, 30);
    public static final LocalTime NSE_CLOSE           = LocalTime.of(15, 30);
    public static final LocalTime NSE_POST_CLOSE      = LocalTime.of(15, 40);

    // ── MCX Session Windows ────────────────────────────────────────────────────
    public static final LocalTime MCX_OPEN            = LocalTime.of(9, 0);
    public static final LocalTime MCX_MORNING_END     = LocalTime.of(17, 0);
    public static final LocalTime MCX_EVENING_START   = LocalTime.of(17, 0);
    public static final LocalTime MCX_CLOSE_SUMMER    = LocalTime.of(23, 30);  // Apr-Oct (US DST)
    public static final LocalTime MCX_CLOSE_WINTER    = LocalTime.of(23, 55);  // Nov-Mar

    // ── US Market Windows (IST) ────────────────────────────────────────────────
    // US DST shifts by 1 hour (late Mar – early Nov)
    public static final LocalTime US_PREMARKET_START_DST  = LocalTime.of(18, 0);   // 8:30 AM EST DST
    public static final LocalTime US_OPEN_DST             = LocalTime.of(19, 0);   // 9:30 AM EST DST → 7:00 PM IST (summer)
    public static final LocalTime US_OPEN_NON_DST         = LocalTime.of(20, 0);   // 9:30 AM EST non-DST → 8:00 PM IST (winter)
    // Note: most Indian traders use "9:30 PM IST" colloquially — actual time depends on DST
    public static final LocalTime US_OPEN_GOLDEN          = LocalTime.of(19, 30);  // First 30 min
    public static final LocalTime US_MIDDAY               = LocalTime.of(22, 0);
    public static final LocalTime US_CLOSE_DST            = LocalTime.of(1, 30);   // 4:00 PM EST (next day IST)

    // ── Key Market Indices ─────────────────────────────────────────────────────
    public enum NSEIndex {
        // Broad Market
        NIFTY_50("NIFTY", "NSE broad market — top 50 large caps"),
        NIFTY_NEXT_50("NIFTYINFRA", "51–100 large caps"),
        NIFTY_100("NIFTY100", "Top 100"),
        NIFTY_MIDCAP_50("NIFTYMIDCAP50", "Midcap 50"),
        NIFTY_MIDCAP_150("NIFTYMIDCAP150", "Midcap 150"),
        NIFTY_SMALLCAP_250("NIFTYSMLCAP250", "Smallcap 250"),

        // Sectoral
        BANKNIFTY("BANKNIFTY", "Banking sector — most liquid F&O"),
        FINNIFTY("FINNIFTY", "Financial services — Tuesday expiry"),
        MIDCPNIFTY("MIDCPNIFTY", "Midcap select — Monday expiry"),
        NIFTY_IT("NIFTYIT", "IT sector — US market correlated"),
        NIFTY_AUTO("NIFTYAUTO", "Automobile sector"),
        NIFTY_PHARMA("NIFTYPHARMA", "Pharmaceuticals — defensive"),
        NIFTY_FMCG("NIFTYFMCG", "FMCG — defensive"),
        NIFTY_METAL("NIFTYMETAL", "Metals — correlated with MCX LME"),
        NIFTY_REALTY("NIFTYREALTY", "Real estate"),
        NIFTY_ENERGY("NIFTYENERGY", "Energy — crude oil correlated"),
        NIFTY_INFRA("NIFTYINFRA", "Infrastructure"),
        NIFTY_PSU_BANK("NIFTYPSUBNK", "PSU Banks"),
        NIFTY_PRIVATE_BANK("NIFTYPVTBNK", "Private Banks — most volatile"),
        NIFTY_CONSUMPTION("NIFTYCONSUM", "Consumption basket"),
        NIFTY_MEDIA("NIFTYMEDIA", "Media");

        public final String symbol;
        public final String description;
        NSEIndex(String symbol, String description) {
            this.symbol = symbol; this.description = description;
        }
    }

    public enum NSEFOExpiry {
        BANKNIFTY_WEEKLY("BANKNIFTY", DayOfWeek.WEDNESDAY, "Weekly — most liquid options"),
        NIFTY_WEEKLY("NIFTY",     DayOfWeek.THURSDAY,  "Weekly — highest OI"),
        FINNIFTY_WEEKLY("FINNIFTY",  DayOfWeek.TUESDAY,   "Weekly"),
        MIDCPNIFTY_WEEKLY("MIDCPNIFTY", DayOfWeek.MONDAY, "Weekly"),
        MONTHLY("ALL", null, "Last Thursday of month");

        public final String index;
        public final DayOfWeek expiryDay;
        public final String note;
        NSEFOExpiry(String index, DayOfWeek expiryDay, String note) {
            this.index = index; this.expiryDay = expiryDay; this.note = note;
        }
    }

    /** All currency pairs traded on NSE. */
    public enum NSECurrency {
        USDINR("USD-INR", "Most liquid — tracks DXY inversely"),
        EURINR("EUR-INR", "EUR correlation"),
        GBPINR("GBP-INR", "Sterling correlation"),
        JPYINR("JPY-INR", "Yen — risk-off indicator"),
        EURUSD("EUR-USD", "Cross-currency pair"),
        GBPUSD("GBP-USD", "Sterling-Dollar");

        public final String pair;
        public final String note;
        NSECurrency(String pair, String note) { this.pair = pair; this.note = note; }
    }

    /** All MCX commodities with contract specs. */
    public enum MCXCommodity {
        // Precious Metals
        GOLD    ("GOLD",     "1 kg",    "INR/10g",  "COMEX+DXY+INR", Category.PRECIOUS_METAL),
        GOLDM   ("GOLDM",    "100 g",   "INR/10g",  "Mini gold contract", Category.PRECIOUS_METAL),
        SILVER  ("SILVER",   "30 kg",   "INR/kg",   "COMEX+Gold ratio", Category.PRECIOUS_METAL),
        SILVERMIC("SILVERMIC","1 kg",   "INR/kg",   "Micro silver", Category.PRECIOUS_METAL),

        // Energy
        CRUDEOIL ("CRUDEOIL", "100 bbl","INR/bbl",  "Brent/WTI+USD+OPEC", Category.ENERGY),
        CRUDEOILM("CRUDEOILM","10 bbl", "INR/bbl",  "Mini crude", Category.ENERGY),
        NATURALGAS("NATURALGAS","1250 mmBtu","INR/mmBtu","Henry Hub+Inventory", Category.ENERGY),
        NATURALGASM("NATURALGASM","250 mmBtu","INR/mmBtu","Mini natgas", Category.ENERGY),

        // Base Metals (LME correlated)
        COPPER  ("COPPER",   "2.5 MT",  "INR/kg",   "LME+China PMI", Category.BASE_METAL),
        ZINC    ("ZINC",     "5 MT",    "INR/kg",   "LME+DXY", Category.BASE_METAL),
        LEAD    ("LEAD",     "5 MT",    "INR/kg",   "LME+battery demand", Category.BASE_METAL),
        ALUMINIUM("ALUMINIUM","5 MT",   "INR/kg",   "LME+energy cost", Category.BASE_METAL),
        NICKEL  ("NICKEL",   "1.5 MT",  "INR/kg",   "LME+EV demand", Category.BASE_METAL),
        IRON_ORE("IRONORE",  "1 MT",    "INR/MT",   "SGX Iron Ore", Category.BASE_METAL),

        // Agri (MCX)
        KAPAS   ("KAPAS",    "4 bales", "INR/20kg", "Seasonal", Category.AGRI),
        CASTORSEED("CASTORSEED","1 MT", "INR/100kg","Seasonal", Category.AGRI);

        public final String symbol;
        public final String lotSize;
        public final String quotation;
        public final String keyDrivers;
        public final Category category;

        MCXCommodity(String symbol, String lotSize, String quotation,
                     String keyDrivers, Category category) {
            this.symbol = symbol; this.lotSize = lotSize;
            this.quotation = quotation; this.keyDrivers = keyDrivers;
            this.category = category;
        }

        public enum Category { PRECIOUS_METAL, ENERGY, BASE_METAL, AGRI }

        public static List<MCXCommodity> byCategory(Category cat) {
            return java.util.Arrays.stream(values())
                    .filter(c -> c.category == cat)
                    .toList();
        }
    }

    /** US Market instruments that impact Indian markets. */
    public enum USCorrelation {
        DOW_FUTURES  ("YM1!", "NIFTY correlation: 0.72",  "Broad market risk"),
        SP500_FUTURES("ES1!", "NIFTY correlation: 0.68",  "Global risk sentiment"),
        NASDAQ_FUTURES("NQ1!","NIFTY IT correlation: 0.81","Tech sector proxy"),
        DXY          ("DXY",  "INR inverse: -0.78",       "USD Index — drives Gold/Crude"),
        US_10Y_YIELD ("TNX",  "FII flows impact",          "Risk-free rate"),
        US_2Y_YIELD  ("IRX",  "Yield curve spread",         "Recession signal"),
        VIX          ("VIX",  "INDIA_VIX correlation: 0.65","Fear gauge"),
        GOLD_COMEX   ("GC1!", "MCX Gold premium +3-5%",    "International gold"),
        CRUDE_WTI    ("CL1!", "MCX Crude correlation: 0.95","WTI benchmark"),
        SILVER_COMEX ("SI1!", "MCX Silver +1-2% premium",  "International silver"),
        COPPER_LME   ("HG1!", "MCX Copper correlation: 0.92","Dr. Copper — economy");

        public final String ticker;
        public final String correlation;
        public final String role;
        USCorrelation(String ticker, String correlation, String role) {
            this.ticker = ticker; this.correlation = correlation; this.role = role;
        }
    }

    // ── Session Detection Helpers ──────────────────────────────────────────────

    /** Returns the current session type based on IST time. */
    public static SessionType currentSession() {
        LocalTime now = LocalTime.now(IST);
        if (now.isBefore(NSE_PRE_OPEN_START)) return SessionType.PRE_DAWN;
        if (now.isBefore(NSE_OPEN))           return SessionType.NSE_PRE_OPEN;
        if (now.isBefore(NSE_GOLDEN_END))     return SessionType.NSE_GOLDEN_HOUR;
        if (now.isBefore(NSE_MIDMORNING))     return SessionType.NSE_MORNING;
        if (now.isBefore(NSE_LUNCH_START))    return SessionType.NSE_MIDDAY;
        if (now.isBefore(NSE_LUNCH_END))      return SessionType.LUNCH_ZONE;
        if (now.isBefore(NSE_POWER_HOUR))     return SessionType.NSE_AFTERNOON;
        if (now.isBefore(NSE_CLOSE))          return SessionType.NSE_POWER_HOUR;
        if (now.isBefore(MCX_EVENING_START))  return SessionType.POST_NSE;
        if (now.isBefore(LocalTime.of(19,0))) return SessionType.MCX_EVENING;
        if (now.isBefore(LocalTime.of(20,0))) return SessionType.US_PREMARKET;
        if (now.isBefore(LocalTime.of(23,30)))return SessionType.US_OPEN;
        return SessionType.MCX_LATE;
    }

    public static boolean isNSEOpen() {
        LocalTime now = LocalTime.now(IST);
        DayOfWeek day = ZonedDateTime.now(IST).getDayOfWeek();
        if (day == DayOfWeek.SATURDAY || day == DayOfWeek.SUNDAY) return false;
        return !now.isBefore(NSE_OPEN) && now.isBefore(NSE_CLOSE);
    }

    public static boolean isMCXOpen() {
        LocalTime now = LocalTime.now(IST);
        DayOfWeek day = ZonedDateTime.now(IST).getDayOfWeek();
        if (day == DayOfWeek.SUNDAY) return false;
        // MCX Saturday closes at 2 PM
        if (day == DayOfWeek.SATURDAY) return !now.isBefore(MCX_OPEN) && now.isBefore(LocalTime.of(14,0));
        return !now.isBefore(MCX_OPEN) && now.isBefore(MCX_CLOSE_SUMMER);
    }

    public static boolean isUSOpen() {
        LocalTime now = LocalTime.now(IST);
        // Approx US open: 7 PM IST (summer DST) or 8 PM (winter)
        LocalTime usOpen = isUSDST() ? LocalTime.of(19, 0) : LocalTime.of(20, 0);
        LocalTime usClose = isUSDST() ? LocalTime.of(1, 30) : LocalTime.of(2, 30);
        // Handle overnight
        if (usClose.isAfter(usOpen)) {
            return !now.isBefore(usOpen) && now.isBefore(usClose);
        }
        return !now.isBefore(usOpen) || now.isBefore(usClose);
    }

    public static boolean isNSEGoldenHour() {
        LocalTime now = LocalTime.now(IST);
        return !now.isBefore(NSE_OPEN) && now.isBefore(NSE_GOLDEN_END);
    }

    /** True during US DST (approx second Sunday March – first Sunday November). */
    public static boolean isUSDST() {
        ZonedDateTime now = ZonedDateTime.now(EST);
        ZoneOffset stdOffset = ZoneOffset.ofHours(-5);
        return !now.getOffset().equals(stdOffset);
    }

    /** Day label for expiry detection. */
    public static boolean isBankNiftyExpiry() {
        return ZonedDateTime.now(IST).getDayOfWeek() == DayOfWeek.WEDNESDAY;
    }

    public static boolean isNiftyExpiry() {
        return ZonedDateTime.now(IST).getDayOfWeek() == DayOfWeek.THURSDAY;
    }

    public static boolean isFinNiftyExpiry() {
        return ZonedDateTime.now(IST).getDayOfWeek() == DayOfWeek.TUESDAY;
    }

    public static boolean isMidcapNiftyExpiry() {
        return ZonedDateTime.now(IST).getDayOfWeek() == DayOfWeek.MONDAY;
    }

    public static boolean isAnyExpiryDay() {
        return isBankNiftyExpiry() || isNiftyExpiry() || isFinNiftyExpiry() || isMidcapNiftyExpiry();
    }

    /** Returns minutes until next major trigger. */
    public static long minutesUntilNSEOpen() {
        ZonedDateTime now   = ZonedDateTime.now(IST);
        ZonedDateTime open  = now.toLocalDate().atTime(NSE_OPEN).atZone(IST);
        if (now.isAfter(open)) open = open.plusDays(1);
        return Duration.between(now, open).toMinutes();
    }

    public enum SessionType {
        PRE_DAWN      ("Pre-dawn",        "All markets closed"),
        NSE_PRE_OPEN  ("NSE Pre-Open",    "08:45–09:15 — order collection, no execution"),
        NSE_GOLDEN_HOUR("NSE Golden Hour","09:15–09:45 — highest volatility & volume → BEST ENTRY WINDOW"),
        NSE_MORNING   ("NSE Morning",     "09:45–11:30 — trend establishment"),
        NSE_MIDDAY    ("NSE Midday",      "11:30–13:00 — momentum trades"),
        LUNCH_ZONE    ("Lunch Zone",      "13:00–14:00 — low volume, avoid"),
        NSE_AFTERNOON ("NSE Afternoon",   "14:00–14:30 — accumulation"),
        NSE_POWER_HOUR("NSE Power Hour",  "14:30–15:30 — second-best entry window"),
        POST_NSE      ("Post-NSE",        "15:30–17:00 — MCX only, US pre-market watch"),
        MCX_EVENING   ("MCX Evening",     "17:00–19:00 — international commodity session opens"),
        US_PREMARKET  ("US Pre-Market",   "19:00–20:00 — US futures active, position for US open"),
        US_OPEN       ("US Market Open",  "20:00–23:30 → SECOND TRIGGER — gold/crude/IT stocks"),
        MCX_LATE      ("MCX Late",        "23:30–00:00 — MCX closing, square off");

        public final String label;
        public final String description;
        SessionType(String label, String description) {
            this.label = label; this.description = description;
        }
    }

    // ── High-ROI Target Definitions ────────────────────────────────────────────

    /**
     * ROI targets by instrument and strategy type.
     * These are targets per trade, using options leverage.
     */
    public record ROITarget(
        String strategy,
        double minROI,        // minimum acceptable ROI %
        double targetROI,     // target ROI %
        double maxROI,        // stretch target %
        double winRatePct,    // historical win rate %
        String timeframe,
        String notes
    ) {
        public static final Set<ROITarget> ALL = Set.of(
            new ROITarget("ORB Options (ATM CE/PE)",       50,  90, 150, 62, "intraday",
                "Buy ATM option at ORB breakout, 1:2 R:R minimum"),
            new ROITarget("Gap & Go Options",              40,  80, 200, 58, "intraday",
                "Gap >0.5% + volume surge + VWAP above → buy CE/PE"),
            new ROITarget("IV Crush Sell (Expiry day)",    15,  30,  50, 78, "same-day",
                "Sell OTM options at open on expiry — theta burns fast"),
            new ROITarget("Iron Condor (Weekly)",           8,  15,  25, 72, "weekly",
                "Sell 1 SD strangle, buy wings — high probability"),
            new ROITarget("Supertrend Breakout F&O",       30,  70, 120, 60, "2-3 days",
                "Futures trade on Supertrend flip with ATR-based SL"),
            new ROITarget("MCX Gold Intraday",             20,  40,  80, 65, "intraday",
                "At MCX open: international gold + DXY + INR setup"),
            new ROITarget("MCX Crude Oil Momentum",        25,  50, 100, 60, "intraday",
                "EIA inventory day + OPEC news momentum"),
            new ROITarget("US Open Correlation (IT)",      30,  60, 100, 63, "overnight",
                "NASDAQ futures → NIFTY IT stocks options at US open"),
            new ROITarget("Currency Options (USDINR)",     20,  45,  90, 67, "intraday",
                "DXY breakout → USDINR options momentum"),
            new ROITarget("VWAP Mean Reversion",           15,  35,  60, 68, "intraday",
                "2σ VWAP deviation + RSI extreme → fade the move")
        );
    }

    private MarketSession() {} // utility class
}
