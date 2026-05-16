import { useEffect, useRef, useCallback } from 'react'
import { useAppStore } from '@/store/useAppStore'
import type { AgentMessage } from '@/types'

/**
 * Hook for Server-Sent Events streaming from the Spring AI backend.
 * Handles: agent response streaming, live signal feed, market ticker updates.
 */
export function useAgentStream() {
  const { config, addMessage, updateLastMessage, addSignal, setConnected } = useAppStore()
  const abortRef = useRef<AbortController | null>(null)

  const streamAnalysis = useCallback(
    async (query: string, symbol: string, objective: string = 'INTRADAY') => {
      // Cancel any previous stream
      abortRef.current?.abort()
      abortRef.current = new AbortController()

      // Add placeholder streaming message
      const streamMsg: AgentMessage = {
        id:          crypto.randomUUID(),
        role:        'assistant',
        content:     '',
        agentId:     'orchestrator',
        timestamp:   new Date().toISOString(),
        isStreaming: true,
      }
      addMessage(streamMsg)

      try {
        const res = await fetch(`${config.apiUrl}/api/v1/analyze/stream`, {
          method:  'POST',
          headers: { 'Content-Type': 'application/json' },
          body:    JSON.stringify({ query, symbol, objective }),
          signal:  abortRef.current.signal,
        })

        if (!res.ok) throw new Error(`HTTP ${res.status}`)
        if (!res.body) throw new Error('No response body')

        const reader  = res.body.getReader()
        const decoder = new TextDecoder()
        let accumulated = ''

        while (true) {
          const { done, value } = await reader.read()
          if (done) break
          const chunk = decoder.decode(value, { stream: true })

          // Parse SSE format: "data: <chunk>\n\n"
          const lines = chunk.split('\n')
          for (const line of lines) {
            if (line.startsWith('data: ')) {
              const data = line.slice(6)
              if (data === '[DONE]') break
              accumulated += data
              updateLastMessage(accumulated)
            }
          }
        }

        // Mark as complete
        useAppStore.getState().messages
          .filter((m) => m.isStreaming)
          .forEach((m) => {
            const msgs = useAppStore.getState().messages.map((msg) =>
              msg.id === m.id ? { ...msg, isStreaming: false, content: accumulated } : msg
            )
            useAppStore.setState({ messages: msgs })
          })
      } catch (err: any) {
        if (err.name !== 'AbortError') {
          addMessage({
            id:        crypto.randomUUID(),
            role:      'system',
            content:   `⚠ Stream error: ${err.message}. Retrying with sync endpoint...`,
            timestamp: new Date().toISOString(),
          })
          // Fallback to sync endpoint
          await syncAnalysis(query, symbol, objective, config.apiUrl, addMessage)
        }
      }
    },
    [config.apiUrl, addMessage, updateLastMessage]
  )

  const cancelStream = useCallback(() => {
    abortRef.current?.abort()
  }, [])

  return { streamAnalysis, cancelStream }
}

async function syncAnalysis(
  query: string, symbol: string, objective: string,
  apiUrl: string, addMessage: (m: AgentMessage) => void
) {
  try {
    const res = await fetch(`${apiUrl}/api/v1/analyze`, {
      method:  'POST',
      headers: { 'Content-Type': 'application/json' },
      body:    JSON.stringify({ query, symbol, objective }),
    })
    const data = await res.json()
    addMessage({
      id:        crypto.randomUUID(),
      role:      'assistant',
      content:   data.content || 'No response',
      agentId:   data.agentId,
      timestamp: new Date().toISOString(),
    })
  } catch (err: any) {
    addMessage({
      id:        crypto.randomUUID(),
      role:      'system',
      content:   `Error: ${err.message}`,
      timestamp: new Date().toISOString(),
    })
  }
}

/**
 * Hook for live signal SSE feed from trading.signals Kafka topic
 */
export function useSignalFeed() {
  const { config, addSignal, setConnected } = useAppStore()
  const esRef = useRef<EventSource | null>(null)

  useEffect(() => {
    const url = `${config.apiUrl}/api/v1/stream/signals`
    const es  = new EventSource(url)
    esRef.current = es

    es.onopen = () => setConnected(true)

    es.onmessage = (event) => {
      try {
        const signal = JSON.parse(event.data)
        addSignal(signal)
      } catch { /* ignore malformed */ }
    }

    es.addEventListener('signal', (event: MessageEvent) => {
      try { addSignal(JSON.parse(event.data)) } catch { /* ignore */ }
    })

    es.onerror = () => {
      setConnected(false)
      // Auto-reconnect handled by browser EventSource
    }

    return () => {
      es.close()
      setConnected(false)
    }
  }, [config.apiUrl])
}
