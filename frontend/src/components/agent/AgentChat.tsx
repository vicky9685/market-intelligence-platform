import { useState, useRef, useEffect } from 'react'
import { Send, StopCircle, Trash2, Bot, User, Loader2, ChevronDown } from 'lucide-react'
import { cn } from '@/lib/utils'
import { useAppStore } from '@/store/useAppStore'
import { useAgentStream } from '@/hooks/useSSE'
import type { AgentMessage, AgentId } from '@/types'

const AGENT_COLORS: Record<AgentId | 'system', string> = {
  'orchestrator':     'text-brand',
  'market-scanner':   'text-bull',
  'risk-derivatives': 'text-warn',
  'signal-strategy':  'text-info',
  'news-sentiment':   'text-gold',
  'system':           'text-gray-400',
}

const AGENT_LABELS: Record<AgentId | 'system', string> = {
  'orchestrator':     '🤖 Orchestrator',
  'market-scanner':   '📡 Market Scanner',
  'risk-derivatives': '⚡ Risk & Derivatives',
  'signal-strategy':  '🎯 Signal Strategy',
  'news-sentiment':   '📰 News Sentiment',
  'system':           '⚙ System',
}

const QUICK_QUERIES = [
  { label: 'Nifty Setup Today',    query: 'What is the best intraday setup for NIFTY today? Include VWAP analysis and key levels.', symbol: 'NIFTY' },
  { label: 'BankNifty Options',    query: 'Analyze BankNifty options chain for this week expiry. Which Iron Condor levels make sense?', symbol: 'BANKNIFTY' },
  { label: 'Gold MCX Analysis',    query: 'Provide complete MCX Gold analysis with entry, stop-loss, and target for swing trade.', symbol: 'GOLD' },
  { label: 'FII/DII Flows',        query: 'What are the latest FII/DII flows and what is their impact on market direction?', symbol: 'NIFTY' },
  { label: 'Backtest VWAP',        query: 'Run a walk-forward backtest of VWAP momentum strategy on NIFTY for last 1 year.', symbol: 'NIFTY' },
  { label: 'Portfolio Greeks',     query: 'Analyze my portfolio Greeks and suggest delta-hedging strategy for current positions.', symbol: 'NIFTY' },
]

function MessageBubble({ msg }: { msg: AgentMessage }) {
  const isUser   = msg.role === 'user'
  const agentKey = (msg.agentId || 'system') as AgentId | 'system'

  return (
    <div className={cn('flex gap-3', isUser && 'flex-row-reverse')}>
      {/* Avatar */}
      <div className={cn(
        'w-7 h-7 rounded-full flex items-center justify-center flex-shrink-0 mt-1',
        isUser ? 'bg-brand/20' : 'bg-surface-400'
      )}>
        {isUser
          ? <User className="w-3.5 h-3.5 text-brand" />
          : <Bot  className="w-3.5 h-3.5 text-gray-300" />
        }
      </div>

      {/* Bubble */}
      <div className={cn('max-w-[82%] space-y-1', isUser && 'items-end')}>
        {!isUser && (
          <p className={cn('text-[10px] font-medium uppercase tracking-wide', AGENT_COLORS[agentKey])}>
            {AGENT_LABELS[agentKey]}
          </p>
        )}
        <div className={cn(
          'rounded-lg px-3 py-2.5 text-sm leading-relaxed',
          isUser
            ? 'bg-brand/20 text-white rounded-tr-none'
            : 'bg-surface-300 border border-surface-500 text-gray-200 rounded-tl-none'
        )}>
          {msg.isStreaming ? (
            <div className="flex items-center gap-2">
              <Loader2 className="w-3 h-3 animate-spin text-brand" />
              <span className="whitespace-pre-wrap">{msg.content}</span>
              <span className="animate-pulse">▋</span>
            </div>
          ) : (
            <pre className="whitespace-pre-wrap font-sans text-sm">{msg.content}</pre>
          )}
        </div>
        <p className="text-[10px] text-gray-500 font-mono">
          {new Date(msg.timestamp).toLocaleTimeString('en-IN', { hour: '2-digit', minute: '2-digit', second: '2-digit' })}
        </p>
      </div>
    </div>
  )
}

export function AgentChat() {
  const { messages, addMessage, clearMessages, selectedSymbol } = useAppStore()
  const { streamAnalysis, cancelStream } = useAgentStream()
  const [input, setInput]     = useState('')
  const [isLoading, setLoading] = useState(false)
  const [objective, setObjective] = useState('INTRADAY')
  const scrollRef = useRef<HTMLDivElement>(null)

  useEffect(() => {
    scrollRef.current?.scrollTo({ top: scrollRef.current.scrollHeight, behavior: 'smooth' })
  }, [messages])

  const handleSend = async () => {
    if (!input.trim() || isLoading) return
    const query = input.trim()
    setInput('')
    setLoading(true)

    addMessage({
      id: crypto.randomUUID(), role: 'user', content: query,
      timestamp: new Date().toISOString(),
    })

    try {
      await streamAnalysis(query, selectedSymbol, objective)
    } finally {
      setLoading(false)
    }
  }

  const handleQuick = async (q: typeof QUICK_QUERIES[0]) => {
    if (isLoading) return
    setLoading(true)
    addMessage({
      id: crypto.randomUUID(), role: 'user', content: q.query,
      timestamp: new Date().toISOString(),
    })
    try {
      await streamAnalysis(q.query, q.symbol, objective)
    } finally {
      setLoading(false)
    }
  }

  return (
    <div className="flex flex-col h-full bg-surface-200">
      {/* Header */}
      <div className="flex items-center justify-between px-4 py-3 border-b border-surface-500 bg-surface-100">
        <div>
          <h2 className="text-sm font-semibold text-white flex items-center gap-2">
            <Bot className="w-4 h-4 text-brand" />
            AI Market Intelligence Agent
          </h2>
          <p className="text-xs text-gray-400">Powered by Spring AI + Multi-Agent Orchestration</p>
        </div>
        <div className="flex items-center gap-2">
          {/* Objective selector */}
          <select
            value={objective}
            onChange={(e) => setObjective(e.target.value)}
            className="bg-surface-300 border border-surface-500 rounded text-xs text-gray-300 px-2 py-1"
          >
            <option value="INTRADAY">Intraday</option>
            <option value="SWING">Swing (2-5D)</option>
            <option value="POSITIONAL">Positional</option>
            <option value="HEDGING">Hedging</option>
          </select>
          <button
            onClick={clearMessages}
            className="p-1.5 rounded hover:bg-surface-400 text-gray-400 hover:text-white transition-colors"
            title="Clear chat"
          >
            <Trash2 className="w-3.5 h-3.5" />
          </button>
        </div>
      </div>

      {/* Quick queries */}
      <div className="flex gap-2 px-4 py-2 overflow-x-auto border-b border-surface-500 bg-surface-100">
        {QUICK_QUERIES.map((q) => (
          <button
            key={q.label}
            onClick={() => handleQuick(q)}
            disabled={isLoading}
            className="flex-shrink-0 px-2.5 py-1 text-[10px] font-medium rounded-full
                       bg-surface-400 text-gray-300 hover:bg-brand/20 hover:text-brand
                       border border-surface-500 hover:border-brand/40 transition-colors disabled:opacity-50"
          >
            {q.label}
          </button>
        ))}
      </div>

      {/* Messages */}
      <div ref={scrollRef} className="flex-1 overflow-y-auto p-4 space-y-4">
        {messages.length === 0 && (
          <div className="flex flex-col items-center justify-center h-full text-center gap-4 py-12">
            <div className="w-16 h-16 rounded-full bg-brand/10 flex items-center justify-center">
              <Bot className="w-8 h-8 text-brand" />
            </div>
            <div>
              <p className="text-white font-semibold">Market Intelligence Agent Ready</p>
              <p className="text-sm text-gray-400 mt-1 max-w-sm">
                Ask about NSE/MCX setups, options strategies, Greeks analysis, FII flows, or run a backtest.
              </p>
            </div>
            <div className="grid grid-cols-2 gap-2 w-full max-w-md">
              {QUICK_QUERIES.slice(0, 4).map((q) => (
                <button
                  key={q.label}
                  onClick={() => handleQuick(q)}
                  className="p-3 bg-surface-300 border border-surface-500 rounded-lg text-left
                             hover:border-brand/40 transition-colors group"
                >
                  <p className="text-xs font-medium text-gray-200 group-hover:text-brand transition-colors">{q.label}</p>
                  <p className="text-[10px] text-gray-500 mt-0.5 line-clamp-1">{q.query.slice(0, 50)}…</p>
                </button>
              ))}
            </div>
          </div>
        )}

        {messages.map((msg) => <MessageBubble key={msg.id} msg={msg} />)}
      </div>

      {/* Input */}
      <div className="p-4 border-t border-surface-500 bg-surface-100">
        <div className="flex gap-2">
          <textarea
            value={input}
            onChange={(e) => setInput(e.target.value)}
            onKeyDown={(e) => {
              if (e.key === 'Enter' && !e.shiftKey) { e.preventDefault(); handleSend() }
            }}
            placeholder="Ask about market setups, options, Greeks, backtest… (Enter to send, Shift+Enter for newline)"
            rows={2}
            className="flex-1 bg-surface-300 border border-surface-500 rounded-lg px-3 py-2
                       text-sm text-gray-200 placeholder-gray-500 resize-none
                       focus:outline-none focus:border-brand transition-colors"
          />
          <div className="flex flex-col gap-2">
            {isLoading ? (
              <button
                onClick={cancelStream}
                className="p-2 rounded-lg bg-bear/20 border border-bear/40 text-bear hover:bg-bear/30 transition-colors"
                title="Stop streaming"
              >
                <StopCircle className="w-5 h-5" />
              </button>
            ) : (
              <button
                onClick={handleSend}
                disabled={!input.trim()}
                className="p-2 rounded-lg bg-brand hover:bg-brand-dark text-white transition-colors
                           disabled:opacity-40 disabled:cursor-not-allowed"
                title="Send (Enter)"
              >
                <Send className="w-5 h-5" />
              </button>
            )}
          </div>
        </div>
        <p className="text-[10px] text-gray-500 mt-1.5 text-right">
          ↵ Send  ·  Shift+↵ New line  ·  Streaming via SSE
        </p>
      </div>
    </div>
  )
}
