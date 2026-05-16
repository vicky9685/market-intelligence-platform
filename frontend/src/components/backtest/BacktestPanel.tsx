import { useState } from 'react'
import { Activity, Play, ChevronDown } from 'lucide-react'
import { cn } from '@/lib/utils'
import {
  ResponsiveContainer, AreaChart, Area, BarChart, Bar,
  XAxis, YAxis, Tooltip, CartesianGrid, ReferenceLine, Legend
} from 'recharts'

// Demo backtest results
const EQUITY_CURVE = Array.from({ length: 60 }, (_, i) => {
  const trend  = i * 1400
  const noise  = Math.sin(i * 0.7) * 8000 + Math.random() * 5000
  const dd     = i > 20 && i < 28 ? -15000 : 0
  return {
    date:   `${2024}-${String(Math.floor(i / 5) + 1).padStart(2, '0')}-${String((i % 5) * 5 + 5).padStart(2, '0')}`,
    equity: Math.round(100_000 + trend + noise + dd),
  }
})

const MONTHLY_RETURNS = [
  { month: 'Jan', return: 4.2 }, { month: 'Feb', return: -1.8 },
  { month: 'Mar', return: 6.5 }, { month: 'Apr', return: 2.1  },
  { month: 'May', return: -3.2 },{ month: 'Jun', return: 8.4  },
  { month: 'Jul', return: 1.9 }, { month: 'Aug', return: 5.3  },
  { month: 'Sep', return: -2.1 },{ month: 'Oct', return: 7.2  },
  { month: 'Nov', return: 3.8 }, { month: 'Dec', return: 4.6  },
]

const FOLD_DATA = [
  { fold: 'Fold 1', inSample: 12.4, outOfSample: 8.2 },
  { fold: 'Fold 2', inSample: 9.8,  outOfSample: -3.1 },
  { fold: 'Fold 3', inSample: 15.2, outOfSample: 12.4 },
  { fold: 'Fold 4', inSample: 11.1, outOfSample: 5.6  },
  { fold: 'Fold 5', inSample: 8.6,  outOfSample: -1.8 },
  { fold: 'Fold 6', inSample: 13.9, outOfSample: 9.3  },
]

const METRICS = [
  { label: 'Total Return',    value: '+30.6%',  color: 'text-bull'   },
  { label: 'Ann. Return',     value: '+15.3%',  color: 'text-bull'   },
  { label: 'Max Drawdown',    value: '-18.5%',  color: 'text-bear'   },
  { label: 'Sharpe Ratio',    value: '1.42',    color: 'text-brand'  },
  { label: 'Sortino Ratio',   value: '2.18',    color: 'text-brand'  },
  { label: 'Calmar Ratio',    value: '0.83',    color: 'text-warn'   },
  { label: 'Win Rate',        value: '58.2%',   color: 'text-bull'   },
  { label: 'Profit Factor',   value: '1.74',    color: 'text-bull'   },
  { label: 'Total Trades',    value: '284',     color: 'text-gray-200'},
  { label: 'Avg Win',         value: '₹4,820',  color: 'text-bull'   },
  { label: 'Avg Loss',        value: '₹2,760',  color: 'text-bear'   },
  { label: 'Expectancy',      value: '₹1,652',  color: 'text-bull'   },
]

function MetricCard({ label, value, color }: typeof METRICS[0]) {
  return (
    <div className="bg-surface-300 border border-surface-500 rounded-lg p-3">
      <p className="text-[10px] text-gray-500 uppercase tracking-wide mb-1">{label}</p>
      <p className={cn('text-base font-bold font-mono', color)}>{value}</p>
    </div>
  )
}

export function BacktestPanel() {
  const [symbol,   setSymbol]   = useState('NIFTY')
  const [strategy, setStrategy] = useState('VWAP_MOMENTUM')
  const [fromDate, setFromDate] = useState('2024-01-01')
  const [toDate,   setToDate]   = useState('2024-12-31')
  const [capital,  setCapital]  = useState('100000')
  const [running,  setRunning]  = useState(false)
  const [hasResults, setHasResults] = useState(true)

  const handleRun = () => {
    setRunning(true)
    setTimeout(() => { setRunning(false); setHasResults(true) }, 2500)
  }

  return (
    <div className="flex flex-col h-full overflow-y-auto">
      {/* Config panel */}
      <div className="px-4 py-3 border-b border-surface-500 bg-surface-100">
        <div className="flex items-center gap-2 mb-3">
          <Activity className="w-4 h-4 text-brand" />
          <h2 className="text-sm font-semibold text-white">Walk-Forward Backtest</h2>
        </div>
        <div className="grid grid-cols-2 sm:grid-cols-3 lg:grid-cols-6 gap-2">
          <div>
            <label className="text-[10px] text-gray-500 block mb-1">Symbol</label>
            <select value={symbol} onChange={(e) => setSymbol(e.target.value)}
              className="w-full bg-surface-300 border border-surface-500 rounded text-xs text-gray-300 px-2 py-1.5">
              <option>NIFTY</option><option>BANKNIFTY</option>
              <option>GOLD</option><option>CRUDEOIL</option>
            </select>
          </div>
          <div>
            <label className="text-[10px] text-gray-500 block mb-1">Strategy</label>
            <select value={strategy} onChange={(e) => setStrategy(e.target.value)}
              className="w-full bg-surface-300 border border-surface-500 rounded text-xs text-gray-300 px-2 py-1.5">
              <option value="VWAP_MOMENTUM">VWAP Momentum</option>
              <option value="SUPERTREND">Supertrend ATR</option>
              <option value="ORBO">ORB Breakout</option>
              <option value="MEAN_REVERSION">Mean Reversion BB</option>
              <option value="IRON_CONDOR">Iron Condor</option>
            </select>
          </div>
          <div>
            <label className="text-[10px] text-gray-500 block mb-1">From Date</label>
            <input type="date" value={fromDate} onChange={(e) => setFromDate(e.target.value)}
              className="w-full bg-surface-300 border border-surface-500 rounded text-xs text-gray-300 px-2 py-1.5" />
          </div>
          <div>
            <label className="text-[10px] text-gray-500 block mb-1">To Date</label>
            <input type="date" value={toDate} onChange={(e) => setToDate(e.target.value)}
              className="w-full bg-surface-300 border border-surface-500 rounded text-xs text-gray-300 px-2 py-1.5" />
          </div>
          <div>
            <label className="text-[10px] text-gray-500 block mb-1">Capital (₹)</label>
            <input type="number" value={capital} onChange={(e) => setCapital(e.target.value)}
              className="w-full bg-surface-300 border border-surface-500 rounded text-xs text-gray-300 px-2 py-1.5"
              placeholder="100000" />
          </div>
          <div className="flex items-end">
            <button onClick={handleRun} disabled={running}
              className="w-full flex items-center justify-center gap-2 py-1.5 px-3
                         bg-brand hover:bg-brand-dark text-white text-xs font-medium rounded
                         disabled:opacity-50 transition-colors">
              {running
                ? <><span className="w-3.5 h-3.5 border-2 border-white/30 border-t-white rounded-full animate-spin" />Running…</>
                : <><Play className="w-3.5 h-3.5" />Run Backtest</>
              }
            </button>
          </div>
        </div>
      </div>

      {hasResults && (
        <div className="p-4 space-y-4">
          {/* Metrics grid */}
          <div className="grid grid-cols-3 sm:grid-cols-4 lg:grid-cols-6 gap-2">
            {METRICS.map((m) => <MetricCard key={m.label} {...m} />)}
          </div>

          {/* Equity curve */}
          <div className="bg-surface-300 border border-surface-500 rounded-lg p-4">
            <p className="text-xs font-medium text-gray-300 mb-3">Equity Curve — {symbol} {strategy.replace(/_/g,' ')}</p>
            <ResponsiveContainer width="100%" height={200}>
              <AreaChart data={EQUITY_CURVE} margin={{ left: -10, right: 10 }}>
                <defs>
                  <linearGradient id="eqGrad" x1="0" y1="0" x2="0" y2="1">
                    <stop offset="5%"  stopColor="#22c55e" stopOpacity={0.2} />
                    <stop offset="95%" stopColor="#22c55e" stopOpacity={0}   />
                  </linearGradient>
                </defs>
                <CartesianGrid strokeDasharray="3 3" stroke="#2e3248" vertical={false} />
                <XAxis dataKey="date" tick={{ fontSize: 9, fill: '#6b7280' }} tickLine={false} axisLine={false} interval={10} />
                <YAxis tick={{ fontSize: 9, fill: '#6b7280' }} tickLine={false} axisLine={false}
                       tickFormatter={(v) => `₹${(v / 1000).toFixed(0)}K`} />
                <Tooltip
                  contentStyle={{ background: '#1a1d2e', border: '1px solid #3d4267', borderRadius: 8, fontSize: 11 }}
                  formatter={(v: any) => [`₹${v.toLocaleString('en-IN')}`, 'Equity']}
                />
                <ReferenceLine y={100_000} stroke="#6b7280" strokeDasharray="4 4" />
                <Area type="monotone" dataKey="equity" stroke="#22c55e" strokeWidth={1.5}
                      fill="url(#eqGrad)" dot={false} />
              </AreaChart>
            </ResponsiveContainer>
          </div>

          {/* Walk-forward folds + Monthly returns side by side */}
          <div className="grid grid-cols-1 lg:grid-cols-2 gap-4">
            <div className="bg-surface-300 border border-surface-500 rounded-lg p-4">
              <p className="text-xs font-medium text-gray-300 mb-3">Walk-Forward Fold Results (OOS)</p>
              <ResponsiveContainer width="100%" height={160}>
                <BarChart data={FOLD_DATA} margin={{ left: -15 }}>
                  <CartesianGrid strokeDasharray="3 3" stroke="#2e3248" />
                  <XAxis dataKey="fold" tick={{ fontSize: 9, fill: '#6b7280' }} />
                  <YAxis tick={{ fontSize: 9, fill: '#6b7280' }} tickFormatter={(v) => `${v}%`} />
                  <Tooltip contentStyle={{ background: '#1a1d2e', border: '1px solid #3d4267', borderRadius: 8, fontSize: 11 }} formatter={(v: any) => [`${v}%`]} />
                  <Legend wrapperStyle={{ fontSize: 10 }} />
                  <Bar dataKey="inSample"     fill="#6366f1" radius={[2,2,0,0]} name="In-Sample" />
                  <Bar dataKey="outOfSample"  radius={[2,2,0,0]} name="Out-of-Sample"
                       fill="none" stroke="none"
                       label={false}
                  >
                    {FOLD_DATA.map((entry, index) => (
                      <rect key={index} fill={entry.outOfSample >= 0 ? '#22c55e' : '#ef4444'} />
                    ))}
                  </Bar>
                </BarChart>
              </ResponsiveContainer>
            </div>

            <div className="bg-surface-300 border border-surface-500 rounded-lg p-4">
              <p className="text-xs font-medium text-gray-300 mb-3">Monthly Returns Heatmap</p>
              <ResponsiveContainer width="100%" height={160}>
                <BarChart data={MONTHLY_RETURNS} margin={{ left: -15 }}>
                  <CartesianGrid strokeDasharray="3 3" stroke="#2e3248" vertical={false} />
                  <XAxis dataKey="month" tick={{ fontSize: 9, fill: '#6b7280' }} />
                  <YAxis tick={{ fontSize: 9, fill: '#6b7280' }} tickFormatter={(v) => `${v}%`} />
                  <Tooltip contentStyle={{ background: '#1a1d2e', border: '1px solid #3d4267', borderRadius: 8, fontSize: 11 }} formatter={(v: any) => [`${v}%`]} />
                  <ReferenceLine y={0} stroke="#6b7280" />
                  <Bar dataKey="return" radius={[2,2,0,0]} name="Monthly Return"
                       fill="#22c55e"
                  />
                </BarChart>
              </ResponsiveContainer>
            </div>
          </div>
        </div>
      )}
    </div>
  )
}
