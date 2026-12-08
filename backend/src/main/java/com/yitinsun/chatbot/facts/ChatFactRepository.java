package com.yitinsun.chatbot.facts;

import java.util.List;

public interface ChatFactRepository {

    void insert(String conversationId, String fact);

    List<String> list(String conversationId);
}
