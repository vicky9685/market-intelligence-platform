import { Bell, Search, RefreshCw, Clock } from 'lucide-react'
import { useAppStore } from '@/store/useAppStore'
import { useState, useEffect } from 'react'
import { cn } from '@/lib/utils'

// Live ticker data (mock — in production comes from SSE)
const TICKER_ITEMS = [
  { sym: 'NIFTY',    val: 22_485.30, chg: +0.43 },
  { sym: 'BANKNIFTY',val: 48_312.15, chg: -0.18 },
  { sym: 'FINNIFTY', val: 21_890.50, chg: +0.71 },
  { sym: 'SENSEX',   val: 73_921.00, chg: +0.38 },
  { sym: 'GOLD',     val: 72_845.00, chg: +0.55 },
  { sym: 'SILVER',   val: 85_430.00, chg: +0.82 },
  { sym: 'CRUDEOIL', val:  6_832.00, chg: -1.24 },
  { sym: 'NATURALGAS', val: 218.50,  chg: +2.10 },
  { sym: 'USDINR',   val:   83.42,   chg: -0.06 },
  { sym: 'VIX',      val:   13.85,   chg: -4.32 },
]

export function TopBar() {
  const { isConnected, config } = useAppStore()
  const [time, setTime] = useState(new Date())
  const [tickerOffset, setTickerOffset] = useState(0)

  useEffect(() => {
    const t = setInterval(() => setTime(new Date()), 1000)
    return () => clearInterval(t)
  }, [])

  // IST time
  const istTime = time.toLocaleTimeString('en-IN', {
    timeZone: 'Asia/Kolkata', hour: '2-digit', minute: '2-digit', second: '2-digit'
  })
  const isMarketOpen = (() => {
    const h = parseInt(istTime.split(':')[0])
    const m = parseInt(istTime.split(':')[1])
    const mins = h * 60 + m
    return mins >= 555 && mins <= 930 // 9:15 – 15:30
  })()

  return (
    <header className="h-14 bg-surface-100 border-b border-surface-500 flex flex-col">
      {/* Live ticker strip */}
      <div className="h-6 bg-surface-200 overflow-hidden flex items-center border-b border-surface-500">
        <div className="flex gap-6 animate-ticker-scroll whitespace-nowrap px-4">
          {[...TICKER_ITEMS, ...TICKER_ITEMS].map((item, i) => (
            <span key={i} className="flex items-center gap-1.5 text-xs font-mono">
              <span className="text-gray-300 font-medium">{item.sym}</span>
              <span className="text-white">{item.val.toLocaleString('en-IN')}</span>
              <span className={cn('text-xs', item.chg >= 0 ? 'text-bull' : 'text-bear')}>
                {item.chg >= 0 ? '▲' : '▼'} {Math.abs(item.chg).toFixed(2)}%
              </span>
            </span>
          ))}
        </div>
      </div>

      {/* Main topbar */}
      <div className="flex-1 flex items-center gap-4 px-4">
        {/* Market status */}
        <div className="flex items-center gap-1.5">
          <span className={cn(
            'w-2 h-2 rounded-full',
            isMarketOpen ? 'bg-bull animate-pulse-fast' : 'bg-gray-500'
          )} />
          <span className={cn('text-xs font-medium', isMarketOpen ? 'text-bull' : 'text-gray-400')}>
            {isMarketOpen ? 'NSE OPEN' : 'MARKET CLOSED'}
          </span>
        </div>

        <div className="w-px h-4 bg-surface-500" />

        {/* Clock IST */}
        <div className="flex items-center gap-1.5 text-xs text-gray-400 font-mono">
          <Clock className="w-3 h-3" />
          <span>{istTime} IST</span>
        </div>

        {/* Search */}
        <div className="flex-1 max-w-xs relative">
          <Search className="w-3.5 h-3.5 absolute left-2.5 top-1/2 -translate-y-1/2 text-gray-500" />
          <input
            className="w-full bg-surface-300 border border-surface-500 rounded-md pl-8 pr-3 py-1.5
                       text-xs text-gray-200 placeholder-gray-500 focus:outline-none focus:border-brand
                       transition-colors"
            placeholder="Search symbol… NIFTY, BANKNIFTY, GOLD"
          />
        </div>

        <div className="ml-auto flex items-center gap-3">
          {/* LLM badge */}
          <span className="px-2 py-0.5 rounded-full bg-brand/20 text-brand text-[10px] font-medium uppercase tracking-wide">
            {config.llmProvider} · {config.llmModel}
          </span>

          {/* Feed status */}
          <div className="flex items-center gap-1.5">
            <RefreshCw className={cn('w-3.5 h-3.5', isConnected ? 'text-bull animate-spin' : 'text-gray-500')} />
            <span className="text-xs text-gray-400">{isConnected ? 'Live' : 'Offline'}</span>
          </div>

          <button className="relative p-1.5 rounded hover:bg-surface-400 text-gray-400 hover:text-white transition-colors">
            <Bell className="w-4 h-4" />
            <span className="absolute top-0.5 right-0.5 w-1.5 h-1.5 rounded-full bg-brand" />
          </button>
        </div>
      </div>
    </header>
  )
}
