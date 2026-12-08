package com.yitinsun.chatbot.facts;

import java.util.List;

import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.session.advisor.SessionMemoryAdvisor;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

@Component
public class ChatFactTools {

    static final String REFUSED = "No fact was stored. Provide a fact of 1 to 512 characters.";
    static final String STORED = "Stored.";
    static final String NONE = "No facts are stored for this conversation.";

    private final ChatFactRepository facts;

    public ChatFactTools(ChatFactRepository facts) {
        this.facts = facts;
    }

    @Tool(name = "remember_fact", description = "Store one fact the user asked to remember for this conversation.")
    public String rememberFact(
            @ToolParam(description = "The fact to store. Trimmed length must be 1 to 512 characters.") String fact,
            ToolContext toolContext) {
        String conversationId = conversationId(toolContext);
        String trimmed = fact == null ? "" : fact.trim();
        if (conversationId.isBlank() || trimmed.isEmpty() || trimmed.length() > 512) {
            return REFUSED;
        }
        facts.insert(conversationId, trimmed);
        return STORED;
    }

    @Tool(name = "list_facts", description = "List the facts stored for this conversation, oldest first, at most 20.")
    public String listFacts(ToolContext toolContext) {
        String conversationId = conversationId(toolContext);
        if (conversationId.isBlank()) {
            return NONE;
        }
        List<String> rows = facts.list(conversationId);
        if (rows.isEmpty()) {
            return NONE;
        }
        return String.join("\n", rows);
    }

    private static String conversationId(ToolContext toolContext) {
        if (toolContext == null || toolContext.getContext() == null) {
            return "";
        }
        Object id = toolContext.getContext().get(SessionMemoryAdvisor.SESSION_ID_CONTEXT_KEY);
        return id == null ? "" : id.toString();
    }
}
