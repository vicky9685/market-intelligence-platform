package com.trading.api;

import com.trading.data.rag.StrategyVectorStore;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.web.reactive.function.server.RouterFunction;
import org.springframework.web.reactive.function.server.RouterFunctions;
import org.springframework.web.reactive.function.server.ServerResponse;

import static org.springframework.web.reactive.function.server.RequestPredicates.*;

/**
 * Spring Boot 3.4 Application Entry Point.
 *
 * Configuration:
 *  - Virtual threads enabled (Spring Boot 3.2+ native via application.properties)
 *  - WebFlux for non-blocking REST + SSE endpoints
 *  - Async processing for agent background tasks
 *  - Scheduled tasks for market scan, OI monitoring
 *
 * Java 21 Virtual Threads:
 *   Set spring.threads.virtual.enabled=true in application.properties
 *   This auto-configures Tomcat/Undertow to use virtual threads for all requests.
 */
@SpringBootApplication
@ComponentScan(basePackages = {
        "com.trading.agents",
        "com.trading.risk",
        "com.trading.strategy",
        "com.trading.data",
        "com.trading.api"
})
@EnableAsync
@EnableScheduling
public class MarketIntelligenceApplication {

    private final StrategyVectorStore vectorStore;

    public MarketIntelligenceApplication(StrategyVectorStore vectorStore) {
        this.vectorStore = vectorStore;
    }

    public static void main(String[] args) {
        SpringApplication.run(MarketIntelligenceApplication.class, args);
    }

    /**
     * Seed the knowledge base after application startup.
     * Virtual thread-friendly (non-blocking I/O).
     */
    @EventListener(ApplicationReadyEvent.class)
    public void onStartup() {
        Thread.ofVirtual().name("rag-seeder").start(vectorStore::seedKnowledgeBase);
    }
}
