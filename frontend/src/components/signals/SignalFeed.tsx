import { cn } from '@/lib/utils'
import { useAppStore } from '@/store/useAppStore'
import { TrendingUp, TrendingDown, Zap, Filter, X } from 'lucide-react'
import { useState } from 'react'
import type { TradingSignal } from '@/types'

// Demo signals — production comes from SSE feed
const DEMO_SIGNALS: TradingSignal[] = [
  {
    id: '1', symbol: 'NIFTY', strategyId: 'VWAP_MOMENTUM', agentId: 'signal-strategy',
    type: 'ENTRY', direction: 'LONG',
    entryPrice: 22_485, stopLoss: 22_380, target1: 22_590, target2: 22_695, target3: 22_800,
    quantity: 50, confidence: 0.82, timeframe: 'M15',
    rationale: 'VWAP breakout confirmed with 2.1x volume surge. RSI at 58, non-overbought. EMA50 below price. ADX=31 trending.',
    confirmingFactors: ['Above VWAP by 0.38%', 'Volume 2.1x average', 'RSI 58 non-overbought', 'EMA50 below price'],
    riskFactors: ['Near resistance 22,500', 'RBI meeting tomorrow'],
    generatedAt: new Date(Date.now() - 5 * 60_000).toISOString(),
    expiresAt:   new Date(Date.now() + 60 * 60_000).toISOString(),
    rrRatio: 2.1,
  },
  {
    id: '2', symbol: 'BANKNIFTY', strategyId: 'IRON_CONDOR', agentId: 'risk-derivatives',
    type: 'ENTRY', direction: 'SHORT',
    entryPrice: 48_000, stopLoss: 49_200, target1: 47_000, target2: 46_200,
    quantity: 15, confidence: 0.74, timeframe: 'H1',
    rationale: 'Iron Condor setup: IVR=68, DTE=28. Short 49500CE + 46500PE. Expected range 47000-49200.',
    confirmingFactors: ['IVR 68 (elevated)', 'DTE 28 (optimal)', 'PCR=1.18 neutral', 'Low VIX=13.8'],
    riskFactors: ['BankNifty earnings season', 'High gamma near strikes'],
    generatedAt: new Date(Date.now() - 12 * 60_000).toISOString(),
    expiresAt:   new Date(Date.now() + 2 * 60 * 60_000).toISOString(),
    rrRatio: 1.6,
  },
  {
    id: '3', symbol: 'GOLD', strategyId: 'SUPERTREND', agentId: 'signal-strategy',
    type: 'ENTRY', direction: 'LONG',
    entryPrice: 72_845, stopLoss: 72_200, target1: 73_500, target2: 74_100,
    quantity: 1, confidence: 0.78, timeframe: 'H1',
    rationale: 'Supertrend bullish crossover on H1. COMEX Gold +0.5%. DXY weakening. MCX alignment confirmed.',
    confirmingFactors: ['Supertrend H1 bullish flip', 'COMEX Gold +0.5%', 'DXY -0.3%', 'ATR expansion'],
    riskFactors: ['US CPI data tomorrow', 'USD/INR pair volatility'],
    generatedAt: new Date(Date.now() - 28 * 60_000).toISOString(),
    expiresAt:   new Date(Date.now() + 4 * 60 * 60_000).toISOString(),
    rrRatio: 1.9,
  },
]

function RRBadge({ rr }: { rr?: number }) {
  if (!rr) return null
  const color = rr >= 2 ? 'text-bull bg-bull/10 border-bull/20'
              : rr >= 1.5 ? 'text-warn bg-warn/10 border-warn/20'
              : 'text-bear bg-bear/10 border-bear/20'
  return (
    <span className={cn('text-[10px] font-mono font-bold px-1.5 py-0.5 rounded border', color)}>
      {rr.toFixed(1)}R
    </span>
  )
}

function ConfidenceMeter({ value }: { value: number }) {
  const pct  = Math.round(value * 100)
  const color = pct >= 75 ? 'bg-bull' : pct >= 55 ? 'bg-warn' : 'bg-bear'
  return (
    <div className="flex items-center gap-2">
      <div className="flex-1 h-1 bg-surface-500 rounded-full overflow-hidden">
        <div className={cn('h-full rounded-full transition-all', color)} style={{ width: `${pct}%` }} />
      </div>
      <span className="text-[10px] font-mono text-gray-400 w-7">{pct}%</span>
    </div>
  )
}

function SignalCard({ signal }: { signal: TradingSignal }) {
  const [expanded, setExpanded] = useState(false)
  const isLong = signal.direction === 'LONG'
  const ageMin = Math.round((Date.now() - new Date(signal.generatedAt).getTime()) / 60_000)

  return (
    <div
      className={cn(
        'bg-surface-300 border rounded-lg overflow-hidden transition-all cursor-pointer hover:shadow-lg',
        isLong ? 'border-bull/30 hover:border-bull/50' : 'border-bear/30 hover:border-bear/50'
      )}
      onClick={() => setExpanded((e) => !e)}
    >
      {/* Signal bar */}
      <div className={cn('h-0.5', isLong ? 'bg-gradient-to-r from-bull to-bull/30' : 'bg-gradient-to-r from-bear to-bear/30')} />

      <div className="p-3">
        {/* Header row */}
        <div className="flex items-start justify-between gap-2 mb-2">
          <div className="flex items-center gap-2">
            <div className={cn(
              'w-6 h-6 rounded flex items-center justify-center flex-shrink-0',
              isLong ? 'bg-bull/10' : 'bg-bear/10'
            )}>
              {isLong
                ? <TrendingUp  className="w-3.5 h-3.5 text-bull" />
                : <TrendingDown className="w-3.5 h-3.5 text-bear" />
              }
            </div>
            <div>
              <div className="flex items-center gap-1.5">
                <span className="text-sm font-bold text-white">{signal.symbol}</span>
                <span className={cn(
                  'text-[10px] font-bold px-1.5 py-0.5 rounded',
                  isLong ? 'bg-bull/10 text-bull' : 'bg-bear/10 text-bear'
                )}>
                  {signal.direction}
                </span>
                <span className="text-[10px] text-gray-500 px-1.5 py-0.5 bg-surface-400 rounded">
                  {signal.timeframe}
                </span>
              </div>
              <p className="text-[10px] text-gray-500 mt-0.5">{signal.strategyId.replace(/_/g, ' ')} · {ageMin}m ago</p>
            </div>
          </div>
          <div className="flex items-center gap-1.5 flex-shrink-0">
            <RRBadge rr={signal.rrRatio} />
          </div>
        </div>

        {/* Price levels */}
        <div className="grid grid-cols-4 gap-1.5 mb-2">
          {[
            { label: 'ENTRY',  val: signal.entryPrice, cls: 'text-white'  },
            { label: 'SL',     val: signal.stopLoss,   cls: 'text-bear'   },
            { label: 'TGT 1',  val: signal.target1,    cls: 'text-bull'   },
            { label: 'TGT 2',  val: signal.target2,    cls: 'text-bull/70' },
          ].map(({ label, val, cls }) => val && (
            <div key={label} className="bg-surface-400 rounded p-1.5 text-center">
              <p className="text-[9px] text-gray-500 mb-0.5">{label}</p>
              <p className={cn('text-[11px] font-mono font-bold', cls)}>
                {val.toLocaleString('en-IN')}
              </p>
            </div>
          ))}
        </div>

        {/* Confidence */}
        <ConfidenceMeter value={signal.confidence} />

        {/* Expanded details */}
        {expanded && (
          <div className="mt-3 pt-3 border-t border-surface-500 space-y-2 animate-fade-in">
            <p className="text-xs text-gray-300 leading-relaxed">{signal.rationale}</p>

            <div className="space-y-1">
              <p className="text-[10px] font-medium text-bull uppercase tracking-wide">Confirming</p>
              {signal.confirmingFactors.map((f, i) => (
                <p key={i} className="text-[10px] text-gray-400 flex items-center gap-1.5">
                  <span className="w-1 h-1 rounded-full bg-bull flex-shrink-0" />{f}
                </p>
              ))}
            </div>
            {signal.riskFactors.length > 0 && (
              <div className="space-y-1">
                <p className="text-[10px] font-medium text-bear uppercase tracking-wide">Risk Factors</p>
                {signal.riskFactors.map((f, i) => (
                  <p key={i} className="text-[10px] text-gray-400 flex items-center gap-1.5">
                    <span className="w-1 h-1 rounded-full bg-bear flex-shrink-0" />{f}
                  </p>
                ))}
              </div>
            )}

            <div className="flex gap-2 pt-1">
              <button className="flex-1 py-1.5 bg-bull/10 border border-bull/30 rounded text-xs text-bull hover:bg-bull/20 transition-colors font-medium">
                Take Signal
              </button>
              <button className="flex-1 py-1.5 bg-surface-400 border border-surface-500 rounded text-xs text-gray-300 hover:bg-surface-500 transition-colors">
                Add Alert
              </button>
            </div>
          </div>
        )}
      </div>
    </div>
  )
}

export function SignalFeed() {
  const { signals } = useAppStore()
  const allSignals = [...(signals.length ? signals : DEMO_SIGNALS)]
  const [filter, setFilter] = useState<'ALL' | 'LONG' | 'SHORT'>('ALL')

  const filtered = allSignals.filter(
    (s) => filter === 'ALL' || s.direction === filter
  )

  return (
    <div className="flex flex-col h-full">
      {/* Header */}
      <div className="flex items-center justify-between px-4 py-3 border-b border-surface-500">
        <div className="flex items-center gap-2">
          <Zap className="w-4 h-4 text-brand" />
          <h2 className="text-sm font-semibold text-white">Live Signal Feed</h2>
          <span className="px-1.5 py-0.5 text-[10px] rounded-full bg-brand/10 text-brand border border-brand/20">
            {allSignals.length} active
          </span>
        </div>
        <div className="flex gap-1">
          {(['ALL', 'LONG', 'SHORT'] as const).map((f) => (
            <button
              key={f}
              onClick={() => setFilter(f)}
              className={cn(
                'px-2.5 py-1 text-[10px] rounded border transition-colors font-medium',
                filter === f
                  ? f === 'ALL' ? 'border-brand bg-brand/10 text-brand'
                  : f === 'LONG' ? 'border-bull bg-bull/10 text-bull'
                  : 'border-bear bg-bear/10 text-bear'
                  : 'border-surface-500 text-gray-400 hover:border-brand/40'
              )}
            >
              {f}
            </button>
          ))}
        </div>
      </div>

      {/* Signal list */}
      <div className="flex-1 overflow-y-auto p-3 space-y-2">
        {filtered.length === 0
          ? <div className="text-center py-12 text-gray-500 text-sm">No signals matching filter</div>
          : filtered.map((sig) => <SignalCard key={sig.id} signal={sig} />)
        }
      </div>
    </div>
  )
}
