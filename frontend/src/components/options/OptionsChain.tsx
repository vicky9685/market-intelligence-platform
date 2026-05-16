import { useState } from 'react'
import { cn } from '@/lib/utils'
import { BarChart3, RefreshCw } from 'lucide-react'
import {
  ResponsiveContainer, BarChart, Bar, XAxis, YAxis,
  Tooltip, CartesianGrid, Legend
} from 'recharts'
import type { OptionsChainRow } from '@/types'

// Demo options chain for NIFTY (ATM ~22500, weekly expiry)
function generateChain(spot: number, atmStrike: number, count: number): OptionsChainRow[] {
  const rows: OptionsChainRow[] = []
  for (let i = -count; i <= count; i++) {
    const strike = atmStrike + i * 50
    const moneyness = (strike - spot) / spot
    const iv = 13.5 + Math.abs(moneyness) * 800  // smile
    const ceLtp = Math.max(0.5, 200 * Math.exp(-Math.max(0, moneyness) * 15) + Math.random() * 5)
    const peLtp = Math.max(0.5, 200 * Math.exp(-Math.max(0, -moneyness) * 15) + Math.random() * 5)
    rows.push({
      strike,
      isAtm: Math.abs(strike - spot) <= 25,
      ce: {
        oi:       Math.round((3000 - Math.abs(i) * 200 + Math.random() * 400) * 100),
        oiChange: Math.round((Math.random() - 0.3) * 50000),
        volume:   Math.round(Math.random() * 20000),
        iv:       parseFloat(iv.toFixed(1)),
        ltp:      parseFloat(ceLtp.toFixed(1)),
        delta:    parseFloat((0.5 - moneyness * 5).toFixed(3)),
        theta:    parseFloat((-ceLtp * 0.02).toFixed(2)),
        bid:      parseFloat((ceLtp - 0.5).toFixed(1)),
        ask:      parseFloat((ceLtp + 0.5).toFixed(1)),
      },
      pe: {
        oi:       Math.round((2800 - Math.abs(i) * 180 + Math.random() * 400) * 100),
        oiChange: Math.round((Math.random() - 0.4) * 50000),
        volume:   Math.round(Math.random() * 18000),
        iv:       parseFloat((iv + Math.abs(moneyness) * 300).toFixed(1)),
        ltp:      parseFloat(peLtp.toFixed(1)),
        delta:    parseFloat((-0.5 - moneyness * 5).toFixed(3)),
        theta:    parseFloat((-peLtp * 0.02).toFixed(2)),
        bid:      parseFloat((peLtp - 0.5).toFixed(1)),
        ask:      parseFloat((peLtp + 0.5).toFixed(1)),
      },
    })
  }
  return rows
}

const SPOT    = 22_485
const ATM     = 22_500
const CHAIN   = generateChain(SPOT, ATM, 10)

function OIBar({ value, max, color }: { value: number; max: number; color: string }) {
  const pct = Math.min(100, (value / max) * 100)
  return (
    <div className="h-1.5 bg-surface-500 rounded-full overflow-hidden w-16">
      <div className={cn('h-full rounded-full', color)} style={{ width: `${pct}%` }} />
    </div>
  )
}

export function OptionsChain() {
  const [index, setIndex] = useState('NIFTY')
  const [expiry, setExpiry] = useState('WEEKLY')
  const [view, setView]   = useState<'chain' | 'chart'>('chain')

  const maxCeOI = Math.max(...CHAIN.map((r) => r.ce.oi))
  const maxPeOI = Math.max(...CHAIN.map((r) => r.pe.oi))
  const maxOI   = Math.max(maxCeOI, maxPeOI)

  // OI chart data
  const oiChartData = CHAIN.slice(3, -3).map((r) => ({
    strike: r.strike,
    'CE OI': Math.round(r.ce.oi / 100_000),
    'PE OI': Math.round(r.pe.oi / 100_000),
  }))

  const totalPCR = (CHAIN.reduce((s, r) => s + r.pe.oi, 0) /
                    CHAIN.reduce((s, r) => s + r.ce.oi, 0)).toFixed(2)

  const maxPainStrike = CHAIN.reduce((best, row) => {
    const totalPain = CHAIN.reduce((s, r) => {
      const ceLoss = Math.max(0, row.strike - r.strike) * r.ce.oi
      const peLoss = Math.max(0, r.strike - row.strike) * r.pe.oi
      return s + ceLoss + peLoss
    }, 0)
    return totalPain < best.pain ? { strike: row.strike, pain: totalPain } : best
  }, { strike: ATM, pain: Infinity }).strike

  return (
    <div className="flex flex-col h-full">
      {/* Header */}
      <div className="flex flex-wrap items-center gap-3 px-4 py-3 border-b border-surface-500 bg-surface-100">
        <BarChart3 className="w-4 h-4 text-brand flex-shrink-0" />
        <h2 className="text-sm font-semibold text-white">Options Chain</h2>

        <select value={index} onChange={(e) => setIndex(e.target.value)}
          className="bg-surface-300 border border-surface-500 rounded text-xs text-gray-300 px-2 py-1">
          <option>NIFTY</option><option>BANKNIFTY</option><option>FINNIFTY</option><option>MIDCPNIFTY</option>
        </select>

        <select value={expiry} onChange={(e) => setExpiry(e.target.value)}
          className="bg-surface-300 border border-surface-500 rounded text-xs text-gray-300 px-2 py-1">
          <option value="WEEKLY">Weekly (Current)</option>
          <option value="MONTHLY">Monthly</option>
          <option value="NEXT">Next Week</option>
        </select>

        {/* Stats */}
        <div className="flex gap-3 ml-auto text-xs">
          <div className="text-center">
            <p className="text-gray-500 text-[10px]">Spot</p>
            <p className="font-mono font-bold text-white">{SPOT.toLocaleString('en-IN')}</p>
          </div>
          <div className="text-center">
            <p className="text-gray-500 text-[10px]">PCR</p>
            <p className={cn('font-mono font-bold', parseFloat(totalPCR) > 1.2 ? 'text-bear' : parseFloat(totalPCR) < 0.8 ? 'text-bull' : 'text-warn')}>
              {totalPCR}
            </p>
          </div>
          <div className="text-center">
            <p className="text-gray-500 text-[10px]">Max Pain</p>
            <p className="font-mono font-bold text-warn">{maxPainStrike.toLocaleString('en-IN')}</p>
          </div>
          <div className="text-center">
            <p className="text-gray-500 text-[10px]">India VIX</p>
            <p className="font-mono font-bold text-bull">13.85</p>
          </div>
        </div>

        <div className="flex gap-1">
          {(['chain','chart'] as const).map((v) => (
            <button key={v} onClick={() => setView(v)}
              className={cn('px-2.5 py-1 text-[10px] rounded border transition-colors capitalize',
                view === v ? 'border-brand bg-brand/10 text-brand' : 'border-surface-500 text-gray-400'
              )}
            >{v}</button>
          ))}
        </div>
      </div>

      {view === 'chart' ? (
        <div className="flex-1 p-4">
          <p className="text-xs text-gray-400 mb-3">Open Interest by Strike — {index} ({expiry})</p>
          <ResponsiveContainer width="100%" height="90%">
            <BarChart data={oiChartData} margin={{ left: -10, bottom: 20 }}>
              <CartesianGrid strokeDasharray="3 3" stroke="#2e3248" />
              <XAxis dataKey="strike" tick={{ fontSize: 9, fill: '#6b7280' }} angle={-45} textAnchor="end" />
              <YAxis tick={{ fontSize: 9, fill: '#6b7280' }} tickFormatter={(v) => `${v}L`} />
              <Tooltip
                contentStyle={{ background: '#1a1d2e', border: '1px solid #3d4267', borderRadius: 8, fontSize: 11 }}
                formatter={(v: any) => [`${v}L`, '']}
              />
              <Legend wrapperStyle={{ fontSize: 10 }} />
              <Bar dataKey="CE OI" fill="#ef4444" radius={[2, 2, 0, 0]} />
              <Bar dataKey="PE OI" fill="#22c55e" radius={[2, 2, 0, 0]} />
            </BarChart>
          </ResponsiveContainer>
        </div>
      ) : (
        <div className="flex-1 overflow-auto">
          <table className="w-full text-xs border-collapse">
            <thead className="sticky top-0 bg-surface-200 z-10">
              <tr>
                {/* CE columns */}
                {['OI Chg','OI','Vol','IV','Bid','LTP','Ask','Δ','Θ'].map((h) => (
                  <th key={`ce-${h}`} className="px-2 py-2 text-right text-bear/70 font-medium border-b border-surface-500">{h}</th>
                ))}
                <th className="px-3 py-2 text-center font-bold text-white border-b border-surface-500 bg-surface-400 sticky">STRIKE</th>
                {/* PE columns */}
                {['Θ','Δ','Bid','LTP','Ask','IV','Vol','OI','OI Chg'].map((h) => (
                  <th key={`pe-${h}`} className="px-2 py-2 text-left text-bull/70 font-medium border-b border-surface-500">{h}</th>
                ))}
              </tr>
            </thead>
            <tbody>
              {CHAIN.map((row) => (
                <tr key={row.strike}
                  className={cn(
                    'border-b border-surface-500/30 hover:bg-surface-400/30 transition-colors',
                    row.isAtm && 'bg-brand/5 border-brand/20'
                  )}
                >
                  {/* CE side (right-align) */}
                  <td className={cn('px-2 py-1.5 text-right font-mono', row.ce.oiChange >= 0 ? 'text-bull' : 'text-bear')}>
                    {(row.ce.oiChange / 100).toFixed(0)}K
                  </td>
                  <td className="px-2 py-1.5 text-right font-mono text-gray-300">
                    <div className="flex items-center justify-end gap-1.5">
                      <OIBar value={row.ce.oi} max={maxOI} color="bg-bear" />
                      {(row.ce.oi / 100_000).toFixed(1)}L
                    </div>
                  </td>
                  <td className="px-2 py-1.5 text-right text-gray-400 font-mono">{(row.ce.volume / 1000).toFixed(0)}K</td>
                  <td className="px-2 py-1.5 text-right text-gray-300 font-mono">{row.ce.iv}%</td>
                  <td className="px-2 py-1.5 text-right text-gray-500 font-mono">{row.ce.bid}</td>
                  <td className="px-2 py-1.5 text-right font-mono font-bold text-white">{row.ce.ltp}</td>
                  <td className="px-2 py-1.5 text-right text-gray-500 font-mono">{row.ce.ask}</td>
                  <td className="px-2 py-1.5 text-right font-mono text-gray-400">{row.ce.delta.toFixed(2)}</td>
                  <td className="px-2 py-1.5 text-right font-mono text-bear">{row.ce.theta.toFixed(1)}</td>

                  {/* Strike */}
                  <td className={cn(
                    'px-3 py-1.5 text-center font-bold font-mono sticky bg-surface-300',
                    row.isAtm ? 'text-brand text-[13px]' : 'text-gray-200'
                  )}>
                    {row.strike.toLocaleString('en-IN')}
                    {row.isAtm && <span className="ml-1 text-[9px] text-brand">ATM</span>}
                  </td>

                  {/* PE side (left-align) */}
                  <td className="px-2 py-1.5 text-left font-mono text-bear">{row.pe.theta.toFixed(1)}</td>
                  <td className="px-2 py-1.5 text-left font-mono text-gray-400">{row.pe.delta.toFixed(2)}</td>
                  <td className="px-2 py-1.5 text-left text-gray-500 font-mono">{row.pe.bid}</td>
                  <td className="px-2 py-1.5 text-left font-mono font-bold text-white">{row.pe.ltp}</td>
                  <td className="px-2 py-1.5 text-left text-gray-500 font-mono">{row.pe.ask}</td>
                  <td className="px-2 py-1.5 text-left text-gray-300 font-mono">{row.pe.iv}%</td>
                  <td className="px-2 py-1.5 text-left text-gray-400 font-mono">{(row.pe.volume / 1000).toFixed(0)}K</td>
                  <td className="px-2 py-1.5 text-left font-mono text-gray-300">
                    <div className="flex items-center gap-1.5">
                      {(row.pe.oi / 100_000).toFixed(1)}L
                      <OIBar value={row.pe.oi} max={maxOI} color="bg-bull" />
                    </div>
                  </td>
                  <td className={cn('px-2 py-1.5 text-left font-mono', row.pe.oiChange >= 0 ? 'text-bull' : 'text-bear')}>
                    {(row.pe.oiChange / 100).toFixed(0)}K
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
    </div>
  )
}
