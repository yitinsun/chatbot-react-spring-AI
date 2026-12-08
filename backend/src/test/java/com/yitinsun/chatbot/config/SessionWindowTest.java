package com.yitinsun.chatbot.config;

import java.util.List;
import java.util.Objects;

import com.yitinsun.chatbot.ChatbotApplication;

import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.session.CreateSessionRequest;
import org.springframework.ai.session.EventFilter;
import org.springframework.ai.session.SessionEvent;
import org.springframework.ai.session.SessionService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import static org.junit.jupiter.api.Assertions.assertEquals;

@SpringBootTest
@ActiveProfiles(ChatbotApplication.TEST_PROFILE)
class SessionWindowTest {

    @Autowired
    private SessionService sessionService;

    @Test
    void sameConversationKeepsTurnsAndOtherConversationsStaySeparate() {
        open("session-a");
        open("session-b");
        sessionService.appendMessage("session-a", new UserMessage("one"));
        sessionService.appendMessage("session-a", new UserMessage("two"));
        sessionService.appendMessage("session-b", new UserMessage("other"));

        assertEquals(List.of("one", "two"), texts("session-a"));
        assertEquals(List.of("other"), texts("session-b"));
    }

    @Test
    void windowDropsEventsBeyondTwenty() {
        open("session-window");
        for (int i = 0; i < 25; i++) {
            sessionService.appendMessage("session-window", new UserMessage("m" + i));
        }

        List<String> kept = texts("session-window");
        assertEquals(20, kept.size());
        assertEquals("m5", kept.get(0));
        assertEquals("m24", kept.get(19));
    }

    private void open(String id) {
        sessionService.delete(id);
        sessionService.findOrCreate(CreateSessionRequest.builder().id(id).build());
    }

    private List<String> texts(String id) {
        return sessionService.getEvents(id, EventFilter.lastN(20)).stream()
                .map(SessionEvent::getMessage)
                .filter(Objects::nonNull)
                .map(Message::getText)
                .toList();
    }
}
