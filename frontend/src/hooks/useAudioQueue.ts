import { useCallback, useRef, useState } from 'react'

export function useAudioQueue() {
  const audioCtxRef = useRef<AudioContext | null>(null)
  const nextStartTimeRef = useRef(0)
  const activeSourcesRef = useRef<Set<AudioBufferSourceNode>>(new Set())
  const [playbackActive, setPlaybackActive] = useState(false)

  const getContext = () => {
    if (!audioCtxRef.current) {
      audioCtxRef.current = new AudioContext()
    }
    if (audioCtxRef.current.state === 'suspended') {
      void audioCtxRef.current.resume()
    }
    return audioCtxRef.current
  }

  const enqueueAudioChunk = useCallback(async (arrayBuffer: ArrayBuffer) => {
    const ctx = getContext()
    const audioBuffer = await ctx.decodeAudioData(arrayBuffer.slice(0))
    const source = ctx.createBufferSource()
    source.buffer = audioBuffer
    source.connect(ctx.destination)

    const now = ctx.currentTime
    const startTime = Math.max(now, nextStartTimeRef.current)
    source.start(startTime)
    nextStartTimeRef.current = startTime + audioBuffer.duration

    activeSourcesRef.current.add(source)
    setPlaybackActive(true)
    source.onended = () => {
      activeSourcesRef.current.delete(source)
      setPlaybackActive(activeSourcesRef.current.size > 0)
    }
  }, [])

  const flushQueue = useCallback(() => {
    activeSourcesRef.current.forEach((source) => {
      try {
        source.stop()
      } catch {
        // A source that already ended throws. The queue still clears.
      }
    })
    activeSourcesRef.current.clear()
    setPlaybackActive(false)
    if (audioCtxRef.current) {
      nextStartTimeRef.current = audioCtxRef.current.currentTime
    }
  }, [])

  return { enqueueAudioChunk, flushQueue, playbackActive }
}
