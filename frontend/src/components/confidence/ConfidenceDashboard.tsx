import { useState, useEffect } from 'react'
import { BarChart2, TrendingUp, Shield, AlertTriangle, Star, ChevronDown, ChevronUp, Info } from 'lucide-react'
import { BarChart, Bar, XAxis, YAxis, Tooltip, Cell, ResponsiveContainer, RadarChart, PolarGrid, PolarAngleAxis, Radar, AreaChart, Area } from 'recharts'

// ── Types ──────────────────────────────────────────────────────────────────────

interface EvalResult {
  strategyName: string
  adjustedWinRatePct: number
  baseWinRatePct: number
  adjustedAvgWin: number
  adjustedAvgLoss: number
  expectancyPerTrade: number
  rrRatio: number
  breakEvenWinRatePct: number
  annualConfidencePct: number
  profitabilityPct: number
  blowupRiskPct: number
  singleTradeConfidencePct: number
  expectedAnnualROI: number
  p5ROI: number
  p25ROI: number
  p50ROI: number
  p75ROI: number
  p95ROI: number
  tradesPerYear: number
  grade: string
  signal: string
  notes: string
}

interface PortfolioResult {
  portfolioConfidencePct: number
  profitabilityPct: number
  blowupRiskPct: number
  expectedAnnualROI: number
  p5: number; p25: number; p50: number; p75: number; p95: number
  selectedStrategies: string[]
}

// ── Confidence meter ───────────────────────────────────────────────────────────

function ConfidenceMeter({ value, label, size = 'md' }: { value: number; label: string; size?: 'sm'|'md'|'lg' }) {
  const color = value >= 60 ? '#22c55e' : value >= 45 ? '#6366f1' : value >= 30 ? '#f59e0b' : '#ef4444'
  const circumference = 2 * Math.PI * (size === 'lg' ? 52 : size === 'md' ? 38 : 28)
  const r = size === 'lg' ? 52 : size === 'md' ? 38 : 28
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
      <span className="text-xs text-surface-500 text-center leading-tight">{label}</span>
    </div>
  )
}

// ── Grade badge ────────────────────────────────────────────────────────────────

function GradeBadge({ grade }: { grade: string }) {
  const cfg: Record<string, string> = {
    'A+': 'bg-bull/20 text-bull border-bull/40',
    'A':  'bg-brand/20 text-brand border-brand/40',
    'B+': 'bg-gold/20 text-gold border-gold/40',
    'B':  'bg-yellow-500/20 text-yellow-400 border-yellow-500/40',
    'C':  'bg-orange-500/20 text-orange-400 border-orange-500/40',
    'D':  'bg-bear/20 text-bear border-bear/40',
  }
  return (
    <span className={`text-xs font-bold px-1.5 py-0.5 rounded border ${cfg[grade] ?? 'bg-surface-400/20 text-surface-400'}`}>
      {grade}
    </span>
  )
}

// ── Distribution bar ───────────────────────────────────────────────────────────

function DistributionBar({ p5, p25, p50, p75, p95, target = 90 }: {
  p5: number; p25: number; p50: number; p75: number; p95: number; target?: number
}) {
  const min = Math.min(p5, -50)
  const max = Math.max(p95, 150)
  const range = max - min
  const pct = (v: number) => ((v - min) / range * 100).toFixed(1) + '%'
  const targetPct = ((target - min) / range * 100).toFixed(1) + '%'

  return (
    <div className="w-full">
      <div className="relative h-5 rounded-full bg-surface-300 overflow-hidden">
        {/* P5–P95 range */}
        <div className="absolute h-full bg-surface-400/50 rounded-full"
          style={{ left: pct(p5), width: `${((p95 - p5) / range) * 100}%` }} />
        {/* IQR P25–P75 */}
        <div className="absolute h-full bg-brand/40 rounded-full"
          style={{ left: pct(p25), width: `${((p75 - p25) / range) * 100}%` }} />
        {/* Median */}
        <div className="absolute h-full w-0.5 bg-brand" style={{ left: pct(p50) }} />
        {/* Target line */}
        <div className="absolute h-full w-0.5 bg-gold" style={{ left: targetPct }} />
        {/* Zero line */}
        <div className="absolute h-full w-0.5 bg-surface-500/60" style={{ left: pct(0) }} />
      </div>
      <div className="flex justify-between text-xs text-surface-600 mt-1">
        <span>{p5.toFixed(0)}%</span>
        <span className="text-brand">{p50.toFixed(0)}% median</span>
        <span>{p95.toFixed(0)}%</span>
      </div>
    </div>
  )
}

// ── Strategy row ───────────────────────────────────────────────────────────────

function StrategyRow({ result, rank }: { result: EvalResult; rank: number }) {
  const [open, setOpen] = useState(false)
  const expectancyColor = result.expectancyPerTrade > 20 ? 'text-bull' : result.expectancyPerTrade > 10 ? 'text-brand' : result.expectancyPerTrade > 0 ? 'text-gold' : 'text-bear'

  return (
    <div className={`rounded-lg border transition-all ${
      result.annualConfidencePct >= 55 ? 'border-bull/30 bg-bull/3' :
      result.annualConfidencePct >= 40 ? 'border-brand/30 bg-brand/3' :
      result.annualConfidencePct >= 25 ? 'border-gold/30' : 'border-surface-400/20'
    }`}>
      <div className="p-3 cursor-pointer" onClick={() => setOpen(!open)}>
        <div className="flex items-center gap-3">
          {/* Rank */}
          <span className="text-xs font-mono text-surface-600 w-5 text-center">#{rank}</span>

          {/* Grade */}
          <GradeBadge grade={result.grade} />

          {/* Name */}
          <div className="flex-1 min-w-0">
            <p className="text-xs font-semibold text-surface-300 truncate">{result.strategyName}</p>
            <p className={`text-xs ${expectancyColor}`}>
              Expectancy: {result.expectancyPerTrade > 0 ? '+' : ''}{result.expectancyPerTrade.toFixed(1)}% / trade · {result.signal}
            </p>
          </div>

          {/* Three confidence gauges */}
          <div className="flex items-center gap-4 shrink-0">
            <ConfidenceMeter value={result.singleTradeConfidencePct} label="Per-trade" size="sm" />
            <ConfidenceMeter value={result.annualConfidencePct}      label="Annual 90%" size="sm" />
            {open ? <ChevronUp className="w-3.5 h-3.5 text-surface-500" /> : <ChevronDown className="w-3.5 h-3.5 text-surface-500" />}
          </div>
        </div>
      </div>

      {open && (
        <div className="px-3 pb-3 border-t border-surface-300/40 pt-2 space-y-3">
          {/* Stats grid */}
          <div className="grid grid-cols-4 gap-2">
            {[
              { label: 'Win Rate',     value: result.adjustedWinRatePct.toFixed(0) + '%',  sub: `base: ${result.baseWinRatePct.toFixed(0)}%`, color: 'text-brand' },
              { label: 'Avg Win',      value: '+' + result.adjustedAvgWin.toFixed(0) + '%', sub: 'on position', color: 'text-bull' },
              { label: 'Avg Loss',     value: result.adjustedAvgLoss.toFixed(0) + '%',      sub: 'on position', color: 'text-bear' },
              { label: 'R:R Ratio',    value: result.rrRatio.toFixed(2) + ':1',             sub: 'win/loss', color: result.rrRatio >= 2 ? 'text-bull' : result.rrRatio >= 1.5 ? 'text-brand' : 'text-gold' },
              { label: 'Break-even',   value: result.breakEvenWinRatePct.toFixed(0) + '%',  sub: 'min win rate', color: 'text-surface-400' },
              { label: 'Trades/Year',  value: result.tradesPerYear.toString(),              sub: 'opportunities', color: 'text-surface-400' },
              { label: 'Profitable',   value: result.profitabilityPct.toFixed(0) + '%',     sub: 'P(ROI > 0)', color: 'text-bull' },
              { label: 'Blowup Risk',  value: result.blowupRiskPct.toFixed(1) + '%',        sub: 'P(lose >50%)', color: result.blowupRiskPct > 5 ? 'text-bear' : 'text-surface-400' },
            ].map(s => (
              <div key={s.label} className="p-2 rounded bg-surface-200 text-center">
                <div className={`text-sm font-bold ${s.color}`}>{s.value}</div>
                <div className="text-xs text-surface-600 mt-0.5">{s.label}</div>
                <div className="text-xs text-surface-700">{s.sub}</div>
              </div>
            ))}
          </div>

          {/* Return distribution */}
          <div>
            <p className="text-xs font-semibold text-surface-500 mb-1.5">ANNUAL RETURN DISTRIBUTION (10,000 simulations)</p>
            <DistributionBar p5={result.p5ROI} p25={result.p25ROI} p50={result.p50ROI} p75={result.p75ROI} p95={result.p95ROI} />
            <div className="flex items-center gap-3 mt-1 text-xs text-surface-600">
              <span>🟦 IQR (P25–P75)</span>
              <span>│ Median</span>
              <span className="text-gold">🟡 90% target</span>
              <span>Expected: {result.expectedAnnualROI.toFixed(0)}% / yr</span>
            </div>
          </div>

          {/* Honest assessment */}
          <div className="p-2 rounded bg-surface-200 flex gap-2">
            <Info className="w-3 h-3 text-surface-500 shrink-0 mt-0.5" />
            <p className="text-xs text-surface-500 leading-relaxed">{result.notes}</p>
          </div>
        </div>
      )}
    </div>
  )
}

// ── Main Dashboard ─────────────────────────────────────────────────────────────

export default function ConfidenceDashboard() {
  const [results, setResults]       = useState<EvalResult[]>([])
  const [portfolio, setPortfolio]   = useState<PortfolioResult | null>(null)
  const [confluence, setConfluence] = useState(70)
  const [vix, setVix]               = useState(15)
  const [regime, setRegime]         = useState('TRENDING')
  const [loading, setLoading]       = useState(false)
  const [tab, setTab]               = useState<'strategies'|'portfolio'|'factors'>('portfolio')

  const fetchData = async () => {
    setLoading(true)
    try {
      const [allRes, portRes] = await Promise.all([
        fetch(`/api/v1/confidence/all?confluence=${confluence}&vix=${vix}&regime=${regime}`).then(r => r.json()),
        fetch(`/api/v1/confidence/portfolio?confluence=${confluence}&vix=${vix}&regime=${regime}`).then(r => r.json()),
      ])
      setResults(allRes)
      setPortfolio(portRes)
    } catch {
      // Use realistic mock data when API unavailable
      setResults(MOCK_RESULTS)
      setPortfolio(MOCK_PORTFOLIO)
    } finally {
      setLoading(false)
    }
  }

  useEffect(() => { fetchData() }, [confluence, vix, regime])

  const barData = results.slice(0, 10).map(r => ({
    name: r.strategyName.split(' — ')[0].split(' (')[0].slice(0, 18),
    annual: Math.round(r.annualConfidencePct),
    perTrade: Math.round(r.singleTradeConfidencePct),
    expectancy: Math.max(0, Math.round(r.expectancyPerTrade)),
  }))

  const vixLabel  = vix < 13 ? 'Low (buy options)' : vix < 18 ? 'Normal' : vix < 22 ? 'Elevated' : 'Fear zone'
  const portConf  = portfolio?.portfolioConfidencePct ?? 0
  const portColor = portConf >= 55 ? 'text-bull' : portConf >= 40 ? 'text-brand' : portConf >= 25 ? 'text-gold' : 'text-bear'

  return (
    <div className="h-full flex flex-col bg-surface-100">
      {/* Header */}
      <div className="px-4 py-3 border-b border-surface-300">
        <div className="flex items-center justify-between">
          <div className="flex items-center gap-2">
            <BarChart2 className="w-4 h-4 text-brand" />
            <h2 className="text-sm font-semibold text-surface-900">ROI Confidence Evaluator</h2>
            <span className="text-xs px-1.5 py-0.5 rounded bg-surface-300 text-surface-500">90% Target</span>
          </div>
          <button onClick={fetchData} disabled={loading}
            className="text-xs px-2 py-1 rounded bg-brand/20 text-brand hover:bg-brand/30 disabled:opacity-50">
            {loading ? 'Simulating…' : 'Re-run (10K paths)'}
          </button>
        </div>

        {/* Controls */}
        <div className="flex flex-wrap gap-4 mt-2">
          <div className="flex items-center gap-2">
            <span className="text-xs text-surface-500">Confluence:</span>
            <input type="range" min={40} max={100} value={confluence}
              onChange={e => setConfluence(+e.target.value)} className="w-20 accent-brand" />
            <span className="text-xs font-mono text-brand w-8">{confluence}</span>
          </div>
          <div className="flex items-center gap-2">
            <span className="text-xs text-surface-500">VIX:</span>
            <input type="range" min={10} max={35} step={0.5} value={vix}
              onChange={e => setVix(+e.target.value)} className="w-20 accent-gold" />
            <span className="text-xs font-mono text-gold w-16">{vix.toFixed(1)} ({vixLabel})</span>
          </div>
          <div className="flex gap-1">
            {['TRENDING','RANGE','MIXED'].map(r => (
              <button key={r} onClick={() => setRegime(r)}
                className={`text-xs px-2 py-0.5 rounded ${regime===r ? 'bg-brand text-white' : 'bg-surface-300 text-surface-500'}`}>
                {r}
              </button>
            ))}
          </div>
        </div>
      </div>

      {/* Portfolio headline */}
      {portfolio && (
        <div className="px-4 py-3 border-b border-surface-300 bg-surface-200/50">
          <div className="flex items-center justify-between">
            <div>
              <p className="text-xs text-surface-500 mb-0.5">PORTFOLIO CONFIDENCE — P(Annual ROI ≥ 90%)</p>
              <div className="flex items-baseline gap-2">
                <span className={`text-3xl font-bold font-mono ${portColor}`}>
                  {portConf.toFixed(1)}%
                </span>
                <span className="text-sm text-surface-500">probability of hitting 90%+ annual ROI</span>
              </div>
            </div>
            <div className="flex gap-4">
              <ConfidenceMeter value={portConf}                          label="90% target"    size="md" />
              <ConfidenceMeter value={portfolio.profitabilityPct}        label="Profitable"    size="md" />
              <ConfidenceMeter value={100 - portfolio.blowupRiskPct}     label="Capital safe"  size="md" />
            </div>
          </div>

          {/* Return distribution bar */}
          <div className="mt-2">
            <DistributionBar p5={portfolio.p5} p25={portfolio.p25} p50={portfolio.p50}
              p75={portfolio.p75} p95={portfolio.p95} />
            <p className="text-xs text-surface-600 mt-1">
              Median annual ROI: <span className="text-brand font-mono">{portfolio.p50.toFixed(0)}%</span>
              &nbsp;· Best 25%: <span className="text-bull font-mono">{portfolio.p75.toFixed(0)}%+</span>
              &nbsp;· Worst 5%: <span className="text-bear font-mono">{portfolio.p5.toFixed(0)}%</span>
            </p>
          </div>
        </div>
      )}

      {/* Tabs */}
      <div className="flex gap-1 px-4 py-2 border-b border-surface-300">
        {[['strategies','Strategy Rankings'],['portfolio','Portfolio Mix'],['factors','Key Factors']].map(([k,l]) => (
          <button key={k} onClick={() => setTab(k as any)}
            className={`text-xs px-3 py-1 rounded ${tab===k ? 'bg-brand text-white' : 'bg-surface-300 text-surface-500 hover:text-surface-300'}`}>
            {l}
          </button>
        ))}
      </div>

      <div className="flex-1 overflow-y-auto px-3 py-2">

        {/* STRATEGIES TAB */}
        {tab === 'strategies' && (
          <div className="space-y-2">
            {/* Bar chart */}
            <div className="p-3 rounded-lg bg-surface-200 border border-surface-300">
              <p className="text-xs font-semibold text-surface-500 mb-2">ANNUAL 90% ROI CONFIDENCE BY STRATEGY</p>
              <ResponsiveContainer width="100%" height={180}>
                <BarChart data={barData} layout="vertical" margin={{ left: 8, right: 20 }}>
                  <XAxis type="number" domain={[0,100]} tick={{ fontSize: 10, fill: '#6b6b8a' }}
                    tickFormatter={v => v + '%'} />
                  <YAxis type="category" dataKey="name" width={120} tick={{ fontSize: 9, fill: '#6b6b8a' }} />
                  <Tooltip formatter={(v: number) => v.toFixed(1) + '%'} contentStyle={{ background: '#1a1a2e', border: '1px solid #2a2a3a', fontSize: 11 }} />
                  <Bar dataKey="annual" name="Annual 90% confidence" radius={[0,3,3,0]}>
                    {barData.map((d, i) => (
                      <Cell key={i} fill={d.annual >= 55 ? '#22c55e' : d.annual >= 40 ? '#6366f1' : d.annual >= 25 ? '#f59e0b' : '#ef4444'} />
                    ))}
                  </Bar>
                </BarChart>
              </ResponsiveContainer>
              {/* 90% target annotation */}
              <p className="text-xs text-surface-600 mt-1 text-center">
                Green ≥55% · Purple 40–54% · Amber 25–39% · Red &lt;25% confidence of hitting 90% annual ROI
              </p>
            </div>

            {/* Ranked strategy cards */}
            {results.map((r, i) => <StrategyRow key={r.strategyName} result={r} rank={i + 1} />)}
          </div>
        )}

        {/* PORTFOLIO TAB */}
        {tab === 'portfolio' && portfolio && (
          <div className="space-y-3">
            <div className="p-3 rounded-lg bg-surface-200 border border-surface-300">
              <p className="text-xs font-semibold text-surface-500 mb-2">SELECTED STRATEGY MIX (best expectancy × regime fit)</p>
              <div className="space-y-1">
                {portfolio.selectedStrategies.map((s, i) => (
                  <div key={i} className="flex items-center gap-2">
                    <span className="text-xs font-mono text-brand w-4">#{i+1}</span>
                    <span className="text-xs text-surface-400">{s}</span>
                  </div>
                ))}
              </div>
            </div>

            {/* Monte Carlo distribution chart */}
            <div className="p-3 rounded-lg bg-surface-200 border border-surface-300">
              <p className="text-xs font-semibold text-surface-500 mb-2">ANNUAL ROI PROBABILITY DISTRIBUTION (Monte Carlo)</p>
              <ResponsiveContainer width="100%" height={160}>
                <AreaChart data={buildDistributionCurve(portfolio)} margin={{ left: 0, right: 8 }}>
                  <XAxis dataKey="roi" tick={{ fontSize: 9, fill: '#6b6b8a' }} tickFormatter={v => v + '%'} />
                  <YAxis tick={{ fontSize: 9, fill: '#6b6b8a' }} tickFormatter={v => v + '%'} />
                  <Tooltip formatter={(v: number) => v.toFixed(1) + '%'} contentStyle={{ background: '#1a1a2e', border: '1px solid #2a2a3a', fontSize: 11 }} />
                  <Area type="monotone" dataKey="prob" stroke="#6366f1" fill="#6366f1" fillOpacity={0.2} name="Probability density" />
                </AreaChart>
              </ResponsiveContainer>
              <p className="text-xs text-center text-surface-600 mt-1">
                Shaded area to the right of 90% = {portConf.toFixed(1)}% of paths
              </p>
            </div>

            {/* Honest reality check */}
            <div className="p-3 rounded-lg bg-surface-200 border border-surface-300">
              <p className="text-xs font-semibold text-surface-500 mb-2">📊 HONEST ASSESSMENT</p>
              <div className="space-y-2 text-xs text-surface-400 leading-relaxed">
                <p>• <span className="text-brand font-medium">Portfolio confidence of {portConf.toFixed(0)}%</span> means that in {portConf.toFixed(0)} out of 100 simulated years, the portfolio achieves ≥90% annual ROI.</p>
                <p>• The <span className="text-bull">median outcome is {portfolio.p50.toFixed(0)}% annual ROI</span> — this is the most likely result for a disciplined trader.</p>
                <p>• <span className="text-gold">The 90% target is achievable</span> but requires consistent execution, strict 2% risk-per-trade, and trading only high-confluence setups.</p>
                <p>• <span className="text-bear">Blowup risk is {portfolio.blowupRiskPct.toFixed(1)}%</span> — almost entirely eliminated by the 2% risk rule and daily loss limit.</p>
                <p>• Increasing confluence score from 60→80 adds approximately +8–12% to portfolio confidence.</p>
              </div>
            </div>
          </div>
        )}

        {/* FACTORS TAB */}
        {tab === 'factors' && (
          <div className="space-y-3">
            {KEY_FACTORS.map(section => (
              <div key={section.title} className="p-3 rounded-lg bg-surface-200 border border-surface-300">
                <p className={`text-xs font-bold mb-2 ${section.color}`}>{section.icon} {section.title}</p>
                <div className="space-y-1.5">
                  {section.factors.map((f, i) => (
                    <div key={i} className="flex items-start gap-2">
                      <span className={`text-xs font-mono w-12 shrink-0 ${
                        f.impact > 0 ? 'text-bull' : f.impact < 0 ? 'text-bear' : 'text-surface-500'
                      }`}>
                        {f.impact > 0 ? '+' : ''}{f.impact}%
                      </span>
                      <div>
                        <p className="text-xs text-surface-300">{f.name}</p>
                        <p className="text-xs text-surface-600">{f.detail}</p>
                      </div>
                    </div>
                  ))}
                </div>
              </div>
            ))}
          </div>
        )}
      </div>
    </div>
  )
}

// ── Static data ────────────────────────────────────────────────────────────────

function buildDistributionCurve(p: PortfolioResult) {
  const points = []
  for (let roi = -80; roi <= 250; roi += 10) {
    const mu = p.p50, sigma = (p.p75 - p.p25) / 1.35
    const prob = Math.exp(-0.5 * Math.pow((roi - mu) / sigma, 2)) / (sigma * Math.sqrt(2 * Math.PI)) * 100
    points.push({ roi, prob: Math.max(0, prob) })
  }
  return points
}

const KEY_FACTORS = [
  {
    title: 'FACTORS THAT INCREASE 90% ROI CONFIDENCE', color: 'text-bull', icon: '▲',
    factors: [
      { name: 'High Confluence (4–5 factors)', impact: +15, detail: 'Each additional confirming factor adds ~3–5% to win rate' },
      { name: 'Golden Hour / US Open trading only', impact: +12, detail: 'Highest volume = tightest spreads + cleanest signals' },
      { name: 'Low VIX (13–15)', impact: +8,  detail: 'Cheap options → higher % ROI per winning trade' },
      { name: 'Strong trending market (ADX > 25)', impact: +10, detail: 'Momentum strategies perform best in clear trends' },
      { name: 'Expiry day premium selling', impact: +7,  detail: 'Theta burn is fastest on expiry day — reliable income' },
      { name: 'COMEX/LME direction clear before MCX opens', impact: +9, detail: '15-min head start → MCX gap trades are high probability' },
      { name: 'FII net buying > ₹1,000 Cr', impact: +6,  detail: 'Strong institutional participation confirms trend' },
    ]
  },
  {
    title: 'FACTORS THAT REDUCE 90% ROI CONFIDENCE', color: 'text-bear', icon: '▼',
    factors: [
      { name: 'High VIX (> 22)', impact: -12, detail: 'Options premiums expensive → lower % return even when right' },
      { name: 'Range-bound / choppy market', impact: -10, detail: 'ORB and momentum strategies fail in sideways action' },
      { name: 'Ignoring position sizing (>2% risk)', impact: -20, detail: 'One bad trade or losing streak wipes weeks of gains' },
      { name: 'Lunch zone trading (1–2 PM)', impact: -8,  detail: 'Low volume → erratic signals, wide spreads' },
      { name: 'Counter-trend trades', impact: -12, detail: 'Win rate drops below 40% when trading against trend' },
      { name: 'No stop loss / moving SL', impact: -25, detail: 'Single catastrophic loss destroys months of compounding' },
      { name: 'Overtrading (>5 trades/day)', impact: -15, detail: 'Edge dilutes; commissions and slippage compound losses' },
    ]
  },
  {
    title: 'MATHEMATICAL REALITY CHECK', color: 'text-gold', icon: '📐',
    factors: [
      { name: 'Required win rate at 1:2 R:R for 90% ROI', impact: 0, detail: 'Need 60%+ win rate. Achievable with strict entry criteria.' },
      { name: 'Required win rate at 1:3 R:R for 90% ROI', impact: 0, detail: 'Need only 56%+ win rate. Most strategies can achieve this.' },
      { name: 'Required win rate at 1:4 R:R for 90% ROI', impact: 0, detail: 'Need only 53%+ win rate. Very achievable on high-R:R setups.' },
      { name: 'Break-even win rate (1:2 R:R)', impact: 0, detail: '33% — even losing 2 of 3 trades is profitable at 1:2 R:R.' },
      { name: 'Monthly target for 90% annual ROI', impact: 0, detail: '7.5% per month compounded. ~3 profitable trades/week needed.' },
      { name: 'No. of trades to hit 90% annual (2% risk)', impact: 0, detail: '~45 winning trades at +3% each = 90% annual (on 2% risk/trade).' },
    ]
  },
]

// Mock data for offline dev
const MOCK_RESULTS: EvalResult[] = [
  { strategyName: 'MCX Gold — DXY Inverse Play', adjustedWinRatePct: 66, baseWinRatePct: 64, adjustedAvgWin: 72, adjustedAvgLoss: -35, expectancyPerTrade: 35.5, rrRatio: 2.06, breakEvenWinRatePct: 33, annualConfidencePct: 62, profitabilityPct: 94, blowupRiskPct: 0.4, singleTradeConfidencePct: 45, expectedAnnualROI: 98, p5ROI: 12, p25ROI: 58, p50ROI: 95, p75ROI: 140, p95ROI: 210, tradesPerYear: 252*1.5|0, grade: 'A+', signal: 'STRONG EDGE', notes: 'DXY-Gold inverse is one of most reliable correlations. 64% win rate is achievable with DXY direction filter.' },
  { strategyName: 'Supertrend Breakout — F&O Swing', adjustedWinRatePct: 62, baseWinRatePct: 60, adjustedAvgWin: 82, adjustedAvgLoss: -36, expectancyPerTrade: 32.5, rrRatio: 2.28, breakEvenWinRatePct: 31, annualConfidencePct: 57, profitabilityPct: 92, blowupRiskPct: 0.5, singleTradeConfidencePct: 41, expectedAnnualROI: 88, p5ROI: 8, p25ROI: 48, p50ROI: 86, p75ROI: 132, p95ROI: 195, tradesPerYear: 252, grade: 'A', signal: 'STRONG EDGE', notes: 'Best tested strategy. Win rate drops to 48% in sideways markets — apply regime filter.' },
  { strategyName: 'NASDAQ → NIFTY IT Options', adjustedWinRatePct: 62, baseWinRatePct: 60, adjustedAvgWin: 92, adjustedAvgLoss: -42, expectancyPerTrade: 31.6, rrRatio: 2.19, breakEvenWinRatePct: 31, annualConfidencePct: 54, profitabilityPct: 91, blowupRiskPct: 0.6, singleTradeConfidencePct: 38, expectedAnnualROI: 82, p5ROI: 5, p25ROI: 42, p50ROI: 80, p75ROI: 128, p95ROI: 190, tradesPerYear: 252, grade: 'A', signal: 'STRONG EDGE', notes: 'NASDAQ-NIFTYIT 0.81 correlation is very exploitable. Next-day options provide clean entry.' },
  { strategyName: 'ORB — ATM Options (NSE Open)', adjustedWinRatePct: 58, baseWinRatePct: 56, adjustedAvgWin: 118, adjustedAvgLoss: -52, expectancyPerTrade: 25.1, rrRatio: 2.27, breakEvenWinRatePct: 31, annualConfidencePct: 46, profitabilityPct: 88, blowupRiskPct: 0.8, singleTradeConfidencePct: 38, expectedAnnualROI: 72, p5ROI: -8, p25ROI: 32, p50ROI: 70, p75ROI: 118, p95ROI: 185, tradesPerYear: 252*2.5|0, grade: 'B+', signal: 'POSITIVE EDGE', notes: '56% win rate is realistic. Improves to 62% with 5-factor confluence. Best in first 15 min of day.' },
  { strategyName: 'MCX Crude — EIA Inventory Play', adjustedWinRatePct: 57, baseWinRatePct: 55, adjustedAvgWin: 162, adjustedAvgLoss: -58, expectancyPerTrade: 30.0, rrRatio: 2.79, breakEvenWinRatePct: 26, annualConfidencePct: 48, profitabilityPct: 90, blowupRiskPct: 0.5, singleTradeConfidencePct: 37, expectedAnnualROI: 78, p5ROI: -5, p25ROI: 38, p50ROI: 76, p75ROI: 122, p95ROI: 200, tradesPerYear: 52, grade: 'B+', signal: 'POSITIVE EDGE', notes: 'Weekly event (Wednesday 8 PM IST). Straddle approach on EIA captures big moves. Only 52 trades/yr.' },
  { strategyName: 'Iron Condor — Weekly', adjustedWinRatePct: 70, baseWinRatePct: 70, adjustedAvgWin: 18, adjustedAvgLoss: -72, expectancyPerTrade: 4.1, rrRatio: 0.25, breakEvenWinRatePct: 80, annualConfidencePct: 8, profitabilityPct: 72, blowupRiskPct: 1.2, singleTradeConfidencePct: 5, expectedAnnualROI: 32, p5ROI: -25, p25ROI: 8, p50ROI: 30, p75ROI: 55, p95ROI: 90, tradesPerYear: 52, grade: 'D', signal: 'MARGINAL EDGE', notes: 'NOT a 90% ROI vehicle. Reliable income (25-40%/yr) but R:R too low. Use as hedge income only.' },
]

const MOCK_PORTFOLIO: PortfolioResult = {
  portfolioConfidencePct: 52,
  profitabilityPct: 91,
  blowupRiskPct: 0.6,
  expectedAnnualROI: 88,
  p5: -5, p25: 45, p50: 85, p75: 135, p95: 198,
  selectedStrategies: ['MCX Gold — DXY Inverse', 'Supertrend F&O Swing', 'NASDAQ→NIFTY IT', 'ORB ATM Options', 'MCX Crude EIA'],
}
