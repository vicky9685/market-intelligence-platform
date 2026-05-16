import { create } from 'zustand'
import { persist } from 'zustand/middleware'
import type { AgentMessage, TradingSignal, WatchlistItem, PortfolioSummary, AppConfig } from '@/types'

interface AppState {
  // Config
  config: AppConfig
  setConfig: (config: Partial<AppConfig>) => void

  // Agent chat
  messages: AgentMessage[]
  addMessage: (msg: AgentMessage) => void
  clearMessages: () => void
  updateLastMessage: (content: string) => void

  // Signals
  signals: TradingSignal[]
  addSignal: (signal: TradingSignal) => void
  clearSignals: () => void

  // Watchlist
  watchlist: WatchlistItem[]
  setWatchlist: (items: WatchlistItem[]) => void
  updateTick: (symbol: string, ltp: number, changePct: number) => void

  // Portfolio
  portfolio: PortfolioSummary | null
  setPortfolio: (p: PortfolioSummary) => void

  // UI state
  activeTab: string
  setActiveTab: (tab: string) => void
  isSidebarOpen: boolean
  toggleSidebar: () => void
  isConnected: boolean
  setConnected: (v: boolean) => void
  selectedSymbol: string
  setSelectedSymbol: (s: string) => void
}

export const useAppStore = create<AppState>()(
  persist(
    (set) => ({
      config: {
        apiUrl:            import.meta.env.VITE_API_URL || 'http://localhost:8080',
        llmProvider:       (import.meta.env.VITE_LLM_PROVIDER as any) || 'ollama',
        llmModel:          import.meta.env.VITE_LLM_MODEL || 'llama3.1',
        theme:             'dark',
        refreshIntervalMs: 3000,
        defaultSymbol:     'NIFTY',
        watchlist:         ['NIFTY', 'BANKNIFTY', 'FINNIFTY', 'GOLD', 'SILVER', 'CRUDEOIL'],
      },
      setConfig: (c) => set((s) => ({ config: { ...s.config, ...c } })),

      messages: [],
      addMessage: (msg) =>
        set((s) => ({ messages: [...s.messages.slice(-200), msg] })),
      clearMessages: () => set({ messages: [] }),
      updateLastMessage: (content) =>
        set((s) => {
          const msgs = [...s.messages]
          if (msgs.length && msgs[msgs.length - 1].isStreaming) {
            msgs[msgs.length - 1] = { ...msgs[msgs.length - 1], content, isStreaming: true }
          }
          return { messages: msgs }
        }),

      signals: [],
      addSignal: (sig) =>
        set((s) => ({ signals: [sig, ...s.signals].slice(0, 100) })),
      clearSignals: () => set({ signals: [] }),

      watchlist: [],
      setWatchlist: (items) => set({ watchlist: items }),
      updateTick: (symbol, ltp, changePct) =>
        set((s) => ({
          watchlist: s.watchlist.map((w) =>
            w.symbol === symbol ? { ...w, ltp, change: ltp - w.ltp, changePct } : w
          ),
        })),

      portfolio: null,
      setPortfolio: (p) => set({ portfolio: p }),

      activeTab:       'dashboard',
      setActiveTab:    (tab) => set({ activeTab: tab }),
      isSidebarOpen:   true,
      toggleSidebar:   () => set((s) => ({ isSidebarOpen: !s.isSidebarOpen })),
      isConnected:     false,
      setConnected:    (v) => set({ isConnected: v }),
      selectedSymbol:  'NIFTY',
      setSelectedSymbol: (s) => set({ selectedSymbol: s }),
    }),
    {
      name: 'mip-store',
      partialize: (s) => ({ config: s.config, watchlist: s.watchlist }),
    }
  )
)
