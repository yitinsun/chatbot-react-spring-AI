package com.yitinsun.chatbot.pipeline;

import java.util.List;

import org.junit.jupiter.api.Test;

import reactor.core.publisher.Flux;

import static org.junit.jupiter.api.Assertions.assertEquals;

class SentenceBufferTest {

    private final SentenceBuffer buffer = new SentenceBuffer();

    @Test
    void splitsOnPeriodAfterEachSentence() {
        List<String> sentences = buffer.sentences(Flux.just("Hello", ". ", "There", ".")).collectList().block();
        assertEquals(List.of("Hello.", "There."), sentences);
    }

    @Test
    void emitsLineThenRemainderAfterNewline() {
        List<String> sentences = buffer.sentences(Flux.just("Line", "\n", "Next")).collectList().block();
        assertEquals(List.of("Line", "Next"), sentences);
    }

    @Test
    void emitsRemainderWhenNoDelimiterArrivesUntilComplete() {
        List<String> sentences = buffer.sentences(Flux.just("Hello", " there")).collectList().block();
        assertEquals(List.of("Hello there"), sentences);
    }

    @Test
    void doesNotEmitAnEmptyRemainder() {
        List<String> sentences = buffer.sentences(Flux.just("Done.")).collectList().block();
        assertEquals(List.of("Done."), sentences);
    }

    @Test
    void lastDelimiterWinsInsideOneToken() {
        List<String> sentences = buffer.sentences(Flux.just("A. B?")).collectList().block();
        assertEquals(List.of("A. B?"), sentences);
    }
}
