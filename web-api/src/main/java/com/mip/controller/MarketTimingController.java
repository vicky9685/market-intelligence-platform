package com.mip.controller;

import com.mip.model.MarketSession;
import com.mip.model.MarketSession.*;
import com.mip.scheduler.MarketTimingScheduler.MarketTimingEvent;
import org.springframework.context.event.EventListener;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * REST + SSE endpoints for market session timing and scheduled trigger events.
 *
 * <p>Endpoints:
 * <ul>
 *   <li>GET  /api/v1/market/timing          — current session status (JSON)</li>
 *   <li>GET  /api/v1/market/timing/stream   — SSE stream of trigger events</li>
 *   <li>GET  /api/v1/market/sessions        — all sessions with open/closed status</li>
 *   <li>GET  /api/v1/market/next-triggers   — upcoming trigger schedule</li>
 * </ul>
 */
@RestController
@RequestMapping("/api/v1/market")
@CrossOrigin(origins = "*")
public class MarketTimingController {

    private final List<SseEmitter> emitters = new CopyOnWriteArrayList<>();
    private static final DateTimeFormatter IST_FMT =
            DateTimeFormatter.ofPattern("dd-MMM-yyyy HH:mm:ss z");

    // ── SSE Stream: publishes MarketTimingEvents to connected UI clients ────────

    @GetMapping(value = "/timing/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter timingStream() {
        SseEmitter emitter = new SseEmitter(Long.MAX_VALUE);
        emitters.add(emitter);

        emitter.onCompletion(() -> emitters.remove(emitter));
        emitter.onTimeout(()    -> emitters.remove(emitter));
        emitter.onError(e ->      emitters.remove(emitter));

        // Send current session status immediately on connect
        try {
            emitter.send(SseEmitter.event()
                    .name("session-status")
                    .data(buildSessionStatus()));
        } catch (IOException ignored) {}

        return emitter;
    }

    /** Receives scheduled trigger events from MarketTimingScheduler and fans out to SSE clients */
    @EventListener
    public void onMarketTrigger(MarketTimingEvent event) {
        Map<String, Object> payload = Map.of(
                "trigger",   event.trigger,
                "title",     event.title,
                "analysis",  event.analysis,
                "priority",  event.priority,
                "timestamp", event.timestamp.format(IST_FMT)
        );

        List<SseEmitter> dead = new ArrayList<>();
        for (SseEmitter emitter : emitters) {
            try {
                emitter.send(SseEmitter.event()
                        .name("market-trigger")
                        .data(payload));
            } catch (IOException e) {
                dead.add(emitter);
            }
        }
        emitters.removeAll(dead);
    }

    // ── REST: Current Session Status ───────────────────────────────────────────

    @GetMapping("/timing")
    public Map<String, Object> currentTiming() {
        return buildSessionStatus();
    }

    @GetMapping("/sessions")
    public Map<String, Object> allSessions() {
        ZonedDateTime now = ZonedDateTime.now(MarketSession.IST);

        return Map.of(
                "timestamp", now.format(IST_FMT),
                "currentSession", MarketSession.currentSession().label,
                "sessions", Map.of(
                        "MCX",   Map.of("open", MarketSession.isMCXOpen(), "description", "MCX Commodities — Gold, Silver, Crude, Metals"),
                        "NSE",   Map.of("open", MarketSession.isNSEOpen(), "description", "NSE Equity & F&O"),
                        "US",    Map.of("open", MarketSession.isUSOpen(),  "description", "NYSE/NASDAQ — US market hours"),
                        "GOLDEN_HOUR", Map.of("active", MarketSession.isNSEGoldenHour(), "description", "09:15-09:45 IST — highest volatility window")
                ),
                "expiryToday", Map.of(
                        "bankNifty", MarketSession.isBankNiftyExpiry(),
                        "nifty",     MarketSession.isNiftyExpiry(),
                        "finNifty",  MarketSession.isFinNiftyExpiry(),
                        "midcapNifty", MarketSession.isMidcapNiftyExpiry(),
                        "anyExpiry",   MarketSession.isAnyExpiryDay()
                )
        );
    }

    @GetMapping("/segments/nse")
    public Map<String, Object> nseSegments() {
        return Map.of(
                "indices",   Arrays.stream(NSEIndex.values())
                        .map(i -> Map.of("symbol", i.symbol, "description", i.description))
                        .toList(),
                "foExpiry",  Arrays.stream(NSEFOExpiry.values())
                        .map(e -> Map.of("index", e.index, "day", e.expiryDay != null ? e.expiryDay.toString() : "MONTHLY"))
                        .toList(),
                "currency",  Arrays.stream(NSECurrency.values())
                        .map(c -> Map.of("pair", c.pair, "note", c.note))
                        .toList()
        );
    }

    @GetMapping("/segments/mcx")
    public Map<String, Object> mcxSegments() {
        return Map.of(
                "commodities", Arrays.stream(MCXCommodity.values())
                        .map(c -> Map.of(
                                "symbol", c.symbol, "lotSize", c.lotSize,
                                "quotation", c.quotation, "category", c.category.toString(),
                                "keyDrivers", c.keyDrivers))
                        .toList()
        );
    }

    @GetMapping("/next-triggers")
    public List<Map<String, Object>> nextTriggers() {
        ZonedDateTime now = ZonedDateTime.now(MarketSession.IST);
        String date = now.toLocalDate().toString();

        return List.of(
                Map.of("trigger", "MCX_OPEN",    "time", date + "T09:00:00+05:30", "label", "MCX Opening Bell",         "priority", "HIGH"),
                Map.of("trigger", "NSE_OPEN",    "time", date + "T09:15:00+05:30", "label", "NSE Opening Bell",         "priority", "CRITICAL"),
                Map.of("trigger", "GOLDEN_HOUR", "time", date + "T09:45:00+05:30", "label", "Golden Hour Summary",      "priority", "HIGH"),
                Map.of("trigger", "POWER_HOUR",  "time", date + "T14:30:00+05:30", "label", "NSE Power Hour",           "priority", "HIGH"),
                Map.of("trigger", "MCX_EVENING", "time", date + "T17:00:00+05:30", "label", "MCX Evening Open",         "priority", "HIGH"),
                Map.of("trigger", "US_PREMARKET","time", date + "T19:00:00+05:30", "label", "US Pre-Market Analysis",   "priority", "HIGH"),
                Map.of("trigger", "US_OPEN",     "time", date + "T19:30:00+05:30", "label", "US Market Open",           "priority", "CRITICAL"),
                Map.of("trigger", "EIA",         "time", date + "T20:00:00+05:30", "label", "EIA Crude Inventory (Wed)","priority", "HIGH"),
                Map.of("trigger", "DAILY_WRAP",  "time", date + "T16:00:00+05:30", "label", "Daily Market Wrap",        "priority", "NORMAL")
        );
    }

    @GetMapping("/roi-targets")
    public Set<ROITarget> roiTargets() {
        return ROITarget.ALL;
    }

    // ── Private Helpers ────────────────────────────────────────────────────────

    private Map<String, Object> buildSessionStatus() {
        SessionType session = MarketSession.currentSession();
        return Map.of(
                "timestamp",       ZonedDateTime.now(MarketSession.IST).format(IST_FMT),
                "currentSession",  session.label,
                "description",     session.description,
                "nseOpen",         MarketSession.isNSEOpen(),
                "mcxOpen",         MarketSession.isMCXOpen(),
                "usOpen",          MarketSession.isUSOpen(),
                "goldenHour",      MarketSession.isNSEGoldenHour(),
                "anyExpiry",       MarketSession.isAnyExpiryDay(),
                "minutesToNSEOpen",MarketSession.minutesUntilNSEOpen()
        );
    }
}
