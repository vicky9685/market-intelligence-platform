import { cn } from '@/lib/utils'
import { useAppStore } from '@/store/useAppStore'
import {
  LayoutDashboard, MessageSquareCode, TrendingUp,
  BarChart3, Shield, Newspaper, Settings, ChevronLeft,
  Activity, Zap, Globe, DollarSign, Target
} from 'lucide-react'

const NAV_ITEMS = [
  { id: 'dashboard',   label: 'Dashboard',        icon: LayoutDashboard },
  { id: 'accurate',    label: '90% Signals',      icon: Target,          highlight: true },
  { id: 'agent',       label: 'AI Agent Chat',    icon: MessageSquareCode },
  { id: 'scanner',     label: 'Market Scanner',   icon: Zap },
  { id: 'signals',     label: 'Signal Feed',      icon: TrendingUp },
  { id: 'currency',    label: 'Currency / FX',    icon: DollarSign },
  { id: 'options',     label: 'Options Chain',    icon: BarChart3 },
  { id: 'risk',        label: 'Risk & P&L',       icon: Shield },
  { id: 'backtest',    label: 'Backtest',         icon: Activity },
  { id: 'sentiment',   label: 'Sentiment',        icon: Newspaper },
  { id: 'deploy',      label: 'Cloud Deploy',     icon: Globe },
  { id: 'settings',    label: 'Settings',         icon: Settings },
]

export function Sidebar() {
  const { activeTab, setActiveTab, isSidebarOpen, toggleSidebar, isConnected } = useAppStore()

  return (
    <aside
      className={cn(
        'flex flex-col bg-surface-100 border-r border-surface-500 transition-all duration-300',
        isSidebarOpen ? 'w-56' : 'w-16'
      )}
    >
      {/* Logo */}
      <div className="flex items-center gap-3 px-4 py-4 border-b border-surface-500">
        <div className="w-8 h-8 rounded-lg bg-brand flex items-center justify-center flex-shrink-0">
          <TrendingUp className="w-4 h-4 text-white" />
        </div>
        {isSidebarOpen && (
          <div className="min-w-0">
            <p className="text-sm font-bold text-white truncate">MIP</p>
            <p className="text-[10px] text-gray-400 truncate">NSE/MCX Intelligence</p>
          </div>
        )}
        <button
          onClick={toggleSidebar}
          className="ml-auto p-1 rounded hover:bg-surface-400 text-gray-400 hover:text-white transition-colors"
        >
          <ChevronLeft className={cn('w-4 h-4 transition-transform', !isSidebarOpen && 'rotate-180')} />
        </button>
      </div>

      {/* Connection status */}
      <div className={cn('flex items-center gap-2 px-4 py-2', !isSidebarOpen && 'justify-center px-2')}>
        <span className={cn('w-2 h-2 rounded-full flex-shrink-0', isConnected ? 'bg-bull animate-pulse' : 'bg-gray-500')} />
        {isSidebarOpen && (
          <span className="text-xs text-gray-400">{isConnected ? 'Live Feed' : 'Disconnected'}</span>
        )}
      </div>

      {/* Nav items */}
      <nav className="flex-1 py-2 space-y-0.5 overflow-y-auto">
        {NAV_ITEMS.map(({ id, label, icon: Icon, highlight }) => (
          <button
            key={id}
            onClick={() => setActiveTab(id)}
            className={cn(
              'w-full flex items-center gap-3 px-4 py-2.5 text-sm transition-all duration-150 rounded-none',
              'hover:bg-surface-400 hover:text-white',
              activeTab === id
                ? highlight
                  ? 'bg-yellow-500/15 text-yellow-400 border-r-2 border-yellow-400 font-medium'
                  : 'bg-brand/10 text-brand border-r-2 border-brand font-medium'
                : highlight
                  ? 'text-yellow-500 hover:text-yellow-300'
                  : 'text-gray-400',
              !isSidebarOpen && 'justify-center px-2'
            )}
            title={!isSidebarOpen ? label : undefined}
          >
            <Icon className={cn('w-4 h-4 flex-shrink-0', highlight && activeTab !== id && 'text-yellow-500')} />
            {isSidebarOpen && (
              <span className="truncate flex items-center gap-1.5">
                {label}
                {highlight && <span className="text-[9px] font-bold px-1 py-0.5 rounded bg-yellow-500/20 text-yellow-400">NEW</span>}
              </span>
            )}
          </button>
        ))}
      </nav>

      {/* Footer */}
      {isSidebarOpen && (
        <div className="px-4 py-3 border-t border-surface-500">
          <p className="text-[10px] text-gray-500">Java 21 + Spring AI</p>
          <p className="text-[10px] text-gray-500">NSE/MCX Platform v1.0</p>
        </div>
      )}
    </aside>
  )
}
