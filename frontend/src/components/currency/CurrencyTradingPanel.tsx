import { useState, useCallback, useEffect } from 'react'
import {
  TrendingUp, TrendingDown, Minus, RefreshCw, AlertTriangle,
  ChevronDown, ChevronUp, DollarSign, Activity, Target, Zap, Info
} from 'lucide-react'
import {
  BarChart, Bar, XAxis, YAxis, Tooltip, Cell, ResponsiveContainer,
  RadarChart, PolarGrid, PolarAngleAxis, Radar
} from 'recharts'

// ── API base ───────────────────────────────────────────────────────────────────

const API = (import.meta as any).env?.VITE_API_URL ?? 'http://localhost:8080'

// ── Types ──────────────────────────────────────────────────────────────────────

interface CurrencyPick {
  pair: string
  direction: string
  instrument: string
  grade: string
  entry: number
  stopLoss: number
  target1: number
  target2: number
  confidencePct: number
  roiT1: string
  roiT2: string
  rationale: string
  trigger: string
  strategyId: string
}

interface EvaluationResult {
  strategyName: string
  pair: string
  adjustedWinRatePct: number
  baseWinRatePct: number
  expectancyPerTrade: number
  annualConfidencePct: number
  grade: string
  signal: string
  p50ROI: number
  p95ROI: number
  tradesPerYear: number
}

interface PicksResponse {
  picks: CurrencyPick[]
  pickCount: number
  overallBias: string
  marketCondition: string
  tradingRecommended: boolean
  noTradeReason: string
  dxyChangePct: number
  usdInrSpot: number
  todayEvents: string
  timestamp: string
}

interface PortfolioResult {
  portfolioConfidencePct: number
  profitabilityPct: number
  blowupRiskPct: number
  p50: number
  p95: number
}

// ── Event options ──────────────────────────────────────────────────────────────

const EVENT_OPTIONS = [
  { value: '',      label: 'No major event' },
  { value: 'NFP',   label: 'US NFP' },
  { value: 'FOMC',  label: 'FOMC Meeting' },
  { value: 'CPI',   label: 'US CPI' },
  { value: 'ECB',   label: 'ECB Meeting' },
  { value: 'BOE',   label: 'BoE Meeting' },
  { value: 'BOJ',   label: 'BoJ Meeting' },
  { value: 'RBI',   label: 'RBI Policy' },
]

// ── Helpers ────────────────────────────────────────────────────────────────────

function gradeColor(grade: string) {
  return grade === 'A+' ? 'text-green-400'
       : grade === 'A'  ? 'text-indigo-400'
       : grade === 'B+' ? 'text-yellow-400'
       : grade === 'B'  ? 'text-yellow-500'
       : grade === 'C'  ? 'text-orange-400'
       : 'text-red-400'
}

function gradeBg(grade: string) {
  return grade === 'A+' ? 'bg-green-500/15 border-green-500/40'
       : grade === 'A'  ? 'bg-indigo-500/15 border-indigo-500/40'
       : grade === 'B+' ? 'bg-yellow-500/15 border-yellow-500/40'
       : grade === 'B'  ? 'bg-yellow-500/10 border-yellow-500/30'
       : grade === 'C'  ? 'bg-orange-500/10 border-orange-500/30'
       : 'bg-red-500/10 border-red-500/30'
}

// ── Sub-components ─────────────────────────────────────────────────────────────

function ConfidenceMeter({ value, label, size = 'md' }: { value: number; label: string; size?: 'sm'|'md'|'lg' }) {
  const color = value >= 60 ? '#22c55e' : value >= 45 ? '#6366f1' : value >= 30 ? '#f59e0b' : '#ef4444'
  const r = size === 'lg' ? 52 : size === 'md' ? 38 : 28
  const circumference = 2 * Math.PI * r
  const dim = (r + 8) * 2
  const dash = (value / 100) * circumference

  return (
    <div className="flex flex-col items-center gap-1">
      <svg width={dim} height={dim} viewBox={`0 0 ${dim} ${dim}`}>
        <circle cx={r+8} cy={r+8} r={r} fill="none" stroke="#2a2a3a" strokeWidth={6} />
        <circle cx={r+8} cy={r+8} r={r} fill="none" stroke={color} strokeWidth={6}
          strokeDasharray={`${dash} ${circumference}`}
          strokeLinecap="round"
          transform={`rotate(-90 ${r+8} ${r+8})`}
          style={{ transition: 'stroke-dasharray 0.8s ease' }}
        />
        <text x={r+8} y={r+8} textAnchor="middle" dominantBaseline="middle"
          fill={color} fontSize={size === 'lg' ? 18 : size === 'md' ? 13 : 10}
          fontWeight="bold" fontFamily="monospace">
          {value.toFixed(0)}%
        </text>
      </svg>
      <span className="text-xs text-gray-400 text-center leading-tight max-w-[80px]">{label}</span>
    </div>
  )
}

function GradeBadge({ grade }: { grade: string }) {
  return (
    <span className={`text-xs font-bold px-1.5 py-0.5 rounded border ${gradeBg(grade)} ${gradeColor(grade)}`}>
      {grade}
    </span>
  )
}

function DirectionBadge({ direction }: { direction: string }) {
  const isBull = direction.startsWith('LONG') || direction.startsWith('BUY') || direction === 'BULLISH'
  const isBear = direction.startsWith('SHORT') || direction.startsWith('SELL') || direction === 'BEARISH'
  return (
    <span className={`inline-flex items-center gap-1 text-xs font-semibold px-2 py-0.5 rounded ${
      isBull ? 'bg-green-500/15 text-green-400' :
      isBear ? 'bg-red-500/15 text-red-400' :
      'bg-gray-500/15 text-gray-400'
    }`}>
      {isBull ? <TrendingUp className="w-3 h-3" /> : isBear ? <TrendingDown className="w-3 h-3" /> : <Minus className="w-3 h-3" />}
      {direction}
    </span>
  )
}

// ── Pair bias card ─────────────────────────────────────────────────────────────

const PAIR_META: Record<string, { symbol: string; desc: string; sensitivity: string }> = {
  USDINR: { symbol: '₹/$',  desc: 'US Dollar / INR', sensitivity: 'DIRECT' },
  EURINR: { symbol: '₹/€',  desc: 'Euro / INR',      sensitivity: 'INVERSE' },
  GBPINR: { symbol: '₹/£',  desc: 'Pound / INR',     sensitivity: 'INVERSE' },
  JPYINR: { symbol: '₹/¥',  desc: 'Yen / INR',       sensitivity: 'COMPLEX' },
}

function computePairBias(pair: string, dxyChangePct: number): 'BULLISH' | 'BEARISH' | 'NEUTRAL' {
  const sensitivity = PAIR_META[pair]?.sensitivity ?? 'DIRECT'
  const dxyUp   = dxyChangePct > 0.3
  const dxyDown = dxyChangePct < -0.3
  if (sensitivity === 'DIRECT')  return dxyUp ? 'BULLISH' : dxyDown ? 'BEARISH' : 'NEUTRAL'
  if (sensitivity === 'INVERSE') return dxyUp ? 'BEARISH' : dxyDown ? 'BULLISH' : 'NEUTRAL'
  // COMPLEX (JPYINR)
  return dxyUp ? 'BEARISH' : dxyDown ? 'BULLISH' : 'NEUTRAL'
}

function PairBiasCard({ pair, dxyChangePct }: { pair: string; dxyChangePct: number }) {
  const meta = PAIR_META[pair]
  const bias = computePairBias(pair, dxyChangePct)
  return (
    <div className={`rounded-lg border p-3 flex flex-col gap-1.5 ${
      bias === 'BULLISH' ? 'border-green-500/30 bg-green-500/5' :
      bias === 'BEARISH' ? 'border-red-500/30 bg-red-500/5' :
      'border-gray-600/30 bg-gray-800/30'
    }`}>
      <div className="flex items-center justify-between">
        <span className="text-xs font-bold text-white">{pair}</span>
        <span className="text-xs text-gray-400">{meta?.symbol}</span>
      </div>
      <div className="flex items-center gap-1.5">
        {bias === 'BULLISH' && <TrendingUp className="w-4 h-4 text-green-400" />}
        {bias === 'BEARISH' && <TrendingDown className="w-4 h-4 text-red-400" />}
        {bias === 'NEUTRAL' && <Minus className="w-4 h-4 text-gray-400" />}
        <span className={`text-xs font-semibold ${
          bias === 'BULLISH' ? 'text-green-400' :
          bias === 'BEARISH' ? 'text-red-400' : 'text-gray-400'
        }`}>{bias}</span>
      </div>
      <p className="text-[10px] text-gray-500">
        {meta?.sensitivity === 'DIRECT'  && 'DXY direct correlation'}
        {meta?.sensitivity === 'INVERSE' && 'DXY inverse correlation'}
        {meta?.sensitivity === 'COMPLEX' && 'Safe-haven dynamics'}
      </p>
    </div>
  )
}

// ── Pick card ──────────────────────────────────────────────────────────────────

function PickCard({ pick, rank }: { pick: CurrencyPick; rank: number }) {
  const [open, setOpen] = useState(false)

  return (
    <div className={`rounded-lg border transition-all ${gradeBg(pick.grade)}`}>
      <button className="w-full p-3 text-left" onClick={() => setOpen(!open)}>
        <div className="flex items-start gap-3">
          {/* Rank */}
          <div className="w-6 h-6 rounded-full bg-indigo-500/20 flex items-center justify-center flex-shrink-0 mt-0.5">
            <span className="text-xs font-bold text-indigo-400">{rank}</span>
          </div>

          <div className="flex-1 min-w-0">
            <div className="flex items-center gap-2 flex-wrap">
              <span className="text-sm font-bold text-white">{pick.pair}</span>
              <GradeBadge grade={pick.grade} />
              <DirectionBadge direction={pick.direction} />
              <span className="text-xs text-gray-400 font-mono">{pick.instrument}</span>
            </div>
            <div className="flex items-center gap-3 mt-1 flex-wrap">
              <span className="text-xs text-gray-400">T1: <span className="text-green-400 font-medium">{pick.roiT1}</span></span>
              <span className="text-xs text-gray-400">T2: <span className="text-green-400 font-medium">{pick.roiT2}</span></span>
              <span className="text-xs text-gray-400">Conf: <span className="text-indigo-400 font-medium">{pick.confidencePct.toFixed(0)}%</span></span>
            </div>
          </div>

          <div className="flex items-center gap-1 text-gray-500">
            {open ? <ChevronUp className="w-4 h-4" /> : <ChevronDown className="w-4 h-4" />}
          </div>
        </div>
      </button>

      {open && (
        <div className="px-3 pb-3 border-t border-white/5 pt-3 space-y-3">
          {/* Levels */}
          <div className="grid grid-cols-3 gap-2">
            {[
              { label: 'Entry', value: pick.entry },
              { label: 'Stop Loss', value: pick.stopLoss },
              { label: 'Target 1', value: pick.target1 },
            ].map(({ label, value }) => (
              <div key={label} className="rounded bg-gray-800/50 px-2 py-1.5 text-center">
                <p className="text-[10px] text-gray-500">{label}</p>
                <p className="text-xs font-bold text-white font-mono">{value.toFixed(4)}</p>
              </div>
            ))}
          </div>

          {/* Trigger + rationale */}
          <div className="space-y-1.5">
            <div className="flex items-start gap-2">
              <Zap className="w-3 h-3 text-yellow-400 flex-shrink-0 mt-0.5" />
              <p className="text-xs text-yellow-300">{pick.trigger}</p>
            </div>
            <div className="flex items-start gap-2">
              <Info className="w-3 h-3 text-gray-400 flex-shrink-0 mt-0.5" />
              <p className="text-xs text-gray-300">{pick.rationale}</p>
            </div>
          </div>

          <p className="text-[10px] text-gray-500">Strategy: {pick.strategyId}</p>
        </div>
      )}
    </div>
  )
}

// ── Strategy row ───────────────────────────────────────────────────────────────

function StrategyRow({ result, rank }: { result: EvaluationResult; rank: number }) {
  const confColor = result.annualConfidencePct >= 55 ? 'text-green-400'
                  : result.annualConfidencePct >= 40 ? 'text-indigo-400'
                  : result.annualConfidencePct >= 25 ? 'text-yellow-400'
                  : 'text-red-400'
  const expColor  = result.expectancyPerTrade > 20 ? 'text-green-400'
                  : result.expectancyPerTrade > 10 ? 'text-indigo-400'
                  : result.expectancyPerTrade > 0  ? 'text-yellow-400'
                  : 'text-red-400'

  return (
    <tr className="border-t border-gray-800/50 hover:bg-gray-800/20 transition-colors">
      <td className="py-2 px-3 text-xs text-gray-500 font-mono">{rank}</td>
      <td className="py-2 px-3">
        <p className="text-xs font-medium text-white leading-tight">{result.strategyName}</p>
        <p className="text-[10px] text-gray-500">{result.pair}</p>
      </td>
      <td className="py-2 px-3 text-center"><GradeBadge grade={result.grade} /></td>
      <td className={`py-2 px-3 text-xs font-mono text-right ${confColor}`}>
        {result.annualConfidencePct.toFixed(1)}%
      </td>
      <td className={`py-2 px-3 text-xs font-mono text-right ${expColor}`}>
        {result.expectancyPerTrade > 0 ? '+' : ''}{result.expectancyPerTrade.toFixed(1)}%
      </td>
      <td className="py-2 px-3 text-xs text-gray-400 text-right font-mono">
        {result.tradesPerYear}/yr
      </td>
      <td className="py-2 px-3 text-xs text-gray-400 text-right">
        <span className={result.signal === 'STRONG_BUY' || result.signal === 'BUY'
          ? 'text-green-400' : result.signal === 'SELL' || result.signal === 'STRONG_SELL'
          ? 'text-red-400' : 'text-gray-400'}>{result.signal}</span>
      </td>
    </tr>
  )
}

// ── Market inputs section ──────────────────────────────────────────────────────

interface MarketInputs {
  confluence:    number
  dxyChangePct:  number
  vix:           number
  regime:        string
  usdInrSpot:    number
  todayEvents:   string
}

function InputSlider({
  label, value, onChange, min, max, step, format, color
}: {
  label: string; value: number; onChange: (v: number) => void
  min: number; max: number; step: number; format: (v: number) => string; color: string
}) {
  return (
    <div className="space-y-1">
      <div className="flex justify-between items-center">
        <label className="text-xs text-gray-400">{label}</label>
        <span className={`text-xs font-mono font-bold ${color}`}>{format(value)}</span>
      </div>
      <input
        type="range" min={min} max={max} step={step} value={value}
        onChange={e => onChange(parseFloat(e.target.value))}
        className="w-full h-1.5 rounded-full appearance-none bg-gray-700 cursor-pointer accent-indigo-500"
      />
    </div>
  )
}

// ── Main component ─────────────────────────────────────────────────────────────

export function CurrencyTradingPanel() {
  const [inputs, setInputs] = useState<MarketInputs>({
    confluence:   70,
    dxyChangePct: 0,
    vix:          15,
    regime:       'TRENDING',
    usdInrSpot:   84.0,
    todayEvents:  '',
  })

  const [picksData, setPicksData]       = useState<PicksResponse | null>(null)
  const [strategies, setStrategies]     = useState<EvaluationResult[]>([])
  const [portfolio, setPortfolio]       = useState<PortfolioResult | null>(null)
  const [loading, setLoading]           = useState(false)
  const [error, setError]               = useState<string | null>(null)
  const [lastFetched, setLastFetched]   = useState<string | null>(null)
  const [showAllStrategies, setShowAll] = useState(false)

  const fetchAll = useCallback(async () => {
    setLoading(true)
    setError(null)

    const q = new URLSearchParams({
      confluence:   String(inputs.confluence),
      dxyChangePct: String(inputs.dxyChangePct),
      vix:          String(inputs.vix),
      regime:       inputs.regime,
      usdInrSpot:   String(inputs.usdInrSpot),
      todayEvents:  inputs.todayEvents,
    })

    try {
      const [picksRes, stratRes, portRes] = await Promise.all([
        fetch(`${API}/api/v1/currency/picks?${q}`),
        fetch(`${API}/api/v1/currency/strategies?${q}`),
        fetch(`${API}/api/v1/currency/portfolio?${q}`),
      ])

      if (!picksRes.ok || !stratRes.ok || !portRes.ok)
        throw new Error('One or more API calls failed')

      const [pd, sd, portD] = await Promise.all([
        picksRes.json(), stratRes.json(), portRes.json()
      ])

      setPicksData(pd)
      setStrategies(sd)
      setPortfolio(portD)
      setLastFetched(new Date().toLocaleTimeString('en-IN', { timeZone: 'Asia/Kolkata' }))
    } catch (e: any) {
      setError(e?.message ?? 'Failed to fetch currency data')
    } finally {
      setLoading(false)
    }
  }, [inputs])

  useEffect(() => { fetchAll() }, [])  // fetch on mount with defaults

  const setInput = <K extends keyof MarketInputs>(key: K, val: MarketInputs[K]) =>
    setInputs(prev => ({ ...prev, [key]: val }))

  // Chart data for strategy confidence
  const chartData = strategies.slice(0, 10).map(s => ({
    name: s.strategyName.split(' ').slice(0, 2).join(' '),
    conf: parseFloat(s.annualConfidencePct.toFixed(1)),
    grade: s.grade,
  }))

  const dxyStrong = Math.abs(inputs.dxyChangePct) >= 0.5
  const dxyColor  = inputs.dxyChangePct > 0 ? 'text-green-400' : inputs.dxyChangePct < 0 ? 'text-red-400' : 'text-gray-400'

  return (
    <div className="flex flex-col gap-4 p-4 overflow-y-auto h-full">

      {/* ── Header ─────────────────────────────────────────────────────────── */}
      <div className="flex items-center justify-between">
        <div>
          <h1 className="text-lg font-bold text-white flex items-center gap-2">
            <DollarSign className="w-5 h-5 text-indigo-400" />
            NSE Currency Derivatives
          </h1>
          <p className="text-xs text-gray-400 mt-0.5">
            90% ROI signal picker · 4 INR pairs · 13 strategies · Monte Carlo evaluated
          </p>
        </div>
        <div className="flex items-center gap-2">
          {lastFetched && (
            <span className="text-xs text-gray-500">Updated {lastFetched} IST</span>
          )}
          <button
            onClick={fetchAll}
            disabled={loading}
            className="flex items-center gap-1.5 px-3 py-1.5 rounded-lg bg-indigo-500/20 text-indigo-400 text-xs font-medium hover:bg-indigo-500/30 transition-colors disabled:opacity-50"
          >
            <RefreshCw className={`w-3.5 h-3.5 ${loading ? 'animate-spin' : ''}`} />
            {loading ? 'Fetching…' : 'Refresh Picks'}
          </button>
        </div>
      </div>

      {/* ── Error banner ────────────────────────────────────────────────────── */}
      {error && (
        <div className="flex items-center gap-2 rounded-lg bg-red-500/10 border border-red-500/30 px-4 py-2.5">
          <AlertTriangle className="w-4 h-4 text-red-400 flex-shrink-0" />
          <p className="text-xs text-red-300">{error} — using default parameters for display</p>
        </div>
      )}

      {/* ── Main grid ───────────────────────────────────────────────────────── */}
      <div className="grid grid-cols-1 xl:grid-cols-[340px_1fr] gap-4">

        {/* LEFT: Market inputs + pair bias ─────────────────────────────────── */}
        <div className="space-y-4">

          {/* Market inputs card */}
          <div className="rounded-xl border border-gray-700/50 bg-gray-900/50 p-4 space-y-4">
            <h2 className="text-sm font-semibold text-white flex items-center gap-2">
              <Activity className="w-4 h-4 text-indigo-400" />
              Market Inputs
            </h2>

            <InputSlider
              label="DXY Change %" value={inputs.dxyChangePct}
              onChange={v => setInput('dxyChangePct', v)}
              min={-2} max={2} step={0.05}
              format={v => `${v >= 0 ? '+' : ''}${v.toFixed(2)}%`}
              color={inputs.dxyChangePct > 0 ? 'text-green-400' : inputs.dxyChangePct < 0 ? 'text-red-400' : 'text-gray-400'}
            />
            <InputSlider
              label="USD/INR Spot" value={inputs.usdInrSpot}
              onChange={v => setInput('usdInrSpot', v)}
              min={80} max={90} step={0.05}
              format={v => `₹${v.toFixed(2)}`}
              color="text-yellow-400"
            />
            <InputSlider
              label="VIX" value={inputs.vix}
              onChange={v => setInput('vix', v)}
              min={10} max={40} step={0.5}
              format={v => v.toFixed(1)}
              color={inputs.vix > 25 ? 'text-red-400' : inputs.vix > 18 ? 'text-yellow-400' : 'text-green-400'}
            />
            <InputSlider
              label="Confluence Score" value={inputs.confluence}
              onChange={v => setInput('confluence', v)}
              min={0} max={100} step={1}
              format={v => `${v}/100`}
              color={inputs.confluence >= 70 ? 'text-green-400' : inputs.confluence >= 50 ? 'text-yellow-400' : 'text-red-400'}
            />

            <div className="space-y-1">
              <label className="text-xs text-gray-400">Market Regime</label>
              <div className="flex gap-1.5">
                {['TRENDING', 'RANGING', 'VOLATILE'].map(r => (
                  <button key={r}
                    onClick={() => setInput('regime', r)}
                    className={`flex-1 py-1 rounded text-xs font-medium transition-colors ${
                      inputs.regime === r
                        ? 'bg-indigo-500/30 text-indigo-300 border border-indigo-500/50'
                        : 'bg-gray-800 text-gray-500 hover:text-gray-300'
                    }`}
                  >{r[0] + r.slice(1).toLowerCase()}</button>
                ))}
              </div>
            </div>

            <div className="space-y-1">
              <label className="text-xs text-gray-400">Today's Event</label>
              <select
                value={inputs.todayEvents}
                onChange={e => setInput('todayEvents', e.target.value)}
                className="w-full bg-gray-800 border border-gray-600 rounded px-2 py-1.5 text-xs text-white focus:outline-none focus:border-indigo-500"
              >
                {EVENT_OPTIONS.map(opt => (
                  <option key={opt.value} value={opt.value}>{opt.label}</option>
                ))}
              </select>
            </div>

            <button
              onClick={fetchAll}
              className="w-full py-2 rounded-lg bg-indigo-600 hover:bg-indigo-500 text-white text-xs font-semibold transition-colors"
            >
              Run Analysis →
            </button>
          </div>

          {/* DXY status pill */}
          <div className={`rounded-xl border px-4 py-3 ${
            dxyStrong
              ? inputs.dxyChangePct > 0
                ? 'border-green-500/30 bg-green-500/5'
                : 'border-red-500/30 bg-red-500/5'
              : 'border-gray-700/50 bg-gray-900/40'
          }`}>
            <p className="text-xs text-gray-400 mb-1">DXY Direction</p>
            <p className={`text-sm font-bold ${dxyColor}`}>
              {inputs.dxyChangePct > 0.5  ? '↑ USD BULLISH — USDINR ↑, EURINR/GBPINR ↓' :
               inputs.dxyChangePct < -0.5 ? '↓ USD BEARISH — USDINR ↓, EURINR/GBPINR ↑' :
               '→ NEUTRAL — DXY flat, low directional confidence'}
            </p>
            <p className="text-[10px] text-gray-500 mt-1">
              {dxyStrong ? 'Strong move — correlation plays active' : 'Move ≥ 0.5% needed for high-confidence setups'}
            </p>
          </div>

          {/* Pair bias cards */}
          <div className="rounded-xl border border-gray-700/50 bg-gray-900/50 p-4">
            <h2 className="text-sm font-semibold text-white mb-3">Pair Bias (DXY-driven)</h2>
            <div className="grid grid-cols-2 gap-2">
              {['USDINR', 'EURINR', 'GBPINR', 'JPYINR'].map(pair => (
                <PairBiasCard key={pair} pair={pair} dxyChangePct={inputs.dxyChangePct} />
              ))}
            </div>
          </div>

          {/* Portfolio gauge */}
          {portfolio && (
            <div className="rounded-xl border border-gray-700/50 bg-gray-900/50 p-4">
              <h2 className="text-sm font-semibold text-white mb-3">Portfolio Composite</h2>
              <div className="flex justify-around">
                <ConfidenceMeter value={portfolio.portfolioConfidencePct} label="Annual 90% ROI Conf." size="lg" />
                <ConfidenceMeter value={portfolio.profitabilityPct} label="Profitability" size="md" />
                <ConfidenceMeter value={Math.max(0, 100 - portfolio.blowupRiskPct)} label="Capital Safety" size="md" />
              </div>
              <div className="grid grid-cols-2 gap-2 mt-3">
                <div className="rounded-lg bg-gray-800/60 px-3 py-2 text-center">
                  <p className="text-[10px] text-gray-500">Median ROI</p>
                  <p className="text-sm font-bold text-indigo-400 font-mono">{portfolio.p50.toFixed(0)}%</p>
                </div>
                <div className="rounded-lg bg-gray-800/60 px-3 py-2 text-center">
                  <p className="text-[10px] text-gray-500">P95 ROI</p>
                  <p className="text-sm font-bold text-green-400 font-mono">{portfolio.p95.toFixed(0)}%</p>
                </div>
              </div>
            </div>
          )}
        </div>

        {/* RIGHT: Picks + strategies ────────────────────────────────────────── */}
        <div className="space-y-4">

          {/* Trading recommendation status */}
          {picksData && (
            <div className={`rounded-xl border px-4 py-3 flex items-start gap-3 ${
              picksData.tradingRecommended
                ? 'border-green-500/40 bg-green-500/8'
                : 'border-yellow-500/30 bg-yellow-500/5'
            }`}>
              {picksData.tradingRecommended ? (
                <>
                  <Target className="w-5 h-5 text-green-400 flex-shrink-0 mt-0.5" />
                  <div>
                    <p className="text-sm font-bold text-green-400">
                      {picksData.pickCount} High-ROI Setup{picksData.pickCount !== 1 ? 's' : ''} Triggered
                    </p>
                    <p className="text-xs text-gray-300 mt-0.5">{picksData.overallBias}</p>
                    <p className="text-[10px] text-gray-500 mt-1">
                      Market: {picksData.marketCondition} ·
                      USD/INR: ₹{picksData.usdInrSpot.toFixed(2)} ·
                      DXY: {picksData.dxyChangePct >= 0 ? '+' : ''}{picksData.dxyChangePct.toFixed(2)}%
                      {picksData.todayEvents ? ` · Event: ${picksData.todayEvents}` : ''}
                    </p>
                  </div>
                </>
              ) : (
                <>
                  <AlertTriangle className="w-5 h-5 text-yellow-400 flex-shrink-0 mt-0.5" />
                  <div>
                    <p className="text-sm font-bold text-yellow-400">No Trade Today</p>
                    <p className="text-xs text-gray-300 mt-0.5">{picksData.noTradeReason}</p>
                    <p className="text-[10px] text-gray-500 mt-1">
                      Adjust DXY move ≥ 0.5% or add an event trigger to see picks
                    </p>
                  </div>
                </>
              )}
            </div>
          )}

          {/* ── Picks ───────────────────────────────────────────────────────── */}
          <div className="rounded-xl border border-gray-700/50 bg-gray-900/50 p-4">
            <h2 className="text-sm font-semibold text-white mb-3 flex items-center gap-2">
              <Zap className="w-4 h-4 text-yellow-400" />
              90% ROI Signal Picks
              <span className="text-xs text-gray-500 font-normal ml-1">(A/A+ grade only · triggered today)</span>
            </h2>

            {loading && (
              <div className="flex items-center justify-center py-8 gap-2 text-gray-500">
                <RefreshCw className="w-4 h-4 animate-spin" />
                <span className="text-sm">Running Monte Carlo evaluation…</span>
              </div>
            )}

            {!loading && picksData && picksData.picks.length === 0 && (
              <div className="flex flex-col items-center justify-center py-8 gap-2">
                <Minus className="w-8 h-8 text-gray-600" />
                <p className="text-sm text-gray-400">No A/A+ setups triggered</p>
                <p className="text-xs text-gray-500">
                  Increase DXY move or select an event for strategy triggers
                </p>
              </div>
            )}

            {!loading && picksData && picksData.picks.length > 0 && (
              <div className="space-y-2">
                {picksData.picks.map((pick, i) => (
                  <PickCard key={pick.strategyId} pick={pick} rank={i + 1} />
                ))}
              </div>
            )}
          </div>

          {/* ── Strategy confidence table ────────────────────────────────────── */}
          {strategies.length > 0 && (
            <div className="rounded-xl border border-gray-700/50 bg-gray-900/50 p-4">
              <div className="flex items-center justify-between mb-3">
                <h2 className="text-sm font-semibold text-white flex items-center gap-2">
                  <TrendingUp className="w-4 h-4 text-indigo-400" />
                  All Strategies — Annual Confidence
                </h2>
                <button
                  onClick={() => setShowAll(!showAllStrategies)}
                  className="text-xs text-gray-400 hover:text-white transition-colors"
                >
                  {showAllStrategies ? 'Show Top 8' : `Show All ${strategies.length}`}
                </button>
              </div>

              {/* Mini bar chart */}
              <div className="h-28 mb-3">
                <ResponsiveContainer width="100%" height="100%">
                  <BarChart data={chartData} margin={{ top: 2, right: 4, left: -24, bottom: 2 }}>
                    <XAxis dataKey="name" tick={{ fontSize: 9, fill: '#6b7280' }} interval={0} />
                    <YAxis tick={{ fontSize: 9, fill: '#6b7280' }} domain={[0, 80]} />
                    <Tooltip
                      contentStyle={{ background: '#1a1d2e', border: '1px solid #374151', borderRadius: 6, fontSize: 11 }}
                      formatter={(v: any) => [`${v}%`, 'Confidence']}
                    />
                    <Bar dataKey="conf" radius={[2, 2, 0, 0]}>
                      {chartData.map((d, i) => (
                        <Cell key={i} fill={
                          d.grade === 'A+' ? '#22c55e'
                        : d.grade === 'A'  ? '#6366f1'
                        : d.grade === 'B+' ? '#eab308'
                        : '#6b7280'
                        } />
                      ))}
                    </Bar>
                  </BarChart>
                </ResponsiveContainer>
              </div>

              {/* Table */}
              <div className="overflow-x-auto">
                <table className="w-full text-left">
                  <thead>
                    <tr>
                      {['#', 'Strategy / Pair', 'Grade', 'Conf.', 'Expectancy', 'Trades/yr', 'Signal'].map(h => (
                        <th key={h} className="py-1.5 px-3 text-[10px] text-gray-500 uppercase tracking-wider font-medium">
                          {h}
                        </th>
                      ))}
                    </tr>
                  </thead>
                  <tbody>
                    {(showAllStrategies ? strategies : strategies.slice(0, 8)).map((s, i) => (
                      <StrategyRow key={s.strategyName} result={s} rank={i + 1} />
                    ))}
                  </tbody>
                </table>
              </div>

              <div className="mt-3 flex items-start gap-2 rounded-lg bg-gray-800/40 p-2.5">
                <Info className="w-3 h-3 text-indigo-400 flex-shrink-0 mt-0.5" />
                <p className="text-[10px] text-gray-400 leading-relaxed">
                  Confidence = % of 10,000 Monte Carlo paths reaching 90% annual ROI.
                  A/A+ grade = ≥45% confidence. Only triggered A/A+ setups appear in Picks above.
                </p>
              </div>
            </div>
          )}

        </div>
      </div>

      {/* Bottom: timestamp */}
      {picksData && (
        <p className="text-[10px] text-gray-600 text-center">{picksData.timestamp}</p>
      )}
    </div>
  )
}
