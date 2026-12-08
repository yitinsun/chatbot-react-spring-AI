import { act, renderHook } from '@testing-library/react'
import { useAudioQueue } from './useAudioQueue'

type FakeSource = {
  buffer: AudioBuffer | null
  onended: (() => void) | null
  startedAt: number
  stopped: boolean
  connect: () => void
  start: (when: number) => void
  stop: () => void
}

const sources: FakeSource[] = []
let now = 5

class FakeAudioContext {
  state: AudioContextState = 'running'
  destination = {} as AudioDestinationNode
  get currentTime() {
    return now
  }
  resume() {
    return Promise.resolve()
  }
  decodeAudioData(data: ArrayBuffer) {
    const duration = new DataView(data).getFloat64(0)
    return Promise.resolve({ duration } as AudioBuffer)
  }
  createBufferSource() {
    const source: FakeSource = {
      buffer: null,
      onended: null,
      startedAt: 0,
      stopped: false,
      connect() {},
      start(when: number) {
        source.startedAt = when
      },
      stop() {
        source.stopped = true
      },
    }
    sources.push(source)
    return source as unknown as AudioBufferSourceNode
  }
}

function chunk(duration: number) {
  const buffer = new ArrayBuffer(8)
  new DataView(buffer).setFloat64(0, duration)
  return buffer
}

describe('useAudioQueue', () => {
  beforeEach(() => {
    sources.length = 0
    now = 5
    vi.stubGlobal('AudioContext', FakeAudioContext)
  })

  it('starts the second chunk when the first one ends', async () => {
    const { result } = renderHook(() => useAudioQueue())
    await act(async () => {
      await result.current.enqueueAudioChunk(chunk(1.5))
      await result.current.enqueueAudioChunk(chunk(0.25))
    })

    expect(sources[1].startedAt).toBe(sources[0].startedAt + 1.5)
    expect(result.current.playbackActive).toBe(true)
  })

  it('flushQueue stops sources and schedules the next chunk at currentTime', async () => {
    const { result } = renderHook(() => useAudioQueue())
    await act(async () => {
      await result.current.enqueueAudioChunk(chunk(1.5))
      await result.current.enqueueAudioChunk(chunk(0.25))
    })

    act(() => {
      result.current.flushQueue()
    })

    expect(sources.every((source) => source.stopped)).toBe(true)
    expect(result.current.playbackActive).toBe(false)

    await act(async () => {
      await result.current.enqueueAudioChunk(chunk(0.5))
    })
    expect(sources[2].startedAt).toBe(now)
  })
})
