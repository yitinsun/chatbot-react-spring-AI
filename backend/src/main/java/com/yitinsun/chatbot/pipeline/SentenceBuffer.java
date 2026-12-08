package com.yitinsun.chatbot.pipeline;

import reactor.core.publisher.Flux;

import org.springframework.stereotype.Component;

@Component
public class SentenceBuffer {

    public Flux<String> sentences(Flux<String> tokens) {
        return Flux.create(emitter -> {
            StringBuilder buffer = new StringBuilder();
            var subscription = tokens.subscribe(
                    token -> {
                        buffer.append(token);
                        String current = buffer.toString();
                        int boundary = findLastSentenceBoundary(current);
                        if (boundary != -1) {
                            String sentence = current.substring(0, boundary + 1).trim();
                            if (!sentence.isEmpty()) {
                                emitter.next(sentence);
                            }
                            buffer.delete(0, boundary + 1);
                        }
                    },
                    emitter::error,
                    () -> {
                        String remaining = buffer.toString().trim();
                        if (!remaining.isEmpty()) {
                            emitter.next(remaining);
                        }
                        emitter.complete();
                    });
            emitter.onDispose(subscription::dispose);
        });
    }

    static int findLastSentenceBoundary(String text) {
        for (int i = text.length() - 1; i >= 0; i--) {
            char c = text.charAt(i);
            if (c == '.' || c == '!' || c == '?' || c == '\n') {
                return i;
            }
        }
        return -1;
    }
}
