package com.yitinsun.chatbot.ws;

import java.time.Duration;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.yitinsun.chatbot.pipeline.SentenceBuffer;

import org.springframework.ai.audio.transcription.AudioTranscriptionPrompt;
import org.springframework.ai.audio.transcription.TranscriptionModel;
import org.springframework.ai.audio.tts.TextToSpeechModel;
import org.springframework.ai.audio.tts.TextToSpeechPrompt;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.socket.WebSocketHandler;
import org.springframework.web.reactive.socket.WebSocketMessage;
import org.springframework.web.reactive.socket.WebSocketSession;

import reactor.core.Disposable;
import reactor.core.Disposables;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

@Component
public class VoiceChatWebSocketHandler implements WebSocketHandler {

    static final String USER_TEXT = "USER_TEXT";
    static final String INTERRUPT = "INTERRUPT";
    static final String USER_TRANSCRIPT = "USER_TRANSCRIPT";
    static final String AI_TEXT_TOKEN = "AI_TEXT_TOKEN";
    static final String AI_DONE = "AI_DONE";
    static final String ERROR = "ERROR";
    static final String TRANSCRIPTION_FAILED = "TRANSCRIPTION_FAILED";
    static final String TTS_FAILED = "TTS_FAILED";
    static final String MODEL_FAILED = "MODEL_FAILED";

    private final ChatClient chatClient;
    private final TranscriptionModel transcriptionModel;
    private final TextToSpeechModel textToSpeechModel;
    private final ObjectMapper objectMapper;
    private final SentenceBuffer sentenceBuffer;
    private final Duration idleTimeout;

    public VoiceChatWebSocketHandler(
            ChatClient chatClient,
            TranscriptionModel transcriptionModel,
            TextToSpeechModel textToSpeechModel,
            ObjectMapper objectMapper,
            SentenceBuffer sentenceBuffer,
            @Value("${app.ws.idle-timeout:60s}") Duration idleTimeout) {
        this.chatClient = chatClient;
        this.transcriptionModel = transcriptionModel;
        this.textToSpeechModel = textToSpeechModel;
        this.objectMapper = objectMapper;
        this.sentenceBuffer = sentenceBuffer;
        this.idleTimeout = idleTimeout;
    }

    @Override
    public Mono<Void> handle(WebSocketSession session) {
        String conversationId = session.getId();
        reactor.core.publisher.Sinks.Many<WebSocketMessage> outboundSink = reactor.core.publisher.Sinks
                .<WebSocketMessage>many()
                .unicast()
                .onBackpressureBuffer();
        AtomicReference<Disposable> activePipeline = new AtomicReference<>();
        AtomicLong epoch = new AtomicLong();
        AtomicReference<Disposable> idle = new AtomicReference<>();

        Mono<Void> inbound = session.receive()
                .doOnNext(message -> {
                    resetIdle(session, outboundSink, activePipeline, epoch, idle);
                    if (message.getType() == WebSocketMessage.Type.BINARY) {
                        byte[] audioBytes = copyPayload(message);
                        cancelActivePipeline(activePipeline, epoch);
                        startVoiceTurn(session, outboundSink, activePipeline, epoch, conversationId, audioBytes);
                    }
                    else if (message.getType() == WebSocketMessage.Type.TEXT) {
                        handleControlOrTextFrame(
                                session, outboundSink, activePipeline, epoch, conversationId, message.getPayloadAsText());
                    }
                })
                .doFinally(signal -> {
                    cancelActivePipeline(activePipeline, epoch);
                    dispose(idle);
                    outboundSink.tryEmitComplete();
                })
                .then();

        resetIdle(session, outboundSink, activePipeline, epoch, idle);
        Mono<Void> outbound = session.send(outboundSink.asFlux());
        return Mono.zip(inbound, outbound).then();
    }

    private void handleControlOrTextFrame(
            WebSocketSession session,
            reactor.core.publisher.Sinks.Many<WebSocketMessage> sink,
            AtomicReference<Disposable> activePipeline,
            AtomicLong epoch,
            String conversationId,
            String payload) {
        JsonNode json = parseJson(payload);
        if (json == null) {
            return;
        }
        String type = json.path("type").asText();
        if (INTERRUPT.equals(type)) {
            cancelActivePipeline(activePipeline, epoch);
        }
        else if (USER_TEXT.equals(type)) {
            cancelActivePipeline(activePipeline, epoch);
            String text = json.path("text").asText("");
            boolean voiceReply = json.path("voiceReply").asBoolean(true);
            if (!text.isBlank()) {
                runAiResponsePipeline(session, sink, activePipeline, epoch, conversationId, text, voiceReply);
            }
        }
    }

    private void startVoiceTurn(
            WebSocketSession session,
            reactor.core.publisher.Sinks.Many<WebSocketMessage> sink,
            AtomicReference<Disposable> activePipeline,
            AtomicLong epoch,
            String conversationId,
            byte[] audioBytes) {
        long epochAtStart = epoch.get();
        Disposable[] self = new Disposable[1];
        synchronized (activePipeline) {
            self[0] = Mono.fromCallable(() -> transcribe(audioBytes))
                    .subscribeOn(Schedulers.boundedElastic())
                    .subscribe(
                            transcript -> onTranscript(
                                    session, sink, activePipeline, epoch, epochAtStart, self[0],
                                    conversationId, transcript),
                            error -> emitError(
                                    session, sink, epoch, epochAtStart, TRANSCRIPTION_FAILED, "Transcription failed."));
            activePipeline.set(self[0]);
        }
    }

    private void onTranscript(
            WebSocketSession session,
            reactor.core.publisher.Sinks.Many<WebSocketMessage> sink,
            AtomicReference<Disposable> activePipeline,
            AtomicLong epoch,
            long epochAtStart,
            Disposable self,
            String conversationId,
            String transcript) {
        boolean cancelled;
        boolean blank;
        synchronized (activePipeline) {
            cancelled = epoch.get() != epochAtStart || activePipeline.get() != self;
            blank = transcript == null || transcript.isBlank();
            if (cancelled || blank) {
                activePipeline.compareAndSet(self, null);
            }
        }
        if (cancelled) {
            return;
        }
        if (blank) {
            emitError(session, sink, epoch, epochAtStart, TRANSCRIPTION_FAILED, "Empty transcript.");
            return;
        }
        emitJson(session, sink, epoch, epochAtStart, Map.of("type", USER_TRANSCRIPT, "text", transcript));
        runAiResponsePipeline(session, sink, activePipeline, epoch, conversationId, transcript, true);
    }

    private String transcribe(byte[] audioBytes) {
        ByteArrayResource audioResource = new ByteArrayResource(audioBytes) {
            @Override
            public String getFilename() {
                return "speech.wav";
            }
        };
        return transcriptionModel.call(new AudioTranscriptionPrompt(audioResource)).getResult().getOutput();
    }

    private void runAiResponsePipeline(
            WebSocketSession session,
            reactor.core.publisher.Sinks.Many<WebSocketMessage> sink,
            AtomicReference<Disposable> activePipeline,
            AtomicLong epoch,
            String conversationId,
            String userText,
            boolean voiceReply) {
        long epochAtStart = epoch.get();
        AtomicBoolean modelFailed = new AtomicBoolean(false);
        Flux<String> tokenStream = chatClient.prompt()
                .user(userText)
                .advisors(advisor -> advisor.param(ChatMemory.CONVERSATION_ID, conversationId))
                .stream()
                .content()
                .doOnError(error -> {
                    if (modelFailed.compareAndSet(false, true)) {
                        emitError(session, sink, epoch, epochAtStart, MODEL_FAILED, "The chat model failed.");
                        emitJson(session, sink, epoch, epochAtStart, Map.of("type", AI_DONE));
                    }
                });

        if (!voiceReply) {
            Disposable disposable = tokenStream
                    .doOnNext(token -> emitToken(session, sink, epoch, epochAtStart, token))
                    .doOnComplete(() -> {
                        if (!modelFailed.get()) {
                            emitJson(session, sink, epoch, epochAtStart, Map.of("type", AI_DONE));
                        }
                    })
                    .subscribe();
            activePipeline.set(disposable);
            return;
        }

        reactor.core.publisher.ConnectableFlux<String> shared = tokenStream.publish();
        AtomicBoolean ttsFailed = new AtomicBoolean(false);
        Disposable text = shared
                .doOnNext(token -> emitToken(session, sink, epoch, epochAtStart, token))
                .subscribe();
        Disposable audio = shared
                .transform(sentenceBuffer::sentences)
                .concatMap(sentence -> synthesize(session, sink, epoch, epochAtStart, ttsFailed, sentence))
                .doOnNext(audioBytes -> emitBinary(session, sink, epoch, epochAtStart, audioBytes))
                .doOnComplete(() -> {
                    if (!modelFailed.get()) {
                        emitJson(session, sink, epoch, epochAtStart, Map.of("type", AI_DONE));
                    }
                })
                .subscribe();
        Disposable composite = Disposables.composite(text, audio);
        activePipeline.set(composite);
        if (epoch.get() == epochAtStart) {
            shared.connect();
        }
        else {
            composite.dispose();
        }
    }

    private Mono<byte[]> synthesize(
            WebSocketSession session,
            reactor.core.publisher.Sinks.Many<WebSocketMessage> sink,
            AtomicLong epoch,
            long epochAtStart,
            AtomicBoolean ttsFailed,
            String sentence) {
        if (ttsFailed.get() || epoch.get() != epochAtStart) {
            return Mono.empty();
        }
        return Mono.fromCallable(() -> textToSpeechModel.call(new TextToSpeechPrompt(sentence))
                        .getResult()
                        .getOutput())
                .subscribeOn(Schedulers.boundedElastic())
                .onErrorResume(error -> {
                    ttsFailed.set(true);
                    emitError(session, sink, epoch, epochAtStart, TTS_FAILED,
                            "Speech synthesis failed. The text reply continues.");
                    return Mono.empty();
                });
    }

    private void emitToken(
            WebSocketSession session,
            reactor.core.publisher.Sinks.Many<WebSocketMessage> sink,
            AtomicLong epoch,
            long epochAtStart,
            String token) {
        emitJson(session, sink, epoch, epochAtStart, Map.of("type", AI_TEXT_TOKEN, "token", token));
    }

    private void emitBinary(
            WebSocketSession session,
            reactor.core.publisher.Sinks.Many<WebSocketMessage> sink,
            AtomicLong epoch,
            long epochAtStart,
            byte[] audioBytes) {
        if (epoch.get() != epochAtStart || audioBytes == null) {
            return;
        }
        sink.tryEmitNext(session.binaryMessage(factory -> factory.wrap(audioBytes)));
    }

    private void emitError(
            WebSocketSession session,
            reactor.core.publisher.Sinks.Many<WebSocketMessage> sink,
            AtomicLong epoch,
            long epochAtStart,
            String code,
            String message) {
        emitJson(session, sink, epoch, epochAtStart, Map.of("type", ERROR, "code", code, "message", message));
    }

    private void emitJson(
            WebSocketSession session,
            reactor.core.publisher.Sinks.Many<WebSocketMessage> sink,
            AtomicLong epoch,
            long epochAtStart,
            Map<String, String> payload) {
        if (epoch.get() != epochAtStart) {
            return;
        }
        try {
            sink.tryEmitNext(session.textMessage(objectMapper.writeValueAsString(payload)));
        }
        catch (JsonProcessingException ignored) {
            // Keep the session open. This payload is dropped.
        }
    }

    private void resetIdle(
            WebSocketSession session,
            reactor.core.publisher.Sinks.Many<WebSocketMessage> sink,
            AtomicReference<Disposable> activePipeline,
            AtomicLong epoch,
            AtomicReference<Disposable> idle) {
        Disposable next = Mono.delay(idleTimeout).subscribe(tick -> {
            cancelActivePipeline(activePipeline, epoch);
            sink.tryEmitComplete();
            session.close().subscribe();
        });
        dispose(idle);
        idle.set(next);
    }

    private static void cancelActivePipeline(AtomicReference<Disposable> activePipeline, AtomicLong epoch) {
        epoch.incrementAndGet();
        Disposable current = activePipeline.getAndSet(null);
        if (current != null && !current.isDisposed()) {
            current.dispose();
        }
    }

    private static void dispose(AtomicReference<Disposable> idle) {
        Disposable current = idle.getAndSet(null);
        if (current != null && !current.isDisposed()) {
            current.dispose();
        }
    }

    private static byte[] copyPayload(WebSocketMessage message) {
        DataBuffer payload = message.getPayload();
        byte[] audioBytes = new byte[payload.readableByteCount()];
        payload.read(audioBytes);
        return audioBytes;
    }

    private JsonNode parseJson(String payload) {
        try {
            JsonNode node = objectMapper.readTree(payload);
            if (node == null || !node.isObject()) {
                return null;
            }
            return node;
        }
        catch (JsonProcessingException ex) {
            return null;
        }
    }
}
