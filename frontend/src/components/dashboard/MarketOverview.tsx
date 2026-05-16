import { cn } from '@/lib/utils'
import { TrendingUp, TrendingDown, Minus, Activity } from 'lucide-react'
import {
  ResponsiveContainer, AreaChart, Area, XAxis, YAxis,
  Tooltip, CartesianGrid
} from 'recharts'

// Mock intraday data — production: fetched via React Query from /api/v1/candles
const mockIntradayData = Array.from({ length: 75 }, (_, i) => {
  const base  = 22_400
  const noise = Math.sin(i * 0.3) * 80 + Math.random() * 40 - 20
  return {
    time:  `${9 + Math.floor((i * 6) / 60)}:${String((i * 6) % 60).padStart(2, '0')}`,
    value: Math.round(base + noise),
  }
})

const INDICES = [
  { sym: 'NIFTY 50',     val: 22_485.30,  chg: +43.25,  pct: +0.19,  vol: '₹18,420 Cr' },
  { sym: 'BANK NIFTY',   val: 48_312.15,  chg: -87.30,  pct: -0.18,  vol: '₹9,812 Cr'  },
  { sym: 'FIN NIFTY',    val: 21_890.50,  chg: +154.60, pct: +0.71,  vol: '₹2,341 Cr'  },
  { sym: 'MIDCP NIFTY',  val: 12_445.80,  chg: +88.20,  pct: +0.71,  vol: '₹890 Cr'    },
  { sym: 'MCX GOLD',     val: 72_845,     chg: +398,    pct: +0.55,  vol: '₹4,210 Cr'  },
  { sym: 'MCX SILVER',   val: 85_430,     chg: +692,    pct: +0.82,  vol: '₹1,892 Cr'  },
  { sym: 'MCX CRUDE',    val: 6_832,      chg: -86,     pct: -1.24,  vol: '₹3,120 Cr'  },
  { sym: 'INDIA VIX',    val: 13.85,      chg: -0.64,   pct: -4.42,  vol: '—'          },
]

function IndexCard({ sym, val, chg, pct, vol }: typeof INDICES[0]) {
  const up = chg >= 0
  return (
    <div className="bg-surface-300 border border-surface-500 rounded-lg p-3 hover:border-brand/40 transition-colors">
      <div className="flex items-start justify-between mb-1">
        <span className="text-[11px] font-medium text-gray-400 uppercase tracking-wide">{sym}</span>
        {up
          ? <TrendingUp  className="w-3.5 h-3.5 text-bull" />
          : pct === 0
            ? <Minus className="w-3.5 h-3.5 text-gray-400" />
            : <TrendingDown className="w-3.5 h-3.5 text-bear" />
        }
      </div>
      <p className="text-base font-bold font-mono text-white">{val.toLocaleString('en-IN')}</p>
      <div className="flex items-center justify-between mt-1">
        <span className={cn('text-xs font-mono font-medium', up ? 'text-bull' : pct === 0 ? 'text-gray-400' : 'text-bear')}>
          {up ? '+' : ''}{chg.toLocaleString('en-IN')} ({up ? '+' : ''}{pct.toFixed(2)}%)
        </span>
        <span className="text-[10px] text-gray-500">{vol}</span>
      </div>
    </div>
  )
}

const CustomTooltip = ({ active, payload, label }: any) => {
  if (!active || !payload?.length) return null
  return (
    <div className="bg-surface-100 border border-surface-500 rounded-lg px-3 py-2 text-xs">
      <p className="text-gray-400 mb-1">{label}</p>
      <p className="font-mono font-bold text-white">{payload[0].value.toLocaleString('en-IN')}</p>
    </div>
  )
}

export function MarketOverview() {
  return (
    <div className="space-y-4">
      {/* Index cards grid */}
      <div className="grid grid-cols-2 sm:grid-cols-4 gap-3">
        {INDICES.map((idx) => <IndexCard key={idx.sym} {...idx} />)}
      </div>

      {/* Nifty intraday chart */}
      <div className="bg-surface-300 border border-surface-500 rounded-lg p-4">
        <div className="flex items-center justify-between mb-4">
          <div>
            <h3 className="text-sm font-semibold text-white flex items-center gap-2">
              <Activity className="w-4 h-4 text-brand" />
              NIFTY 50 — Intraday (5-min)
            </h3>
            <p className="text-xs text-gray-400 mt-0.5">9:15 AM – 3:30 PM IST</p>
          </div>
          <div className="flex gap-2">
            {['1m','5m','15m','1H','1D'].map((tf) => (
              <button key={tf}
                className={cn(
                  'px-2 py-0.5 text-[10px] rounded border transition-colors',
                  tf === '5m'
                    ? 'border-brand bg-brand/10 text-brand'
                    : 'border-surface-500 text-gray-400 hover:border-brand/40'
                )}
              >
                {tf}
              </button>
            ))}
          </div>
        </div>

        <ResponsiveContainer width="100%" height={180}>
          <AreaChart data={mockIntradayData} margin={{ top: 5, right: 5, left: -20, bottom: 0 }}>
            <defs>
              <linearGradient id="niftyGrad" x1="0" y1="0" x2="0" y2="1">
                <stop offset="5%"  stopColor="#6366f1" stopOpacity={0.25} />
                <stop offset="95%" stopColor="#6366f1" stopOpacity={0}    />
              </linearGradient>
            </defs>
            <CartesianGrid strokeDasharray="3 3" stroke="#2e3248" vertical={false} />
            <XAxis
              dataKey="time" tick={{ fontSize: 9, fill: '#6b7280' }}
              tickLine={false} axisLine={false} interval={14}
            />
            <YAxis
              domain={['auto', 'auto']} tick={{ fontSize: 9, fill: '#6b7280' }}
              tickLine={false} axisLine={false}
              tickFormatter={(v) => v.toLocaleString('en-IN')}
            />
            <Tooltip content={<CustomTooltip />} />
            <Area
              type="monotone" dataKey="value" stroke="#6366f1" strokeWidth={1.5}
              fill="url(#niftyGrad)" dot={false}
            />
          </AreaChart>
        </ResponsiveContainer>
      </div>
    </div>
  )
}
