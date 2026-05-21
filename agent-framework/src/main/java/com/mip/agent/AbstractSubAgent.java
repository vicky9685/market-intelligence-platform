package com.mip.agent;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.*;

/**
 * Template base class for all Sub-Agents.
 *
 * Handles cross-cutting concerns so concrete agents focus only on domain logic:
 *   - Execution timing and timeout enforcement
 *   - Uniform exception handling → AgentResult.failed()
 *   - Micrometer metrics: execution time, success rate, call count
 *   - Thread-safe (no shared mutable state)
 *
 * Pattern: Template Method — base handles infrastructure, subclass handles intelligence.
 *
 * Usage:
 *   @RegisteredSubAgent(id = "nse-opening", name = "NSE Opening Scanner")
 *   public class NSEOpeningSubAgent extends AbstractSubAgent {
 *       @Override
 *       protected AgentResult doExecute(AgentTask task) { ... }
 *   }
 */
public abstract class AbstractSubAgent implements SubAgent {

    protected final Logger log = LoggerFactory.getLogger(getClass());
    protected final ChatClient chatClient;
    private final MeterRegistry meterRegistry;

    protected AbstractSubAgent(ChatClient chatClient, MeterRegistry meterRegistry) {
        this.chatClient    = chatClient;
        this.meterRegistry = meterRegistry;
    }

    // ── Template Method: final execute() wraps doExecute() ───────────────────

    @Override
    public final AgentResult execute(AgentTask task) {
        Instant start = Instant.now();
        Timer.Sample sample = Timer.start(meterRegistry);

        log.info("[{}] Starting task={} intent='{}' symbol={}",
                agentId(), task.taskId(), task.intent(), task.primarySymbol());

        try {
            // Enforce timeout via virtual thread
            AgentResult result = executeWithTimeout(task);

            Duration elapsed = Duration.between(start, Instant.now());
            sample.stop(timer("success"));

            log.info("[{}] Completed task={} status={} confidence={:.1f}% elapsed={}ms",
                    agentId(), task.taskId(), result.status(),
                    result.confidencePct(), elapsed.toMillis());

            meterRegistry.counter("agent.executions",
                    "agent", agentId(), "status", result.status().name()).increment();

            return result;

        } catch (TimeoutException e) {
            Duration elapsed = Duration.between(start, Instant.now());
            sample.stop(timer("timeout"));
            log.warn("[{}] TIMEOUT task={} after {}ms", agentId(), task.taskId(), elapsed.toMillis());
            meterRegistry.counter("agent.executions", "agent", agentId(), "status", "TIMEOUT").increment();
            return AgentResult.timeout(task.taskId(), agentId(), agentName(), elapsed);

        } catch (Exception e) {
            Duration elapsed = Duration.between(start, Instant.now());
            sample.stop(timer("failure"));
            log.error("[{}] FAILED task={}: {}", agentId(), task.taskId(), e.getMessage(), e);
            meterRegistry.counter("agent.executions", "agent", agentId(), "status", "FAILED").increment();
            return AgentResult.failed(task.taskId(), agentId(), agentName(), e.getMessage(), elapsed);
        }
    }

    /**
     * Concrete sub-agents implement this method.
     * Must be thread-safe. Must not throw unhandled exceptions.
     */
    protected abstract AgentResult doExecute(AgentTask task) throws Exception;

    // ── Helpers for subclasses ────────────────────────────────────────────────

    /** Invoke the LLM with a structured prompt and return the text response. */
    protected String callLLM(String systemPrompt, String userPrompt) {
        return chatClient.prompt()
                .system(systemPrompt)
                .user(userPrompt)
                .call()
                .content();
    }

    /** Build a success result with common fields. */
    protected AgentResult successResult(AgentTask task, String analysis,
                                         List<AgentResult.TradeSignal> signals,
                                         Map<String, Object> data,
                                         double confidence, String grade,
                                         Instant start) {
        return AgentResult.success(
                task.taskId(), agentId(), agentName(),
                analysis, signals, data, confidence, grade,
                Duration.between(start, Instant.now())
        );
    }

    /** Build a success result with no signals (analysis-only agents). */
    protected AgentResult analysisResult(AgentTask task, String analysis,
                                          Map<String, Object> data,
                                          double confidence, Instant start) {
        return successResult(task, analysis, List.of(), data, confidence,
                confidenceToGrade(confidence), start);
    }

    /** Convert numeric confidence to letter grade. */
    protected static String confidenceToGrade(double pct) {
        if (pct >= 65) return "A+";
        if (pct >= 55) return "A";
        if (pct >= 40) return "B";
        if (pct >= 25) return "C";
        return "D";
    }

    // ── Private ───────────────────────────────────────────────────────────────

    private AgentResult executeWithTimeout(AgentTask task)
            throws TimeoutException, InterruptedException, ExecutionException {
        ExecutorService vt = Executors.newVirtualThreadPerTaskExecutor();
        Future<AgentResult> future = vt.submit(() -> doExecute(task));
        try {
            return future.get(timeout().toSeconds(), TimeUnit.SECONDS);
        } catch (java.util.concurrent.TimeoutException e) {
            future.cancel(true);
            throw new TimeoutException("Timed out after " + timeout().toSeconds() + "s");
        } finally {
            vt.shutdownNow();
        }
    }

    private Timer timer(String status) {
        return meterRegistry.timer("agent.execution.duration",
                "agent", agentId(), "status", status);
    }
}
