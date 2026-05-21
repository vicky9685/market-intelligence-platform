import { useState, useEffect, useRef } from 'react'
import { TrendingUp, TrendingDown, Zap, Clock, Target, Shield, BarChart2, Star, ChevronDown, ChevronUp, Activity } from 'lucide-react'

// ── Types ──────────────────────────────────────────────────────────────────────

interface HighROISignal {
  id: string
  symbol: string
  segment: 'NSE_FO' | 'MCX' | 'CURRENCY' | 'NSE_EQUITY'
  strategy: string
  direction: 'LONG' | 'SHORT' | 'NEUTRAL'
  entry: number
  sl: number
  t1: number
  t2: number
  t3?: number
  confidence: number   // 0-100
  roiTargetT1: number  // ROI % at T1
  roiTargetT2: number  // ROI % at T2
  confluenceScore: number
  trigger: string      // MCX_OPEN | NSE_OPEN | US_OPEN | EVENING
  timestamp: string
  reasoning: string
  factors: string[]
  isExpiry: boolean
  sessionTag: string
}

interface SessionAnalysis {
  trigger: string
  title: string
  analysis: string
  priority: 'CRITICAL' | 'HIGH' | 'NORMAL'
  timestamp: string
  signals: HighROISignal[]
}

// ── Mock/Simulated signal generator (replace with real API) ───────────────────

function mockSignals(): HighROISignal[] {
  return [
    {
      id: '1', symbol: 'BANKNIFTY', segment: 'NSE_FO', strategy: 'ORB Breakout',
      direction: 'LONG', entry: 51250, sl: 50900, t1: 51780, t2: 52350, t3: 53000,
      confidence: 82, roiTargetT1: 87, roiTargetT2: 145, confluenceScore: 82,
      trigger: 'NSE_OPEN', timestamp: '09:17 IST', isExpiry: true, sessionTag: '🔥 Golden Hour',
      reasoning: 'Gap-up open + FII buying + BankNifty above VWAP + options OI shift',
      factors: ['Gap-up 0.6%', 'Volume 2.3x avg', 'RSI 58 (momentum zone)', 'PCR 1.3 (put support)', 'US futures positive'],
    },
    {
      id: '2', symbol: 'MCX GOLD', segment: 'MCX', strategy: 'COMEX Correlation',
      direction: 'LONG', entry: 72400, sl: 71980, t1: 73020, t2: 73800,
      confidence: 76, roiTargetT1: 74, roiTargetT2: 133, confluenceScore: 76,
      trigger: 'MCX_OPEN', timestamp: '09:03 IST', isExpiry: false, sessionTag: '🟡 MCX Open',
      reasoning: 'COMEX +0.8% overnight + DXY weak + safe-haven demand + INR stable',
      factors: ['COMEX +0.8%', 'DXY 99.8 (weak USD)', 'Asia session bullish', 'VWAP breakout', 'MCX premium normal'],
    },
    {
      id: '3', symbol: 'CRUDEOIL', segment: 'MCX', strategy: 'EIA Pre-position',
      direction: 'SHORT', entry: 6820, sl: 6940, t1: 6650, t2: 6450,
      confidence: 68, roiTargetT1: 71, roiTargetT2: 156, confluenceScore: 68,
      trigger: 'MCX_EVENING', timestamp: '19:35 IST', isExpiry: false, sessionTag: '🛢️ EIA Play',
      reasoning: 'API showed +4Mbbl build, EIA consensus also build, Brent breaking support',
      factors: ['API build +4Mbbl', 'Brent -1.2%', 'WTI below 200MA', 'DXY strengthening', 'Demand outlook weak'],
    },
    {
      id: '4', symbol: 'NIFTY IT', segment: 'NSE_FO', strategy: 'US Correlation',
      direction: 'LONG', entry: 38200, sl: 37500, t1: 39100, t2: 40000,
      confidence: 73, roiTargetT1: 64, roiTargetT2: 129, confluenceScore: 73,
      trigger: 'US_OPEN', timestamp: '19:45 IST', isExpiry: false, sessionTag: '🇺🇸 US Open',
      reasoning: 'NASDAQ +1.2% at open, tech sector strong, INFY/TCS ADR up overnight',
      factors: ['NASDAQ +1.2%', 'Tech ETF (XLK) strong', 'INFY ADR +1.5%', 'DXY flat', 'IT PE cheap'],
    },
    {
      id: '5', symbol: 'USDINR', segment: 'CURRENCY', strategy: 'DXY Breakout',
      direction: 'LONG', entry: 84.25, sl: 84.05, t1: 84.65, t2: 85.10,
      confidence: 71, roiTargetT1: 100, roiTargetT2: 213, confluenceScore: 71,
      trigger: 'US_OPEN', timestamp: '20:00 IST', isExpiry: false, sessionTag: '🇺🇸 US Open',
      reasoning: 'DXY breaking above 100.5 resistance, US yields rising, RBI not intervening',
      factors: ['DXY above 100.5', 'US 10Y +8bps', 'FII selling', 'No RBI action visible', 'EM outflows'],
    },
  ]
}

// ── Main Panel ─────────────────────────────────────────────────────────────────

interface OpeningSignalsPanelProps {
  externalAnalysis?: { trigger: string; analysis: string }
}

export default function OpeningSignalsPanel({ externalAnalysis }: OpeningSignalsPanelProps) {
  const [signals, setSignals]           = useState<HighROISignal[]>(mockSignals())
  const [activeSession, setActiveSession] = useState<SessionAnalysis | null>(null)
  const [filterTrigger, setFilterTrigger] = useState<string>('ALL')
  const [filterDir, setFilterDir]       = useState<string>('ALL')
  const [minConfidence, setMinConfidence] = useState(60)
  const [expanded, setExpanded]         = useState<string | null>(null)
  const streamRef = useRef<EventSource | null>(null)

  // Wire in external analysis from MarketTimingBar
  useEffect(() => {
    if (externalAnalysis) {
      setActiveSession({
        trigger: externalAnalysis.trigger,
        title: externalAnalysis.trigger,
        analysis: externalAnalysis.analysis,
        priority: 'HIGH',
        timestamp: new Date().toLocaleTimeString(),
        signals: [],
      })
    }
  }, [externalAnalysis])

  const filtered = signals
    .filter(s => filterTrigger === 'ALL' || s.trigger === filterTrigger)
    .filter(s => filterDir === 'ALL' || s.direction === filterDir)
    .filter(s => s.confidence >= minConfidence)
    .sort((a, b) => b.confidence - a.confidence)

  const triggers = ['ALL', 'MCX_OPEN', 'NSE_OPEN', 'MCX_EVENING', 'US_OPEN']

  return (
    <div className="h-full flex flex-col bg-surface-100">
      {/* Header */}
      <div className="px-4 py-3 border-b border-surface-300 flex items-center justify-between">
        <div className="flex items-center gap-2">
          <Zap className="w-4 h-4 text-brand" />
          <h2 className="text-sm font-semibold text-surface-900">High-ROI Signals</h2>
          <span className="text-xs px-1.5 py-0.5 rounded bg-brand/20 text-brand font-mono">90%+ Target</span>
        </div>
        <div className="flex items-center gap-2">
          <span className="text-xs text-surface-500">{filtered.length} signals</span>
          <span className={`w-2 h-2 rounded-full animate-pulse-fast bg-bull`} />
        </div>
      </div>

      {/* Active session analysis */}
      {activeSession && (
        <div className="mx-3 mt-3 p-3 rounded-lg bg-brand/10 border border-brand/30">
          <div className="flex items-center gap-2 mb-2">
            <Activity className="w-3.5 h-3.5 text-brand animate-pulse" />
            <span className="text-xs font-semibold text-brand">{activeSession.trigger.replace('_', ' ')} TRIGGER FIRED</span>
            <span className="text-xs text-surface-500 ml-auto">{activeSession.timestamp}</span>
          </div>
          <p className="text-xs text-surface-400 line-clamp-3">{activeSession.analysis.slice(0, 280)}…</p>
          <button className="text-xs text-brand mt-1 hover:underline">View full analysis →</button>
        </div>
      )}

      {/* Filters */}
      <div className="px-3 py-2 border-b border-surface-300 flex flex-wrap gap-2 items-center">
        {/* Trigger filter */}
        <div className="flex gap-1">
          {triggers.map(t => (
            <button
              key={t}
              onClick={() => setFilterTrigger(t)}
              className={`text-xs px-2 py-0.5 rounded transition-all ${
                filterTrigger === t
                  ? 'bg-brand text-white'
                  : 'bg-surface-300 text-surface-500 hover:text-surface-300'
              }`}
            >
              {t === 'ALL' ? 'All' : t.replace('_', ' ')}
            </button>
          ))}
        </div>

        <div className="flex gap-1 ml-2">
          {['ALL','LONG','SHORT'].map(d => (
            <button key={d} onClick={() => setFilterDir(d)}
              className={`text-xs px-2 py-0.5 rounded ${filterDir===d ? (d==='LONG'?'bg-bull text-white':d==='SHORT'?'bg-bear text-white':'bg-brand text-white') : 'bg-surface-300 text-surface-500'}`}>
              {d}
            </button>
          ))}
        </div>

        <div className="flex items-center gap-1 ml-auto">
          <span className="text-xs text-surface-500">Min confidence:</span>
          <input type="range" min={50} max={90} value={minConfidence}
            onChange={e => setMinConfidence(+e.target.value)}
            className="w-16 accent-brand" />
          <span className="text-xs font-mono text-brand w-8">{minConfidence}%</span>
        </div>
      </div>

      {/* Signal cards */}
      <div className="flex-1 overflow-y-auto px-3 py-2 space-y-2">
        {filtered.length === 0 && (
          <div className="text-center py-8 text-surface-500 text-sm">
            No signals matching filters
          </div>
        )}

        {filtered.map(signal => (
          <SignalCard
            key={signal.id}
            signal={signal}
            isExpanded={expanded === signal.id}
            onToggle={() => setExpanded(expanded === signal.id ? null : signal.id)}
          />
        ))}
      </div>

      {/* ROI Target Summary */}
      <div className="px-3 py-2 border-t border-surface-300 grid grid-cols-3 gap-2">
        {[
          { label: 'Avg Confidence', value: filtered.length > 0 ? Math.round(filtered.reduce((a,s)=>a+s.confidence,0)/filtered.length) + '%' : '—', color: 'text-brand' },
          { label: 'Best ROI (T2)', value: filtered.length > 0 ? Math.max(...filtered.map(s=>s.roiTargetT2)) + '%' : '—', color: 'text-bull' },
          { label: 'Active Triggers', value: new Set(filtered.map(s=>s.trigger)).size.toString(), color: 'text-gold' },
        ].map(stat => (
          <div key={stat.label} className="text-center p-1.5 rounded bg-surface-200">
            <div className={`text-sm font-semibold ${stat.color}`}>{stat.value}</div>
            <div className="text-xs text-surface-500 mt-0.5">{stat.label}</div>
          </div>
        ))}
      </div>
    </div>
  )
}

// ── Signal Card Component ──────────────────────────────────────────────────────

function SignalCard({ signal, isExpanded, onToggle }: {
  signal: HighROISignal
  isExpanded: boolean
  onToggle: () => void
}) {
  const isLong  = signal.direction === 'LONG'
  const isShort = signal.direction === 'SHORT'

  const qualityColor = signal.confidence >= 80 ? 'border-brand/60 bg-brand/5'
                     : signal.confidence >= 70 ? 'border-bull/40 bg-bull/5'
                     : 'border-surface-400/30'

  const segmentLabel: Record<string, string> = {
    NSE_FO: 'F&O', MCX: 'MCX', CURRENCY: 'FX', NSE_EQUITY: 'EQ'
  }

  return (
    <div className={`rounded-lg border ${qualityColor} transition-all`}>
      {/* Card header */}
      <div className="p-3 cursor-pointer" onClick={onToggle}>
        <div className="flex items-start justify-between gap-2">
          <div className="flex items-center gap-2 flex-wrap">
            {/* Direction badge */}
            <span className={`text-xs font-bold px-1.5 py-0.5 rounded ${
              isLong ? 'bg-bull/20 text-bull' : isShort ? 'bg-bear/20 text-bear' : 'bg-surface-400/20 text-surface-400'
            }`}>
              {isLong ? '▲ LONG' : isShort ? '▼ SHORT' : '─ NEUTRAL'}
            </span>

            {/* Symbol */}
            <span className="text-sm font-bold text-surface-900">{signal.symbol}</span>

            {/* Segment tag */}
            <span className="text-xs px-1.5 py-0.5 rounded bg-surface-300 text-surface-500">
              {segmentLabel[signal.segment]}
            </span>

            {/* Session tag */}
            <span className="text-xs text-surface-500">{signal.sessionTag}</span>

            {signal.isExpiry && (
              <span className="text-xs px-1.5 py-0.5 rounded bg-gold/20 text-gold border border-gold/30">
                EXPIRY
              </span>
            )}
          </div>

          {/* Confidence */}
          <div className="flex items-center gap-2 shrink-0">
            <div className="text-right">
              <div className={`text-base font-bold ${
                signal.confidence >= 80 ? 'text-brand' : signal.confidence >= 70 ? 'text-bull' : 'text-surface-400'
              }`}>{signal.confidence}%</div>
              <div className="text-xs text-surface-500">confidence</div>
            </div>
            {isExpanded ? <ChevronUp className="w-3.5 h-3.5 text-surface-500" /> : <ChevronDown className="w-3.5 h-3.5 text-surface-500" />}
          </div>
        </div>

        {/* Quick stats row */}
        <div className="mt-2 flex items-center gap-3 text-xs text-surface-500">
          <span className="font-mono">{signal.timestamp}</span>
          <span>·</span>
          <span>{signal.strategy}</span>
          <span>·</span>
          <span className="text-bull font-semibold">T2: +{signal.roiTargetT2}% ROI</span>
        </div>

        {/* Price levels compact */}
        <div className="mt-2 grid grid-cols-4 gap-1">
          {[
            { label: 'Entry', value: signal.entry, color: 'text-surface-300' },
            { label: 'SL',    value: signal.sl,    color: 'text-bear' },
            { label: 'T1',    value: signal.t1,    color: 'text-bull' },
            { label: 'T2',    value: signal.t2,    color: 'text-brand' },
          ].map(p => (
            <div key={p.label} className="text-center p-1 rounded bg-surface-200">
              <div className={`text-xs font-mono font-medium ${p.color}`}>
                {p.value.toLocaleString('en-IN', { maximumFractionDigits: 2 })}
              </div>
              <div className="text-xs text-surface-600">{p.label}</div>
            </div>
          ))}
        </div>
      </div>

      {/* Expanded detail */}
      {isExpanded && (
        <div className="px-3 pb-3 border-t border-surface-300/50 pt-2 space-y-3">
          {/* Reasoning */}
          <div>
            <div className="text-xs font-semibold text-surface-500 mb-1">ANALYSIS</div>
            <p className="text-xs text-surface-400 leading-relaxed">{signal.reasoning}</p>
          </div>

          {/* Confluence factors */}
          <div>
            <div className="text-xs font-semibold text-surface-500 mb-1">CONFLUENCE FACTORS ({signal.factors.length}/5)</div>
            <div className="flex flex-wrap gap-1">
              {signal.factors.map((f, i) => (
                <span key={i} className="text-xs px-2 py-0.5 rounded-full bg-brand/10 text-brand border border-brand/20">
                  ✓ {f}
                </span>
              ))}
            </div>
          </div>

          {/* ROI targets */}
          <div>
            <div className="text-xs font-semibold text-surface-500 mb-1">ROI TARGETS (options)</div>
            <div className="grid grid-cols-3 gap-2">
              {[
                { label: 'T1 (1.5R)', roi: signal.roiTargetT1, color: 'text-bull' },
                { label: 'T2 (3.0R)', roi: signal.roiTargetT2, color: 'text-brand' },
                { label: 'T3 (5.0R)', roi: (signal.t3 ? Math.round(signal.roiTargetT2 * 1.67) : null), color: 'text-gold' },
              ].filter(t => t.roi !== null).map(t => (
                <div key={t.label} className="text-center p-1.5 rounded bg-surface-200">
                  <div className={`text-sm font-bold ${t.color}`}>+{t.roi}%</div>
                  <div className="text-xs text-surface-600">{t.label}</div>
                </div>
              ))}
            </div>
          </div>

          {/* Trade buttons */}
          <div className="flex gap-2 pt-1">
            <button className={`flex-1 text-xs py-1.5 rounded font-medium ${
              isLong ? 'bg-bull/20 text-bull border border-bull/40 hover:bg-bull/30' : 'bg-bear/20 text-bear border border-bear/40 hover:bg-bear/30'
            }`}>
              {isLong ? '▲ Take Long' : '▼ Take Short'}
            </button>
            <button className="flex-1 text-xs py-1.5 rounded font-medium bg-surface-300 text-surface-400 hover:bg-surface-400 border border-surface-400/30">
              Set Alert
            </button>
            <button className="text-xs py-1.5 px-2 rounded font-medium bg-surface-300 text-surface-400 hover:bg-surface-400 border border-surface-400/30">
              <Target className="w-3 h-3" />
            </button>
          </div>
        </div>
      )}
    </div>
  )
}
