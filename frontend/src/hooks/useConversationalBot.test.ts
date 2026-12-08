import { act, renderHook } from '@testing-library/react'
import { useConversationalBot } from './useConversationalBot'

const audio = vi.hoisted(() => ({
  enqueueAudioChunk: vi.fn(async () => {}),
  flushQueue: vi.fn(),
  playbackActive: false,
}))

const vadOptions = vi.hoisted(() => ({
  current: null as null | {
    onSpeechStart: () => void
    onSpeechEnd: (audio: Float32Array) => void
  },
}))

vi.mock('./useAudioQueue', () => ({
  useAudioQueue: () => audio,
}))

vi.mock('@ricky0123/vad-react', () => ({
  useMicVAD: (options: {
    onSpeechStart: () => void
    onSpeechEnd: (audio: Float32Array) => void
  }) => {
    vadOptions.current = options
    return { listening: true, userSpeaking: false }
  },
  utils: {
    encodeWAV: () => new Uint8Array([1, 2, 3]).buffer,
  },
}))

class MockWebSocket {
  static instances: MockWebSocket[] = []
  static OPEN = 1
  binaryType = ''
  readyState = MockWebSocket.OPEN
  onmessage: ((event: { data: unknown }) => void) | null = null
  sent: unknown[] = []

  constructor(url: string) {
    void url
    MockWebSocket.instances.push(this)
  }

  send(data: unknown) {
    this.sent.push(data)
  }

  close() {
    this.readyState = 3
  }
}

describe('useConversationalBot', () => {
  beforeEach(() => {
    audio.enqueueAudioChunk.mockClear()
    audio.flushQueue.mockClear()
    audio.playbackActive = false
    vadOptions.current = null
    MockWebSocket.instances = []
    vi.stubGlobal('WebSocket', MockWebSocket)
  })

  function mount() {
    const rendered = renderHook(() => useConversationalBot('ws://localhost/ws/chat'))
    const socket = MockWebSocket.instances[0]
    return { ...rendered, socket }
  }

  it('enqueues a binary frame', () => {
    const { socket } = mount()
    const buffer = new Uint8Array([9]).buffer
    act(() => {
      socket.onmessage?.({ data: buffer })
    })
    expect(audio.enqueueAudioChunk).toHaveBeenCalledWith(buffer)
  })

  it('appends a user message from USER_TRANSCRIPT', () => {
    const { result, socket } = mount()
    act(() => {
      socket.onmessage?.({
        data: JSON.stringify({ type: 'USER_TRANSCRIPT', text: 'hello there' }),
      })
    })
    expect(result.current.messages).toEqual([
      expect.objectContaining({ role: 'user', text: 'hello there' }),
    ])
  })

  it('starts an assistant message on the first token and grows it on the second', () => {
    const { result, socket } = mount()
    act(() => {
      socket.onmessage?.({ data: JSON.stringify({ type: 'AI_TEXT_TOKEN', token: 'Hello' }) })
    })
    act(() => {
      socket.onmessage?.({ data: JSON.stringify({ type: 'AI_TEXT_TOKEN', token: '. ' }) })
    })
    expect(result.current.messages).toHaveLength(1)
    expect(result.current.messages[0]).toEqual(
      expect.objectContaining({ role: 'assistant', text: 'Hello. ' }),
    )
  })

  it('flushes playback and then sends INTERRUPT when speech starts', () => {
    const { socket } = mount()
    const order: string[] = []
    audio.flushQueue.mockImplementation(() => {
      order.push('flush')
    })
    const send = socket.send.bind(socket)
    socket.send = (data) => {
      order.push('send')
      send(data)
    }

    act(() => {
      vadOptions.current?.onSpeechStart()
    })

    expect(order).toEqual(['flush', 'send'])
    expect(JSON.parse(String(socket.sent[0]))).toEqual({ type: 'INTERRUPT' })
  })

  it('sends a binary frame when speech ends', () => {
    const { socket } = mount()
    act(() => {
      vadOptions.current?.onSpeechEnd(new Float32Array([0.1]))
    })
    expect(socket.sent[0]).toBeInstanceOf(ArrayBuffer)
  })

  it('sends USER_TEXT with voiceReply true and shows the local bubble', () => {
    const { result, socket } = mount()
    act(() => {
      result.current.sendTextMessage('Hi')
    })
    expect(result.current.messages.at(-1)).toEqual(
      expect.objectContaining({ role: 'user', text: 'Hi' }),
    )
    expect(JSON.parse(String(socket.sent.at(-1)))).toEqual({
      type: 'USER_TEXT',
      text: 'Hi',
      voiceReply: true,
    })
  })

  it('stays on Listening and shows an error when the socket is closed', () => {
    const { result, socket } = mount()
    socket.readyState = 3
    act(() => {
      const sent = result.current.sendTextMessage('Hi')
      expect(sent).toBe(false)
    })
    expect(result.current.status).toBe('Listening')
    expect(result.current.errorMessage).toBe(
      'Not connected to the chat server. Refresh the page.',
    )
    expect(result.current.messages).toEqual([])
    expect(socket.sent).toEqual([])
  })

  it('sends voiceReply false after the toggle is turned off', () => {
    const { result, socket } = mount()
    act(() => {
      result.current.setVoiceReplyEnabled(false)
    })
    act(() => {
      result.current.sendTextMessage('Hi')
    })
    expect(JSON.parse(String(socket.sent.at(-1)))).toEqual({
      type: 'USER_TEXT',
      text: 'Hi',
      voiceReply: false,
    })
  })
})
