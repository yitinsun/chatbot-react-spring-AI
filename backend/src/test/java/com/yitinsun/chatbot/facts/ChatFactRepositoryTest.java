package com.yitinsun.chatbot.facts;

import java.util.Map;

import com.yitinsun.chatbot.ChatbotApplication;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.session.advisor.SessionMemoryAdvisor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;

import static org.junit.jupiter.api.Assertions.assertEquals;

@SpringBootTest
@ActiveProfiles(ChatbotApplication.TEST_PROFILE)
class ChatFactRepositoryTest {

    @Autowired
    private ChatFactTools tools;

    @Autowired
    private JdbcClient jdbcClient;

    @BeforeEach
    void emptyFacts() {
        jdbcClient.sql("DELETE FROM chat_fact").update();
    }

    @Test
    void rememberAndListStayInsideOneConversation() {
        ToolContext first = context("conv-a");
        ToolContext second = context("conv-b");

        assertEquals(ChatFactTools.STORED, tools.rememberFact("alpha", first));
        assertEquals(ChatFactTools.STORED, tools.rememberFact("beta", first));
        assertEquals(ChatFactTools.REFUSED, tools.rememberFact("   ", first));
        assertEquals("alpha\nbeta", tools.listFacts(first));
        assertEquals(ChatFactTools.NONE, tools.listFacts(second));
    }

    private static ToolContext context(String conversationId) {
        return new ToolContext(Map.of(SessionMemoryAdvisor.SESSION_ID_CONTEXT_KEY, conversationId));
    }
}
