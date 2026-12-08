package com.yitinsun.chatbot;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
public class ChatbotApplication {

    public static final String TEST_PROFILE = "test";

    public static void main(String[] args) {
        SpringApplication.run(ChatbotApplication.class, args);
    }
}
