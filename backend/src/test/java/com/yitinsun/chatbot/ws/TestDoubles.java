package com.yitinsun.chatbot.ws;

import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

import com.yitinsun.chatbot.facts.ChatFactRepository;
import com.yitinsun.chatbot.facts.ChatFactTools;

import org.springframework.ai.audio.transcription.AudioTranscriptionPrompt;
import org.springframework.ai.audio.transcription.AudioTranscriptionResponse;
import org.springframework.ai.audio.transcription.TranscriptionModel;
import org.springframework.ai.audio.tts.TextToSpeechModel;
import org.springframework.ai.audio.tts.TextToSpeechPrompt;
import org.springframework.ai.audio.tts.TextToSpeechResponse;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.session.advisor.SessionMemoryAdvisor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.context.annotation.Profile;

import reactor.core.publisher.Flux;
import reactor.core.publisher.Sinks;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@Configuration
public class TestDoubles {

    static final byte[] MP3 = new byte[] {0x49, 0x44, 0x33};

    @Bean
    @Primary
    Control control() {
        return new Control();
    }

    @Bean
    @Primary
    @Profile("tool-double")
    ChatFactRepository chatFactRepository(Control control) {
        return new ChatFactRepository() {
            @Override
            public void insert(String conversationId, String fact) {
                control.toolConversationIds.add(conversationId);
            }

            @Override
            public List<String> list(String conversationId) {
                return List.of();
            }
        };
    }

    @Bean
    @Primary
    ChatClient chatClient(Control control, ChatFactTools tools) {
        ChatClient chatClient = mock(ChatClient.class);
        ChatClient.StreamResponseSpec stream = mock(ChatClient.StreamResponseSpec.class);
        when(stream.content()).thenAnswer(invocation -> control.content());
        ChatClient.ChatClientRequestSpec request = mock(ChatClient.ChatClientRequestSpec.class, invocation -> {
            if ("stream".equals(invocation.getMethod().getName())) {
                return stream;
            }
            if ("advisors".equals(invocation.getMethod().getName())
                    && invocation.getArguments().length == 1
                    && invocation.getArgument(0) instanceof Consumer<?> consumer) {
                ChatClient.AdvisorSpec advisor = mock(ChatClient.AdvisorSpec.class, advisorCall -> {
                    if ("param".equals(advisorCall.getMethod().getName()) && advisorCall.getArguments().length == 2) {
                        String conversationId = String.valueOf((Object) advisorCall.getArgument(1));
                        control.conversationIds.add(conversationId);
                        if (control.rememberFact.get() != null) {
                            tools.rememberFact(control.rememberFact.get(), new ToolContext(
                                    Map.of(SessionMemoryAdvisor.SESSION_ID_CONTEXT_KEY, conversationId)));
                        }
                    }
                    if (ChatClient.AdvisorSpec.class.isAssignableFrom(advisorCall.getMethod().getReturnType())) {
                        return advisorCall.getMock();
                    }
                    return null;
                });
                @SuppressWarnings("unchecked")
                Consumer<ChatClient.AdvisorSpec> typed = (Consumer<ChatClient.AdvisorSpec>) consumer;
                typed.accept(advisor);
            }
            if (ChatClient.ChatClientRequestSpec.class.isAssignableFrom(invocation.getMethod().getReturnType())) {
                return invocation.getMock();
            }
            return null;
        });
        when(chatClient.prompt()).thenReturn(request);
        return chatClient;
    }

    @Bean
    @Primary
    TranscriptionModel transcriptionModel(Control control) {
        TranscriptionModel model = mock(TranscriptionModel.class);
        when(model.call(any(AudioTranscriptionPrompt.class))).thenAnswer(invocation -> {
            if (control.failTranscription.get()) {
                throw new IllegalStateException("transcription down");
            }
            AudioTranscriptionResponse response = mock(AudioTranscriptionResponse.class, org.mockito.Mockito.RETURNS_DEEP_STUBS);
            when(response.getResult().getOutput()).thenReturn(control.transcript.get());
            return response;
        });
        return model;
    }

    @Bean
    @Primary
    TextToSpeechModel textToSpeechModel(Control control) {
        TextToSpeechModel model = mock(TextToSpeechModel.class);
        when(model.call(any(TextToSpeechPrompt.class))).thenAnswer(invocation -> {
            int call = control.speechCalls.incrementAndGet();
            if (control.failSecondSpeech.get() && call == 2) {
                throw new IllegalStateException("speech down");
            }
            TextToSpeechResponse response = mock(TextToSpeechResponse.class, org.mockito.Mockito.RETURNS_DEEP_STUBS);
            when(response.getResult().getOutput()).thenReturn(MP3);
            return response;
        });
        return model;
    }

    static final class Control {

        final List<String> conversationIds = new CopyOnWriteArrayList<>();
        final List<String> toolConversationIds = new CopyOnWriteArrayList<>();
        final AtomicReference<String> rememberFact = new AtomicReference<>();
        final AtomicInteger speechCalls = new AtomicInteger();
        final AtomicBoolean failSecondSpeech = new AtomicBoolean(false);
        final AtomicBoolean failTranscription = new AtomicBoolean(false);
        final AtomicBoolean hold = new AtomicBoolean(false);
        final AtomicReference<String> transcript = new AtomicReference<>("hello there");
        private volatile Sinks.Many<String> held;
        private volatile CountDownLatch subscribed;
        private volatile CountDownLatch cancelled;

        void reset() {
            conversationIds.clear();
            toolConversationIds.clear();
            rememberFact.set(null);
            speechCalls.set(0);
            failSecondSpeech.set(false);
            failTranscription.set(false);
            hold.set(false);
            transcript.set("hello there");
            held = null;
            subscribed = null;
            cancelled = null;
        }

        void armHold() {
            hold.set(true);
            held = Sinks.many().unicast().onBackpressureBuffer();
            subscribed = new CountDownLatch(1);
            cancelled = new CountDownLatch(1);
        }

        boolean awaitSubscribed() throws InterruptedException {
            return subscribed.await(5, TimeUnit.SECONDS);
        }

        boolean awaitCancelled() throws InterruptedException {
            return cancelled.await(5, TimeUnit.SECONDS);
        }

        void releaseHeldTokens() {
            held.tryEmitNext("Hello");
            held.tryEmitNext(". ");
            held.tryEmitNext("There");
            held.tryEmitNext(".");
            held.tryEmitComplete();
        }

        Flux<String> content() {
            if (hold.get()) {
                return held.asFlux()
                        .doOnSubscribe(subscription -> subscribed.countDown())
                        .doOnCancel(() -> cancelled.countDown());
            }
            return Flux.just("Hello", ". ", "There", ".");
        }
    }
}
