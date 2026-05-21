package com.mip.agent;

import org.springframework.stereotype.Component;

import java.lang.annotation.*;

/**
 * Marks a class as a Sub-Agent that should be auto-discovered
 * by the SubAgentRegistry on startup.
 *
 * Usage:
 *   @RegisteredSubAgent(
 *       id       = "nse-opening",
 *       name     = "NSE Opening Scanner",
 *       version  = "2.0",
 *       priority = 1,
 *       tags     = {"nse", "equity", "intraday"}
 *   )
 *   public class NSEOpeningSubAgent extends AbstractSubAgent { ... }
 *
 * The registry will:
 *   1. Auto-discover all beans with this annotation
 *   2. Register them with their AgentCapability
 *   3. Make them available for master routing
 *   4. Expose them via GET /api/v2/agents
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Documented
@Component   // Also registers as a Spring bean
public @interface RegisteredSubAgent {

    /** Kebab-case unique identifier. Must match SubAgent.agentId(). */
    String id();

    /** Display name shown in UI and logs. */
    String name();

    /** Semantic version of this sub-agent. */
    String version() default "1.0";

    /** Lower number = higher priority when multiple agents are selected. */
    int priority() default 50;

    /** Searchable tags for discovery and filtering. */
    String[] tags() default {};

    /** Brief description surfaced in GET /api/v2/agents. */
    String description() default "";

    /** Whether this agent is enabled at startup. Can be toggled via admin API. */
    boolean enabled() default true;
}
