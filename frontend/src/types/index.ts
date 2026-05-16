// ── Market Data Types ──────────────────────────────────────────────────────────

export interface MarketData {
  symbol: string
  exchange: 'NSE' | 'BSE' | 'MCX' | 'NCDEX' | 'CDS'
  lastTradedPrice: number
  bidPrice: number
  askPrice: number
  bidQty: number
  askQty: number
  volume: number
  openInterest: number
  changePercent: number
  timestamp: string
}

export interface OHLCV {
  symbol: string
  timeframe: string
  open: number
  high: number
  low: number
  close: number
  volume: number
  openInterest: number
  openTime: string
  closeTime: string
  isClosed: boolean
}

export interface WatchlistItem {
  symbol: string
  name: string
  exchange: string
  ltp: number
  change: number
  changePct: number
  volume: number
  high52w: number
  low52w: number
  oi?: number
}

// ── Signal Types ───────────────────────────────────────────────────────────────

export type SignalType    = 'ENTRY' | 'EXIT' | 'SCALE_IN' | 'SCALE_OUT' | 'STOP_ADJUST' | 'ALERT'
export type SignalDirection = 'LONG' | 'SHORT'
export type SignalConfidenceLevel = 'HIGH' | 'MEDIUM' | 'LOW'

export interface TradingSignal {
  id: string
  symbol: string
  strategyId: string
  agentId: string
  type: SignalType
  direction: SignalDirection
  entryPrice: number
  stopLoss: number
  target1: number
  target2?: number
  target3?: number
  quantity: number
  confidence: number
  timeframe: string
  rationale: string
  confirmingFactors: string[]
  riskFactors: string[]
  generatedAt: string
  expiresAt: string
  rrRatio?: number
}

// ── Agent Types ────────────────────────────────────────────────────────────────

export type AgentId = 'orchestrator' | 'market-scanner' | 'risk-derivatives' | 'signal-strategy' | 'news-sentiment'

export interface AgentMessage {
  id: string
  role: 'user' | 'assistant' | 'system'
  content: string
  agentId?: AgentId
  timestamp: string
  isStreaming?: boolean
  metadata?: Record<string, unknown>
}

export interface AgentResponse {
  agentId: AgentId
  content: string
  success: boolean
  errorMessage?: string
  context: Record<string, unknown>
  respondedAt: string
}

// ── Options / Greeks ───────────────────────────────────────────────────────────

export interface GreeksData {
  symbol: string
  underlyingSymbol: string
  strikePrice: number
  optionType: 'CE' | 'PE'
  expiry: string
  delta: number
  gamma: number
  theta: number
  vega: number
  rho: number
  impliedVolatility: number
  historicalVolatility: number
  ivPercentile: number
  ivRank: number
  theoreticalPrice: number
  marketPrice: number
  intrinsicValue: number
  extrinsicValue: number
}

export interface OptionsChainRow {
  strike: number
  ce: {
    oi: number
    oiChange: number
    volume: number
    iv: number
    ltp: number
    delta: number
    theta: number
    bid: number
    ask: number
  }
  pe: {
    oi: number
    oiChange: number
    volume: number
    iv: number
    ltp: number
    delta: number
    theta: number
    bid: number
    ask: number
  }
  isAtm: boolean
}

// ── Backtest Types ─────────────────────────────────────────────────────────────

export interface BacktestResult {
  symbol: string
  strategy: string
  fromDate: string
  toDate: string
  totalReturn: number
  annualizedReturn: number
  maxDrawdown: number
  sharpeRatio: number
  sortinoRatio: number
  calmarRatio: number
  winRate: number
  profitFactor: number
  totalTrades: number
  avgWin: number
  avgLoss: number
  folds: BacktestFold[]
  equityCurve: { date: string; equity: number }[]
  monthlyReturns: { month: string; return: number }[]
}

export interface BacktestFold {
  fold: number
  inSampleReturn: number
  outOfSampleReturn: number
  trades: number
  winRate: number
}

// ── Portfolio Types ────────────────────────────────────────────────────────────

export interface Position {
  positionId: string
  symbol: string
  exchange: string
  type: 'EQUITY' | 'FUTURES' | 'OPTIONS' | 'COMMODITY'
  side: 'LONG' | 'SHORT'
  quantity: number
  avgPrice: number
  ltp: number
  unrealizedPnl: number
  realizedPnl: number
  pnlPct: number
  dayChange: number
  delta?: number
  gamma?: number
  theta?: number
  vega?: number
}

export interface PortfolioSummary {
  totalValue: number
  availableMargin: number
  usedMargin: number
  marginUtilizationPct: number
  dayPnl: number
  dayPnlPct: number
  totalPnl: number
  totalPnlPct: number
  netDelta: number
  netTheta: number
  netVega: number
  positions: Position[]
}

// ── App State ──────────────────────────────────────────────────────────────────

export interface AppConfig {
  apiUrl: string
  llmProvider: 'ollama' | 'openai' | 'groq'
  llmModel: string
  theme: 'dark' | 'light'
  refreshIntervalMs: number
  defaultSymbol: string
  watchlist: string[]
}
