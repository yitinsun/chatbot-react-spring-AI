package com.yitinsun.chatbot.ws;

import java.net.URI;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeoutException;
import java.util.function.Function;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.yitinsun.chatbot.ChatbotApplication;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.web.reactive.socket.WebSocketMessage;
import org.springframework.web.reactive.socket.WebSocketSession;
import org.springframework.web.reactive.socket.client.ReactorNettyWebSocketClient;

import reactor.core.publisher.Mono;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles({ChatbotApplication.TEST_PROFILE, "tool-double"})
@Import(TestDoubles.class)
class VoiceChatWebSocketHandlerIT {

    @LocalServerPort
    private int port;

    @Autowired
    private TestDoubles.Control control;

    @Autowired
    private ObjectMapper objectMapper;

    @BeforeEach
    void resetDoubles() {
        control.reset();
    }

    @Test
    void textWithVoiceReplyStreamsTokensThenAudioThenDone() throws Exception {
        List<Frame> frames = exchange(
                session -> session.send(Mono.just(session.textMessage(userText("Hi", Boolean.TRUE)))),
                Duration.ofSeconds(5));

        assertEquals("Hello. There.", tokens(frames));
        List<Frame> audio = binaryFrames(frames);
        assertEquals(2, audio.size());
        assertArrayEquals(TestDoubles.MP3, audio.get(0).binary());
        assertArrayEquals(TestDoubles.MP3, audio.get(1).binary());
        assertEquals(VoiceChatWebSocketHandler.AI_DONE, frames.get(frames.size() - 1).typeName());
        assertTrue(frames.stream().noneMatch(frame -> VoiceChatWebSocketHandler.USER_TRANSCRIPT.equals(frame.typeName())));
    }

    @Test
    void textWithVoiceReplyOffSkipsSpeech() throws Exception {
        List<Frame> frames = exchange(
                session -> session.send(Mono.just(session.textMessage(userText("Hi", Boolean.FALSE)))),
                Duration.ofSeconds(5));

        assertEquals("Hello. There.", tokens(frames));
        assertEquals(VoiceChatWebSocketHandler.AI_DONE, frames.get(frames.size() - 1).typeName());
        assertTrue(binaryFrames(frames).isEmpty());
        assertEquals(0, control.speechCalls.get());
    }

    @Test
    void omittedVoiceReplyDefaultsToSpeech() throws Exception {
        List<Frame> frames = exchange(
                session -> session.send(Mono.just(session.textMessage("{\"type\":\"USER_TEXT\",\"text\":\"Hi\"}"))),
                Duration.ofSeconds(5));

        assertEquals("Hello. There.", tokens(frames));
        assertEquals(2, binaryFrames(frames).size());
    }

    @Test
    void blankTextIsIgnored() throws Exception {
        List<Frame> frames = exchange(
                session -> session.send(Mono.just(session.textMessage(userText("", Boolean.TRUE)))),
                Duration.ofMillis(600));

        assertTrue(frames.isEmpty());
        assertEquals(0, control.speechCalls.get());
        assertTrue(control.conversationIds.isEmpty());
    }

    @Test
    void interruptBeforeTokensDropsTheReply() throws Exception {
        control.armHold();
        List<Frame> frames = exchange(session -> session.send(Mono.just(session.textMessage(userText("Hi", Boolean.TRUE))))
                .then(Mono.fromCallable(() -> {
                    assertTrue(control.awaitSubscribed());
                    return true;
                }))
                .then(session.send(Mono.just(session.textMessage("{\"type\":\"INTERRUPT\"}"))))
                .then(Mono.fromCallable(() -> {
                    assertTrue(control.awaitCancelled());
                    return true;
                }))
                .then(Mono.fromRunnable(control::releaseHeldTokens)), Duration.ofSeconds(5));

        assertTrue(tokens(frames).isEmpty());
        assertTrue(binaryFrames(frames).isEmpty());
        assertTrue(frames.stream().noneMatch(frame -> VoiceChatWebSocketHandler.AI_DONE.equals(frame.typeName())));
    }

    @Test
    void voiceTurnTranscribesThenReplies() throws Exception {
        List<Frame> frames = exchange(
                session -> session.send(Mono.just(session.binaryMessage(factory -> factory.wrap(new byte[] {1, 2, 3})))),
                Duration.ofSeconds(5));

        assertEquals("hello there", textField(frames, VoiceChatWebSocketHandler.USER_TRANSCRIPT, "text"));
        assertEquals("Hello. There.", tokens(frames));
        assertEquals(2, binaryFrames(frames).size());
        assertEquals(VoiceChatWebSocketHandler.AI_DONE, frames.get(frames.size() - 1).typeName());
    }

    @Test
    void blankTranscriptDoesNotCallChat() throws Exception {
        control.transcript.set("");
        List<Frame> frames = exchange(
                session -> session.send(Mono.just(session.binaryMessage(factory -> factory.wrap(new byte[] {1})))),
                Duration.ofSeconds(5));

        assertEquals(VoiceChatWebSocketHandler.TRANSCRIPTION_FAILED,
                textField(frames, VoiceChatWebSocketHandler.ERROR, "code"));
        assertTrue(control.conversationIds.isEmpty());
        assertTrue(frames.stream().noneMatch(frame -> VoiceChatWebSocketHandler.AI_DONE.equals(frame.typeName())));
    }

    @Test
    void speechFailureKeepsTextAndStopsFurtherAudio() throws Exception {
        control.failSecondSpeech.set(true);
        List<Frame> frames = exchange(
                session -> session.send(Mono.just(session.textMessage(userText("Hi", Boolean.TRUE)))),
                Duration.ofSeconds(5));

        assertEquals("Hello. There.", tokens(frames));
        assertEquals(1, binaryFrames(frames).size());
        assertEquals(VoiceChatWebSocketHandler.TTS_FAILED, textField(frames, VoiceChatWebSocketHandler.ERROR, "code"));
        assertEquals(VoiceChatWebSocketHandler.AI_DONE, frames.get(frames.size() - 1).typeName());
    }

    @Test
    void malformedJsonKeepsTheSocketOpen() throws Exception {
        List<Frame> frames = exchange(session -> session.send(reactor.core.publisher.Flux.just(
                session.textMessage("{"),
                session.textMessage(userText("Hi", Boolean.FALSE)))), Duration.ofSeconds(5));

        assertEquals("Hello. There.", tokens(frames));
        assertEquals(VoiceChatWebSocketHandler.AI_DONE, frames.get(frames.size() - 1).typeName());
    }

    @Test
    void toolDoubleRecordsTheConversationIdAndStillEnds() throws Exception {
        control.rememberFact.set("the sky is blue");
        List<Frame> frames = exchange(
                session -> session.send(Mono.just(session.textMessage(userText("Hi", Boolean.FALSE)))),
                Duration.ofSeconds(5));

        assertEquals("Hello. There.", tokens(frames));
        assertEquals(VoiceChatWebSocketHandler.AI_DONE, frames.get(frames.size() - 1).typeName());
        assertTrue(binaryFrames(frames).isEmpty());
        assertEquals(0, control.speechCalls.get());
        assertEquals(1, control.toolConversationIds.size());
        assertFalse(control.toolConversationIds.get(0).isBlank());
    }

    @Test
    void twoTurnsShareTheSessionConversationId() throws Exception {
        exchange(session -> session.send(reactor.core.publisher.Flux.just(
                session.textMessage(userText("one", Boolean.FALSE)),
                session.textMessage(userText("two", Boolean.FALSE)))), Duration.ofSeconds(5), 2);

        assertEquals(2, control.conversationIds.size());
        assertEquals(control.conversationIds.get(0), control.conversationIds.get(1));
        assertFalse(control.conversationIds.get(0).isBlank());
    }

    private List<Frame> exchange(Function<WebSocketSession, Mono<Void>> send, Duration timeout) {
        return exchange(send, timeout, 1);
    }

    private List<Frame> exchange(Function<WebSocketSession, Mono<Void>> send, Duration timeout, int doneFrames) {
        List<Frame> frames = new ArrayList<>();
        ReactorNettyWebSocketClient client = new ReactorNettyWebSocketClient();
        client.execute(URI.create("ws://localhost:" + port + "/ws/chat"), session -> {
            Mono<Void> inbound = session.receive()
                    .doOnNext(message -> frames.add(copy(message)))
                    .takeUntil(message -> done(frames, doneFrames) || terminalError(frames))
                    .take(timeout)
                    .then();
            return Mono.when(inbound, send.apply(session))
                    .timeout(timeout)
                    .onErrorResume(TimeoutException.class, ex -> session.close().onErrorComplete());
        }).block(timeout.plusSeconds(3));
        return frames;
    }

    private Frame copy(WebSocketMessage message) {
        if (message.getType() == WebSocketMessage.Type.BINARY) {
            DataBuffer payload = message.getPayload();
            byte[] raw = new byte[payload.readableByteCount()];
            payload.read(raw);
            return new Frame(message.getType(), "", "", raw);
        }
        String text = message.getPayloadAsText();
        String type = "";
        try {
            type = objectMapper.readTree(text).path("type").asText("");
        }
        catch (Exception ignored) {
            type = "";
        }
        return new Frame(message.getType(), type, text, new byte[0]);
    }

    private boolean done(List<Frame> frames, int doneFrames) {
        int seen = 0;
        for (Frame frame : frames) {
            if (VoiceChatWebSocketHandler.AI_DONE.equals(frame.typeName())) {
                seen++;
            }
        }
        return seen >= doneFrames;
    }

    private boolean terminalError(List<Frame> frames) {
        if (frames.isEmpty()) {
            return false;
        }
        Frame last = frames.get(frames.size() - 1);
        return VoiceChatWebSocketHandler.ERROR.equals(last.typeName())
                && VoiceChatWebSocketHandler.TRANSCRIPTION_FAILED.equals(field(last, "code"));
    }

    private String tokens(List<Frame> frames) {
        StringBuilder text = new StringBuilder();
        for (Frame frame : frames) {
            if (VoiceChatWebSocketHandler.AI_TEXT_TOKEN.equals(frame.typeName())) {
                text.append(field(frame, "token"));
            }
        }
        return text.toString();
    }

    private List<Frame> binaryFrames(List<Frame> frames) {
        return frames.stream().filter(frame -> frame.type() == WebSocketMessage.Type.BINARY).toList();
    }

    private String textField(List<Frame> frames, String type, String name) {
        return frames.stream()
                .filter(frame -> type.equals(frame.typeName()))
                .map(frame -> field(frame, name))
                .findFirst()
                .orElse("");
    }

    private String field(Frame frame, String name) {
        try {
            JsonNode node = objectMapper.readTree(frame.text());
            return node.path(name).asText("");
        }
        catch (Exception ex) {
            return "";
        }
    }

    private static String userText(String text, Boolean voiceReply) {
        return "{\"type\":\"USER_TEXT\",\"text\":\"" + text + "\",\"voiceReply\":" + voiceReply + "}";
    }

    private record Frame(WebSocketMessage.Type type, String typeName, String text, byte[] binary) {
    }
}
