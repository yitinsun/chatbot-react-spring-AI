# Frontend and backend design for chatbot functionalities

## Backend: Spring Boot WebSocket + Spring AI Reactive Pipeline

To handle real-time voice and text simultaneously without blocking threads,
Spring Boot should use **Spring WebFlux** (`ReactiveWebSocketHandler`)
alongside Spring AI's reactive `ChatClient`, `TranscriptionModel`, and
`TextToSpeechModel`.

### 1. WebSocket Configuration

Register a reactive WebSocket endpoint that accepts both text frames (JSON
control events, typed prompts, and interrupt signals) and binary frames
(one WAV per finished utterance).

```java
@Configuration
public class WebSocketConfig {

    @Bean
    public HandlerMapping webSocketHandlerMapping(
            VoiceChatWebSocketHandler handler) {
        Map<String, WebSocketHandler> map =
                Map.of("/ws/chat", handler);
        SimpleUrlHandlerMapping handlerMapping = new SimpleUrlHandlerMapping();
        handlerMapping.setOrder(1);
        handlerMapping.setUrlMap(map);
        return handlerMapping;
    }

    @Bean
    public WebSocketHandlerAdapter handlerAdapter() {
        return new WebSocketHandlerAdapter();
    }
}

```

### 2. Reactive Session & Pipeline Orchestration

The `VoiceChatWebSocketHandler` manages a per-connection `Sinks.Many`
outbound queue and holds a `Disposable` reference to the active AI generation
pipeline so it can be immediately cancelled if the user interrupts
("barge-in"). `ChatClient` is the bean from `ChatClientConfig`
(`SessionAdvisors`, `EventFilter.lastN`, and the two fact tools). This
handler does not build `MessageChatMemoryAdvisor`.

```java
@Component
public class VoiceChatWebSocketHandler implements WebSocketHandler {

    private final ChatClient chatClient;
    private final TranscriptionModel transcriptionModel;
    private final TextToSpeechModel speechModel;
    private final ObjectMapper objectMapper;

    public VoiceChatWebSocketHandler(ChatClient chatClient,
                                     TranscriptionModel transcriptionModel,
                                     TextToSpeechModel speechModel,
                                     ObjectMapper objectMapper) {
        this.chatClient = chatClient;
        this.transcriptionModel = transcriptionModel;
        this.speechModel = speechModel;
        this.objectMapper = objectMapper;
    }

    @Override
    public Mono<Void> handle(WebSocketSession session) {
        String conversationId = session.getId();
        Sinks.Many<WebSocketMessage> outboundSink = Sinks.many().unicast().onBackpressureBuffer();
        AtomicReference<Disposable> activePipeline = new AtomicReference<>();

        Mono<Void> inbound = session.receive()
            .doOnNext(message -> {
                if (message.getType() == WebSocketMessage.Type.BINARY) {
                    // 1. User sent audio blob (after client-side VAD speech end)
                    byte[] audioBytes = new byte[message.getPayload().readableByteCount()];
                    message.getPayload().read(audioBytes);
                    cancelActivePipeline(activePipeline);
                    startVoiceTurn(
                            session,
                            outboundSink,
                            activePipeline,
                            conversationId,
                            audioBytes);
                } else if (message.getType() == WebSocketMessage.Type.TEXT) {
                    handleControlOrTextFrame(
                            session,
                            outboundSink,
                            activePipeline,
                            conversationId,
                            message.getPayloadAsText());
                }
            })
            .doFinally(signal -> cancelActivePipeline(activePipeline))
            .then();

        Mono<Void> outbound = session.send(outboundSink.asFlux());
        return Mono.zip(inbound, outbound).then();
    }

    private void handleControlOrTextFrame(WebSocketSession session,
                                          Sinks.Many<WebSocketMessage> sink,
                                          AtomicReference<Disposable> activePipeline,
                                          String conversationId,
                                          String payload) {
        JsonNode json = parseJson(payload);
        String type = json.path("type").asText();

        if ("INTERRUPT".equals(type)) {
            cancelActivePipeline(activePipeline);
        } else if ("USER_TEXT".equals(type)) {
            cancelActivePipeline(activePipeline);
            String text = json.path("text").asText();
            boolean voiceReply = json.path("voiceReply").asBoolean(true);
            runAiResponsePipeline(
                    session,
                    sink,
                    activePipeline,
                    conversationId,
                    text,
                    voiceReply);
        }
    }

    private void startVoiceTurn(WebSocketSession session,
                                Sinks.Many<WebSocketMessage> sink,
                                AtomicReference<Disposable> activePipeline,
                                String conversationId,
                                byte[] audioBytes) {
        // Transcribe audio on a boundedElastic scheduler to avoid blocking
        // Netty event loops
        Disposable disposable = Mono.fromCallable(() -> {
                ByteArrayResource audioResource =
                        new ByteArrayResource(audioBytes) {
                    @Override
                    public String getFilename() { return "speech.wav"; }
                };
                return transcriptionModel.call(new AudioTranscriptionPrompt(audioResource))
                        .getResult().getOutput();
            })
            .subscribeOn(Schedulers.boundedElastic())
            .doOnNext(transcript -> emitJson(
                    session,
                    sink,
                    Map.of(
                            "type", "USER_TRANSCRIPT",
                            "text", transcript)))
            .subscribe(transcript -> runAiResponsePipeline(
                    session,
                    sink,
                    activePipeline,
                    conversationId,
                    transcript,
                    true));

        activePipeline.set(disposable);
    }

```

### 3. Sentence-Boundary Chunking for Synchronized Text & Audio

To minimize time-to-first-audio (TTFA), stream text tokens from
`chatClient.prompt().stream().content()` directly to the UI while
simultaneously buffering tokens into complete sentences for
`TextToSpeechModel`.
`concatMap` guarantees sentences are synthesized and emitted in exact
sequential order.

```java
    private void runAiResponsePipeline(WebSocketSession session,
                                       Sinks.Many<WebSocketMessage> sink,
                                       AtomicReference<Disposable> activePipeline,
                                       String conversationId,
                                       String userText,
                                       boolean voiceReply) {
        Flux<String> tokenStream = chatClient.prompt()
                .user(userText)
                .advisors(a -> a.param(ChatMemory.CONVERSATION_ID, conversationId))
                .stream()
                .content()
                .doOnNext(token -> emitJson(
                        session,
                        sink,
                        Map.of("type", "AI_TEXT_TOKEN", "token", token)))
                .share();

        if (!voiceReply) {
            Disposable d = tokenStream
                    .doOnComplete(() -> emitJson(session, sink, Map.of("type", "AI_DONE")))
                    .subscribe();
            activePipeline.set(d);
            return;
        }

        // Buffer tokens until sentence punctuation (. ! ? \n) for low-latency TTS
        Disposable d = tokenStream
                .transform(this::bufferBySentence)
                .concatMap(sentence -> Mono.fromCallable(() -> speechModel.call(sentence))
                        .subscribeOn(Schedulers.boundedElastic()))
                .doOnNext(audioBytes -> {
                    DataBuffer buffer = session.bufferFactory().wrap(audioBytes);
                    sink.tryEmitNext(session.binaryMessage(factory -> buffer));
                })
                .doOnComplete(() -> emitJson(session, sink, Map.of("type", "AI_DONE")))
                .subscribe();

        activePipeline.set(d);
    }

    private Flux<String> bufferBySentence(Flux<String> tokens) {
        return Flux.create(emitter -> {
            StringBuilder buffer = new StringBuilder();
            tokens.subscribe(
                token -> {
                    buffer.append(token);
                    String current = buffer.toString();
                    int boundary = findLastSentenceBoundary(current);
                    if (boundary != -1) {
                        String sentence = current.substring(0, boundary + 1).trim();
                        if (!sentence.isEmpty()) emitter.next(sentence);
                        buffer.delete(0, boundary + 1);
                    }
                },
                emitter::error,
                () -> {
                    String remaining = buffer.toString().trim();
                    if (!remaining.isEmpty()) emitter.next(remaining);
                    emitter.complete();
                }
            );
        });
    }

    private int findLastSentenceBoundary(String text) {
        for (int i = text.length() - 1; i >= 0; i--) {
            char c = text.charAt(i);
            if (c == '.' || c == '!' || c == '?' || c == '\n') return i;
        }
        return -1;
    }

    private void cancelActivePipeline(AtomicReference<Disposable> ref) {
        Disposable current = ref.getAndSet(null);
        if (current != null && !current.isDisposed()) current.dispose();
    }

    private void emitJson(
            WebSocketSession session,
            Sinks.Many<WebSocketMessage> sink,
            Map<String, Object> payload) {
        try {
            sink.tryEmitNext(session.textMessage(objectMapper.writeValueAsString(payload)));
        } catch (JsonProcessingException ignored) {}
    }
}

```

---

## Frontend: React Web Audio Capture & Playback Architecture

On the React side, the main challenge is avoiding audio gaps between streamed
chunks and immediately halting playback during a barge-in.

### 1. Audio Playback Queue (`useAudioQueue.ts`)

Maintain a scheduled Web Audio API timeline (`nextStartTimeRef`) so incoming
binary audio frames play back-to-back seamlessly without overlapping or
clipping.

```typescript
import { useRef, useCallback } from 'react';

export function useAudioQueue() {
  const audioCtxRef = useRef<AudioContext | null>(null);
  const nextStartTimeRef = useRef<number>(0);
  const activeSourcesRef = useRef<Set<AudioBufferSourceNode>>(new Set());

  const getContext = () => {
    if (!audioCtxRef.current) {
      audioCtxRef.current = new AudioContext();
    }
    if (audioCtxRef.current.state === 'suspended') {
      audioCtxRef.current.resume();
    }
    return audioCtxRef.current;
  };

  const enqueueAudioChunk = useCallback(async (arrayBuffer: ArrayBuffer) => {
    const ctx = getContext();
    // decodeAudioData handles MP3 frames from TextToSpeechModel
    const audioBuffer = await ctx.decodeAudioData(arrayBuffer.slice(0));

    const source = ctx.createBufferSource();
    source.buffer = audioBuffer;
    source.connect(ctx.destination);

    const now = ctx.currentTime;
    const startTime = Math.max(now, nextStartTimeRef.current);
    source.start(startTime);
    nextStartTimeRef.current = startTime + audioBuffer.duration;

    activeSourcesRef.current.add(source);
    source.onended = () => activeSourcesRef.current.delete(source);
  }, []);

  // Immediately stops all scheduled/playing audio on user barge-in
  const flushQueue = useCallback(() => {
    activeSourcesRef.current.forEach((source) => {
      try { source.stop(); } catch {}
    });
    activeSourcesRef.current.clear();
    if (audioCtxRef.current) {
      nextStartTimeRef.current = audioCtxRef.current.currentTime;
    }
  }, []);

  return { enqueueAudioChunk, flushQueue };
}

```

### 2. Unified WebSocket & VAD Hook (`useConversationalBot.ts`)

Combine Voice Activity Detection (`@ricky0123/vad-react`) with the WebSocket
connection so speaking automatically interrupts the AI and sends a WAV buffer
when the user pauses.

```typescript
import { useEffect, useRef, useState } from 'react';
import { useMicVAD, utils } from '@ricky0123/vad-react';
import { useAudioQueue } from './useAudioQueue';

export interface ChatMessage {
  id: string;
  role: 'user' | 'assistant';
  text: string;
}

export function useConversationalBot(wsUrl: string) {
  const [messages, setMessages] = useState<ChatMessage[]>([]);
  const [voiceReplyEnabled, setVoiceReplyEnabled] = useState(true);
  const wsRef = useRef<WebSocket | null>(null);
  const { enqueueAudioChunk, flushQueue } = useAudioQueue();

  useEffect(() => {
    const ws = new WebSocket(wsUrl);
    ws.binaryType = 'arraybuffer';
    wsRef.current = ws;

    ws.onmessage = async (event) => {
      if (event.data instanceof ArrayBuffer) {
        await enqueueAudioChunk(event.data);
        return;
      }

      const data = JSON.parse(event.data);
      if (data.type === 'USER_TRANSCRIPT') {
        setMessages((prev) => [
          ...prev,
          { id: crypto.randomUUID(), role: 'user', text: data.text },
        ]);
      } else if (data.type === 'AI_TEXT_TOKEN') {
        setMessages((prev) => {
          const last = prev[prev.length - 1];
          if (last && last.role === 'assistant') {
            return [
              ...prev.slice(0, -1),
              { ...last, text: last.text + data.token },
            ];
          }
          return [
            ...prev,
            {
              id: crypto.randomUUID(),
              role: 'assistant',
              text: data.token,
            },
          ];
        });
      }
    };

    return () => ws.close();
  }, [wsUrl, enqueueAudioChunk]);

  // Client-side Voice Activity Detection
  const vad = useMicVAD({
    startOnLoad: true,
    onSpeechStart: () => {
      // Barge-in: stop AI audio immediately and cancel backend stream
      flushQueue();
      wsRef.current?.send(JSON.stringify({ type: 'INTERRUPT' }));
    },
    onSpeechEnd: (audioFloat32) => {
      // Encode Float32Array PCM to WAV and transmit over binary WebSocket frame
      const wavBuffer = utils.encodeWAV(audioFloat32);
      if (wsRef.current?.readyState === WebSocket.OPEN) {
        wsRef.current.send(wavBuffer);
      }
    },
  });

  const sendTextMessage = (text: string) => {
    flushQueue();
    setMessages((prev) => [
      ...prev,
      { id: crypto.randomUUID(), role: 'user', text },
    ]);
    wsRef.current?.send(
      JSON.stringify({ type: 'USER_TEXT', text, voiceReply: voiceReplyEnabled })
    );
  };

  return {
    messages,
    sendTextMessage,
    voiceReplyEnabled,
    setVoiceReplyEnabled,
    isListening: vad.listening,
    userSpeaking: vad.userSpeaking,
  };
}

```

## Key Production Hardening Tips

* **Echo Cancellation:** Enable `echoCancellation: true`,
  `noiseSuppression: true`, and `autoGainControl: true` in the browser
  `MediaTrackConstraints` passed to `useMicVAD`; otherwise, the microphone
  will pick up the AI's own speaker output and falsely trigger a barge-in
  interrupt.
* **Backpressure & Timeout:** Configure WebSocket idle timeouts in Spring Boot
  and clear `Sinks.Many` buffers on disconnect to prevent memory leaks during
  dropped mobile connections.

For a walkthrough of setting up Spring AI's reactive streaming pipeline and
connecting it to a React frontend, check out
[Build a Realtime Streaming Chatbot with Spring AI, WebFlux, React][yt].

[yt]: https://www.youtube.com/watch?v=0heOe91LaaI
