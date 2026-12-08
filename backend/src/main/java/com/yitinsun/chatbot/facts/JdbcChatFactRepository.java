package com.yitinsun.chatbot.facts;

import java.util.List;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcChatFactRepository implements ChatFactRepository {

    private final JdbcClient jdbcClient;

    public JdbcChatFactRepository(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    @Override
    public void insert(String conversationId, String fact) {
        jdbcClient.sql("INSERT INTO chat_fact (conversation_id, fact) VALUES (:conversationId, :fact)")
                .param("conversationId", conversationId)
                .param("fact", fact)
                .update();
    }

    @Override
    public List<String> list(String conversationId) {
        return jdbcClient.sql("""
                SELECT fact FROM chat_fact
                WHERE conversation_id = :conversationId
                ORDER BY id ASC
                LIMIT 20
                """)
                .param("conversationId", conversationId)
                .query(String.class)
                .list();
    }
}
