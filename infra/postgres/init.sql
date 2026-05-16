-- ═══════════════════════════════════════════════════════════════════════════
-- PostgreSQL Init Script — Market Intelligence Platform
-- Creates pgvector extension and initial schema
-- ═══════════════════════════════════════════════════════════════════════════

-- Enable pgvector extension for Spring AI VectorStore
CREATE EXTENSION IF NOT EXISTS vector;
CREATE EXTENSION IF NOT EXISTS "uuid-ossp";

-- Spring AI vector_store table (auto-created by Spring AI, but ensure extension exists)
-- Spring AI will create: vector_store(id uuid, content text, metadata jsonb, embedding vector(1536))

-- Trading signals table
CREATE TABLE IF NOT EXISTS trading_signals (
    id              UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    symbol          VARCHAR(32) NOT NULL,
    strategy_id     VARCHAR(64),
    agent_id        VARCHAR(64),
    signal_type     VARCHAR(32),
    direction       VARCHAR(8),
    entry_price     NUMERIC(12,4),
    stop_loss       NUMERIC(12,4),
    target1         NUMERIC(12,4),
    target2         NUMERIC(12,4),
    target3         NUMERIC(12,4),
    quantity        NUMERIC(12,4),
    confidence      NUMERIC(5,4),
    timeframe       VARCHAR(8),
    rationale       TEXT,
    generated_at    TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    expires_at      TIMESTAMPTZ,
    CONSTRAINT chk_direction CHECK (direction IN ('LONG','SHORT'))
);

CREATE INDEX IF NOT EXISTS idx_signals_symbol ON trading_signals(symbol);
CREATE INDEX IF NOT EXISTS idx_signals_generated ON trading_signals(generated_at DESC);

-- Market data OHLCV cache
CREATE TABLE IF NOT EXISTS ohlcv_cache (
    id          BIGSERIAL PRIMARY KEY,
    symbol      VARCHAR(32) NOT NULL,
    exchange    VARCHAR(8)  NOT NULL,
    timeframe   VARCHAR(8)  NOT NULL,
    open_time   TIMESTAMPTZ NOT NULL,
    close_time  TIMESTAMPTZ NOT NULL,
    open        NUMERIC(14,4),
    high        NUMERIC(14,4),
    low         NUMERIC(14,4),
    close       NUMERIC(14,4),
    volume      BIGINT,
    open_interest NUMERIC(14,4),
    is_closed   BOOLEAN DEFAULT TRUE,
    UNIQUE(symbol, timeframe, open_time)
);

CREATE INDEX IF NOT EXISTS idx_ohlcv_symbol_tf ON ohlcv_cache(symbol, timeframe, open_time DESC);

-- Backtest results
CREATE TABLE IF NOT EXISTS backtest_results (
    id              UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    symbol          VARCHAR(32),
    strategy_id     VARCHAR(64),
    from_date       DATE,
    to_date         DATE,
    capital         NUMERIC(14,2),
    total_return    NUMERIC(8,4),
    sharpe_ratio    NUMERIC(8,4),
    max_drawdown    NUMERIC(8,4),
    win_rate        NUMERIC(6,4),
    profit_factor   NUMERIC(8,4),
    total_trades    INT,
    fold_results    JSONB,
    equity_curve    JSONB,
    created_at      TIMESTAMPTZ DEFAULT NOW()
);

-- Agent conversation history
CREATE TABLE IF NOT EXISTS agent_conversations (
    id          UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    session_id  UUID NOT NULL,
    agent_id    VARCHAR(64),
    role        VARCHAR(16) NOT NULL,
    content     TEXT NOT NULL,
    metadata    JSONB,
    created_at  TIMESTAMPTZ DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_conv_session ON agent_conversations(session_id, created_at);

COMMENT ON DATABASE trading_db IS 'Market Intelligence Platform — NSE/MCX Trading System';
