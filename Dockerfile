# ═══════════════════════════════════════════════════════════════════════════════
# Multi-Stage Dockerfile — Market Intelligence Platform
# Base: Eclipse Temurin 21 (Open Source JDK — Apache 2.0)
# Build: Maven 3.9 with layer caching
# Run:   JRE 21-slim (~180MB image)
# ═══════════════════════════════════════════════════════════════════════════════

# ── Stage 1: Dependency cache ─────────────────────────────────────────────────
FROM eclipse-temurin:21-jdk-alpine AS deps

WORKDIR /build

# Copy only POMs first — maximise layer cache hit on dependency downloads
COPY pom.xml .
COPY core-domain/pom.xml       core-domain/
COPY risk-engine/pom.xml       risk-engine/
COPY strategy-engine/pom.xml   strategy-engine/
COPY agent-framework/pom.xml   agent-framework/
COPY data-pipeline/pom.xml     data-pipeline/
COPY web-api/pom.xml           web-api/

# Download dependencies (cached unless POM changes)
RUN apk add --no-cache maven && \
    mvn dependency:go-offline -B --no-transfer-progress -q

# ── Stage 2: Build ────────────────────────────────────────────────────────────
FROM deps AS build

# Copy source code
COPY core-domain/src       core-domain/src
COPY risk-engine/src       risk-engine/src
COPY strategy-engine/src   strategy-engine/src
COPY agent-framework/src   agent-framework/src
COPY data-pipeline/src     data-pipeline/src
COPY web-api/src           web-api/src

# Build all modules, skip tests (run in CI separately)
RUN mvn package -DskipTests -B --no-transfer-progress -q

# ── Stage 3: Frontend build ───────────────────────────────────────────────────
FROM node:20-alpine AS frontend-build

WORKDIR /frontend

COPY frontend/package.json frontend/package-lock.json* ./

RUN npm ci --silent

COPY frontend/ .

ARG VITE_API_URL=/api
ENV VITE_API_URL=${VITE_API_URL}

RUN npm run build

# ── Stage 4: Runtime ──────────────────────────────────────────────────────────
FROM eclipse-temurin:21-jre-alpine AS runtime

# Security: run as non-root
RUN addgroup -S trading && adduser -S trading -G trading

WORKDIR /app

# Copy Spring Boot fat JAR
COPY --from=build     /build/web-api/target/web-api-*.jar app.jar

# Copy compiled React app into Spring Boot static resources
COPY --from=frontend-build /frontend/dist /app/static

# JVM flags optimized for containers (Java 21 + virtual threads)
ENV JAVA_OPTS="\
  -server \
  -XX:+UseZGC \
  -XX:MaxRAMPercentage=75.0 \
  -XX:InitialRAMPercentage=50.0 \
  -Djava.security.egd=file:/dev/./urandom \
  -Dspring.profiles.active=${SPRING_PROFILES_ACTIVE:-prod} \
  -Dfile.encoding=UTF-8"

# Spring Boot actuator health check
HEALTHCHECK --interval=30s --timeout=10s --start-period=60s --retries=3 \
  CMD wget -qO- http://localhost:8080/actuator/health | grep -q '"status":"UP"' || exit 1

EXPOSE 8080

USER trading

ENTRYPOINT ["sh", "-c", "java $JAVA_OPTS -jar app.jar"]
