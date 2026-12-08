package com.yitinsun.chatbot.config;

import java.util.List;

import com.yitinsun.chatbot.ChatbotApplication;
import com.yitinsun.chatbot.facts.ChatFactTools;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.api.Advisor;
import org.springframework.ai.session.EventFilter;
import org.springframework.ai.session.SessionService;
import org.springframework.ai.session.advisor.SessionAdvisors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

@Configuration
@Profile("!" + ChatbotApplication.TEST_PROFILE)
public class ChatClientConfig {

    @Bean
    ChatClient chatClient(
            ChatClient.Builder builder,
            SessionService sessionService,
            ChatFactTools chatFactTools,
            @Value("${app.chat.memory-max-messages:20}") int maxMessages) {
        List<Advisor> advisors = SessionAdvisors.builder(sessionService)
                .sessionIdInToolContext(true)
                .memory(memory -> memory.eventFilter(EventFilter.lastN(maxMessages)))
                .build();
        return builder.defaultAdvisors(advisors).defaultTools(chatFactTools).build();
    }
}
