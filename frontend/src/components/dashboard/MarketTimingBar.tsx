import { useEffect, useState } from 'react'
import { Clock, TrendingUp, Activity, Globe, Zap, AlertCircle } from 'lucide-react'

interface SessionStatus {
  name: string
  label: string
  status: 'OPEN' | 'CLOSED' | 'PRE' | 'UPCOMING'
  nextEvent: string
  minutesTo: number
  color: string
  isActive: boolean
}

interface MarketTimingBarProps {
  onTriggerFired?: (trigger: string, analysis: string) => void
}

/** IST offset from UTC in minutes */
const IST_OFFSET = 5.5 * 60

function nowIST(): Date {
  const utc = new Date()
  return new Date(utc.getTime() + IST_OFFSET * 60_000)
}

function minuteOfDay(d: Date): number {
  return d.getUTCHours() * 60 + d.getUTCMinutes()
}

const SESSION_TIMES = {
  MCX_OPEN:       9 * 60 + 0,   // 09:00
  NSE_PRE:        8 * 60 + 45,  // 08:45
  NSE_OPEN:       9 * 60 + 15,  // 09:15
  NSE_GOLDEN_END: 9 * 60 + 45,  // 09:45
  NSE_CLOSE:     15 * 60 + 30,  // 15:30
  MCX_EVENING:   17 * 60 + 0,   // 17:00
  US_PRE:        19 * 60 + 0,   // 19:00 (DST)
  US_OPEN:       19 * 60 + 30,  // 19:30 (DST)
  MCX_CLOSE:     23 * 60 + 30,  // 23:30
}

function getSessionStatuses(): SessionStatus[] {
  const ist  = nowIST()
  const min  = minuteOfDay(ist)
  const dow  = ist.getUTCDay()  // 0=Sun, 6=Sat
  const isWeekday = dow >= 1 && dow <= 5
  const isSat     = dow === 6

  const mcxOpen    = (isWeekday || isSat) && min >= SESSION_TIMES.MCX_OPEN && min < SESSION_TIMES.MCX_CLOSE
  const nseOpen    = isWeekday && min >= SESSION_TIMES.NSE_OPEN && min < SESSION_TIMES.NSE_CLOSE
  const isGolden   = isWeekday && min >= SESSION_TIMES.NSE_OPEN && min < SESSION_TIMES.NSE_GOLDEN_END
  const mcxEvening = (isWeekday || isSat) && min >= SESSION_TIMES.MCX_EVENING && min < SESSION_TIMES.MCX_CLOSE
  const usOpen     = isWeekday && (min >= SESSION_TIMES.US_OPEN || min < 2 * 60)  // overnight

  function minsTo(target: number): number {
    let diff = target - min
    if (diff < 0) diff += 24 * 60
    return diff
  }

  return [
    {
      name: 'MCX',
      label: mcxOpen ? (mcxEvening ? 'MCX Evening' : 'MCX Open') : 'MCX',
      status: mcxOpen ? 'OPEN' : min < SESSION_TIMES.MCX_OPEN ? 'UPCOMING' : 'CLOSED',
      nextEvent: mcxOpen ? 'Closes 11:30 PM' : 'Opens 9:00 AM',
      minutesTo: mcxOpen ? minsTo(SESSION_TIMES.MCX_CLOSE) : minsTo(SESSION_TIMES.MCX_OPEN),
      color: 'text-yellow-400',
      isActive: mcxOpen,
    },
    {
      name: 'NSE',
      label: isGolden ? '🔥 Golden Hour' : nseOpen ? 'NSE Open' : min < SESSION_TIMES.NSE_OPEN ? 'NSE Pre-Open' : 'NSE',
      status: nseOpen ? 'OPEN' : min >= SESSION_TIMES.NSE_PRE && min < SESSION_TIMES.NSE_OPEN ? 'PRE' : min < SESSION_TIMES.NSE_OPEN ? 'UPCOMING' : 'CLOSED',
      nextEvent: nseOpen ? (isGolden ? 'Golden hour ends 9:45' : 'Closes 3:30 PM') : 'Opens 9:15 AM',
      minutesTo: nseOpen ? minsTo(SESSION_TIMES.NSE_CLOSE) : minsTo(SESSION_TIMES.NSE_OPEN),
      color: isGolden ? 'text-orange-400' : 'text-emerald-400',
      isActive: nseOpen,
    },
    {
      name: 'US',
      label: usOpen ? 'US Open' : min >= SESSION_TIMES.US_PRE ? 'US Pre-Mkt' : 'NYSE/NASDAQ',
      status: usOpen ? 'OPEN' : min >= SESSION_TIMES.US_PRE ? 'PRE' : 'UPCOMING',
      nextEvent: usOpen ? 'Closes ~1:30 AM' : 'Opens ~7:30 PM',
      minutesTo: usOpen ? minsTo(1 * 60 + 30) : minsTo(SESSION_TIMES.US_OPEN),
      color: 'text-blue-400',
      isActive: usOpen,
    },
  ]
}

/** Returns countdown string "2h 15m" or "45m" */
function countdown(minutes: number): string {
  if (minutes < 1)    return 'NOW'
  if (minutes < 60)   return `${minutes}m`
  return `${Math.floor(minutes / 60)}h ${minutes % 60}m`
}

export default function MarketTimingBar({ onTriggerFired }: MarketTimingBarProps) {
  const [sessions, setSessions]   = useState<SessionStatus[]>(getSessionStatuses())
  const [istTime, setIstTime]     = useState('')
  const [lastTrigger, setLastTrigger] = useState('')
  const [pulse, setPulse]         = useState(false)

  // SSE listener for scheduled trigger events
  useEffect(() => {
    const es = new EventSource('/api/v1/market/timing/stream')
    es.onmessage = (e) => {
      try {
        const data = JSON.parse(e.data)
        if (data.trigger && onTriggerFired) {
          onTriggerFired(data.trigger, data.analysis)
          setLastTrigger(data.title)
          setPulse(true)
          setTimeout(() => setPulse(false), 3000)
        }
      } catch { /* ignore parse errors */ }
    }
    return () => es.close()
  }, [onTriggerFired])

  // Update session statuses every 30 seconds
  useEffect(() => {
    const tick = () => {
      setSessions(getSessionStatuses())
      const ist = nowIST()
      setIstTime(
        ist.toLocaleTimeString('en-IN', { hour: '2-digit', minute: '2-digit', second: '2-digit', hour12: false })
      )
    }
    tick()
    const id = setInterval(tick, 30_000)
    return () => clearInterval(id)
  }, [])

  const anyOpen = sessions.some(s => s.isActive)

  return (
    <div className="bg-surface-200 border-b border-surface-300">
      {/* Main timing bar */}
      <div className="flex items-center gap-0 overflow-x-auto px-2 py-1.5">
        {/* IST Clock */}
        <div className="flex items-center gap-1.5 px-3 py-1 border-r border-surface-300 shrink-0">
          <Clock className="w-3.5 h-3.5 text-surface-500" />
          <span className="text-xs font-mono text-surface-400">{istTime}</span>
          <span className="text-xs text-surface-500">IST</span>
        </div>

        {/* Session pills */}
        {sessions.map(session => (
          <div
            key={session.name}
            className={`flex items-center gap-2 px-3 py-1 border-r border-surface-300 shrink-0 transition-all ${
              session.isActive ? 'bg-surface-300/50' : ''
            }`}
          >
            {/* Status dot */}
            <span className={`w-2 h-2 rounded-full shrink-0 ${
              session.status === 'OPEN'     ? `${session.color.replace('text-', 'bg-')} animate-pulse-fast` :
              session.status === 'PRE'      ? 'bg-yellow-500/60' :
              session.status === 'UPCOMING' ? 'bg-surface-500/40' :
              'bg-surface-600/30'
            }`} />

            {/* Label */}
            <span className={`text-xs font-medium ${
              session.isActive ? session.color : 'text-surface-500'
            }`}>
              {session.label}
            </span>

            {/* Countdown / status */}
            <span className="text-xs text-surface-500">
              {session.status === 'OPEN'
                ? `closes in ${countdown(session.minutesTo)}`
                : session.status === 'PRE'
                ? 'pre-open'
                : `opens in ${countdown(session.minutesTo)}`}
            </span>
          </div>
        ))}

        {/* Active trigger notification */}
        {lastTrigger && (
          <div className={`flex items-center gap-1.5 px-3 py-1 ml-2 rounded ${
            pulse ? 'bg-brand/20 border border-brand/40 animate-pulse' : 'bg-surface-300/50'
          }`}>
            <Zap className="w-3 h-3 text-brand" />
            <span className="text-xs text-brand">{lastTrigger}</span>
          </div>
        )}

        {/* Overall market status badge */}
        <div className="ml-auto px-3 shrink-0">
          <span className={`text-xs px-2 py-0.5 rounded-full font-medium ${
            anyOpen
              ? 'bg-bull/20 text-bull border border-bull/30'
              : 'bg-surface-400/20 text-surface-500 border border-surface-400/20'
          }`}>
            {anyOpen ? '● MARKETS OPEN' : '○ MARKETS CLOSED'}
          </span>
        </div>
      </div>

      {/* High-ROI trigger events row */}
      <TriggerEventsRow />
    </div>
  )
}

/** Shows the upcoming scheduled triggers with countdown */
function TriggerEventsRow() {
  const ist = nowIST()
  const min = minuteOfDay(ist)
  const dow = ist.getUTCDay()

  const triggers = [
    { time: SESSION_TIMES.MCX_OPEN,     label: '🟡 MCX Open',      days: [1,2,3,4,5,6] },
    { time: SESSION_TIMES.NSE_OPEN,     label: '🟢 NSE Open',      days: [1,2,3,4,5] },
    { time: SESSION_TIMES.NSE_OPEN + 15,label: '🔥 Golden Hour',   days: [1,2,3,4,5] },
    { time: SESSION_TIMES.MCX_EVENING,  label: '🌆 MCX Evening',   days: [1,2,3,4,5,6] },
    { time: SESSION_TIMES.US_PRE,       label: '🇺🇸 US Pre-Mkt',   days: [1,2,3,4,5] },
    { time: SESSION_TIMES.US_OPEN,      label: '🔔 US Open',       days: [1,2,3,4,5] },
    { time: SESSION_TIMES.US_OPEN + 30, label: '🛢️ EIA (Wed)',      days: [3] },  // Wednesday only
  ]

  const upcoming = triggers
    .filter(t => t.days.includes(dow))
    .map(t => ({ ...t, minsTo: ((t.time - min + 24 * 60) % (24 * 60)) }))
    .filter(t => t.minsTo > 0 && t.minsTo < 180)  // only show triggers in next 3 hours
    .sort((a, b) => a.minsTo - b.minsTo)
    .slice(0, 4)

  if (upcoming.length === 0) return null

  return (
    <div className="flex items-center gap-2 px-3 py-1 border-t border-surface-300/50 bg-surface-100/30">
      <Activity className="w-3 h-3 text-surface-500 shrink-0" />
      <span className="text-xs text-surface-500 shrink-0">Next triggers:</span>
      <div className="flex items-center gap-3 overflow-x-auto">
        {upcoming.map((t, i) => (
          <div key={i} className="flex items-center gap-1 shrink-0">
            <span className="text-xs text-surface-400">{t.label}</span>
            <span className="text-xs font-mono text-brand">
              {t.minsTo < 2 ? 'NOW' : `in ${Math.floor(t.minsTo / 60) > 0 ? Math.floor(t.minsTo / 60) + 'h ' : ''}${t.minsTo % 60}m`}
            </span>
          </div>
        ))}
      </div>
    </div>
  )
}
