package com.trading.agents.base;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.chat.prompt.PromptTemplate;
import org.springframework.ai.vectorstore.VectorStore;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Abstract base for all market intelligence agents.
 *
 * Design Patterns applied:
 *   - Template Method: defines the agent execution pipeline (analyze → reason → act)
 *   - Strategy:        subclasses plug in domain-specific system prompts and tools
 *   - Decorator:       instrumented with Micrometer metrics transparently
 *   - Circuit Breaker: via Resilience4j (configured per agent in subclass)
 *
 * Java 21: uses virtual threads (Thread.ofVirtual) for non-blocking LLM calls.
 * Spring AI: ChatClient fluent API with tool calling and memory management.
 */
public abstract class BaseAgent {

    protected final Logger log = LoggerFactory.getLogger(getClass());

    protected final ChatClient chatClient;
    protected final VectorStore vectorStore;
    protected final MeterRegistry meterRegistry;

    // In-memory conversation window (ring-buffer style, capped at 20 turns)
    private final java.util.Deque<Map<String, String>> conversationHistory =
            new java.util.ArrayDeque<>(20);
    private static final int MAX_HISTORY = 20;

    // Metrics
    private final Counter requestCounter;
    private final Counter errorCounter;
    private final Timer responseTimer;

    protected BaseAgent(ChatClient chatClient,
                        VectorStore vectorStore,
                        MeterRegistry meterRegistry) {
        this.chatClient = chatClient;
        this.vectorStore = vectorStore;
        this.meterRegistry = meterRegistry;

        String agentId = agentId();
        this.requestCounter = Counter.builder("agent.requests.total")
                .tag("agent", agentId).register(meterRegistry);
        this.errorCounter = Counter.builder("agent.errors.total")
                .tag("agent", agentId).register(meterRegistry);
        this.responseTimer = Timer.builder("agent.response.duration")
                .tag("agent", agentId).register(meterRegistry);
    }

    // ── Template Method: subclasses implement these ───────────────────────────

    /** Unique agent identifier */
    public abstract String agentId();

    /** Domain-specific system prompt injected into every conversation */
    protected abstract String systemPrompt();

    /** Tools (Spring AI @Tool methods) provided by this agent */
    protected abstract List<Object> tools();

    // ── Core execution pipeline ───────────────────────────────────────────────

    /**
     * Main entry point — runs the full ReAct (Reason + Act) loop.
     * Uses Java 21 virtual threads for non-blocking execution.
     *
     * @param userQuery  Natural language query or structured JSON instruction
     * @param context    Key-value context (symbol, timeframe, market state, etc.)
     * @return           Agent response as text
     */
    public AgentResponse execute(String userQuery, Map<String, Object> context) {
        requestCounter.increment();
        Timer.Sample timerSample = Timer.start(meterRegistry);

        try {
            String enrichedQuery = enrichQueryWithContext(userQuery, context);

            // Retrieve relevant strategy/knowledge from vector store (RAG)
            String ragContext = retrieveRelevantContext(enrichedQuery);

            // Build the full prompt with system context + RAG + history
            String fullSystemPrompt = buildSystemPrompt(ragContext, context);

            // Execute via Spring AI ChatClient with tools
            String responseContent = chatClient.prompt()
                    .system(fullSystemPrompt)
                    .user(enrichedQuery)
                    .tools(tools().toArray())
                    .call()
                    .content();

            // Persist to conversation history
            addToHistory(enrichedQuery, responseContent);

            timerSample.stop(responseTimer);
            log.debug("[{}] Query processed in {}ms", agentId(), timerSample);

            return AgentResponse.success(agentId(), responseContent, context);

        } catch (Exception e) {
            errorCounter.increment();
            timerSample.stop(responseTimer);
            log.error("[{}] Agent execution failed: {}", agentId(), e.getMessage(), e);
            return AgentResponse.failure(agentId(), e.getMessage(), context);
        }
    }

    /**
     * Streaming variant — useful for long-running analysis returned to UI.
     */
    public reactor.core.publisher.Flux<String> executeStreaming(String userQuery,
                                                                 Map<String, Object> context) {
        String enrichedQuery = enrichQueryWithContext(userQuery, context);
        String fullSystemPrompt = buildSystemPrompt(retrieveRelevantContext(enrichedQuery), context);

        return chatClient.prompt()
                .system(fullSystemPrompt)
                .user(enrichedQuery)
                .tools(tools().toArray())
                .stream()
                .content();
    }

    // ── Private helpers ───────────────────────────────────────────────────────

    private String enrichQueryWithContext(String query, Map<String, Object> context) {
        if (context == null || context.isEmpty()) return query;
        var sb = new StringBuilder(query);
        sb.append("\n\nContext: ");
        context.forEach((k, v) -> sb.append(k).append("=").append(v).append(", "));
        return sb.toString();
    }

    private String retrieveRelevantContext(String query) {
        try {
            var docs = vectorStore.similaritySearch(query);
            if (docs == null || docs.isEmpty()) return "";
            var sb = new StringBuilder("\n\nRelevant Knowledge:\n");
            docs.stream().limit(3).forEach(doc -> sb.append("- ").append(doc.getText()).append("\n"));
            return sb.toString();
        } catch (Exception e) {
            log.warn("[{}] Vector store retrieval failed: {}", agentId(), e.getMessage());
            return "";
        }
    }

    private String buildSystemPrompt(String ragContext, Map<String, Object> context) {
        String marketState = context != null ?
                (String) context.getOrDefault("marketState", "OPEN") : "OPEN";

        return systemPrompt() + ragContext +
                "\n\nCurrent Market State: " + marketState +
                "\nCurrent Time (IST): " + Instant.now().toString() +
                "\nConversation History: " + formatHistory();
    }

    private void addToHistory(String query, String response) {
        if (conversationHistory.size() >= MAX_HISTORY) {
            conversationHistory.pollFirst();
        }
        conversationHistory.addLast(Map.of("user", query, "assistant", response));
    }

    private String formatHistory() {
        if (conversationHistory.isEmpty()) return "None";
        var sb = new StringBuilder();
        conversationHistory.stream().skip(Math.max(0, conversationHistory.size() - 3))
                .forEach(turn -> sb.append("User: ").append(turn.get("user"), 0,
                        Math.min(100, turn.get("user").length()))
                        .append("\nAssistant: ").append(turn.get("assistant"), 0,
                                Math.min(200, turn.get("assistant").length()))
                        .append("\n"));
        return sb.toString();
    }

    // ── Agent Response ────────────────────────────────────────────────────────

    public record AgentResponse(
            String agentId,
            String content,
            boolean success,
            String errorMessage,
            Map<String, Object> context,
            Instant respondedAt
    ) {
        public static AgentResponse success(String agentId, String content, Map<String, Object> ctx) {
            return new AgentResponse(agentId, content, true, null,
                    ctx == null ? Map.of() : Map.copyOf(ctx), Instant.now());
        }
        public static AgentResponse failure(String agentId, String error, Map<String, Object> ctx) {
            return new AgentResponse(agentId, null, false, error,
                    ctx == null ? Map.of() : Map.copyOf(ctx), Instant.now());
        }
    }
}
