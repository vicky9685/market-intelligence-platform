import { Toaster } from 'react-hot-toast'
import { useAppStore } from '@/store/useAppStore'
import { Sidebar } from '@/components/layout/Sidebar'
import { TopBar }  from '@/components/layout/TopBar'
import { MarketOverview } from '@/components/dashboard/MarketOverview'
import { AgentChat }      from '@/components/agent/AgentChat'
import { SignalFeed }     from '@/components/signals/SignalFeed'
import { OptionsChain }   from '@/components/options/OptionsChain'
import { BacktestPanel }  from '@/components/backtest/BacktestPanel'
import { CloudDeployPanel } from '@/components/deploy/CloudDeployPanel'
import { useSignalFeed }  from '@/hooks/useSSE'
import { Settings, Shield, Newspaper, Zap, BarChart3 } from 'lucide-react'
import { CurrencyTradingPanel } from '@/components/currency/CurrencyTradingPanel'
import { AccurateSignalDashboard } from '@/components/unified/AccurateSignalDashboard'

// Placeholder panels for tabs not yet built
function PlaceholderPanel({ icon: Icon, title, desc }: { icon: any; title: string; desc: string }) {
  return (
    <div className="flex flex-col items-center justify-center h-full gap-4">
      <div className="w-16 h-16 rounded-full bg-brand/10 flex items-center justify-center">
        <Icon className="w-8 h-8 text-brand" />
      </div>
      <div className="text-center">
        <p className="text-white font-semibold">{title}</p>
        <p className="text-sm text-gray-400 mt-1 max-w-xs">{desc}</p>
      </div>
    </div>
  )
}

const PANEL_MAP: Record<string, React.ReactNode> = {
  dashboard: <MarketOverview />,
  agent:     <AgentChat />,
  scanner:   (
    <PlaceholderPanel icon={Zap}
      title="Market Scanner"
      desc="Real-time breakout detection, ORB, VWAP deviation scan, sector rotation — powered by MarketScannerAgent." />
  ),
  signals:   <SignalFeed />,
  accurate:  <AccurateSignalDashboard />,
  options:   <OptionsChain />,
  risk:      (
    <PlaceholderPanel icon={Shield}
      title="Risk & P&L Dashboard"
      desc="Portfolio Greeks aggregation, VaR, margin utilization, position-level P&L — powered by RiskDerivativesAgent." />
  ),
  backtest:  <BacktestPanel />,
  sentiment: (
    <PlaceholderPanel icon={Newspaper}
      title="Sentiment & Macro"
      desc="FII/DII flows, global cues, earnings calendar, RBI/FOMC impact — powered by NewsSentimentAgent." />
  ),
  currency:  <CurrencyTradingPanel />,
  deploy:    <CloudDeployPanel />,
  settings:  (
    <PlaceholderPanel icon={Settings}
      title="Settings"
      desc="Configure LLM provider (Ollama/OpenAI/Groq), API URL, watchlist, refresh interval, and theme." />
  ),
}

export default function App() {
  const { activeTab } = useAppStore()

  // Start SSE signal feed
  useSignalFeed()

  const panel = PANEL_MAP[activeTab] ?? PANEL_MAP['dashboard']
  // Dashboard needs scroll; others fill height
  const isScroll = activeTab === 'dashboard' || activeTab === 'backtest' || activeTab === 'currency'
  const isFull   = activeTab === 'accurate'

  return (
    <div className="flex h-screen bg-surface-200 overflow-hidden">
      <Sidebar />

      <div className="flex flex-col flex-1 min-w-0 overflow-hidden">
        <TopBar />

        <main className={isFull ? 'flex-1 overflow-hidden flex flex-col p-0' : isScroll ? 'flex-1 overflow-y-auto p-4' : 'flex-1 overflow-hidden flex flex-col'}>
          {panel}
        </main>
      </div>

      <Toaster
        position="bottom-right"
        toastOptions={{
          style: {
            background: '#1a1d2e',
            color:      '#e5e7eb',
            border:     '1px solid #3d4267',
            fontSize:   '12px',
          },
        }}
      />
    </div>
  )
}
