package com.mip.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.ollama.OllamaChatModel;
import org.springframework.ai.ollama.OllamaEmbeddingModel;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiEmbeddingModel;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.context.annotation.Profile;
import io.micrometer.core.instrument.MeterRegistry;

/**
 * Auto-configuration that wires the correct LLM provider based on the active Spring profile.
 *
 * <p>Profile resolution order:
 * <pre>
 *   groq   → OpenAI-compat client → api.groq.com  (free 14,400 req/day)
 *   openai → OpenAI client        → api.openai.com (pay-per-use)
 *   ollama → Ollama client        → localhost:11434 (local/OCI free)
 * </pre>
 *
 * <p>The {@link ChatClient} is the single entry point for all agents;
 * switching providers requires only changing {@code SPRING_PROFILES_ACTIVE}.
 */
@Configuration
public class LlmAutoConfiguration {

    private static final Logger log = LoggerFactory.getLogger(LlmAutoConfiguration.class);

    @Value("${trading.llm.provider:groq}")
    private String llmProvider;

    @Value("${trading.llm.model:llama-3.1-70b-versatile}")
    private String llmModel;

    @Value("${trading.llm.description:Groq free API}")
    private String llmDescription;

    // ── System prompt shared across all agents ─────────────────────────────────
    private static final String SYSTEM_PROMPT = """
            You are an elite institutional trading intelligence system specializing in:
            - NSE Equity & F&O (NIFTY, BANKNIFTY, sectoral indices)
            - MCX Commodities (GOLD, SILVER, CRUDEOIL, NATURALGAS, COPPER)
            - Derivatives strategy (Iron Condor, Bull Call Spread, straddles)
            - Quantitative strategies (VWAP, Supertrend, ORB, mean reversion)
            - Global macro (DXY, US yields, SGX Nifty, FII/DII flows)

            Respond with precise, actionable institutional-grade analysis.
            Always include: entry levels, stop-loss, targets (T1/T2), R:R ratio.
            Express probabilities and confidence levels explicitly.
            Use IST timezone for all timestamps. Quote prices in INR.
            """;

    // ══════════════════════════════════════════════════════════════════════════
    // GROQ PROFILE
    // ══════════════════════════════════════════════════════════════════════════

    /**
     * Groq profile — OpenAI-compatible ChatModel pointing at api.groq.com.
     * Groq provides free, ultra-fast inference for Llama models.
     */
    @Bean
    @Primary
    @Profile("groq")
    public ChatClient groqChatClient(OpenAiChatModel openAiChatModel,
                                     MeterRegistry meterRegistry) {
        log.info("🚀 LLM Provider: GROQ | Model: {} | {}", llmModel, llmDescription);
        meterRegistry.gauge("trading.llm.provider",
                java.util.Collections.singletonList(
                        io.micrometer.core.instrument.Tag.of("provider", "groq")), 1.0);
        return ChatClient.builder(openAiChatModel)
                .defaultSystem(SYSTEM_PROMPT)
                .build();
    }

    // ══════════════════════════════════════════════════════════════════════════
    // OPENAI PROFILE
    // ══════════════════════════════════════════════════════════════════════════

    @Bean
    @Primary
    @Profile("openai")
    public ChatClient openAiChatClient(OpenAiChatModel openAiChatModel,
                                       MeterRegistry meterRegistry) {
        log.info("🚀 LLM Provider: OPENAI | Model: {} | {}", llmModel, llmDescription);
        meterRegistry.gauge("trading.llm.provider",
                java.util.Collections.singletonList(
                        io.micrometer.core.instrument.Tag.of("provider", "openai")), 1.0);
        return ChatClient.builder(openAiChatModel)
                .defaultSystem(SYSTEM_PROMPT)
                .build();
    }

    // ══════════════════════════════════════════════════════════════════════════
    // OLLAMA PROFILE
    // ══════════════════════════════════════════════════════════════════════════

    @Bean
    @Primary
    @Profile("ollama")
    public ChatClient ollamaChatClient(OllamaChatModel ollamaChatModel,
                                       MeterRegistry meterRegistry) {
        log.info("🚀 LLM Provider: OLLAMA | Model: {} | {}", llmModel, llmDescription);
        meterRegistry.gauge("trading.llm.provider",
                java.util.Collections.singletonList(
                        io.micrometer.core.instrument.Tag.of("provider", "ollama")), 1.0);
        return ChatClient.builder(ollamaChatModel)
                .defaultSystem(SYSTEM_PROMPT)
                .build();
    }

    // ══════════════════════════════════════════════════════════════════════════
    // PROVIDER INFO BEAN (always available)
    // ══════════════════════════════════════════════════════════════════════════

    /**
     * Exposes current LLM provider metadata for the REST API and health endpoint.
     */
    @Bean
    public LlmProviderInfo llmProviderInfo() {
        return new LlmProviderInfo(llmProvider, llmModel, llmDescription);
    }

    /**
     * Immutable metadata record exposed via {@code GET /api/v1/config/llm}.
     */
    public record LlmProviderInfo(
            String provider,
            String model,
            String description
    ) {}

    // ══════════════════════════════════════════════════════════════════════════
    // FALLBACK — no profile active (defaults to Groq-style if API key present)
    // ══════════════════════════════════════════════════════════════════════════

    @Bean
    @ConditionalOnMissingBean(ChatClient.class)
    public ChatClient fallbackChatClient(ChatModel chatModel) {
        log.warn("⚠  No LLM profile active. Using default ChatModel bean. "
               + "Set SPRING_PROFILES_ACTIVE=groq|openai|ollama");
        return ChatClient.builder(chatModel)
                .defaultSystem(SYSTEM_PROMPT)
                .build();
    }
}
