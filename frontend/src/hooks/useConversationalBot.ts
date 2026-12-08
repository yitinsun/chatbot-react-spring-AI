import { useEffect, useRef, useState } from 'react'
import { useMicVAD, utils } from '@ricky0123/vad-react'
import { useAudioQueue } from './useAudioQueue'

export interface ChatMessage {
  id: string
  role: 'user' | 'assistant'
  text: string
}

export type ConversationStatus = 'Listening' | 'Thinking' | 'Speaking'

const TERMINAL_ERROR = new Set(['TRANSCRIPTION_FAILED', 'MODEL_FAILED'])
const CLOSED_SOCKET = 'Not connected to the chat server. Refresh the page.'

export function useConversationalBot(wsUrl: string) {
  const [messages, setMessages] = useState<ChatMessage[]>([])
  const [errorMessage, setErrorMessage] = useState<string | null>(null)
  const [voiceReplyEnabled, setVoiceReplyEnabled] = useState(true)
  const [waiting, setWaiting] = useState(false)
  const wsRef = useRef<WebSocket | null>(null)
  const { enqueueAudioChunk, flushQueue, playbackActive } = useAudioQueue()

  useEffect(() => {
    let active = true
    const ws = new WebSocket(wsUrl)
    ws.binaryType = 'arraybuffer'
    wsRef.current = ws

    ws.onclose = () => {
      if (!active) {
        return
      }
      setWaiting(false)
      setErrorMessage(CLOSED_SOCKET)
    }

    ws.onmessage = (event) => {
      if (event.data instanceof ArrayBuffer) {
        void enqueueAudioChunk(event.data)
        return
      }
      if (typeof event.data !== 'string') {
        return
      }

      let data: { type?: string; text?: string; token?: string; code?: string; message?: string }
      try {
        data = JSON.parse(event.data) as typeof data
      } catch {
        return
      }

      if (data.type === 'USER_TRANSCRIPT') {
        setMessages((prev) => [
          ...prev,
          { id: crypto.randomUUID(), role: 'user', text: data.text ?? '' },
        ])
      } else if (data.type === 'AI_TEXT_TOKEN') {
        setWaiting(false)
        setMessages((prev) => {
          const last = prev[prev.length - 1]
          if (last && last.role === 'assistant') {
            return [...prev.slice(0, -1), { ...last, text: last.text + (data.token ?? '') }]
          }
          return [
            ...prev,
            { id: crypto.randomUUID(), role: 'assistant', text: data.token ?? '' },
          ]
        })
      } else if (data.type === 'AI_DONE') {
        setWaiting(false)
      } else if (data.type === 'ERROR') {
        setErrorMessage(data.message ?? '')
        if (data.code && TERMINAL_ERROR.has(data.code)) {
          setWaiting(false)
        }
      }
    }

    return () => {
      active = false
      ws.close()
      wsRef.current = null
    }
  }, [wsUrl, enqueueAudioChunk])

  const vad = useMicVAD({
    startOnLoad: true,
    getStream: () =>
      navigator.mediaDevices.getUserMedia({
        audio: {
          echoCancellation: true,
          noiseSuppression: true,
          autoGainControl: true,
        },
      }),
    onSpeechStart: () => {
      flushQueue()
      const ws = wsRef.current
      if (ws?.readyState === WebSocket.OPEN) {
        ws.send(JSON.stringify({ type: 'INTERRUPT' }))
      }
    },
    onSpeechEnd: (audioFloat32) => {
      const wavBuffer = utils.encodeWAV(audioFloat32)
      if (wsRef.current?.readyState === WebSocket.OPEN) {
        wsRef.current.send(wavBuffer)
        setWaiting(true)
        setErrorMessage(null)
      }
    },
  })

  const sendTextMessage = (text: string) => {
    if (text.trim() === '') {
      return false
    }
    const ws = wsRef.current
    if (!ws || ws.readyState !== WebSocket.OPEN) {
      setWaiting(false)
      setErrorMessage(CLOSED_SOCKET)
      return false
    }
    flushQueue()
    setErrorMessage(null)
    setWaiting(true)
    setMessages((prev) => [
      ...prev,
      { id: crypto.randomUUID(), role: 'user', text },
    ])
    ws.send(
      JSON.stringify({ type: 'USER_TEXT', text, voiceReply: voiceReplyEnabled }),
    )
    return true
  }

  const status: ConversationStatus = playbackActive
    ? 'Speaking'
    : waiting
      ? 'Thinking'
      : 'Listening'

  return {
    messages,
    errorMessage,
    sendTextMessage,
    voiceReplyEnabled,
    setVoiceReplyEnabled,
    status,
    userSpeaking: vad.userSpeaking,
  }
}
